package com.github.stm7128.hycohyco.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.github.stm7128.hycohyco.domain.model.UserSession
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.security.KeyStoreException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 認証セッション情報の暗号化・復号を抽象化するインターフェース。
 */
interface SessionCipher {
    fun encrypt(session: UserSession): String
    fun decrypt(encoded: String): UserSession
}

@Serializable
private data class StoredSessionPayload(
    val userId: Long = 0L,
    val nickname: String = "",
    val iconUrl: String = "",
    val isPremium: Boolean = false,
    val cookie: String = ""
)

/**
 * [UserSession] を JSON バイト列へ直列化／復元する純粋 Kotlin コーデック。
 */
internal object SessionJsonCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(session: UserSession): ByteArray = json.encodeToString(
        StoredSessionPayload(
            userId = session.userId,
            nickname = session.nickname,
            iconUrl = session.iconUrl,
            isPremium = session.isPremium,
            cookie = session.userSessionCookie
        )
    ).toByteArray(Charsets.UTF_8)

    fun decode(bytes: ByteArray): UserSession {
        val payload = json.decodeFromString<StoredSessionPayload>(bytes.toString(Charsets.UTF_8))
        return UserSession(
            userId = payload.userId,
            nickname = payload.nickname,
            iconUrl = payload.iconUrl,
            isPremium = payload.isPremium,
            userSessionCookie = payload.cookie
        )
    }

    fun packEnvelope(iv: ByteArray, cipherText: ByteArray): String {
        val encoder = Base64.getEncoder()
        return "$ENVELOPE_PREFIX.${encoder.encodeToString(iv)}.${encoder.encodeToString(cipherText)}"
    }

    fun unpackEnvelope(encoded: String): Pair<ByteArray, ByteArray> {
        val parts = encoded.split('.')
        require(parts.size == 3 && parts[0] == ENVELOPE_PREFIX) { "認証データの形式が不正です" }
        val decoder = Base64.getDecoder()
        return decoder.decode(parts[1]) to decoder.decode(parts[2])
    }

    private const val ENVELOPE_PREFIX = "v1"
}

/**
 * Android Keystore の AES-256-GCM 鍵で認証セッションを暗号化・復号する実装。
 */
class AndroidKeystoreSessionCipher(
    private val keyAlias: String = KEY_ALIAS,
) : SessionCipher {
    private val keyStore by lazy {
        KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    }

    override fun encrypt(session: UserSession): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey(createIfMissing = true))
        val encrypted = cipher.doFinal(SessionJsonCodec.encode(session))
        return SessionJsonCodec.packEnvelope(cipher.iv, encrypted)
    }

    override fun decrypt(encoded: String): UserSession {
        val (iv, cipherText) = SessionJsonCodec.unpackEnvelope(encoded)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateSecretKey(createIfMissing = false),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        val plainBytes = cipher.doFinal(cipherText)
        return SessionJsonCodec.decode(plainBytes)
    }

    @Synchronized
    private fun getOrCreateSecretKey(createIfMissing: Boolean): SecretKey {
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        if (!createIfMissing) {
            throw KeyStoreException("認証データ用の暗号鍵が存在しません")
        }
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).apply {
            init(spec)
        }.generateKey()
    }

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "hycohyco_auth_session_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
    }
}
