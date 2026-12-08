package com.github.stm7128.hycohyco.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.domain.model.UserSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore

/**
 * 実機/エミュレータ上の AndroidKeyStore (AES-256-GCM) を用いた認証セッション暗号化統合テスト。
 * 本番ユーザーの鍵へ干渉しないよう、テスト専用のエイリアスを使用する。
 */
@RunWith(AndroidJUnit4::class)
class AuthSessionCipherAndroidTest {

    private val testAlias = "hycohyco_android_test_session_key"

    @After
    fun tearDown() {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(testAlias)) {
                ks.deleteEntry(testAlias)
            }
        } catch (_: Exception) {
        }
    }

    @Test
    fun encryptAndDecryptRoundTripPreservesAllSessionFields() {
        val cipher = AndroidKeystoreSessionCipher(keyAlias = testAlias)
        val original = UserSession(
            userId = 12345678L,
            nickname = "ハイコユーザー",
            iconUrl = "https://secure-dcdn.cdn.nimg.jp/nicoaccount/usericon/test.jpg",
            isPremium = true,
            userSessionCookie = "user_session_test_abcdef_987654",
        )

        val encrypted = cipher.encrypt(original)
        assertTrue(encrypted.startsWith("v1."))

        val restored = cipher.decrypt(encrypted)
        assertEquals(original, restored)
    }

    @Test
    fun encryptGeneratesFreshRandomIvEveryCall() {
        val cipher = AndroidKeystoreSessionCipher(keyAlias = testAlias)
        val session = UserSession(userId = 99L, userSessionCookie = "cookie_xyz")

        val first = cipher.encrypt(session)
        val second = cipher.encrypt(session)

        assertNotEquals(first, second)
        assertEquals(session, cipher.decrypt(first))
        assertEquals(session, cipher.decrypt(second))
    }

    @Test(expected = Exception::class)
    fun decryptThrowsWhenCiphertextIsTampered() {
        val cipher = AndroidKeystoreSessionCipher(keyAlias = testAlias)
        val encrypted = cipher.encrypt(UserSession(userId = 7L, userSessionCookie = "secret"))
        val parts = encrypted.split('.').toMutableList()
        parts[2] = "AAAA" + parts[2].drop(4)
        cipher.decrypt(parts.joinToString("."))
    }
}
