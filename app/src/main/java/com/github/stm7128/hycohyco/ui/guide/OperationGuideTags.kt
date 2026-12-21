package com.github.stm7128.hycohyco.ui.guide

/**
 * 操作ガイド画面・シート・アニメーション実演用の安定 testTag 定義。
 */
object OperationGuideTags {
    const val SHEET_CONTENT = "operation_guide_sheet_content"
    const val LIST = "operation_guide_list"
    const val FIRST_LAUNCH_GUIDE_BUTTON = "first_launch_open_guide_button"
    const val FIRST_LAUNCH_HOME_TABS_BUTTON = "first_launch_edit_home_tabs_button"
    const val FIRST_LAUNCH_CONFIRM_BUTTON = "first_launch_confirm_button"

    fun itemHeader(id: GuideItemId): String = "guide_item_header_${id.storageKey}"
    fun itemBody(id: GuideItemId): String = "guide_item_body_${id.storageKey}"
    fun demoSurface(id: GuideItemId): String = "guide_demo_surface_${id.storageKey}"
    fun demoFrame(id: GuideItemId): String = "guide_demo_frame_${id.storageKey}"
    fun demoControlButton(id: GuideItemId): String = "guide_demo_control_${id.storageKey}"
    fun demoStateLabel(id: GuideItemId): String = "guide_demo_state_${id.storageKey}"
}
