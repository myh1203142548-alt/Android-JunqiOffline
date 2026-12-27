package com.junqi.game.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    @Test
    fun base64RoundTripCoversAllLengthsAndByteValues() {
        for (len in 0..64) {
            val bytes = ByteArray(len) { idx -> ((idx * 37 + len) and 0xFF).toByte() }
            val encoded = BackupCodec.base64Encode(bytes)
            val decoded = BackupCodec.base64Decode(encoded)
            assertNotNull("Decode failed for length $len", decoded)
            assertArrayEquals("Mismatch for length $len", bytes, decoded)
        }

        val allBytes = ByteArray(256) { it.toByte() }
        val decodedAll = BackupCodec.base64Decode(BackupCodec.base64Encode(allBytes))
        assertArrayEquals(allBytes, decodedAll)
    }

    @Test
    fun bundleRoundTripWorksForMigrationCodeAndBackupFile() {
        var active = JunqiEngine.createStandardGame(
            mode = GameMode.STANDARD_DARK,
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.HARD,
            landmineRule = LandmineRule.MUTUAL_DESTRUCTION
        )
        active = JunqiEngine.confirmSetup(active)

        val history = listOf(
            MatchRecord(
                id = "m|1;a,b",
                finishedAtMillis = 1_760_000_000_000L,
                mode = GameMode.STANDARD_DARK,
                opponentType = OpponentType.AI,
                aiDifficulty = AiDifficulty.HARD,
                playerArmy = Army.RED,
                winner = Army.RED,
                turnCount = 42,
                redRemaining = 11,
                blueRemaining = 8,
                reason = "红方成功扛取敌方军旗|含特殊符号;%,"
            ),
            MatchRecord(
                id = "m2",
                finishedAtMillis = 1_760_000_100_000L,
                mode = GameMode.FLIP,
                opponentType = OpponentType.LOCAL_2P,
                aiDifficulty = AiDifficulty.MEDIUM,
                playerArmy = Army.BLUE,
                winner = null,
                turnCount = 100,
                redRemaining = 5,
                blueRemaining = 5,
                reason = "连续50回合无战斗，判定和棋"
            )
        )

        val setups = listOf(
            SavedSetup(0, "主力|阵型;1", SetupFormations.presetLayout(PresetFormation.BALANCED, Army.RED)),
            SavedSetup(1, "闪电突击", SetupFormations.presetLayout(PresetFormation.BLITZ, Army.RED)),
            SavedSetup(2, "铁桶固守", SetupFormations.presetLayout(PresetFormation.FORTRESS, Army.RED))
        )

        val bundle = PlayerDataBundle(
            version = PlayerDataBundle.CURRENT_VERSION,
            exportedAtMillis = 1_760_000_200_000L,
            stats = PlayerStats(wins = 10, losses = 4, draws = 2, currentStreak = 3, bestStreak = 6, totalGames = 16),
            matchHistory = history,
            savedSetups = setups,
            settings = GameSettings(soundEnabled = false, hapticEnabled = true, landmineRule = LandmineRule.MUTUAL_DESTRUCTION, autoBackupEnabled = false),
            activeGame = active
        )

        // Migration code round-trip (with accidental line wraps & spaces)
        val code = BackupCodec.encodeMigrationCode(bundle)
        assertTrue(code.startsWith("JUNQI1:"))
        val wrappedCode = "  " + code.chunked(32).joinToString("\n") + "  "
        val fromCode = BackupCodec.decode(wrappedCode)
        assertTrue("Expected success from migration code, got $fromCode", fromCode is BackupDecodeResult.Success)
        assertEquals(bundle, (fromCode as BackupDecodeResult.Success).bundle)

        // `.jqbak` backup file with Chinese comment header round-trip
        val fileContent = BackupCodec.encodeBackupFile(bundle, "2026-12-21 17:30")
        assertTrue(fileContent.startsWith("# 铁血军棋对战数据备份文件"))
        val fromFile = BackupCodec.decode(fileContent)
        assertTrue("Expected success from backup file, got $fromFile", fromFile is BackupDecodeResult.Success)
        assertEquals(bundle, (fromFile as BackupDecodeResult.Success).bundle)
    }

    @Test
    fun decodeRejectsEmptyCorruptedAndTamperedInputs() {
        assertTrue(BackupCodec.decode("") is BackupDecodeResult.Error)
        assertTrue(BackupCodec.decode("hello world") is BackupDecodeResult.Error)
        assertTrue(BackupCodec.decode("JUNQI1:ZZZZZZZZ:AAAA") is BackupDecodeResult.Error)

        val valid = PlayerDataBundle(
            exportedAtMillis = 1_700_000_000_000L,
            stats = PlayerStats(wins = 1, totalGames = 1, currentStreak = 1, bestStreak = 1),
            matchHistory = emptyList(),
            savedSetups = emptyList(),
            settings = GameSettings(),
            activeGame = null
        )
        val code = BackupCodec.encodeMigrationCode(valid)
        val truncated = code.dropLast(5)
        assertTrue(BackupCodec.decode(truncated) is BackupDecodeResult.Error)

        // Tamper with CRC hex
        val parts = code.split(':')
        val badCrc = if (parts[1].startsWith("0")) "1" + parts[1].drop(1) else "0" + parts[1].drop(1)
        val tampered = "${parts[0]}:$badCrc:${parts[2]}"
        assertTrue(BackupCodec.decode(tampered) is BackupDecodeResult.Error)
    }

    @Test
    fun backupMergerIsIdempotentAndHandlesFreshAndDualDeviceMerges() {
        val activeGame = JunqiEngine.confirmSetup(
            JunqiEngine.createStandardGame(
                mode = GameMode.STANDARD_OPEN,
                opponentType = OpponentType.AI,
                aiDifficulty = AiDifficulty.EASY,
                landmineRule = LandmineRule.MINE_SURVIVES
            )
        )
        val recordA = MatchRecord("id-a", 1000L, GameMode.STANDARD_DARK, OpponentType.AI, AiDifficulty.MEDIUM, Army.RED, Army.RED, 20, 12, 8, "扛旗胜")
        val recordB = MatchRecord("id-b", 2000L, GameMode.FLIP, OpponentType.AI, AiDifficulty.HARD, Army.BLUE, Army.RED, 35, 6, 4, "无子可动")
        val recordC = MatchRecord("id-c", 3000L, GameMode.STANDARD_OPEN, OpponentType.AI, AiDifficulty.EASY, Army.RED, Army.RED, 18, 15, 9, "扛旗胜")

        val setup0 = SavedSetup(0, "本地0", SetupFormations.presetLayout(PresetFormation.BALANCED, Army.RED))
        val setup0Imported = SavedSetup(0, "导入0", SetupFormations.presetLayout(PresetFormation.BLITZ, Army.RED))
        val setup1Imported = SavedSetup(1, "导入1", SetupFormations.presetLayout(PresetFormation.DECOY, Army.RED))

        val freshLocal = PlayerDataBundle(
            exportedAtMillis = 0L,
            stats = PlayerStats(),
            matchHistory = emptyList(),
            savedSetups = emptyList(),
            settings = GameSettings(soundEnabled = true, hapticEnabled = true),
            activeGame = null
        )
        val phoneA = PlayerDataBundle(
            exportedAtMillis = 2500L,
            stats = PlayerStats(wins = 1, losses = 1, draws = 0, currentStreak = 0, bestStreak = 1, totalGames = 2),
            matchHistory = listOf(recordB, recordA),
            savedSetups = listOf(setup0Imported, setup1Imported),
            settings = GameSettings(soundEnabled = false, hapticEnabled = false, autoBackupEnabled = false),
            activeGame = activeGame
        )

        // 1. Fresh reinstall restore adopts everything
        val restoredFresh = BackupMerger.merge(freshLocal, phoneA, BackupImportMode.MERGE)
        assertEquals(phoneA.stats, restoredFresh.stats)
        assertEquals(2, restoredFresh.matchHistory.size)
        assertEquals(2, restoredFresh.savedSetups.size)
        assertEquals(phoneA.settings, restoredFresh.settings)
        assertNotNull(restoredFresh.activeGame)

        // 2. Re-importing exact same backup is 100% idempotent
        val reimported = BackupMerger.merge(restoredFresh, phoneA, BackupImportMode.MERGE)
        assertEquals(restoredFresh.stats, reimported.stats)
        assertEquals(restoredFresh.matchHistory, reimported.matchHistory)

        // 3. Merging two devices preserves local slots and adds new AI match stats without double-counting
        val phoneB = PlayerDataBundle(
            exportedAtMillis = 3500L,
            stats = PlayerStats(wins = 1, losses = 0, draws = 0, currentStreak = 1, bestStreak = 1, totalGames = 1),
            matchHistory = listOf(recordC),
            savedSetups = listOf(setup0),
            settings = GameSettings(soundEnabled = true, hapticEnabled = true),
            activeGame = null
        )
        val mergedAB = BackupMerger.merge(phoneB, phoneA, BackupImportMode.MERGE)
        assertEquals(3, mergedAB.matchHistory.size)
        assertEquals(3, mergedAB.stats.totalGames)
        assertEquals(2, mergedAB.stats.wins)
        assertEquals(1, mergedAB.stats.losses)
        // Slot 0 kept from phoneB (local), slot 1 filled from phoneA (imported)
        assertEquals("本地0", mergedAB.savedSetups.first { it.slot == 0 }.name)
        assertEquals("导入1", mergedAB.savedSetups.first { it.slot == 1 }.name)
        assertNotNull(mergedAB.activeGame)

        // 4. OVERWRITE mode replaces completely
        val overwritten = BackupMerger.merge(restoredFresh, phoneB, BackupImportMode.OVERWRITE)
        assertEquals(phoneB.stats, overwritten.stats)
        assertEquals(phoneB.matchHistory, overwritten.matchHistory)
        assertEquals(phoneB.savedSetups, overwritten.savedSetups)
        assertNull(overwritten.activeGame)
    }
}
