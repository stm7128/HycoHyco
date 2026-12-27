package com.github.stm7128.hycohyco.data.local

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.github.stm7128.hycohyco.domain.model.DanmakuFontPackStatus
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSlot
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSpecs
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** 公式 `notofonts/noto-cjk` から取得する Noto 互換フォント 1 ファイルの仕様。 */
data class NotoFontFileSpec(val slot: DanmakuFontSlot, val fileName: String, val downloadUrl: String)

/**
 * 弾幕互換フォント（Noto 互換パック・ローカルカスタムフォント）の端末内ストレージ管理クラス。
 * 保存先: `<baseDir>/noto/<fileName>` / `<baseDir>/custom/<slot.storageFileName>`
 */
class DanmakuFontStorage(
    private val baseDir: File,
    private val fontValidator: (File) -> Boolean = ::validateFontFile,
) {
    val notoDir: File get() = File(baseDir, NOTO_DIR_NAME)
    val customDir: File get() = File(baseDir, CUSTOM_DIR_NAME)

    fun notoFile(spec: NotoFontFileSpec): File = File(notoDir, spec.fileName)
    fun notoFileForSlot(slot: DanmakuFontSlot): File = notoFile(NOTO_FILES.first { it.slot == slot })
    fun customFileForSlot(slot: DanmakuFontSlot): File = File(customDir, slot.storageFileName)
    fun tempFileFor(destination: File): File = File(destination.parentFile ?: baseDir, "${destination.name}.tmp")

    /** 3 ファイルすべてが存在し、サイズ 0 より大きいかを返す。 */
    fun isNotoPackInstalled(): Boolean = inspectPackStatus().isComplete

    /** 端末内に保存されている互換フォントの件数・容量を集計する。 */
    fun inspectPackStatus(): DanmakuFontPackStatus {
        var installedCount = 0
        var notoBytes = 0L
        NOTO_FILES.forEach { spec ->
            val file = notoFile(spec)
            if (file.isFile && file.length() > 0L) {
                installedCount++
                notoBytes += file.length()
            }
        }
        val customBytes = buildMap {
            DanmakuFontSlot.entries.forEach { slot ->
                val file = customFileForSlot(slot)
                if (file.isFile && file.length() > 0L) put(slot, file.length())
            }
        }
        return DanmakuFontPackStatus(installedCount, NOTO_FILES.size, notoBytes, customBytes)
    }

    fun totalUsedBytes(): Long = inspectPackStatus().totalUsedBytes

    /** 一時フォントファイルの形式と `Typeface` 読込可能性を検証する。 */
    fun isValidFontFile(file: File): Boolean =
        file.isFile && file.length() > 0L && try {
            fontValidator(file)
        } catch (_: Throwable) {
            false
        }

    /** 検証済み一時ファイルを本番パスへアトミックに置換する。失敗時は一時ファイルを削除する。 */
    fun installValidatedFile(tempFile: File, destination: File): Result<Unit> {
        if (!isValidFontFile(tempFile)) {
            tempFile.delete()
            return Result.failure(IllegalArgumentException("フォントファイルとして読み込めませんでした"))
        }
        return try {
            destination.parentFile?.mkdirs()
            replaceAtomically(tempFile, destination)
            Result.success(Unit)
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        }
    }

    /** 複数一時ファイルを全件検証してから一括配置する。1 件でも失敗すれば既存を維持し全一時削除する。 */
    fun installValidatedBatch(entries: List<Pair<File, File>>): Result<Unit> {
        if (!entries.all { (temp, _) -> isValidFontFile(temp) }) {
            entries.forEach { (temp, _) -> temp.delete() }
            return Result.failure(IllegalArgumentException("取得したフォントファイルの検証に失敗しました"))
        }
        return try {
            entries.forEach { (temp, dest) ->
                dest.parentFile?.mkdirs()
                replaceAtomically(temp, dest)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            entries.forEach { (temp, _) -> temp.delete() }
            Result.failure(e)
        }
    }

    /** SAF で選択した URI からフォントを一時コピー・検証し、対象スロットへ配置する。 */
    suspend fun importCustomFont(
        context: Context,
        uri: Uri,
        slot: DanmakuFontSlot,
        displayNameHint: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val rawName = displayNameHint ?: queryDisplayName(context, uri) ?: uri.lastPathSegment
        val sanitizedName = DanmakuFontSpecs.sanitizeDisplayFileName(rawName, fallback = "")
        if (sanitizedName.isEmpty() || !DanmakuFontSpecs.isAllowedCustomFontExtension(sanitizedName)) {
            return@withContext Result.failure(IllegalArgumentException(UNSUPPORTED_EXTENSION_ERROR))
        }
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IOException("選択したファイルを開けませんでした"))
            input.use { stream -> importCustomFontFromStream(stream, sanitizedName, slot) }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** ストリームからカスタムフォントをサイズ上限・拡張子・形式検証付きで保存する。 */
    suspend fun importCustomFontFromStream(
        input: InputStream,
        rawFileName: String,
        slot: DanmakuFontSlot,
        maxBytes: Long = DanmakuFontSpecs.MAX_CUSTOM_FILE_BYTES,
    ): Result<String> = withContext(Dispatchers.IO) {
        val sanitizedName = DanmakuFontSpecs.sanitizeDisplayFileName(rawFileName, fallback = "")
        if (sanitizedName.isEmpty() || !DanmakuFontSpecs.isAllowedCustomFontExtension(sanitizedName)) {
            return@withContext Result.failure(IllegalArgumentException(UNSUPPORTED_EXTENSION_ERROR))
        }
        val dest = customFileForSlot(slot)
        val temp = tempFileFor(dest)
        try {
            customDir.mkdirs()
            copyStreamWithLimit(input, temp, maxBytes)
            installValidatedFile(temp, dest).fold(
                onSuccess = { Result.success(sanitizedName) },
                onFailure = { error -> Result.failure(error) },
            )
        } catch (ce: CancellationException) {
            temp.delete()
            throw ce
        } catch (e: Exception) {
            temp.delete()
            Result.failure(e)
        }
    }

    /** 指定スロットのカスタムフォントを削除する。 */
    fun deleteCustomFont(slot: DanmakuFontSlot): Boolean {
        val target = customFileForSlot(slot)
        tempFileFor(target).delete()
        return !target.exists() || target.delete()
    }

    /** Noto 互換パック配下のフォントおよび残存一時ファイルを全削除する。 */
    fun deleteNotoPack(): Boolean {
        if (!notoDir.exists()) return true
        var allDeleted = true
        notoDir.listFiles()?.forEach { file -> if (file.isFile && !file.delete()) allDeleted = false }
        return allDeleted
    }

    /** 残存 `.tmp` ファイルを掃除する。 */
    fun cleanupTempFiles() {
        listOf(notoDir, customDir).forEach { dir ->
            dir.listFiles()?.forEach { file -> if (file.isFile && file.name.endsWith(".tmp")) file.delete() }
        }
    }

    private suspend fun copyStreamWithLimit(input: InputStream, target: File, maxBytes: Long) {
        var total = 0L
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        FileOutputStream(target).use { output ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IOException("フォントファイルサイズが上限（${DanmakuFontSpecs.formatFontSizeBytes(maxBytes)}）を超えています")
                }
                output.write(buffer, 0, read)
            }
            output.fd.sync()
        }
        if (total <= 0L) throw IOException("フォントファイルが空です")
    }

    private fun replaceAtomically(tempFile: File, destination: File) {
        if (tempFile.renameTo(destination)) return
        if (destination.exists() && !destination.delete()) {
            throw IOException("既存フォントファイルの置換に失敗しました: ${destination.name}")
        }
        if (!tempFile.renameTo(destination)) {
            throw IOException("フォントファイルの配置に失敗しました: ${destination.name}")
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val BASE_DIR_NAME = "danmaku_fonts"
        private const val NOTO_DIR_NAME = "noto"
        private const val CUSTOM_DIR_NAME = "custom"
        private const val HEADER_SIZE_BYTES = 4
        private const val UNSUPPORTED_EXTENSION_ERROR =
            "対応拡張子（.ttf / .otf / .ttc）のフォントファイルを選択してください"

        val NOTO_FILES: List<NotoFontFileSpec> = listOf(
            NotoFontFileSpec(
                DanmakuFontSlot.DEFONT,
                "NotoSansJP-Bold.otf",
                "https://raw.githubusercontent.com/notofonts/noto-cjk/main/Sans/SubsetOTF/JP/NotoSansJP-Bold.otf",
            ),
            NotoFontFileSpec(
                DanmakuFontSlot.GOTHIC,
                "NotoSansJP-Regular.otf",
                "https://raw.githubusercontent.com/notofonts/noto-cjk/main/Sans/SubsetOTF/JP/NotoSansJP-Regular.otf",
            ),
            NotoFontFileSpec(
                DanmakuFontSlot.MINCHO,
                "NotoSerifJP-Regular.otf",
                "https://raw.githubusercontent.com/notofonts/noto-cjk/main/Serif/SubsetOTF/JP/NotoSerifJP-Regular.otf",
            ),
        )

        fun createDefault(context: Context): DanmakuFontStorage =
            DanmakuFontStorage(baseDir = File(context.filesDir, BASE_DIR_NAME))

        /** SFNT / OTF / TTC の先頭マジックバイトを確認する（JVM テストでも利用可能）。 */
        fun hasValidFontMagicHeader(file: File): Boolean {
            if (!file.isFile || file.length() < HEADER_SIZE_BYTES) return false
            val h = ByteArray(HEADER_SIZE_BYTES)
            val read = try {
                FileInputStream(file).use { it.read(h) }
            } catch (_: IOException) {
                return false
            }
            if (read != HEADER_SIZE_BYTES) return false
            val b0 = h[0].toInt() and 0xFF
            val b1 = h[1].toInt() and 0xFF
            val b2 = h[2].toInt() and 0xFF
            val b3 = h[3].toInt() and 0xFF
            return (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) ||
                (b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code) ||
                (b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code) ||
                (b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code)
        }

        private fun validateFontFile(file: File): Boolean {
            if (!hasValidFontMagicHeader(file)) return false
            return try {
                Typeface.createFromFile(file) != null
            } catch (_: Throwable) {
                false
            }
        }
    }
}
