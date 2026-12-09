package com.github.stm7128.hycohyco.data.local

import android.content.Context
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class StorageUsage(
    val temporaryFileBytes: Long,
    val thumbnailMemoryBytes: Long,
    val offlineDownloadBytes: Long
)

class StorageCacheManager(
    private val context: Context,
    private val downloadRepository: DownloadRepository
) {
    private val operation = Mutex()

    suspend fun measure(thumbnailMemoryBytes: Long): StorageUsage = operation.withLock {
        withContext(Dispatchers.IO) {
            val internal = scanCacheDirectory(context.cacheDir)
            val external = context.externalCacheDir?.let { scanCacheDirectory(it) }
            StorageUsage(
                temporaryFileBytes = internal.bytes + (external?.bytes ?: 0L),
                thumbnailMemoryBytes = thumbnailMemoryBytes,
                offlineDownloadBytes = downloadRepository.getTotalDownloadSizeBytes()
            )
        }
    }

    suspend fun clearTemporaryCaches(keepUpdateFiles: Boolean, clearThumbnailMemory: () -> Unit): Boolean = operation.withLock {
        withContext(Dispatchers.IO) {
            val internal = scanCacheDirectory(context.cacheDir, deleteContents = true, keepUpdateFiles = keepUpdateFiles)
            val external = context.externalCacheDir?.let { scanCacheDirectory(it, deleteContents = true) }
            clearThumbnailMemory()
            internal.complete && external?.complete != false
        }
    }
}

internal data class CacheDirectoryScan(val bytes: Long, val complete: Boolean)

/** キャッシュルートの中だけを走査し、リンクはたどらず、ルートディレクトリを保持する。 */
internal fun scanCacheDirectory(
    directory: File,
    deleteContents: Boolean = false,
    keepUpdateFiles: Boolean = false
): CacheDirectoryScan {
    var bytes = 0L
    var complete = true
    try {
        val directoryPath = directory.toPath()
        if (!Files.exists(directoryPath, LinkOption.NOFOLLOW_LINKS)) return CacheDirectoryScan(0L, complete = true)
        if (!Files.isDirectory(directoryPath, LinkOption.NOFOLLOW_LINKS)) return CacheDirectoryScan(0L, complete = false)
        val root = directoryPath.toRealPath()
        val updates = root.resolve("updates").takeIf { keepUpdateFiles }
        Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                if (dir == updates || !dir.toRealPath().startsWith(root)) FileVisitResult.SKIP_SUBTREE
                else FileVisitResult.CONTINUE

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isRegularFile) bytes += attrs.size()
                if (file != updates) removeEntry(file)
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                if (exc !is NoSuchFileException) complete = false
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) complete = false
                if (dir != root) removeEntry(dir)
                return FileVisitResult.CONTINUE
            }

            private fun removeEntry(path: Path) {
                if (!deleteContents) return
                try {
                    if (path.parent.toRealPath().startsWith(root)) Files.deleteIfExists(path) else complete = false
                } catch (_: NoSuchFileException) {
                    // キャッシュの別の利用者が既に削除した項目は処理済みとする。
                } catch (_: IOException) {
                    complete = false
                } catch (_: SecurityException) {
                    complete = false
                }
            }
        })
    } catch (_: NoSuchFileException) {
        // OS が走査中にキャッシュを回収した場合も処理を続ける。
    } catch (_: IOException) {
        complete = false
    } catch (_: SecurityException) {
        complete = false
    }
    return CacheDirectoryScan(bytes, complete)
}
