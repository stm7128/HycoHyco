package com.github.stm7128.hycohyco.domain.model

/**
 * 自動バックアップの実行間隔プリセット。
 */
enum class AutoBackupInterval(
    val storageName: String,
    val displayName: String,
    val intervalHours: Long?,
) {
    OFF("off", "オフ", null),
    DAILY("daily", "毎日", 24L),
    EVERY_3_DAYS("every_3_days", "3 日ごと", 72L),
    WEEKLY("weekly", "毎週", 168L);

    companion object {
        fun fromStorageName(raw: String?): AutoBackupInterval =
            entries.firstOrNull { it.storageName.equals(raw, ignoreCase = true) } ?: OFF
    }
}

/**
 * 自動バックアップの直近実行結果ステータス。
 */
enum class AutoBackupStatus(
    val storageName: String,
    val displayName: String,
) {
    IDLE("idle", "未実行"),
    SUCCESS("success", "成功"),
    PERMISSION_LOST("permission_lost", "権限失効"),
    FAILED("failed", "失敗");

    companion object {
        fun fromStorageName(raw: String?): AutoBackupStatus =
            entries.firstOrNull { it.storageName.equals(raw, ignoreCase = true) } ?: IDLE
    }
}

/**
 * 端末ローカルに保持する自動バックアップ設定および最終実行状態。
 * 手動 JSON バックアップには含めない。
 */
data class AutoBackupSettings(
    val enabled: Boolean = false,
    val interval: AutoBackupInterval = AutoBackupInterval.OFF,
    val treeUri: String = "",
    val folderDisplayName: String = "",
    val maxGenerations: Int = DEFAULT_MAX_GENERATIONS,
    val lastRunAtMillis: Long = 0L,
    val lastStatus: AutoBackupStatus = AutoBackupStatus.IDLE,
    val lastMessage: String = "",
) {
    /** 周期実行が有効かつ保存先フォルダが設定済みかどうか */
    val isConfiguredAndEnabled: Boolean
        get() = enabled && interval != AutoBackupInterval.OFF && treeUri.isNotBlank()

    companion object {
        const val AUTO_BACKUP_PREFIX = "hycohyco_auto_backup_"
        const val AUTO_BACKUP_SUFFIX = ".json"
        const val DEFAULT_MAX_GENERATIONS = 5
        val GENERATION_OPTIONS: List<Int> = listOf(3, 5, 10)
        private val AUTO_BACKUP_TIMESTAMP_REGEX = Regex("""^\d{8}_(?:\d{4}|\d{6})$""")

        /** 保持世代数を有効範囲（選択肢外は既定値へフォールバックしない場合でも 1 以上）へ正規化する */
        fun normalizeMaxGenerations(raw: Int): Int =
            if (raw in GENERATION_OPTIONS) raw else DEFAULT_MAX_GENERATIONS

        /** ファイル名が自動バックアップ専用命名規則（yyyyMMdd_HHmm または yyyyMMdd_HHmmss）に一致するか判定する */
        fun isAutoBackupFileName(displayName: String): Boolean {
            val trimmed = displayName.trim()
            if (!trimmed.startsWith(AUTO_BACKUP_PREFIX) || !trimmed.endsWith(AUTO_BACKUP_SUFFIX)) {
                return false
            }
            val token = trimmed.removePrefix(AUTO_BACKUP_PREFIX).removeSuffix(AUTO_BACKUP_SUFFIX)
            return AUTO_BACKUP_TIMESTAMP_REGEX.matches(token)
        }

        /** 日時スタンプ文字列から自動バックアップファイル名を組み立てる */
        fun buildFileName(timestampToken: String): String =
            "$AUTO_BACKUP_PREFIX$timestampToken$AUTO_BACKUP_SUFFIX"
    }
}

/**
 * 世代ローテーション判定用のバックアップファイル情報。
 */
data class AutoBackupFileEntry(
    val documentId: String,
    val displayName: String,
    val lastModifiedMillis: Long,
)

/**
 * 自動バックアップファイルのみを対象に、新しい順で [maxGenerations] 件を超えた削除対象を返す純粋関数。
 * 手動バックアップファイルなど規則外ファイルは絶対に削除対象に含めない。
 */
fun selectFilesToPrune(
    entries: List<AutoBackupFileEntry>,
    maxGenerations: Int,
): List<AutoBackupFileEntry> {
    val keepCount = maxGenerations.coerceAtLeast(1)
    val autoEntries = entries
        .filter { AutoBackupSettings.isAutoBackupFileName(it.displayName) }
        .sortedWith(
            compareByDescending<AutoBackupFileEntry> { it.lastModifiedMillis }
                .thenByDescending { it.displayName }
        )
    if (autoEntries.size <= keepCount) return emptyList()
    return autoEntries.drop(keepCount)
}
