package com.github.stm7128.hycohyco.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/** ホーム画面ウィジェットの配置・更新などのライフサイクルを Glance に委ねる。 */
class HycoPlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HycoPlayerWidget()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            // 既設ウィジェットを再描画し、ランチャーに残る更新前の操作先を差し替える。
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, HycoPlayerWidgetReceiver::class.java)
            val ids = manager.getAppWidgetIds(provider)
            if (ids.isNotEmpty()) onUpdate(context, manager, ids)
            return
        }
        super.onReceive(context, intent)
    }
}
