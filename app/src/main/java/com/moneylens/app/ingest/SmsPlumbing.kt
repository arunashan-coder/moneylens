package com.moneylens.app.ingest

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.moneylens.app.R
import com.moneylens.app.data.TransactionEntity
import com.moneylens.app.data.displayName
import com.moneylens.app.di.AppGraph
import com.moneylens.app.ui.MainActivity
import com.moneylens.app.widget.SummaryWidgetUpdater
import com.moneylens.core.Money
import com.moneylens.core.RawSms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Reads the SMS inbox through Android's content provider. Only alert-style inbox messages are read. */
class SmsInbox(private val context: Context) {

    fun hasReadPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    fun hasReceivePermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun count(since: Long): Int = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) return@withContext 0
        context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), null)?.use { it.count } ?: 0
    }

    /**
     * Streams inbox messages received at or after [since], oldest first, in batches so memory
     * stays flat even for 100,000 messages. [onBatch] returns false to stop (cancellation).
     */
    suspend fun read(since: Long, batchSize: Int = 250, onBatch: suspend (List<RawSms>) -> Boolean) {
        if (!hasReadPermission()) return
        val projection = arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        val cursor = withContext(Dispatchers.IO) {
            context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, projection,
                "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC")
        } ?: return
        cursor.use { c ->
            val iId = c.getColumnIndexOrThrow(Telephony.Sms._ID)
            val iAddr = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val iBody = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val iDate = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val batch = ArrayList<RawSms>(batchSize)
            while (withContext(Dispatchers.IO) { c.moveToNext() }) {
                val body = c.getString(iBody) ?: continue
                batch += RawSms(c.getString(iAddr) ?: "", body, c.getLong(iDate), c.getLong(iId))
                if (batch.size >= batchSize) {
                    if (!onBatch(batch.toList())) return
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) onBatch(batch.toList())
        }
    }
}

/**
 * Near-real-time path. Android delivers SMS_RECEIVED even when the app is not open, as long as
 * the app is not force-stopped and SMS permission is granted. Work is kept short (goAsync) and
 * any failure falls back to an inbox reconciliation, so a message is never silently lost.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val now = System.currentTimeMillis()
        // Multipart messages arrive as several parts from the same sender: join them.
        val messages = parts.filterNotNull().groupBy { it.originatingAddress ?: "" }.map { (addr, ps) ->
            RawSms(addr, ps.joinToString("") { it.messageBody ?: "" }, now)
        }
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val g = AppGraph.get(app)
                g.prefs.setLastSmsDetected(now)
                val notify = g.prefs.snapshot().notifyNewTransactions
                g.ingestion.ingest(messages, "RECEIVER", onNewTransaction = { t ->
                    // Generic text by default; amounts only if the user explicitly enabled them.
                    if (notify) Notifier.newTransaction(app, t, privacy = !g.prefs.snapshot().notificationShowAmounts)
                })
                SummaryWidgetUpdater.request(app)
            } catch (e: Exception) {
                Sync.reconcileNow(app)
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Sync.schedulePeriodic(context)
        Sync.reconcileNow(context)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Sync.recheck(context)
    }
}

/** Re-applies the latest rules to existing transactions (after an app update, or from Sync health). */
class RecheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val g = AppGraph.get(applicationContext)
        return try {
            val report = g.repo.recheckAll()
            g.prefs.setRechecked(Sync.RECHECK_VERSION, report.text())
            g.db.logs().sync(com.moneylens.app.data.SyncLogEntity(at = System.currentTimeMillis(), kind = "RECHECK", scanned = 0,
                created = 0, linked = 0, duplicates = 0, ignored = 0, failed = 0, message = report.text()))
            SummaryWidgetUpdater.request(applicationContext)
            Result.success(workDataOf("summary" to report.text()))
        } catch (e: Exception) {
            g.prefs.setLastError("Re-check failed: ${e.javaClass.simpleName}")
            Result.failure()
        }
    }
}

object Sync {
    const val RECONCILE = "reconcile"
    const val PERIODIC = "reconcile-periodic"
    const val IMPORT = "history-import"
    const val RECHECK = "recheck"
    /** Increase when classification rules change in a way existing data should be re-checked for. */
    const val RECHECK_VERSION = 3

    fun recheck(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(RECHECK, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<RecheckWorker>().build())
    }

    fun reconcileNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(RECONCILE, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReconcileWorker>().build())
    }

    fun schedulePeriodic(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReconcileWorker>(2, TimeUnit.HOURS).build())
    }

    fun startImport(context: Context, sinceMillis: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork(IMPORT, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ImportWorker>().setInputData(workDataOf("since" to sinceMillis)).build())
    }

    fun cancelImport(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(IMPORT)
}

/**
 * Catch-up scan: reads inbox messages since the last watermark (with a 2-day overlap; the
 * fingerprint index makes overlap harmless). Runs on app open, after boot, periodically and
 * from "Sync now". This is what recovers alerts missed while Android blocked background work.
 */
class ReconcileWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val g = AppGraph.get(applicationContext)
        val inbox = SmsInbox(applicationContext)
        val now = System.currentTimeMillis()
        if (!inbox.hasReadPermission()) {
            g.prefs.setLastError("SMS permission not granted: inbox could not be checked")
            return Result.success()
        }
        val s = g.prefs.snapshot()
        val since = (s.reconcileWatermark ?: (now - 3 * 86_400_000L)) - 2 * 86_400_000L
        var total = IngestionEngine.Stats()
        return try {
            inbox.read(since) { batch ->
                val st = g.ingestion.ingest(batch, "RECONCILE", log = false)
                total = total.copy(scanned = total.scanned + st.scanned, created = total.created + st.created, linked = total.linked + st.linked,
                    duplicates = total.duplicates + st.duplicates, failed = total.failed + st.failed, ignored = total.ignored + st.ignored,
                    alreadyKnown = total.alreadyKnown + st.alreadyKnown)
                !isStopped
            }
            g.db.logs().sync(com.moneylens.app.data.SyncLogEntity(at = now, kind = "RECONCILE", scanned = total.scanned, created = total.created,
                linked = total.linked, duplicates = total.duplicates, ignored = total.ignored, failed = total.failed,
                message = if (total.created > 0) "Recovered ${total.created} transaction(s) not captured in real time" else null))
            g.prefs.setReconciled(now, now)
            g.prefs.setLastError(null)
            com.moneylens.app.data.DataEvents.bump()
            SummaryWidgetUpdater.request(applicationContext)
            Result.success()
        } catch (e: Exception) {
            g.prefs.setLastError("Reconciliation failed: ${e.javaClass.simpleName}")
            Result.retry()
        }
    }
}

/** Historical import with progress, cancellation and resumption from a checkpoint. */
class ImportWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val g = AppGraph.get(applicationContext)
        val inbox = SmsInbox(applicationContext)
        val requested = inputData.getLong("since", 0L)
        val s = g.prefs.snapshot()
        // Resume where an interrupted import of the same period stopped.
        val since = if (s.importStart == requested && s.importCheckpoint != null) maxOf(requested, s.importCheckpoint - 1) else requested
        g.prefs.setImportStart(requested)
        val total = inbox.count(since)
        var done = 0
        var sum = IngestionEngine.Stats()
        setProgress(workDataOf("done" to 0, "total" to total, "created" to 0))
        return try {
            inbox.read(since) { batch ->
                val st = g.ingestion.ingest(batch, "IMPORT", log = false)
                done += batch.size
                sum = sum.copy(scanned = sum.scanned + st.scanned, created = sum.created + st.created, linked = sum.linked + st.linked,
                    duplicates = sum.duplicates + st.duplicates, failed = sum.failed + st.failed, ignored = sum.ignored + st.ignored,
                    alreadyKnown = sum.alreadyKnown + st.alreadyKnown, flagged = sum.flagged + st.flagged, info = sum.info + st.info)
                g.prefs.setImportCheckpoint(batch.last().receivedAt)
                setProgress(workDataOf("done" to done, "total" to total, "created" to sum.created))
                !isStopped
            }
            if (isStopped) return Result.success()
            val now = System.currentTimeMillis()
            g.db.logs().sync(com.moneylens.app.data.SyncLogEntity(at = now, kind = "IMPORT", scanned = sum.scanned, created = sum.created,
                linked = sum.linked, duplicates = sum.duplicates, ignored = sum.ignored, failed = sum.failed, message = sum.summary()))
            g.prefs.setImportSummary(sum.summary())
            g.prefs.setImportCheckpoint(null)
            g.prefs.setImportStart(null)
            g.prefs.setReconciled(now, now)
            com.moneylens.app.data.DataEvents.bump()
            SummaryWidgetUpdater.request(applicationContext)
            Result.success(workDataOf("summary" to sum.summary()))
        } catch (e: Exception) {
            g.prefs.setLastError("Import interrupted: ${e.javaClass.simpleName}. It will resume.")
            Result.retry()
        }
    }
}

object Notifier {
    private const val CHANNEL = "transactions"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "New transactions", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A short note when a bank alert is recorded"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            })
        }
    }

    /** Notification body. Private (default): reveals nothing about the transaction. */
    fun contentText(t: TransactionEntity, privacy: Boolean): String =
        if (privacy) "New transaction recorded"
        else "${if (t.direction == "DEBIT") "Debit" else "Credit"} ${Money.format(t.amountMinor, t.currency)} · ${t.displayName()}"

    fun newTransaction(context: Context, t: TransactionEntity, privacy: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel(context)
        val text = contentText(t, privacy)
        val pi = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("MoneyLens")
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("MoneyLens").setContentText("New transaction recorded").build())
            .build()
        try { NotificationManagerCompat.from(context).notify((t.id % Int.MAX_VALUE).toInt(), n) } catch (_: SecurityException) { }
    }
}
