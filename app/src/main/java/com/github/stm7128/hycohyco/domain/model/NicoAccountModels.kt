package com.github.stm7128.hycohyco.domain.model

/**
 * ログイン中ユーザーのセッション情報
 *
 * @param userId ニコニコユーザーID
 * @param nickname ニックネーム
 * @param iconUrl アイコン画像URL
 * @param isPremium プレミアム会員フラグ
 * @param userSessionCookie "user_session=..." のCookie値 (またはCookie本体)
 */
data class UserSession(
    val userId: Long = 0L,
    val nickname: String = "",
    val iconUrl: String = "",
    val isPremium: Boolean = false,
    val userSessionCookie: String = ""
) {
    /** ログイン中か否か */
    val isLoggedIn: Boolean get() = userSessionCookie.isNotBlank() && userId > 0L

    /** リクエストヘッダ付与用の Cookie ヘッダ文字列 (例: "user_session=user_session_xxx") */
    val formattedCookieHeader: String
        get() = if (userSessionCookie.startsWith("user_session=")) {
            userSessionCookie
        } else if (userSessionCookie.isNotBlank()) {
            "user_session=$userSessionCookie"
        } else {
            ""
        }
}

/**
 * ニコニコユーザーのプロフィール情報
 */
data class NicoUserProfile(
    val userId: Long,
    val nickname: String,
    val description: String = "",
    val iconUrl: String = "",
    val isPremium: Boolean = false
)

/**
 * 認証プロセスの各ステップ結果
 */
sealed interface AuthStepResult {
    /** 認証成功 */
    data class Success(val session: UserSession) : AuthStepResult

    /** 二段階認証 (2FA / OTP) コードの入力が必要 */
    data class RequiresTwoFactor(
        val mfaUrl: String,
        val tempCookies: String,
        val message: String = "二段階認証コード（6桁）を入力してください"
    ) : AuthStepResult

    /** 認証失敗 (パスワード不一致、通信エラー等) */
    data class Failed(val errorMessage: String) : AuthStepResult
}

/**
 * 動画投稿者の詳細プロフィール
 */
data class OwnerProfile(
    val id: Long,
    val nickname: String,
    val iconUrl: String = "",
    val description: String = "",
    val followeeCount: Long = 0L,
    val followerCount: Long = 0L,
    val isPremium: Boolean? = null,
    val registeredVersion: String = "",
)

/**
 * 登録時ニコニコバージョン文字列を `(...)` 表記へ正規化する（空値や括弧のみは空文字）。
 */
fun formatRegisteredVersionLabel(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    val inner = if (trimmed.startsWith('(') && trimmed.endsWith(')') && trimmed.length >= 2) {
        trimmed.substring(1, trimmed.length - 1).trim()
    } else {
        trimmed
    }
    return if (inner.isEmpty()) "" else "($inner)"
}

/**
 * 投稿者動画・ショート一覧の 1 ページ分の結果
 *
 * @property videos 空 ID 除外・ページ内重複排除後の動画一覧
 * @property totalCount API (`data.totalCount`) が返す投稿総数 (欠損時は null)
 * @property rawItemCount API (`data.items`) から受信した変換前の生件数
 */
data class UserVideoPage(
    val videos: List<VideoSummary> = emptyList(),
    val totalCount: Int? = null,
    val rawItemCount: Int = videos.size,
)

/**
 * ユーザー検索の 1 ページ分の結果
 *
 * @property users 当該ページのユーザー一覧
 * @property hasMore 次ページが存在するか
 * @property nextOffset 次ページ取得時に指定する `offset`
 * @property totalCount 検索ヒット総数 (不明な場合は null)
 */
data class UserSearchPage(
    val users: List<OwnerProfile> = emptyList(),
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val totalCount: Int? = null
)

/**
 * 公式マイリスト情報
 */
data class CloudMylist(
    val id: Long,
    val name: String,
    val description: String = "",
    val isPublic: Boolean = false,
    val itemsCount: Int = 0
)

/**
 * ユーザー作成シリーズ情報
 */
data class UserSeries(
    val id: Long,
    val title: String,
    val description: String = "",
    val thumbnailUrl: String = "",
    val itemsCount: Int = 0
)
