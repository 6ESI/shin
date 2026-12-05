package dev.shizzi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Locale

/**
 * Tells the owner, with a notification, every time a device joins the hotspot.
 * The session's own notification keeps the running total; these stand apart so
 * each arrival makes its own sound and heads-up banner.
 */
class ConnectionAlerts(private val context: Context) {

    private var nextId = FIRST_ID

    /**
     * joined: how many devices arrived since the last reading; total: how many
     * are on now; names: the names the newcomers gave, when they gave any.
     */
    fun announce(joined: Int, total: Int, names: List<String> = emptyList()) {
        if (joined <= 0) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        createChannel(manager)

        val text = ConnectionAlertText.of(isArabic())
        val title = if (names.isEmpty()) text.joined(joined) else text.joinedNamed(names)
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text.total(total))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setCategory(Notification.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()

        manager.notify(nextId, notification)
        nextId = if (nextId >= LAST_ID) FIRST_ID else nextId + 1
    }

    private fun createChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val text = ConnectionAlertText.of(isArabic())
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, text.channel, NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun isArabic() = Locale.getDefault().language == "ar"

    private companion object {
        const val CHANNEL_ID = "connections"
        const val FIRST_ID = 1000
        const val LAST_ID = 1049
    }
}

/** The alert's words, in Arabic with its own forms for one, two, a few and many, or in English. */
class ConnectionAlertText private constructor(private val isArabic: Boolean) {

    val channel: String get() = if (isArabic) "الأجهزة المتصلة" else "Connected devices"

    fun joined(count: Int): String = if (isArabic) {
        when {
            count == 1 -> "جهاز جديد اتصل بالشبكة"
            count == 2 -> "جهازان جديدان اتصلا بالشبكة"
            count <= 10 -> "اتصلت $count أجهزة جديدة بالشبكة"
            else -> "اتصل $count جهازًا جديدًا بالشبكة"
        }
    } else {
        if (count == 1) "A new device joined the network" else "$count new devices joined the network"
    }

    /**
     * The arrivals by name. The Arabic starts with an Arabic word: Android lays
     * a line out from its first letter, and a Latin name first would turn the
     * sentence around.
     */
    fun joinedNamed(names: List<String>): String = when {
        isArabic && names.size == 1 -> "اتصل جهاز ${names.single()} بالشبكة"
        isArabic -> "اتصل بالشبكة: ${names.joinToString("، ")}"
        names.size == 1 -> "${names.single()} joined the network"
        else -> "Joined the network: ${names.joinToString(", ")}"
    }

    fun total(count: Int): String =
        if (isArabic) "عدد المتصلين الآن: $count" else "Connected now: $count"

    companion object {
        fun of(isArabic: Boolean) = ConnectionAlertText(isArabic)
    }
}
