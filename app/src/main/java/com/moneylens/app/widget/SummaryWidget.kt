package com.moneylens.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.moneylens.app.R
import com.moneylens.app.data.toLedger
import com.moneylens.app.di.AppGraph
import com.moneylens.app.ui.MainActivity
import com.moneylens.core.Ledger
import com.moneylens.core.Money
import com.moneylens.core.Period
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home-screen widget: today's and this month's spending plus last sync. Hidden in privacy mode. */
class SummaryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { SummaryWidgetUpdater.render(context.applicationContext) } finally { pending.finish() }
        }
    }
}

object SummaryWidgetUpdater {
    fun request(context: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { render(context.applicationContext) } }
    }

    suspend fun render(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, SummaryWidget::class.java))
        if (ids.isEmpty()) return
        val g = AppGraph.get(context)
        val s = g.prefs.snapshot()
        val views = RemoteViews(context.packageName, R.layout.widget_summary)
        if (s.privacyMode) {
            views.setTextViewText(R.id.w_today, "Today: ₹ ••••")
            views.setTextViewText(R.id.w_month, "This month: ₹ ••••")
        } else {
            val today = Ledger.summarize(g.repo.range(Period.TODAY.range()).map { it.toLedger() })
            val month = Ledger.summarize(g.repo.range(Period.THIS_MONTH.range()).map { it.toLedger() })
            views.setTextViewText(R.id.w_today, "Today: " + Money.format(today.netExpenseMinor))
            views.setTextViewText(R.id.w_month, "This month: " + Money.format(month.netExpenseMinor))
        }
        val last = listOfNotNull(s.lastReconcileAt, s.lastSmsDetectedAt).maxOrNull()
        views.setTextViewText(R.id.w_sync, if (last == null) "Not synced yet" else "Synced " + SimpleDateFormat("d MMM, HH:mm", Locale("en", "IN")).format(Date(last)))
        val pi = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        views.setOnClickPendingIntent(R.id.widget_root, pi)
        manager.updateAppWidget(ids, views)
    }
}
