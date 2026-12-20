package com.github.stm7128.hycohyco.ui.guide

import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode

/**
 * 操作ガイドの各項目を表す安定 ID。
 */
enum class GuideItemId(val storageKey: String) {
    HOME_TABS("home_tabs"),
    LONG_PRESS("long_press"),
    FULLSCREEN_GESTURE("fullscreen_gesture"),
    PLAYBACK_QUEUE("playback_queue"),
    OFFLINE_DOWNLOAD("offline_download"),
    SETTINGS_SEARCH("settings_search"),
}

/**
 * 操作ガイドを開いた入口。
 *
 * 初回セットアップ中はまだ設定画面を開けないため、設定経路に「利用開始後」を添える。
 */
enum class GuideEntryContext {
    FIRST_LAUNCH,
    SETTINGS,
}

/**
 * 操作ガイド 1 項目の静的定義。
 */
data class GuideItemSpec(
    val id: GuideItemId,
    val title: String,
    val summary: String,
    val steps: List<String>,
    val note: String? = null,
    val staticCaption: String,
)

/**
 * 入口と現在のジェスチャー設定に応じて操作ガイド全 6 項目を組み立てる純粋関数。
 *
 * 音量・輝度ジェスチャー（[PlayerGestureMode]）が無効でも、
 * 中央上下スワイプ（全画面切替・最小化）と長押し 2 倍速は常に利用可能である点を正確に区別する。
 */
fun buildGuideItemSpecs(
    entryContext: GuideEntryContext,
    gestureMode: PlayerGestureMode?,
): List<GuideItemSpec> {
    val settingsPrefix = if (entryContext == GuideEntryContext.FIRST_LAUNCH) {
        "利用開始後、設定"
    } else {
        "設定"
    }
    val gestureDetail = resolveGestureModeDescription(settingsPrefix, gestureMode)
    val gestureNote = resolveGestureModeNote(settingsPrefix, gestureMode)

    return listOf(
        GuideItemSpec(
            id = GuideItemId.HOME_TABS,
            title = "ホームを自分好みにする",
            summary = "上部4タブの並び順と表示・非表示を自由に編集できます。",
            steps = listOf(
                "「$settingsPrefix ＞ ホーム画面設定 ＞ ホームのタブを編集」を開きます。",
                "各行のハンドルをドラッグするか「上へ」「下へ」ボタンで並び替えます。",
                "右側のスイッチで表示・非表示を切り替え、右下の「保存」を押すと反映されます。",
            ),
            note = "すべてのタブを非表示にはできません。起動タブを非表示にして保存すると表示先頭へ切り替わります（保存前に予告が表示されます）。下部ナビゲーションの「ショート」タブとは独立しています。",
            staticCaption = "操作例：ランキングのハンドルを掴んで先頭へ移動し、保存して確定",
        ),
        GuideItemSpec(
            id = GuideItemId.LONG_PRESS,
            title = "動画を長押しする",
            summary = "再生中の動画画面を長押しすると一時的に 2 倍速で再生できます。",
            steps = listOf(
                "動画の再生エリアを長押しすると、画面上部に「2×」が表示されます。",
                "指を離すと長押し前の再生速度へ戻ります（例：1.25× なら 1.25× に復帰）。",
            ),
            note = "動画一覧カードの長押しは別機能で、キュー追加や保存などのアクションメニューが開きます（複数選択モード中は選択切替になります）。",
            staticCaption = "操作例：1.25× 再生中に長押しで 2× → 指を離すと 1.25× へ復帰",
        ),
        GuideItemSpec(
            id = GuideItemId.FULLSCREEN_GESTURE,
            title = "全画面で見る",
            summary = "動画中央の上下スワイプで全画面表示やミニプレイヤーへ切り替えられます。",
            steps = listOf(
                "通常画面で中央（幅 30%〜70%）を上へスワイプすると全画面に切り替わります。",
                "全画面中に中央を下へスワイプすると通常画面へ戻ります（通常画面で下へスワイプするとミニプレイヤーになります）。",
                gestureDetail,
            ),
            note = gestureNote,
            staticCaption = "操作例：中央上スワイプで全画面拡大、中央下スワイプで通常表示へ復帰",
        ),
        GuideItemSpec(
            id = GuideItemId.PLAYBACK_QUEUE,
            title = "続けて見る",
            summary = "再生キューで視聴中の動画を止めずに次の再生順を変更できます。",
            steps = listOf(
                "再生キュー一覧で、先に再生したい動画（例：動画C）の「次に再生へ移動」を押します。",
                "再生中の動画Aはそのまま、並び順だけが A → C → B に変わります。",
            ),
            note = "各行の「上へ」「下へ」ボタンで任意の順に入れ替えられ、「×」でキューから削除できます。",
            staticCaption = "操作例：A を再生中のまま C を次に再生へ移動し A → C → B へ",
        ),
        GuideItemSpec(
            id = GuideItemId.OFFLINE_DOWNLOAD,
            title = "オフラインで見る",
            summary = "動画や音声と弾幕をまとめて保存し、圏外でも再生できます。",
            steps = listOf(
                "動画の再生画面で歯車ボタンを押し、「オフライン保存」を選びます。",
                "「動画 + 弾幕」または省容量の「音声のみ + 弾幕」を選ぶと保存が始まります。",
                "保存済み作品は「ライブラリ ＞ ダウンロード」で「ダウンロード済み」に絞り込んで確認します。",
            ),
            note = "※ 下の図は操作例です。実際のダウンロードは行いません。コメント取得に失敗した場合でも動画保存自体は完了扱いとなり、通知に「コメント未保存」と表示されます。",
            staticCaption = "操作例：歯車 → オフライン保存 → 保存中 → 完了 → ライブラリで確認",
        ),
        GuideItemSpec(
            id = GuideItemId.SETTINGS_SEARCH,
            title = "設定を探す",
            summary = "キーワードから目的の設定項目へすぐ移動できます。",
            steps = listOf(
                "「$settingsPrefix」の先頭にある「設定を検索」を押します。",
                "たとえば「ギガ」と入力すると「モバイルデータ通信時の画質」が見つかります。",
                "検索結果をタップすると該当の行までスクロールし、一時的に強調表示されます。",
            ),
            note = "検索結果をタップしただけでは設定値は変わりません。実際の変更は移動先の行で行います。",
            staticCaption = "操作例：「ギガ」を検索 → 結果タップ → 該当行へ移動・強調（値は不変）",
        ),
    )
}

internal fun resolveGestureModeDescription(
    settingsPrefix: String,
    gestureMode: PlayerGestureMode?,
): String = when (gestureMode) {
    PlayerGestureMode.ALWAYS ->
        "左右エリア（左：輝度、右：音量）の上下スワイプは、通常画面と全画面の両方で使えます。"
    PlayerGestureMode.FULLSCREEN_ONLY ->
        "左右エリア（左：輝度、右：音量）の上下スワイプは、全画面表示中のみ使えます。"
    PlayerGestureMode.DISABLED ->
        "現在、輝度・音量のスワイプは無効です。変更するには「$settingsPrefix ＞ プレイヤー操作・再生設定 ＞ スライドジェスチャー」から切り替えてください。"
    null ->
        "左右エリア（左：輝度、右：音量）の上下スワイプは設定により「全画面のみ」「常に」「無効」から選べます。"
}

internal fun resolveGestureModeNote(
    settingsPrefix: String,
    gestureMode: PlayerGestureMode?,
): String {
    val base = "中央の上下スワイプ（全画面切替・最小化）と長押し 2 倍速は、音量・輝度ジェスチャーの設定に関わらず常に使えます。画面左右のダブルタップで前後スキップも可能です。"
    return when (gestureMode) {
        PlayerGestureMode.DISABLED -> base
        else -> "$base 輝度・音量の有効範囲は「$settingsPrefix ＞ プレイヤー操作・再生設定 ＞ スライドジェスチャー」で変更できます。"
    }
}
