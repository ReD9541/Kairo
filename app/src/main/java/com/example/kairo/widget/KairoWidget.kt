package com.example.kairo.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.kairo.MainActivity
import com.example.kairo.R
import com.example.kairo.data.DayMaker
import com.example.kairo.domain.model.ScheduleItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date

/** Home screen: what you're doing now and what comes next. */
class KairoWidget : AppWidgetProvider() {
    /** Android calls this when the widget is added and then every half hour. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000) { DayMaker.make(context, System.currentTimeMillis()) }?.let { show(context, it.items) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun show(context: Context, items: List<ScheduleItem>, now: Long = System.currentTimeMillis()) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, KairoWidget::class.java))
            if (ids.isEmpty()) return
            val format = android.text.format.DateFormat.getTimeFormat(context)
            fun time(t: Long) = format.format(Date(t))
            val current = items.firstOrNull { now in it.startTime until it.endTime }
            val next = items.firstOrNull { it.startTime >= (current?.endTime ?: now) && it !== current }
            val views = RemoteViews(context.packageName, R.layout.widget_kairo)
            views.setTextViewText(R.id.widget_eyebrow, if (current != null) "Now · until ${time(current.endTime)}" else "Kairo")
            views.setTextViewText(R.id.widget_title, current?.title ?: if (next != null) "Up next" else "All clear")
            views.setTextViewText(R.id.widget_next, next?.let { "${time(it.startTime)}  ${it.title}" } ?: "Nothing left today")
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(ids, views)
            // Draw again when this block ends; the half-hourly update alone would leave "Now" behind.
            val change = current?.endTime ?: next?.startTime ?: return
            val again = Intent(context, KairoWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            context.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, change + 1_000,
                PendingIntent.getBroadcast(context, 1, again, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
    }
}
