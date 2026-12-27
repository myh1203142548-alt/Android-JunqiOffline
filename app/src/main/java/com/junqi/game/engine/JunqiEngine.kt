package com.junqi.game.engine

import kotlin.random.Random

/**
 * Pure functional state machine for Military Chess (Standard Dark, Standard Open, and Flip).
 */
object JunqiEngine {

    fun createStandardGame(
        mode: GameMode,
        opponentType: OpponentType,
        aiDifficulty: AiDifficulty,
        landmineRule: LandmineRule,
        initialRedPreset: PresetFormation = PresetFormation.BALANCED,
        random: Random = Random.Default
    ): GameState {
        require(mode != GameMode.FLIP) { "Use createFlipGame for FLIP mode" }
        val isOpen = mode == GameMode.STANDARD_OPEN
        val redLayout = SetupFormations.presetLayout(initialRedPreset, Army.RED)
        val board = buildArmyBoard(Army.RED, redLayout, isFaceUp = true, isRevealed = isOpen, startId = 1).toMutableMap()

        if (opponentType == OpponentType.AI) {
            val aiPreset = PresetFormation.entries[random.nextInt(PresetFormation.entries.size)]
            val blueLayout = if (random.nextBoolean()) {
                SetupFormations.presetLayout(aiPreset, Army.BLUE)
            } else {
                SetupFormations.randomLegalLayout(Army.BLUE, random)
            }
            board.putAll(buildArmyBoard(Army.BLUE, blueLayout, isFaceUp = true, isRevealed = isOpen, startId = 26))
        }

        return GameState(
            mode = mode,
            opponentType = opponentType,
            aiDifficulty = aiDifficulty,
            landmineRule = landmineRule,
            phase = GamePhase.SETUP_RED,
            board = board,
            currentTurn = Army.RED,
            humanArmy = Army.RED,
            flipArmiesAssigned = true,
            battleLog = listOf(
                BattleLogEntry(0, "请调整红方阵型，点击两个己方棋子可互换位置", Army.RED)
            )
        )
    }

    fun createLanSetupState(
        mode: GameMode,
        localArmy: Army,
        landmineRule: LandmineRule,
        initialPreset: PresetFormation = PresetFormation.BALANCED
    ): GameState {
        require(mode != GameMode.FLIP) { "Use createFlipGame for FLIP mode" }
        val isOpen = mode == GameMode.STANDARD_OPEN
        val layout = SetupFormations.presetLayout(initialPreset, localArmy)
        val startId = if (localArmy == Army.RED) 1 else 26
        val board = buildArmyBoard(localArmy, layout, isFaceUp = true, isRevealed = isOpen, startId = startId)
        return GameState(
            mode = mode,
            opponentType = OpponentType.LAN,
            aiDifficulty = AiDifficulty.MEDIUM,
            landmineRule = landmineRule,
            phase = if (localArmy == Army.RED) GamePhase.SETUP_RED else GamePhase.SETUP_BLUE,
            board = board,
            currentTurn = localArmy,
            humanArmy = Army.RED,
            flipArmiesAssigned = true,
            awaitingPassDevice = false,
            battleLog = listOf(
                BattleLogEntry(0, "联机布阵：请调整${localArmy.displayName}阵型，就绪后点击完成", localArmy)
            )
        )
    }

    fun startLanStandardBattle(
        mode: GameMode,
        landmineRule: LandmineRule,
        redLayout: Map<BoardPos, PieceType>,
        blueLayout: Map<BoardPos, PieceType>
    ): GameState? {
        if (mode == GameMode.FLIP) return null
        if (SetupFormations.validateFullSetup(Army.RED, redLayout) != null) return null
        if (SetupFormations.validateFullSetup(Army.BLUE, blueLayout) != null) return null

        val isOpen = mode == GameMode.STANDARD_OPEN
        val board = mutableMapOf<BoardPos, Piece>()
        board.putAll(buildArmyBoard(Army.RED, redLayout, isFaceUp = true, isRevealed = isOpen, startId = 1))
        board.putAll(buildArmyBoard(Army.BLUE, blueLayout, isFaceUp = true, isRevealed = isOpen, startId = 26))

        return GameState(
            mode = mode,
            opponentType = OpponentType.LAN,
            aiDifficulty = AiDifficulty.MEDIUM,
            landmineRule = landmineRule,
            phase = GamePhase.PLAYING,
            board = board,
            currentTurn = Army.RED,
            humanArmy = Army.RED,
            flipArmiesAssigned = true,
            awaitingPassDevice = false,
            battleLog = listOf(
                BattleLogEntry(0, "联机对战打响！红方（房主）先行", Army.RED)
            )
        )
    }

    fun createFlipGame(
        opponentType: OpponentType,
        aiDifficulty: AiDifficulty,
        landmineRule: LandmineRule,
        random: Random = Random.Default
    ): GameState {
        val nonCampPositions = BoardTopology.allPositions.filter { !BoardTopology.isCamp(it) }.shuffled(random)
        val allPieces = mutableListOf<Piece>()
        var nextId = 1
        for (type in PieceType.fullRoster) {
            allPieces.add(Piece(id = nextId++, army = Army.RED, type = type, isFaceUp = false, isRevealedToOpponent = false))
        }
        for (type in PieceType.fullRoster) {
            allPieces.add(Piece(id = nextId++, army = Army.BLUE, type = type, isFaceUp = false, isRevealedToOpponent = false))
        }
        allPieces.shuffle(random)

        val board = nonCampPositions.zip(allPieces).toMap()
        return GameState(
            mode = GameMode.FLIP,
            opponentType = opponentType,
            aiDifficulty = aiDifficulty,
            landmineRule = landmineRule,
            phase = GamePhase.PLAYING,
            board = board,
            currentTurn = Army.RED,
            humanArmy = Army.RED,
            flipArmiesAssigned = false,
            battleLog = listOf(
                BattleLogEntry(0, "趣味翻棋开始！请任选一枚棋子翻开以确定阵营", Army.RED)
            )
        )
    }

    fun applySetupLayout(
        state: GameState,
        army: Army,
        layout: Map<BoardPos, PieceType>
    ): GameState {
        val error = SetupFormations.validateFullSetup(army, layout)
        if (error != null) return state

        val isOpen = state.mode == GameMode.STANDARD_OPEN
        val startId = if (army == Army.RED) 1 else 26
        val updatedBoard = state.board.filterValues { it.army != army }.toMutableMap()
        updatedBoard.putAll(buildArmyBoard(army, layout, isFaceUp = true, isRevealed = isOpen, startId = startId))
        return state.copy(board = updatedBoard)
    }

    fun swapSetupPieces(state: GameState, posA: BoardPos, posB: BoardPos): Pair<GameState, String?> {
        val activeArmy = when (state.phase) {
            GamePhase.SETUP_RED -> Army.RED
            GamePhase.SETUP_BLUE -> Army.BLUE
            else -> return state to "当前不在布阵阶段"
        }
        if (posA == posB) return state to null

        val pieceA = state.board[posA] ?: return state to "请选择己方棋子"
        val pieceB = state.board[posB] ?: return state to "请选择己方棋子"
        if (pieceA.army != activeArmy || pieceB.army != activeArmy) {
            return state to "只能互换己方棋子位置"
        }

        val error = SetupFormations.canSwapSetup(activeArmy, posA, pieceA.type, posB, pieceB.type)
        if (error != null) {
            return state to error
        }

        val newBoard = state.board.toMutableMap()
        newBoard[posA] = pieceB
        newBoard[posB] = pieceA
        return state.copy(board = newBoard) to null
    }

    fun confirmSetup(state: GameState): GameState {
        return when (state.phase) {
            GamePhase.SETUP_RED -> {
                if (state.opponentType == OpponentType.LOCAL_2P) {
                    val isOpen = state.mode == GameMode.STANDARD_OPEN
                    val blueLayout = SetupFormations.presetLayout(PresetFormation.BALANCED, Army.BLUE)
                    val newBoard = state.board.filterValues { it.army == Army.RED }.toMutableMap()
                    newBoard.putAll(buildArmyBoard(Army.BLUE, blueLayout, isFaceUp = true, isRevealed = isOpen, startId = 26))
                    val needPass = state.mode == GameMode.STANDARD_DARK
                    state.copy(
                        phase = GamePhase.SETUP_BLUE,
                        board = newBoard,
                        currentTurn = Army.BLUE,
                        awaitingPassDevice = needPass,
                        battleLog = (state.battleLog + BattleLogEntry(0, "红方布阵完成，请蓝方调整阵型", Army.BLUE)).takeLast(80)
                    )
                } else {
                    state.copy(
                        phase = GamePhase.PLAYING,
                        currentTurn = Army.RED,
                        awaitingPassDevice = false,
                        battleLog = (state.battleLog + BattleLogEntry(0, "战斗打响！红方先行", Army.RED)).takeLast(80)
                    )
                }
            }
            GamePhase.SETUP_BLUE -> {
                val needPass = state.opponentType == OpponentType.LOCAL_2P && state.mode == GameMode.STANDARD_DARK
                state.copy(
                    phase = GamePhase.PLAYING,
                    currentTurn = Army.RED,
                    awaitingPassDevice = needPass,
                    battleLog = (state.battleLog + BattleLogEntry(0, "双方布阵完毕，红方先行！", Army.RED)).takeLast(80)
                )
            }
            else -> state
        }
    }

    fun confirmPassDevice(state: GameState): GameState =
        state.copy(awaitingPassDevice = false)

    fun applyFlip(state: GameState, pos: BoardPos): GameState {
        if (state.mode != GameMode.FLIP || state.phase != GamePhase.PLAYING) return state
        val piece = state.board[pos] ?: return state
        if (piece.isFaceUp) return state

        val flippedPiece = piece.copy(isFaceUp = true, isRevealedToOpponent = true)
        val newBoard = state.board.toMutableMap()
        newBoard[pos] = flippedPiece

        val newTurnCount = state.turnCount + 1
        val event = CombatEvent(
            attackerArmy = if (state.flipArmiesAssigned) state.currentTurn else flippedPiece.army,
            from = pos,
            to = pos,
            path = listOf(pos),
            outcome = CombatOutcome.MOVE_ONLY,
            attackerType = flippedPiece.type,
            defenderType = null,
            revealedFlagArmy = null,
            isFlip = true,
            flippedPieceType = flippedPiece.type
        )

        val (assignedHumanArmy, nextTurn, logSummary) = if (!state.flipArmiesAssigned) {
            val firstArmy = flippedPiece.army
            val prefix = when (state.opponentType) {
                OpponentType.AI -> "你"
                OpponentType.LOCAL_2P -> "先手方"
                OpponentType.LAN -> "房主"
            }
            Triple(
                firstArmy,
                firstArmy.opponent(),
                "${prefix}翻出【${firstArmy.displayName}·${flippedPiece.type.displayName}】，正式执${firstArmy.displayName}！"
            )
        } else {
            Triple(
                state.humanArmy,
                state.currentTurn.opponent(),
                "${state.currentTurn.displayName} 翻出 ${flippedPiece.army.displayName}${flippedPiece.type.displayName}"
            )
        }

        val actingArmy = if (state.flipArmiesAssigned) state.currentTurn else flippedPiece.army
        val updatedState = state.copy(
            board = newBoard,
            humanArmy = assignedHumanArmy,
            flipArmiesAssigned = true,
            currentTurn = nextTurn,
            turnCount = newTurnCount,
            noCaptureTurns = 0,
            lastEvent = event,
            battleLog = (state.battleLog + BattleLogEntry(newTurnCount, logSummary, actingArmy)).takeLast(80)
        )
        return checkEndOfTurnState(updatedState, actingArmy)
    }

    fun applyMove(state: GameState, move: Move): GameState {
        if (state.phase != GamePhase.PLAYING) return state
        val attacker = state.board[move.from] ?: return state
        if (attacker.army != state.currentTurn) return state
        val legalMoves = MoveGenerator.generateMovesForPiece(state, move.from)
        val matchedMove = legalMoves.firstOrNull { it.to == move.to } ?: return state

        val defender = state.board[matchedMove.to]
        val newBoard = state.board.toMutableMap()
        newBoard.remove(matchedMove.from)

        val newTurnCount = state.turnCount + 1
        var redMarshalAlive = state.redMarshalAlive
        var blueMarshalAlive = state.blueMarshalAlive
        val newEliminatedRed = state.eliminatedRed.toMutableList()
        val newEliminatedBlue = state.eliminatedBlue.toMutableList()
        var revealedFlagArmy: Army? = null

        val outcome: CombatOutcome
        val newNoCaptureTurns: Int

        if (defender == null) {
            outcome = CombatOutcome.MOVE_ONLY
            newBoard[matchedMove.to] = attacker
            newNoCaptureTurns = state.noCaptureTurns + 1
        } else {
            outcome = CombatResolver.resolve(attacker.type, defender.type, state.landmineRule)
            newNoCaptureTurns = 0

            when (outcome) {
                CombatOutcome.CAPTURE_FLAG -> {
                    newBoard[matchedMove.to] = attacker
                    recordEliminated(defender, newEliminatedRed, newEliminatedBlue)
                }
                CombatOutcome.ATTACKER_WINS -> {
                    newBoard[matchedMove.to] = attacker
                    recordEliminated(defender, newEliminatedRed, newEliminatedBlue)
                    if (defender.type == PieceType.MARSHAL) {
                        if (defender.army == Army.RED) redMarshalAlive = false else blueMarshalAlive = false
                        revealedFlagArmy = defender.army
                        revealArmyFlag(newBoard, defender.army)
                    }
                }
                CombatOutcome.DEFENDER_WINS -> {
                    newBoard[matchedMove.to] = defender
                    recordEliminated(attacker, newEliminatedRed, newEliminatedBlue)
                    if (attacker.type == PieceType.MARSHAL) {
                        if (attacker.army == Army.RED) redMarshalAlive = false else blueMarshalAlive = false
                        revealedFlagArmy = attacker.army
                        revealArmyFlag(newBoard, attacker.army)
                    }
                }
                CombatOutcome.MUTUAL_DESTRUCTION -> {
                    newBoard.remove(matchedMove.to)
                    recordEliminated(attacker, newEliminatedRed, newEliminatedBlue)
                    recordEliminated(defender, newEliminatedRed, newEliminatedBlue)
                    if (attacker.type == PieceType.MARSHAL) {
                        if (attacker.army == Army.RED) redMarshalAlive = false else blueMarshalAlive = false
                        revealedFlagArmy = attacker.army
                        revealArmyFlag(newBoard, attacker.army)
                    }
                    if (defender.type == PieceType.MARSHAL) {
                        if (defender.army == Army.RED) redMarshalAlive = false else blueMarshalAlive = false
                        if (revealedFlagArmy == null) revealedFlagArmy = defender.army
                        revealArmyFlag(newBoard, defender.army)
                    }
                }
                CombatOutcome.MOVE_ONLY -> {
                    newBoard[matchedMove.to] = attacker
                }
            }
        }

        val event = CombatEvent(
            attackerArmy = attacker.army,
            from = matchedMove.from,
            to = matchedMove.to,
            path = matchedMove.path,
            outcome = outcome,
            attackerType = attacker.type,
            defenderType = defender?.type,
            revealedFlagArmy = revealedFlagArmy
        )

        val logEntries = state.battleLog.toMutableList()
        logEntries.add(
            BattleLogEntry(
                turnNumber = newTurnCount,
                summary = formatBattleSummary(state.mode, attacker, defender, outcome),
                army = attacker.army
            )
        )
        if (revealedFlagArmy != null) {
            logEntries.add(
                BattleLogEntry(
                    turnNumber = newTurnCount,
                    summary = "${revealedFlagArmy.displayName}司令阵亡，${revealedFlagArmy.displayName}军旗已亮明！",
                    army = revealedFlagArmy
                )
            )
        }
        // In mutual Marshal clash, also log if the other Marshal died too
        if (outcome == CombatOutcome.MUTUAL_DESTRUCTION &&
            attacker.type == PieceType.MARSHAL &&
            defender?.type == PieceType.MARSHAL
        ) {
            val otherArmy = revealedFlagArmy?.opponent()
            if (otherArmy != null) {
                logEntries.add(
                    BattleLogEntry(
                        turnNumber = newTurnCount,
                        summary = "${otherArmy.displayName}司令阵亡，${otherArmy.displayName}军旗已亮明！",
                        army = otherArmy
                    )
                )
            }
        }

        if (outcome == CombatOutcome.CAPTURE_FLAG) {
            return state.copy(
                phase = GamePhase.GAME_OVER,
                board = newBoard,
                redMarshalAlive = redMarshalAlive,
                blueMarshalAlive = blueMarshalAlive,
                eliminatedRed = newEliminatedRed,
                eliminatedBlue = newEliminatedBlue,
                turnCount = newTurnCount,
                noCaptureTurns = newNoCaptureTurns,
                lastEvent = event,
                battleLog = logEntries.takeLast(80),
                winner = attacker.army,
                gameOverReason = "${attacker.army.displayName}成功扛取敌方军旗！",
                awaitingPassDevice = false
            )
        }

        val nextTurn = state.currentTurn.opponent()
        val baseNextState = state.copy(
            board = newBoard,
            currentTurn = nextTurn,
            redMarshalAlive = redMarshalAlive,
            blueMarshalAlive = blueMarshalAlive,
            eliminatedRed = newEliminatedRed,
            eliminatedBlue = newEliminatedBlue,
            turnCount = newTurnCount,
            noCaptureTurns = newNoCaptureTurns,
            lastEvent = event,
            battleLog = logEntries.takeLast(80)
        )

        return checkEndOfTurnState(baseNextState, attacker.army)
    }

    fun surrender(state: GameState, army: Army): GameState {
        if (state.phase == GamePhase.GAME_OVER) return state
        val winner = army.opponent()
        return state.copy(
            phase = GamePhase.GAME_OVER,
            winner = winner,
            gameOverReason = "${army.displayName}选择投降，${winner.displayName}获胜！",
            awaitingPassDevice = false,
            battleLog = (state.battleLog + BattleLogEntry(state.turnCount, "${army.displayName}认输，${winner.displayName}获胜", army)).takeLast(80)
        )
    }

    fun acceptDraw(state: GameState): GameState {
        if (state.phase == GamePhase.GAME_OVER) return state
        return state.copy(
            phase = GamePhase.GAME_OVER,
            winner = null,
            gameOverReason = "双方握手言和，本局判和",
            awaitingPassDevice = false,
            battleLog = (state.battleLog + BattleLogEntry(state.turnCount, "双方协议和棋", state.currentTurn)).takeLast(80)
        )
    }

    private fun checkEndOfTurnState(state: GameState, lastActor: Army): GameState {
        if (state.noCaptureTurns >= BoardTopology.MAX_NO_COMBAT_HALF_MOVES) {
            return state.copy(
                phase = GamePhase.GAME_OVER,
                winner = null,
                gameOverReason = "连续50回合无战斗，判定和棋",
                awaitingPassDevice = false
            )
        }

        val nextArmy = state.currentTurn
        val hasMoves = MoveGenerator.generateAllMoves(state, nextArmy).isNotEmpty()
        val hasFlips = state.mode == GameMode.FLIP && MoveGenerator.generateFlipPositions(state).isNotEmpty()
        if (!hasMoves && !hasFlips) {
            return state.copy(
                phase = GamePhase.GAME_OVER,
                winner = lastActor,
                gameOverReason = "${nextArmy.displayName}无子可动，${lastActor.displayName}获胜！",
                awaitingPassDevice = false,
                battleLog = (state.battleLog + BattleLogEntry(state.turnCount, "${nextArmy.displayName}无子可动，${lastActor.displayName}获胜！", lastActor)).takeLast(80)
            )
        }

        val needPass = state.opponentType == OpponentType.LOCAL_2P && state.mode == GameMode.STANDARD_DARK
        return state.copy(awaitingPassDevice = needPass)
    }

    private fun recordEliminated(
        piece: Piece,
        eliminatedRed: MutableList<PieceType>,
        eliminatedBlue: MutableList<PieceType>
    ) {
        if (piece.army == Army.RED) {
            eliminatedRed.add(piece.type)
        } else {
            eliminatedBlue.add(piece.type)
        }
    }

    private fun revealArmyFlag(board: MutableMap<BoardPos, Piece>, army: Army) {
        for ((pos, piece) in board) {
            if (piece.army == army && piece.type == PieceType.FLAG) {
                board[pos] = piece.copy(isRevealedToOpponent = true)
            }
        }
    }

    private fun formatBattleSummary(
        mode: GameMode,
        attacker: Piece,
        defender: Piece?,
        outcome: CombatOutcome
    ): String {
        if (defender == null) {
            return if (mode == GameMode.STANDARD_DARK) {
                "${attacker.army.displayName} 调动部队"
            } else {
                "${attacker.army.displayName} ${attacker.type.displayName} 移动"
            }
        }
        if (mode == GameMode.STANDARD_DARK) {
            return when (outcome) {
                CombatOutcome.CAPTURE_FLAG -> "${attacker.army.displayName} 扛取敌方军旗，大获全胜！"
                CombatOutcome.ATTACKER_WINS -> "${attacker.army.displayName} 进攻${defender.army.displayName} → ${attacker.army.displayName}胜"
                CombatOutcome.DEFENDER_WINS -> "${attacker.army.displayName} 进攻${defender.army.displayName} → ${defender.army.displayName}守住"
                CombatOutcome.MUTUAL_DESTRUCTION -> "${attacker.army.displayName} 与 ${defender.army.displayName} 同归于尽"
                CombatOutcome.MOVE_ONLY -> "${attacker.army.displayName} 调动部队"
            }
        }
        return when (outcome) {
            CombatOutcome.CAPTURE_FLAG -> "${attacker.army.displayName}${attacker.type.displayName} 扛取 ${defender.army.displayName}军旗！"
            CombatOutcome.ATTACKER_WINS -> "${attacker.army.displayName}${attacker.type.displayName} 吃掉 ${defender.army.displayName}${defender.type.displayName}"
            CombatOutcome.DEFENDER_WINS -> "${attacker.army.displayName}${attacker.type.displayName} 撞毁于 ${defender.army.displayName}${defender.type.displayName}"
            CombatOutcome.MUTUAL_DESTRUCTION -> "${attacker.army.displayName}${attacker.type.displayName} 与 ${defender.army.displayName}${defender.type.displayName} 同归于尽"
            CombatOutcome.MOVE_ONLY -> "${attacker.army.displayName}${attacker.type.displayName} 移动"
        }
    }

    private fun buildArmyBoard(
        army: Army,
        layout: Map<BoardPos, PieceType>,
        isFaceUp: Boolean,
        isRevealed: Boolean,
        startId: Int
    ): Map<BoardPos, Piece> {
        var id = startId
        return layout.entries
            .sortedWith(compareBy({ it.key.row }, { it.key.col }))
            .associate { (pos, type) ->
                pos to Piece(
                    id = id++,
                    army = army,
                    type = type,
                    isFaceUp = isFaceUp,
                    isRevealedToOpponent = isRevealed
                )
            }
    }
}
