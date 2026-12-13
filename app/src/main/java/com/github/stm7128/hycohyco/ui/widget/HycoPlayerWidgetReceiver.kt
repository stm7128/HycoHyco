package com.github.stm7128.hycohyco.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * ホーム画面ウィジェットの配置・更新・パッケージ置換を受け取る公開 Glance レシーバー。
 */
class HycoPlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HycoPlayerWidget()

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "ウィジェットブロードキャスト受信: action=${intent.action}")
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, HycoPlayerWidgetReceiver::class.java)
            val ids = manager.getAppWidgetIds(provider)
            Log.i(TAG, "アプリ更新を検知し既設ウィジェットを再同期します (件数=${ids.size})")
            if (ids.isNotEmpty()) {
                onUpdate(context, manager, ids)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        Log.i(TAG, "onUpdate 実行 (ids=${appWidgetIds.joinToString(",")})")
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pendingResult = goAsync()
        HycoWidgetUpdater.launchForceSyncFromReceiver(context) {
            pendingResult.finish()
        }
    }

    private companion object {
        const val TAG = "HycoWidgetReceiver"
    }
}
