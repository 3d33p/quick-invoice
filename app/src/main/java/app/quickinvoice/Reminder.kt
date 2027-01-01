package app.quickinvoice

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.quickinvoice.core.nextReminder
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/**
 * A monthly notification to send invoices, two days before the month ends.
 *
 * While it is on, Android holds one alarm and wakes the app for a moment when it is due. While it is
 * off there is no alarm, and [ReminderReceiver] is disabled, so nothing can start the app. No service
 * is used in either case. The setting belongs to this phone, so it isn't part of the backup.
 */
class Reminder(private val context: Context) {
    private val prefs = context.getSharedPreferences("reminder", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    var enabled by mutableStateOf(prefs.getBoolean("enabled", false))
        private set

    /** Kept when the reminder is turned off, so it's still there the next time. */
    var time: LocalTime by mutableStateOf(LocalTime.ofSecondOfDay(prefs.getInt("minute", DEFAULT_MINUTE) * 60L))
        private set

    /** False when notifications are blocked for the app, or for this reminder alone. */
    val allowed: Boolean
        get() = notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun turnOn() {
        enabled = true
        prefs.edit().putBoolean("enabled", true).apply()
        setReceiver(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Monthly reminder", NotificationManager.IMPORTANCE_DEFAULT),
        )
        schedule()
    }

    fun turnOff() {
        enabled = false
        prefs.edit().remove("enabled").remove("due").apply()
        alarms.cancel(alarm())
        alarm().cancel()
        notifications.cancel(NOTIFICATION)
        setReceiver(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
    }

    fun changeTime(new: LocalTime) {
        time = new
        prefs.edit().putInt("minute", new.toSecondOfDay() / 60).apply()
        if (enabled) schedule()
    }

    /**
     * Turns itself off when notifications were blocked, and repairs an alarm lost to a force stop.
     * A reminder that is due but that Android is still holding back shows now, instead of being lost.
     */
    fun onResume() {
        if (!enabled) return
        if (allowed) onWake() else turnOff()
    }

    /** Runs when the alarm is due, and after a restart, an app update or a clock change. */
    fun onWake() {
        if (!enabled) return
        val due = LocalDateTime.ofInstant(Instant.ofEpochMilli(prefs.getLong("due", 0)), ZoneId.systemDefault())
        val now = LocalDateTime.now()
        // Also shows a reminder that came due while the phone was off, unless the month is over.
        if (now >= due && YearMonth.from(now) == YearMonth.from(due)) show()
        schedule()
    }

    private fun schedule() {
        val due = nextReminder(LocalDateTime.now(), time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        prefs.edit().putLong("due", due).apply()
        // Up to about an hour late, but also while the phone sleeps. Exact needs another permission.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, alarm())
    }

    private fun alarm(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission") // Checked by [allowed].
    private fun show() {
        if (!allowed) return
        val open = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_SEND_INVOICES)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        notifications.notify(
            NOTIFICATION,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_receipt)
                .setContentTitle("Send invoices")
                .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun setReceiver(state: Int) = context.packageManager.setComponentEnabledSetting(
        ComponentName(context, ReminderReceiver::class.java), state, PackageManager.DONT_KILL_APP,
    )

    private companion object {
        const val CHANNEL = "reminder"
        const val NOTIFICATION = 1
        const val DEFAULT_MINUTE = 10 * 60
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as App).reminder.onWake()
    }
}
