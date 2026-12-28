package com.github.stm7128.hycohyco.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.github.stm7128.hycohyco.data.local.AutoBackupPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AutoBackupFileEntry
import com.github.stm7128.hycohyco.domain.model.AutoBackupSettings
import com.github.stm7128.hycohyco.domain.model.AutoBackupStatus
import com.github.stm7128.hycohyco.domain.model.selectFilesToPrune
import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.OutputStream

/**
 * 標準 `DocumentsContract` API を用いて SAF フォルダへ自動バックアップを保存・ローテーションする実行器。
 * 同時実行を [executionMutex] で直列化し、権限失効時は [AutoBackupStatus.PERMISSION_LOST] を記録する。
 */
class AutoBackupExecutor(
    private val context: Context,
    private val preferences: AutoBackupPreferencesDataSource,
    private val backupManager: BackupManager,
) {
    private val executionMutex = Mutex()

    /**
     * 現在の自動バックアップ設定に従って保存を実行し、結果ステータスを返す。
     * 手動実行と定期 Worker の双方から呼び出せる。
     */
    suspend fun execute(nowMillis: () -> Long = System::currentTimeMillis): AutoBackupStatus =
        executionMutex.withLock {
            withContext(Dispatchers.IO) {
                val now = nowMillis()
                val settings = preferences.settings.first()
                if (settings.treeUri.isBlank()) {
                    preferences.recordRunResult(now, AutoBackupStatus.FAILED, "保存先フォルダが未設定です")
                    return@withContext AutoBackupStatus.FAILED
                }

                val treeUri = runCatching { Uri.parse(settings.treeUri) }.getOrNull()
                if (treeUri == null) {
                    preferences.recordRunResult(now, AutoBackupStatus.PERMISSION_LOST, "保存先フォルダ URI が無効です。再選択してください")
                    return@withContext AutoBackupStatus.PERMISSION_LOST
                }

                val resolver = context.contentResolver
                if (!hasReadWritePersistedPermission(resolver, treeUri)) {
                    preferences.recordRunResult(
                        now,
                        AutoBackupStatus.PERMISSION_LOST,
                        "保存先フォルダのアクセス権限が失効しました。フォルダを再選択してください",
                    )
                    return@withContext AutoBackupStatus.PERMISSION_LOST
                }

                try {
                    val (bytes, summary) = backupManager.exportBackupBytesWithReport().getOrThrow()
                    val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
                    val fileName = AutoBackupSettings.buildFileName(DateTimeFormatters.formatEpochMillisForBackup(now))
                    val createdUri = DocumentsContract.createDocument(resolver, parentDocUri, JSON_MIME_TYPE, fileName)
                        ?: throw IllegalStateException("バックアップファイルを作成できませんでした")

                    writeAutoBackupDocument(
                        bytes = bytes,
                        openStream = { mode -> resolver.openOutputStream(createdUri, mode) },
                        deleteIncomplete = { DocumentsContract.deleteDocument(resolver, createdUri) },
                    )

                    // 書き出し成功後にのみ古い自動バックアップファイルをローテーション削除する
                    pruneOldBackupsSafely(resolver, treeUri, treeDocId, settings.maxGenerations)

                    preferences.recordRunResult(
                        now,
                        AutoBackupStatus.SUCCESS,
                        "保存しました (${summary.exportedCount} 件) • $fileName",
                    )
                    AutoBackupStatus.SUCCESS
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: SecurityException) {
                    safeLogW(TAG, "自動バックアップの権限確認または保存に失敗しました", e)
                    preferences.recordRunResult(
                        now,
                        AutoBackupStatus.PERMISSION_LOST,
                        "保存先フォルダへの書き込み権限が失効しました。フォルダを再選択してください",
                    )
                    AutoBackupStatus.PERMISSION_LOST
                } catch (e: Exception) {
                    safeLogW(TAG, "自動バックアップに失敗しました", e)
                    preferences.recordRunResult(
                        now,
                        AutoBackupStatus.FAILED,
                        e.localizedMessage?.takeIf { it.isNotBlank() } ?: "自動バックアップに失敗しました",
                    )
                    AutoBackupStatus.FAILED
                }
            }
        }

    private fun hasReadWritePersistedPermission(resolver: ContentResolver, treeUri: Uri): Boolean =
        resolver.persistedUriPermissions.any { perm ->
            perm.uri == treeUri && perm.isReadPermission && perm.isWritePermission
        }

    private fun pruneOldBackupsSafely(
        resolver: ContentResolver,
        treeUri: Uri,
        treeDocId: String,
        maxGenerations: Int,
    ) {
        try {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            val entries = mutableListOf<AutoBackupFileEntry>()
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val mimeType = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else null
                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    if (docId.isNotBlank() && name.isNotBlank()) {
                        entries.add(AutoBackupFileEntry(docId, name, modified))
                    }
                }
            }
            for (target in selectFilesToPrune(entries, maxGenerations)) {
                try {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, target.documentId)
                    DocumentsContract.deleteDocument(resolver, docUri)
                } catch (deleteError: Exception) {
                    safeLogW(TAG, "古い自動バックアップの削除に失敗しました: ${target.displayName}", deleteError)
                }
            }
        } catch (e: Exception) {
            safeLogW(TAG, "自動バックアップの世代ローテーション列挙に失敗しました", e)
        }
    }

    companion object {
        private const val TAG = "AutoBackupExecutor"
        private const val JSON_MIME_TYPE = "application/json"

        /** SAF ツリー URI の表示用フォルダ名を解決する */
        fun resolveTreeDisplayName(context: Context, treeUri: Uri): String {
            val fallback = treeUri.lastPathSegment?.substringAfter(':')?.substringAfterLast('/')
                ?.takeIf { it.isNotBlank() } ?: "選択済みフォルダ"
            return try {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                context.contentResolver.query(docUri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                    } else {
                        null
                    }
                } ?: fallback
            } catch (_: Exception) {
                fallback
            }
        }
    }
}

/**
 * 作成済み SAF ドキュメントへ書き込み、失敗またはキャンセル時は未完成ファイルを [NonCancellable] 下で削除する。
 */
internal suspend fun writeAutoBackupDocument(
    bytes: ByteArray,
    openStream: (String) -> OutputStream?,
    deleteIncomplete: () -> Unit,
) {
    try {
        openTruncatingOutputStream(openStream).use { os ->
            os.write(bytes)
        }
    } catch (error: Throwable) {
        withContext(NonCancellable) {
            runCatching { deleteIncomplete() }
        }
        throw error
    }
}
