package com.example.dynamicisland

import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import androidx.core.app.NotificationCompat

class NotificationMonitorService : NotificationListenerService() {
    override fun onListenerConnected() { activeNotifications?.forEach(::publish) }
    override fun onNotificationPosted(sbn: StatusBarNotification) { publish(sbn) }
    override fun onNotificationRemoved(sbn: StatusBarNotification) { DynamicIslandService.instance?.removeNotification(sbn.key) }

    private fun publish(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.category == Notification.CATEGORY_TRANSPORT) return
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT) ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val category = n.category
        val isCall = category == Notification.CATEGORY_CALL
        val large = if (Build.VERSION.SDK_INT >= 23) extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java) else @Suppress("DEPRECATION") extras.getParcelable(Notification.EXTRA_LARGE_ICON)
        val actions = n.actions.orEmpty()
        val reply = actions.firstOrNull { action -> action.remoteInputs?.any { it.allowFreeFormInput } == true }
        val accept = if (isCall) actions.firstOrNull { it.title?.toString()?.contains("answer",true)==true || it.title?.toString()?.contains("accept",true)==true } else null
        val decline = if (isCall) actions.firstOrNull { it.title?.toString()?.contains("decline",true)==true || it.title?.toString()?.contains("reject",true)==true || it.title?.toString()?.contains("ignore",true)==true } else null
        val event = IslandEvent(
            mode = if (isCall) IslandMode.CALL else IslandMode.MESSAGE,
            title = title.ifBlank { sbn.packageName.substringAfterLast('.') },
            subtitle = if (isCall) "Incoming call" else sbn.packageName.substringAfterLast('.'),
            body = TextUtils.ellipsize(text, android.text.TextPaint().apply{textSize=14f}, 230f, TextUtils.TruncateAt.END).toString(),
            accent = if (isCall) 0xFF30D158.toInt() else 0xFF0A84FF.toInt(),
            icon = large,
            sourcePackage = sbn.packageName,
            action = n.contentIntent,
            replyAction = reply,
            callAcceptAction = accept?.actionIntent,
            callDeclineAction = decline?.actionIntent,
            expiresAt = if (isCall) 0L else System.currentTimeMillis()+8000
        )
        DynamicIslandService.instance?.publishNotification(sbn.key,event)
    }
}
