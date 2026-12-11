package com.github.stm7128.hycohyco.data.local

import android.util.Log
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.UserSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * 旧一般設定 DataStore（`hycohyco_preferences`）から認証用 5 キーのみを
 * 暗号化専用ストア（`hycohyco_auth`）へ片道移行する DataMigration。
 *
 * 一般設定キーは一切変更・削除せず、暗号化保存が確定した後でのみ旧認証キーを消去する。
 */
internal class AuthStoreMigration(
    private val legacyStore: DataStore<Preferences>,
    private val cipher: SessionCipher,
) : DataMigration<Preferences> {

    @Volatile
    private var shouldCleanUpLegacyKeys: Boolean = false

    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        if (currentData[KEY_MIGRATED] != true || shouldCleanUpLegacyKeys) return true
        return try {
            val legacy = legacyStore.data.first()
            legacyAuthKeys.any { legacy.contains(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarning("旧認証ストアの参照に失敗したため移行をスキップします", e)
            false
        }
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        // 前回の後始末だけが失敗した場合、旧セッションの再取り込みをせずに削除を再試行する。
        shouldCleanUpLegacyKeys = currentData[KEY_MIGRATED] == true
        if (shouldCleanUpLegacyKeys) return currentData
        val legacy = try {
            legacyStore.data.first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarning("旧認証データの読み取りに失敗しました", e)
            return currentData
        }

        val mutable = currentData.toMutablePreferences()
        val legacyCookie = legacy[LEGACY_KEY_USER_SESSION].orEmpty()
        if (legacyCookie.isNotBlank() && !mutable.contains(AuthPreferencesDataSource.KEY_ENCRYPTED_SESSION)) {
            val session = UserSession(
                userId = legacy[LEGACY_KEY_USER_ID] ?: 0L,
                nickname = legacy[LEGACY_KEY_NICKNAME].orEmpty(),
                iconUrl = legacy[LEGACY_KEY_ICON_URL].orEmpty(),
                isPremium = legacy[LEGACY_KEY_IS_PREMIUM] ?: false,
                userSessionCookie = legacyCookie
            )
            try {
                mutable[AuthPreferencesDataSource.KEY_ENCRYPTED_SESSION] = cipher.encrypt(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarning("旧認証セッションの暗号化移行に失敗したため既存キーを保持します", e)
                return currentData
            }
        }
        mutable[KEY_MIGRATED] = true
        shouldCleanUpLegacyKeys = true
        return mutable
    }

    override suspend fun cleanUp() {
        if (!shouldCleanUpLegacyKeys) return
        try {
            legacyStore.edit { prefs ->
                legacyAuthKeys.forEach { prefs.remove(it) }
            }
            shouldCleanUpLegacyKeys = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarning("旧認証キーの削除に失敗しました。認証ストアの次回アクセスで再試行します", e)
            throw e
        }
    }

    private fun logWarning(message: String, error: Throwable) {
        try {
            Log.w(TAG, message, error)
        } catch (_: Throwable) {
            // JVM 単体テスト環境で android.util.Log が未モックの場合は無視
        }
    }

    internal companion object {
        private const val TAG = "AuthStoreMigration"
        val LEGACY_KEY_USER_SESSION = stringPreferencesKey("auth_user_session")
        val LEGACY_KEY_USER_ID = longPreferencesKey("auth_user_id")
        val LEGACY_KEY_NICKNAME = stringPreferencesKey("auth_nickname")
        val LEGACY_KEY_ICON_URL = stringPreferencesKey("auth_icon_url")
        val LEGACY_KEY_IS_PREMIUM = booleanPreferencesKey("auth_is_premium")
        private val KEY_MIGRATED = booleanPreferencesKey("auth_legacy_migrated_v1")
        private val legacyAuthKeys = setOf(
            LEGACY_KEY_USER_SESSION,
            LEGACY_KEY_USER_ID,
            LEGACY_KEY_NICKNAME,
            LEGACY_KEY_ICON_URL,
            LEGACY_KEY_IS_PREMIUM
        )
    }
}
