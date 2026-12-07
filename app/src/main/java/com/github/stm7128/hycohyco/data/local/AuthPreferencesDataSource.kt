package com.github.stm7128.hycohyco.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.UserSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * ニコニコログインセッションおよびアカウント情報を暗号化専用 DataStore で永続化するデータソース。
 */
class AuthPreferencesDataSource(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SessionCipher,
) {
    /**
     * 現在のログインセッション情報を監視する Flow
     */
    val userSession: Flow<UserSession> = dataStore.data
        .catch { exception ->
            if (exception is CancellationException) throw exception
            logWarning("認証ストアの読み込みに失敗したため未ログイン状態へフォールバックします", exception)
            emit(emptyPreferences())
        }
        .map { preferences ->
            val encoded = preferences[KEY_ENCRYPTED_SESSION] ?: return@map UserSession()
            try {
                cipher.decrypt(encoded)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                logWarning("認証セッションの復号に失敗したため未ログイン状態へフォールバックします", exception)
                UserSession()
            }
        }

    /**
     * ログインセッションを暗号化して永続化する
     */
    suspend fun saveSession(session: UserSession) {
        val encrypted = cipher.encrypt(session)
        dataStore.edit { preferences ->
            preferences[KEY_ENCRYPTED_SESSION] = encrypted
        }
    }

    /**
     * ログアウト処理: 暗号化セッション情報を消去する
     */
    suspend fun clearSession() {
        dataStore.edit { preferences ->
            preferences.remove(KEY_ENCRYPTED_SESSION)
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
        private const val TAG = "AuthPreferencesDataSrc"
        val KEY_ENCRYPTED_SESSION = stringPreferencesKey("auth_encrypted_session")
    }
}
