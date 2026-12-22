package com.techhelperz.thilauncher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service that arms the iOS lockscreen: screen off -> locked,
 * screen on -> show LockActivity (full-screen intent, with a direct launch
 * attempt as backup).
 */
class LockService : Service() {

    private var receiver: BroadcastReceiver? = null

    companion object {
        fun start(ctx: Context) {
            if (!Prefs.bool(ctx, Prefs.KEY_LOCK_ENABLED, false)) return
            try {
                ContextCompat.startForegroundService(
                    ctx, Intent(ctx, LockService::class.java))
            } catch (e: Exception) { }
        }

        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, LockService::class.java)) }
            catch (e: Exception) { }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
        val openSettings = PendingIntent.getActivity(
            this, 0,
            Intent(this, SettingsActivity::class.java).putExtra("page", "lockscreen"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, "lock_service")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("TH iLauncher lockscreen is on")
            .setContentText("Tap to manage the iOS lockscreen")
            .setContentIntent(openSettings)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(1, notification)
            }
        } catch (e: Exception) {
            stopSelf()
            return
        }

        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        Prefs.setBool(context, Prefs.KEY_LOCKED, true)
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        if (Prefs.bool(context, Prefs.KEY_LOCK_ENABLED, false) &&
                            Prefs.bool(context, Prefs.KEY_LOCKED, false)) {
                            showLockScreen()
                        }
                    }
                }
            }
        }
        receiver = r
        val filter = IntentFilter()
        filter.addAction(Intent.ACTION_SCREEN_OFF)
        filter.addAction(Intent.ACTION_SCREEN_ON)
        registerReceiver(r, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Prefs.bool(this, Prefs.KEY_LOCK_ENABLED, false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        receiver?.let {
            try { unregisterReceiver(it) } catch (e: Exception) { }
        }
        receiver = null
        super.onDestroy()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(
            "lock_service", "Lockscreen service", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(
            "lock_alert", "Lockscreen", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun showLockScreen() {
        val lockIntent = Intent(this, LockActivity::class.java)
        lockIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // Full-screen intent is the supported way to appear over the keyguard
        // from the background on modern Android.
        try {
            val pi = PendingIntent.getActivity(
                this, 2, lockIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val alert = NotificationCompat.Builder(this, "lock_alert")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("TH iLauncher")
                .setContentText("Locked")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setFullScreenIntent(pi, true)
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java)?.notify(2, alert)
        } catch (e: Exception) { }
        try {
            startActivity(lockIntent)
        } catch (e: Exception) { }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            Prefs.bool(context, Prefs.KEY_LOCK_ENABLED, false)) {
            Prefs.setBool(context, Prefs.KEY_LOCKED, true)
            LockService.start(context)
        }
    }
}

/** Counts active notifications per app for iOS badges + lockscreen cards. */
class BadgeNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        refresh()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refresh()
    }

    private fun refresh() {
        try {
            val active = activeNotifications ?: return
            val counts = HashMap<String, Int>()
            val infos = ArrayList<BadgeStore.NotifInfo>()
            for (sbn in active) {
                if (sbn.isOngoing) continue
                if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
                if (sbn.packageName == packageName) continue
                counts[sbn.packageName] = (counts[sbn.packageName] ?: 0) + 1
                val extras = sbn.notification.extras
                val title = extras?.getCharSequence(Notification.EXTRA_TITLE)
                    ?.toString() ?: ""
                val text = extras?.getCharSequence(Notification.EXTRA_TEXT)
                    ?.toString() ?: ""
                val label = try {
                    val ai = packageManager.getApplicationInfo(sbn.packageName, 0)
                    packageManager.getApplicationLabel(ai).toString()
                } catch (e: Exception) { sbn.packageName }
                infos.add(BadgeStore.NotifInfo(
                    sbn.packageName, label, title, text, sbn.postTime))
            }
            BadgeStore.counts = counts
            BadgeStore.notifs = infos.sortedByDescending { it.time }.take(8)
            BadgeStore.onChange?.invoke()
        } catch (e: Exception) {
            // Permission revoked or listener not ready: badges just stay empty.
        }
    }
}
