package com.junqi.game.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.junqi.game.engine.BackupCodec
import com.junqi.game.engine.BackupDecodeResult
import com.junqi.game.engine.PlayerDataBundle
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Handles offline backup & restore across uninstall/reinstall and phone migration:
 * - Automatic backup to `Download/JunqiOffline/junqi_auto_backup.jqbak` via MediaStore (API 29+)
 * - Manual `.jqbak` file export/import via Android Storage Access Framework (SAF)
 * - Shareable `.jqbak` file creation via FileProvider
 */
class BackupRepository(
    context: Context,
    private val storage: LocalStorage
) {
    private val appContext = context.applicationContext

    fun supportsAutoDownloadsBackup(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun syncAutoBackupToDownloads(bundle: PlayerDataBundle): Long? {
        if (!supportsAutoDownloadsBackup()) return null
        if (!bundle.settings.autoBackupEnabled) return null
        if (!hasMeaningfulData(bundle)) return null

        val now = System.currentTimeMillis()
        val fileText = BackupCodec.encodeBackupFile(bundle, formatTimestamp(now))
        val payloadBytes = fileText.toByteArray(Charsets.UTF_8)

        return try {
            val resolver = appContext.contentResolver
            val existingUri = storage.loadAutoBackupUri()?.let { runCatching { Uri.parse(it) }.getOrNull() }
            if (existingUri != null && writeBytesSafely(existingUri, payloadBytes)) {
                storage.saveLastAutoBackupTime(now)
                return now
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, AUTO_BACKUP_FILE_NAME)
                    put(MediaStore.Downloads.MIME_TYPE, BACKUP_MIME_TYPE)
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/$AUTO_BACKUP_DIR"
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val newUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null

                val wroteOk = try {
                    resolver.openOutputStream(newUri, "wt")?.use { out ->
                        out.write(payloadBytes)
                        out.flush()
                    } != null
                } catch (_: Throwable) {
                    false
                }

                if (!wroteOk) {
                    runCatching { resolver.delete(newUri, null, null) }
                    return null
                }

                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(newUri, finalizeValues, null, null)

                storage.saveAutoBackupUri(newUri.toString())
                storage.saveLastAutoBackupTime(now)
                now
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun writeBackupToUri(uri: Uri, bundle: PlayerDataBundle): Result<Long> = runCatching {
        val now = System.currentTimeMillis()
        val fileText = BackupCodec.encodeBackupFile(bundle, formatTimestamp(now))
        val bytes = fileText.toByteArray(Charsets.UTF_8)
        val outStream = appContext.contentResolver.openOutputStream(uri, "wt")
            ?: throw IllegalStateException("无法打开目标文件写入流")
        outStream.use { out ->
            out.write(bytes)
            out.flush()
        }
        storage.saveLastManualBackupTime(now)
        now
    }

    fun readBackupFromUri(uri: Uri): BackupDecodeResult {
        return try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: return BackupDecodeResult.Error("无法读取所选文件，请重试")
            val bytes = input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_BACKUP_FILE_BYTES) {
                        return BackupDecodeResult.Error("所选文件过大（超过 2 MB），不是有效的军棋备份文件")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            BackupCodec.decode(bytes.toString(Charsets.UTF_8))
        } catch (_: Throwable) {
            BackupDecodeResult.Error("读取备份文件失败，请确认文件权限与完整性")
        }
    }

    fun createShareableBackupUri(bundle: PlayerDataBundle): Result<Pair<Uri, Long>> = runCatching {
        val now = System.currentTimeMillis()
        val dir = File(appContext.cacheDir, "backups").apply { mkdirs() }
        // Clean previous temporary backup exports from cache
        dir.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }

        val file = File(dir, suggestedBackupFileName(now))
        val fileText = BackupCodec.encodeBackupFile(bundle, formatTimestamp(now))
        file.writeText(fileText, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file
        )
        storage.saveLastManualBackupTime(now)
        uri to now
    }

    fun suggestedBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "铁血军棋_对战数据_${formatter.format(Date(nowMillis))}.jqbak"
    }

    private fun writeBytesSafely(uri: Uri, bytes: ByteArray): Boolean {
        return try {
            appContext.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } != null
        } catch (_: Throwable) {
            false
        }
    }

    private fun hasMeaningfulData(bundle: PlayerDataBundle): Boolean =
        bundle.stats.totalGames > 0 ||
            bundle.matchHistory.isNotEmpty() ||
            bundle.savedSetups.isNotEmpty() ||
            bundle.activeGame != null

    companion object {
        const val AUTO_BACKUP_DIR = "JunqiOffline"
        const val AUTO_BACKUP_FILE_NAME = "junqi_auto_backup.jqbak"
        const val BACKUP_MIME_TYPE = "application/octet-stream"
        private const val MAX_BACKUP_FILE_BYTES = 2 * 1024 * 1024

        fun formatTimestamp(timeMillis: Long): String {
            if (timeMillis <= 0L) return "暂无记录"
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            return formatter.format(Date(timeMillis))
        }
    }
}
