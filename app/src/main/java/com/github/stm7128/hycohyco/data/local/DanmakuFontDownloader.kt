package com.github.stm7128.hycohyco.data.local

import com.github.stm7128.hycohyco.domain.model.DanmakuFontMode
import com.github.stm7128.hycohyco.domain.model.DanmakuFontPackStatus
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSpecs
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Noto 互換フォントパック取得中の進捗情報。
 */
data class DanmakuFontDownloadProgress(
    val currentFileName: String,
    val fileIndex: Int,
    val totalFiles: Int,
    val currentFileBytes: Long,
    val currentFileTotalBytes: Long,
    val overallFraction: Float,
)

/**
 * 公式 `notofonts/noto-cjk`（SIL OFL 1.1）から日本語互換フォント 3 ファイルを安全に取得するダウンローダー。
 */
class DanmakuFontDownloader(
    private val httpClient: HttpClient,
    private val storage: DanmakuFontStorage,
    private val preferences: DanmakuFontPreferencesDataSource,
    private val fontSources: List<NotoFontFileSpec> = DanmakuFontStorage.NOTO_FILES,
    private val maxFileBytes: Long = DanmakuFontSpecs.MAX_NOTO_FILE_BYTES,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Noto 互換フォント 3 ファイルを一時領域へ順次取得・検証後、一括でアトミック配置する。
     * キャンセル・失敗時は一時ファイルを確実に削除し、`CancellationException` は再送出する。
     */
    suspend fun downloadNotoPack(
        onProgress: (DanmakuFontDownloadProgress) -> Unit = {},
    ): Result<DanmakuFontPackStatus> = withContext(ioDispatcher) {
        val stagedPairs = mutableListOf<Pair<File, File>>()
        try {
            if (fontSources.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("取得対象フォントが定義されていません"))
            }
            fontSources.forEach { spec ->
                if (!isAllowedNotoFontUrl(spec.downloadUrl)) {
                    return@withContext Result.failure(
                        SecurityException("許可されないフォント取得先 URL です: ${spec.fileName}"),
                    )
                }
            }
            storage.notoDir.mkdirs()
            val totalFiles = fontSources.size
            fontSources.forEachIndexed { index, spec ->
                currentCoroutineContext().ensureActive()
                val destination = storage.notoFile(spec)
                val tempFile = storage.tempFileFor(destination)
                stagedPairs += tempFile to destination
                downloadSingleFile(
                    spec = spec,
                    tempFile = tempFile,
                    fileIndex = index,
                    totalFiles = totalFiles,
                    onProgress = onProgress,
                )
            }
            storage.installValidatedBatch(stagedPairs).getOrThrow()
            Result.success(storage.inspectPackStatus())
        } catch (ce: CancellationException) {
            stagedPairs.forEach { (temp, _) -> temp.delete() }
            throw ce
        } catch (e: Exception) {
            stagedPairs.forEach { (temp, _) -> temp.delete() }
            Result.failure(e)
        }
    }

    /**
     * Noto 互換パックを削除し、現在のモードが `NOTO_COMPAT` なら `SYSTEM` へ自動で戻す。
     *
     * @return 自動で `SYSTEM` へ切り替えた場合 `true`
     */
    suspend fun deleteNotoPackAndFallbackIfNeeded(): Result<Boolean> = withContext(ioDispatcher) {
        try {
            val deleted = storage.deleteNotoPack()
            if (!deleted) {
                return@withContext Result.failure(IOException("一部のフォントファイルを削除できませんでした"))
            }
            val currentConfig = preferences.config.first()
            val fellBack = currentConfig.mode == DanmakuFontMode.NOTO_COMPAT
            if (fellBack) {
                preferences.setMode(DanmakuFontMode.SYSTEM)
            }
            Result.success(fellBack)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun downloadSingleFile(
        spec: NotoFontFileSpec,
        tempFile: File,
        fileIndex: Int,
        totalFiles: Int,
        onProgress: (DanmakuFontDownloadProgress) -> Unit,
    ) {
        onProgress(
            DanmakuFontDownloadProgress(
                currentFileName = spec.fileName,
                fileIndex = fileIndex,
                totalFiles = totalFiles,
                currentFileBytes = 0L,
                currentFileTotalBytes = -1L,
                overallFraction = fileIndex.toFloat() / totalFiles.toFloat(),
            ),
        )
        httpClient.prepareGet(spec.downloadUrl) {
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = DOWNLOAD_SOCKET_TIMEOUT_MS
            }
        }.execute { response ->
            if (!response.status.isSuccess()) {
                throw IOException("フォントの取得に失敗しました (${spec.fileName}: HTTP ${response.status.value})")
            }
            val contentLength = response.contentLength() ?: -1L
            if (contentLength > maxFileBytes) {
                throw IOException(
                    "フォントファイルサイズが上限（${DanmakuFontSpecs.formatFontSizeBytes(maxFileBytes)}）を超えています",
                )
            }
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var downloaded = 0L
            var lastReportedAtMs = 0L
            FileOutputStream(tempFile).use { output ->
                while (!channel.isClosedForRead) {
                    currentCoroutineContext().ensureActive()
                    val count = channel.readAvailable(buffer, 0, buffer.size)
                    if (count <= 0) continue
                    downloaded += count
                    if (downloaded > maxFileBytes) {
                        throw IOException(
                            "フォントファイルサイズが上限（${DanmakuFontSpecs.formatFontSizeBytes(maxFileBytes)}）を超えています",
                        )
                    }
                    output.write(buffer, 0, count)
                    val now = System.currentTimeMillis()
                    if (now - lastReportedAtMs >= PROGRESS_THROTTLE_MS) {
                        lastReportedAtMs = now
                        onProgress(buildProgress(spec.fileName, fileIndex, totalFiles, downloaded, contentLength))
                    }
                }
                output.fd.sync()
            }
            if (downloaded <= 0L) {
                throw IOException("フォントファイルが空でした (${spec.fileName})")
            }
            val finalTotal = if (contentLength > 0L) contentLength else downloaded
            onProgress(buildProgress(spec.fileName, fileIndex, totalFiles, downloaded, finalTotal))
        }
    }

    private fun buildProgress(
        fileName: String,
        fileIndex: Int,
        totalFiles: Int,
        downloadedBytes: Long,
        totalBytes: Long,
    ): DanmakuFontDownloadProgress {
        val fileFraction = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val overall = ((fileIndex.toFloat() + fileFraction) / totalFiles.toFloat()).coerceIn(0f, 1f)
        return DanmakuFontDownloadProgress(
            currentFileName = fileName,
            fileIndex = fileIndex,
            totalFiles = totalFiles,
            currentFileBytes = downloadedBytes,
            currentFileTotalBytes = totalBytes,
            overallFraction = overall,
        )
    }

    companion object {
        private const val ALLOWED_HOST = "raw.githubusercontent.com"
        private const val ALLOWED_PATH_PREFIX = "/notofonts/noto-cjk/"
        private const val PROGRESS_THROTTLE_MS = 80L
        private const val DOWNLOAD_SOCKET_TIMEOUT_MS = 30_000L

        /**
         * 公式 `notofonts/noto-cjk` の HTTPS URL のみを許可する。
         */
        fun isAllowedNotoFontUrl(url: String): Boolean = try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            val path = uri.rawPath.orEmpty()
            scheme == "https" &&
                host == ALLOWED_HOST &&
                (uri.port == -1 || uri.port == 443) &&
                path.startsWith(ALLOWED_PATH_PREFIX) &&
                path.endsWith(".otf", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }
}
