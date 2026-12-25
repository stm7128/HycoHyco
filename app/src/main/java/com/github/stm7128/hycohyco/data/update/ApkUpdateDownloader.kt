package com.github.stm7128.hycohyco.data.update

import android.content.Context
import com.github.stm7128.hycohyco.data.api.HycoHttpClientProvider
import com.github.stm7128.hycohyco.data.repository.GitHubReleaseMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest

/**
 * APK ダウンロード進捗情報
 */
data class ApkDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

/**
 * GitHub Releases の APK アセットを検証済み HTTPS 経路でのみキャッシュ領域へ取得するダウンローダー
 */
class ApkUpdateDownloader(
    baseOkHttpClient: OkHttpClient = HycoHttpClientProvider.sharedOkHttpClient,
) {
    private val redirectCheckingClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun downloadApk(
        context: Context,
        tagName: String,
        downloadUrl: String,
        expectedSha256: String? = null,
        allowSameVersion: Boolean = false,
        onProgress: (ApkDownloadProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (!isAllowedInitialApkUrl(downloadUrl)) {
                return@withContext Result.failure(IllegalArgumentException("直接ダウンロード可能な APK URL ではありません"))
            }
            val updatesDir = getUpdatesDir(context).apply { mkdirs() }
            val targetFile = File(updatesDir, buildApkFileName(tagName))

            // 同一タグの検証済み APK が既にある場合はダイジェスト一致も確認した上で再利用する
            if (targetFile.exists()) {
                val isPackageValid =
                    ApkPackageVerifier.verifyApkFile(context, targetFile, allowSameVersion) is ApkVerificationResult.Valid
                if (isValidCachedApk(targetFile, expectedSha256, isPackageValid)) {
                    val len = targetFile.length()
                    onProgress(ApkDownloadProgress(len, len))
                    return@withContext Result.success(targetFile)
                }
                targetFile.delete()
            }

            cleanupOldFiles(updatesDir)
            val partFile = File(updatesDir, "${targetFile.name}.part")
            try {
                executeWithVerifiedRedirects(downloadUrl) { response ->
                    writeResponseToFile(response, partFile, onProgress)
                }
                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    throw IOException("ダウンロード済み APK の配置に失敗しました")
                }
            } catch (ce: CancellationException) {
                partFile.delete()
                throw ce
            } catch (t: Throwable) {
                partFile.delete()
                throw t
            }

            when (val verification = ApkPackageVerifier.verifyApkFile(context, targetFile, allowSameVersion)) {
                is ApkVerificationResult.Valid -> {
                    if (!matchesExpectedSha256(targetFile, expectedSha256)) {
                        targetFile.delete()
                        Result.failure(SecurityException("ダウンロードした APK の SHA-256 ダイジェストが一致しません"))
                    } else {
                        Result.success(targetFile)
                    }
                }
                is ApkVerificationResult.Invalid -> {
                    targetFile.delete()
                    Result.failure(SecurityException(verification.reason))
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun cleanupUpdateCache(context: Context) {
        cleanupOldFiles(getUpdatesDir(context))
    }

    private suspend fun executeWithVerifiedRedirects(
        initialUrl: String,
        onFinalResponse: suspend (Response) -> Unit,
    ) {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            currentCoroutineContext().ensureActive()
            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream")
                .build()
            redirectCheckingClient.newCall(request).execute().use { response ->
                if (response.code in 300..399) {
                    val location = response.header("Location")
                        ?: throw IOException("リダイレクト先が指定されていません")
                    val resolved = URI(currentUrl).resolve(location).toString()
                    if (!isAllowedDownloadHopUrl(resolved, isInitial = false)) {
                        throw SecurityException("許可されないリダイレクト先 URL です")
                    }
                    currentUrl = resolved
                } else {
                    if (!response.isSuccessful) {
                        throw IOException("APK のダウンロードに失敗しました (HTTP ${response.code})")
                    }
                    onFinalResponse(response)
                    return
                }
            }
        }
        throw IOException("リダイレクト回数が上限を超えました")
    }

    private suspend fun writeResponseToFile(
        response: Response,
        partFile: File,
        onProgress: (ApkDownloadProgress) -> Unit,
    ) {
        val body = response.body
        val totalBytes = body.contentLength()
        if (totalBytes > MAX_APK_BYTES) {
            throw IOException("APK ファイルサイズが上限を超えています")
        }
        var downloaded = 0L
        var lastReportedAtMs = 0L
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        body.byteStream().use { input ->
            FileOutputStream(partFile).use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count == -1) break
                    downloaded += count
                    if (downloaded > MAX_APK_BYTES) {
                        throw IOException("APK ファイルサイズが上限を超えています")
                    }
                    output.write(buffer, 0, count)
                    val now = System.currentTimeMillis()
                    if (now - lastReportedAtMs >= PROGRESS_THROTTLE_MS) {
                        lastReportedAtMs = now
                        onProgress(ApkDownloadProgress(downloaded, totalBytes))
                    }
                }
                output.fd.sync()
            }
        }
        onProgress(ApkDownloadProgress(downloaded, if (totalBytes > 0L) totalBytes else downloaded))
    }

    private fun getUpdatesDir(context: Context): File = File(context.cacheDir, UPDATES_DIR_NAME)

    private fun cleanupOldFiles(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
    }

    internal companion object {
        private const val UPDATES_DIR_NAME = "updates"
        private const val MAX_REDIRECTS = 5
        private const val PROGRESS_THROTTLE_MS = 100L
        private val SHA256_HEX_REGEX = Regex("""^[0-9a-f]{64}$""")
        internal const val MAX_APK_BYTES = 200L * 1024L * 1024L

        internal fun isAllowedInitialApkUrl(url: String): Boolean {
            if (!GitHubReleaseMapper.isAllowedGitHubReleaseUrl(url)) return false
            val path = runCatching { URI(url).path.orEmpty() }.getOrNull() ?: return false
            return path.endsWith(".apk", ignoreCase = true)
        }

        internal fun isAllowedDownloadHopUrl(url: String, isInitial: Boolean): Boolean {
            if (isInitial) return isAllowedInitialApkUrl(url)
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            val host = uri.host?.lowercase() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true) ||
                (uri.port != -1 && uri.port != 443) ||
                uri.rawUserInfo != null
            ) {
                return false
            }
            return host == "github.com" ||
                host.endsWith(".githubusercontent.com")
        }

        internal fun isValidCachedApk(
            file: File,
            expectedSha256: String?,
            isPackageValid: Boolean,
        ): Boolean = isPackageValid && matchesExpectedSha256(file, expectedSha256)

        internal fun matchesExpectedSha256(file: File, expectedSha256: String?): Boolean {
            if (expectedSha256 == null) return true
            val normalized = expectedSha256.trim().lowercase()
            if (!SHA256_HEX_REGEX.matches(normalized)) return false
            return computeSha256Hex(file) == normalized
        }

        internal fun computeSha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().joinToString(separator = "") { "%02x".format(it) }
        }

        internal fun buildApkFileName(tagName: String): String {
            val safeTag = tagName.trim().replace(Regex("[^0-9A-Za-z._-]"), "_")
                .ifBlank { "latest" }
            return "HycoHyco-$safeTag.apk"
        }
    }
}
