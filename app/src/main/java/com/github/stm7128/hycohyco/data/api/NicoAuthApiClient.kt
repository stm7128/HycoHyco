package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.UsersMeResponseDto
import com.github.stm7128.hycohyco.domain.model.NicoUserProfile
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.util.safeLogE
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet

private const val TAG = "NicoAuthApiClient"

/**
 * ニコニコ動画 アカウントプロフィール取得・検証 API クライアント
 */
class NicoAuthApiClient(
    private val httpClient: HttpClient = HycoHttpClientProvider.sharedKtorClient
) {
    companion object {
        private const val USERS_ME_URL = "https://nvapi.nicovideo.jp/v1/users/me"
    }

    /**
     * ログイン中のユーザープロフィールを取得する
     */
    suspend fun fetchMe(userSessionCookie: String): Result<NicoUserProfile> {
        return suspendRunCatching {
            httpClient.prepareGet(USERS_ME_URL) {
                applyNicoHeaders(userSessionCookie)
            }.execute { response ->
                response.ensureSuccess("NicoAuthApiClient.fetchMe")

                val rawBody = response.bodyAsBoundedText(SMALL_API_RESPONSE_MAX_BYTES)
                val dto: UsersMeResponseDto = try {
                    NicoApiConstants.sharedJsonParser.decodeFromString(rawBody)
                } catch (e: Exception) {
                    safeLogE(TAG, "JSONデコードエラー", e)
                    throw e
                }

                val data = dto.data ?: throw IllegalStateException("ユーザープロフィールの取得に失敗しました (data == null)")
                val u = data.user
                val resolvedId = if (u != null && u.id > 0L) u.id else data.userId
                val resolvedName = if (u != null && u.nickname.isNotBlank()) u.nickname else data.nickname
                val resolvedDesc = if (u != null) u.description else data.description
                val resolvedPremium = if (u != null) u.isPremium else data.isPremium
                val icons = u?.icons ?: data.icons
                val resolvedIcon = icons?.large?.ifBlank { icons.small } ?: ""

                if (resolvedId <= 0L) {
                    throw IllegalStateException("有効なユーザーIDが取得できませんでした (id=$resolvedId)")
                }

                NicoUserProfile(
                    userId = resolvedId,
                    nickname = resolvedName,
                    description = resolvedDesc,
                    iconUrl = resolvedIcon,
                    isPremium = resolvedPremium
                )
            }
        }.onFailure { e ->
            safeLogE(TAG, "fetchMe 失敗", e)
        }
    }
}
