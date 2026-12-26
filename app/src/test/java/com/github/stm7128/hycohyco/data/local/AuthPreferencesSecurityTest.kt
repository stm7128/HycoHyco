package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.UserSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

/**
 * [SessionJsonCodec]・[AuthPreferencesDataSource]・[AuthStoreMigration] の安全性検証テスト。
 */
class AuthPreferencesSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSessionCipher(
        private val failEncrypt: Throwable? = null,
        private val failDecrypt: Throwable? = null,
    ) : SessionCipher {
        override fun encrypt(session: UserSession): String {
            failEncrypt?.let { throw it }
            return SessionJsonCodec.packEnvelope(byteArrayOf(1, 2, 3, 4), SessionJsonCodec.encode(session))
        }

        override fun decrypt(encoded: String): UserSession {
            failDecrypt?.let { throw it }
            val (_, cipherText) = SessionJsonCodec.unpackEnvelope(encoded)
            return SessionJsonCodec.decode(cipherText)
        }
    }

    @Test
    fun `SessionJsonCodecはUserSessionとエンベロープを可逆変換する`() {
        val session = UserSession(
            userId = 42L,
            nickname = "ニコ太郎",
            iconUrl = "https://example.com/icon.png",
            isPremium = true,
            userSessionCookie = "user_session=secret_value",
        )
        val decoded = SessionJsonCodec.decode(SessionJsonCodec.encode(session))
        assertEquals(session, decoded)

        val iv = byteArrayOf(1, 2, 3, 4)
        val ct = byteArrayOf(10, 20, 30)
        val packed = SessionJsonCodec.packEnvelope(iv, ct)
        assertTrue(packed.startsWith("v1."))
        val (unpackedIv, unpackedCt) = SessionJsonCodec.unpackEnvelope(packed)
        assertEquals(iv.toList(), unpackedIv.toList())
        assertEquals(ct.toList(), unpackedCt.toList())
    }

    @Test(expected = SerializationException::class)
    fun `SessionJsonCodecは破損JSONに対してSerializationExceptionを送出する`() {
        SessionJsonCodec.decode("{broken-json".toByteArray(Charsets.UTF_8))
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    @Test
    fun `AuthPreferencesDataSourceは暗号化保存とログアウト消去を行い復号例外時は安全にフォールバックする`() = runBlocking {
        val store = InMemoryPreferencesDataStore()
        val source = AuthPreferencesDataSource(store, FakeSessionCipher())
        val session = UserSession(
            userId = 777L,
            nickname = "テスト",
            iconUrl = "https://example.com/a.jpg",
            isPremium = false,
            userSessionCookie = "user_session=abc",
        )
        source.saveSession(session)
        assertEquals(session, source.userSession.first())

        // ProviderException や GeneralSecurityException でもクラッシュせず未ログイン扱いへフォールバックする
        val failingProviderSource = AuthPreferencesDataSource(
            store,
            FakeSessionCipher(failDecrypt = ProviderException("keystore error"))
        )
        assertFalse(failingProviderSource.userSession.first().isLoggedIn)

        val failingSecuritySource = AuthPreferencesDataSource(
            store,
            FakeSessionCipher(failDecrypt = GeneralSecurityException("bad tag"))
        )
        assertFalse(failingSecuritySource.userSession.first().isLoggedIn)

        source.clearSession()
        assertFalse(source.userSession.first().isLoggedIn)
    }

    @Test
    fun `AuthStoreMigrationは一般設定を壊さず認証5キーのみ暗号化ストアへ片道移行する`() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)
        val authFile = File(tempFolder.root, "auth.preferences_pb")
        val themeKey = stringPreferencesKey("theme_mode")
        try {
            // Windows JVM で Android 向けファイル置換に依存せず、認証ストアへの永続化は実ファイルで確認する。
            val legacyStore = InMemoryPreferencesDataStore()
            legacyStore.edit { prefs ->
                prefs[themeKey] = "HYPER_OS"
                prefs[AuthStoreMigration.LEGACY_KEY_USER_SESSION] = "user_session=migrated"
                prefs[AuthStoreMigration.LEGACY_KEY_USER_ID] = 999L
                prefs[AuthStoreMigration.LEGACY_KEY_NICKNAME] = "移行ユーザー"
                prefs[AuthStoreMigration.LEGACY_KEY_ICON_URL] = "https://example.com/u.png"
                prefs[AuthStoreMigration.LEGACY_KEY_IS_PREMIUM] = true
            }

            val authStore = PreferenceDataStoreFactory.create(
                scope = scope,
                migrations = listOf(AuthStoreMigration(legacyStore, FakeSessionCipher()))
            ) { authFile }

            assertTrue(authStore.data.first().contains(AuthPreferencesDataSource.KEY_ENCRYPTED_SESSION))
            assertTrue(authFile.isFile)
            val migratedSession = AuthPreferencesDataSource(authStore, FakeSessionCipher()).userSession.first()
            assertEquals(999L, migratedSession.userId)
            assertEquals("移行ユーザー", migratedSession.nickname)
            assertEquals("user_session=migrated", migratedSession.userSessionCookie)
            assertTrue(migratedSession.isPremium)

            // 一般設定キーは維持され、旧認証5キーだけ削除されていること
            val legacyAfter = legacyStore.data.first()
            assertEquals("HYPER_OS", legacyAfter[themeKey])
            assertNull(legacyAfter[AuthStoreMigration.LEGACY_KEY_USER_SESSION])
            assertNull(legacyAfter[AuthStoreMigration.LEGACY_KEY_USER_ID])
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun `AuthStoreMigrationは暗号化失敗時にクラッシュせず旧認証キーを消さずに保護する`() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)
        val legacyFile = File(tempFolder.root, "legacy_fail.preferences_pb")
        val authFile = File(tempFolder.root, "auth_fail.preferences_pb")
        try {
            val legacyStore = PreferenceDataStoreFactory.create(scope = scope) { legacyFile }
            legacyStore.edit { prefs ->
                prefs[AuthStoreMigration.LEGACY_KEY_USER_SESSION] = "user_session=keep_me"
                prefs[AuthStoreMigration.LEGACY_KEY_USER_ID] = 100L
            }

            val authStore = PreferenceDataStoreFactory.create(
                scope = scope,
                migrations = listOf(
                    AuthStoreMigration(legacyStore, FakeSessionCipher(failEncrypt = ProviderException("keystore down")))
                )
            ) { authFile }

            val session = AuthPreferencesDataSource(authStore, FakeSessionCipher()).userSession.first()
            assertFalse(session.isLoggedIn)
            assertEquals("user_session=keep_me", legacyStore.data.first()[AuthStoreMigration.LEGACY_KEY_USER_SESSION])
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun `旧認証キーの削除に失敗すると次のストアアクセスで削除だけを再試行する`() = runBlocking {
        val legacyStore = InMemoryPreferencesDataStore()
        val themeKey = stringPreferencesKey("theme_mode")
        legacyStore.edit { prefs ->
            prefs[themeKey] = "MATERIAL_YOU"
            prefs[AuthStoreMigration.LEGACY_KEY_USER_SESSION] = "user_session=residual"
            prefs[AuthStoreMigration.LEGACY_KEY_USER_ID] = 42L
            prefs[AuthStoreMigration.LEGACY_KEY_NICKNAME] = "旧ユーザー"
            prefs[AuthStoreMigration.LEGACY_KEY_ICON_URL] = "https://example.com/icon.png"
            prefs[AuthStoreMigration.LEGACY_KEY_IS_PREMIUM] = true
        }
        var attempts = 0
        val retryingCleanupStore = object : DataStore<Preferences> by legacyStore {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (++attempts == 1) throw IOException("旧ストアの削除失敗")
                return legacyStore.updateData(transform)
            }
        }
        val cipher = FakeSessionCipher()
        val migration = AuthStoreMigration(retryingCleanupStore, cipher)
        val job = SupervisorJob()
        val scope = CoroutineScope(Dispatchers.IO + job)
        try {
            val authStore = PreferenceDataStoreFactory.create(
                migrations = listOf(migration),
                scope = scope,
                produceFile = { File(tempFolder.root, "retry.preferences_pb") },
            )
            assertTrue(runCatching { authStore.data.first() }.exceptionOrNull() is IOException)
            assertTrue(legacyStore.data.first().contains(AuthStoreMigration.LEGACY_KEY_USER_SESSION))
            legacyStore.edit { it[AuthStoreMigration.LEGACY_KEY_USER_SESSION] = "user_session=changed" }

            val migrated = authStore.data.first()
            assertEquals("user_session=residual", AuthPreferencesDataSource(authStore, cipher).userSession.first().userSessionCookie)
            val remaining = legacyStore.data.first()
            assertEquals(setOf(themeKey), remaining.asMap().keys)
            assertEquals("MATERIAL_YOU", remaining[themeKey])
            assertFalse(migration.shouldMigrate(migrated))
            assertEquals(2, attempts)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun `ログアウト後に旧認証キーが残っていても再ログインしない`() = runBlocking {
        val legacyStore = InMemoryPreferencesDataStore()
        val authStore = InMemoryPreferencesDataStore()
        val cipher = FakeSessionCipher()
        val first = AuthStoreMigration(legacyStore, cipher)
        authStore.updateData { first.migrate(it) }
        first.cleanUp()
        val source = AuthPreferencesDataSource(authStore, cipher)
        source.saveSession(UserSession(userId = 1L, userSessionCookie = "user_session=current"))
        source.clearSession()
        legacyStore.edit {
            it[AuthStoreMigration.LEGACY_KEY_USER_SESSION] = "user_session=obsolete"
            it[AuthStoreMigration.LEGACY_KEY_USER_ID] = 2L
        }

        val restarted = AuthStoreMigration(legacyStore, cipher)
        assertTrue(restarted.shouldMigrate(authStore.data.first()))
        authStore.updateData { restarted.migrate(it) }
        restarted.cleanUp()

        assertFalse(source.userSession.first().isLoggedIn)
        assertTrue(legacyStore.data.first().asMap().isEmpty())
    }
}
