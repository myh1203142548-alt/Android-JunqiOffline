package com.junqi.game.engine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

sealed class BackupDecodeResult {
    data class Success(val bundle: PlayerDataBundle) : BackupDecodeResult()
    data class Error(val message: String) : BackupDecodeResult()
}

/**
 * Pure-Kotlin codec for `.jqbak` files and copyable `JUNQI1:` migration codes.
 * Uses GZIP + CRC32 + self-contained RFC-4648 Base64 (API 24+ and JVM compatible).
 */
object BackupCodec {
    private const val PREFIX = "JUNQI1"
    private const val MAX_DECOMPRESSED_BYTES = 2 * 1024 * 1024
    private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private val base64DecodeTable: IntArray = IntArray(128) { -1 }.apply {
        for (i in BASE64_CHARS.indices) {
            this[BASE64_CHARS[i].code] = i
        }
    }

    fun encodeMigrationCode(bundle: PlayerDataBundle): String {
        val payloadBytes = GameSerializer.serializeBundlePayload(bundle).toByteArray(Charsets.UTF_8)
        val crcHex = computeCrc32Hex(payloadBytes)
        val compressed = gzipCompress(payloadBytes)
        val encoded = base64Encode(compressed)
        return "$PREFIX:$crcHex:$encoded"
    }

    fun encodeBackupFile(bundle: PlayerDataBundle, formattedTimestamp: String): String {
        val code = encodeMigrationCode(bundle)
        val stats = bundle.stats
        return buildString {
            appendLine("# 铁血军棋对战数据备份文件")
            appendLine("# 导出时间: $formattedTimestamp")
            appendLine("# 摘要: 总对局 ${stats.totalGames} | 胜 ${stats.wins} 负 ${stats.losses} 和 ${stats.draws} | 对战记录 ${bundle.matchHistory.size} 条 | 自定义阵型 ${bundle.savedSetups.size}")
            appendLine("# 请勿修改下方数据行，卸载重装或换手机时可在「数据备份」中导入恢复")
            append(code)
        }
    }

    fun decode(raw: String): BackupDecodeResult {
        if (raw.isBlank()) {
            return BackupDecodeResult.Error("备份内容为空，请选择有效文件或粘贴迁移口令")
        }

        // Ignore comment lines (`# ...`) and blank lines from `.jqbak` files, and join wrapped lines
        val cleaned = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .joinToString("")
            .filterNot { it.isWhitespace() }

        val prefixMarker = "$PREFIX:"
        val startIndex = cleaned.indexOf(prefixMarker)
        if (startIndex < 0) {
            return BackupDecodeResult.Error("格式不正确：未找到有效的 $PREFIX: 备份标识")
        }

        val token = cleaned.substring(startIndex)
        val parts = token.split(':', limit = 3)
        if (parts.size != 3 || parts[0] != PREFIX) {
            return BackupDecodeResult.Error("备份格式已损坏，请确认复制完整")
        }

        val expectedCrc = parts[1].uppercase(Locale.US)
        if (expectedCrc.length != 8 || expectedCrc.any { it !in '0'..'9' && it !in 'A'..'F' }) {
            return BackupDecodeResult.Error("备份校验码格式无效")
        }

        val compressedBytes = base64Decode(parts[2])
            ?: return BackupDecodeResult.Error("备份编码无效或内容被截断")

        val payloadBytes = try {
            gzipDecompress(compressedBytes)
        } catch (_: Exception) {
            return BackupDecodeResult.Error("备份数据解压失败，可能已损坏")
        } ?: return BackupDecodeResult.Error("备份数据超出大小限制")

        val actualCrc = computeCrc32Hex(payloadBytes)
        if (actualCrc != expectedCrc) {
            return BackupDecodeResult.Error("数据校验未通过，备份可能被篡改或不完整")
        }

        val payloadText = payloadBytes.toString(Charsets.UTF_8)
        val bundle = GameSerializer.deserializeBundlePayload(payloadText)
            ?: return BackupDecodeResult.Error("无法解析备份内容，可能来自不兼容的更高版本")

        return BackupDecodeResult.Success(bundle)
    }

    internal fun base64Encode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val outLen = ((input.size + 2) / 3) * 4
        val sb = StringBuilder(outLen)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(BASE64_CHARS[(triple ushr 18) and 0x3F])
            sb.append(BASE64_CHARS[(triple ushr 12) and 0x3F])
            sb.append(if (hasB1) BASE64_CHARS[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (hasB2) BASE64_CHARS[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    internal fun base64Decode(input: String): ByteArray? {
        if (input.isEmpty()) return ByteArray(0)
        val sanitized = buildString(input.length) {
            for (ch in input) {
                if (!ch.isWhitespace()) append(ch)
            }
        }
        if (sanitized.isEmpty()) return ByteArray(0)
        if (sanitized.length % 4 != 0) return null

        val out = ByteArrayOutputStream((sanitized.length / 4) * 3)
        var i = 0
        while (i < sanitized.length) {
            val c0 = sanitized[i]
            val c1 = sanitized[i + 1]
            val c2 = sanitized[i + 2]
            val c3 = sanitized[i + 3]

            val v0 = decodeBase64Char(c0) ?: return null
            val v1 = decodeBase64Char(c1) ?: return null
            val pad2 = c2 == '='
            val pad3 = c3 == '='
            if (pad2 && !pad3) return null
            if ((pad2 || pad3) && i + 4 != sanitized.length) return null

            val v2 = if (pad2) 0 else decodeBase64Char(c2) ?: return null
            val v3 = if (pad3) 0 else decodeBase64Char(c3) ?: return null

            val triple = (v0 shl 18) or (v1 shl 12) or (v2 shl 6) or v3
            out.write((triple ushr 16) and 0xFF)
            if (!pad2) out.write((triple ushr 8) and 0xFF)
            if (!pad3) out.write(triple and 0xFF)
            i += 4
        }
        return out.toByteArray()
    }

    private fun decodeBase64Char(ch: Char): Int? {
        val code = ch.code
        if (code >= 128) return null
        val value = base64DecodeTable[code]
        return if (value >= 0) value else null
    }

    private fun computeCrc32Hex(bytes: ByteArray): String {
        val crc = CRC32()
        crc.update(bytes)
        return String.format(Locale.US, "%08X", crc.value)
    }

    private fun gzipCompress(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun gzipDecompress(bytes: ByteArray): ByteArray? {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var total = 0
            while (true) {
                val read = gzip.read(buffer)
                if (read <= 0) break
                total += read
                if (total > MAX_DECOMPRESSED_BYTES) return null
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}
