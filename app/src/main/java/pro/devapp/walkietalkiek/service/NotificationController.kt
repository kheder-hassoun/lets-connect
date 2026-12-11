package pro.devapp.walkietalkiek.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import pro.devapp.walkietalkiek.MainActivity
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.protocol.FloorState
import timber.log.Timber

class NotificationController(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun ensureMessageChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            MESSAGE_CHANNEL_ID,
            context.getString(R.string.notification_messages_channel),
            NotificationManager.IMPORTANCE_HIGH
        )
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    /** A message arrived while the chat was not on screen. A newer one replaces the older. */
    fun notifyMessage(from: String, text: String) {
        ensureMessageChannel()
        val open = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_CHAT, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, MESSAGE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(from)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(MESSAGE_NOTIFICATION_ID, notification) }
            .onFailure { Timber.w(it, "message notification failed") }
    }

    fun cancelMessage() = NotificationManagerCompat.from(context).cancel(MESSAGE_NOTIFICATION_ID)

    fun build(state: LinkState, peer: SavedPeer?): Notification {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val goOffline = PendingIntent.getService(
            context,
            1,
            Intent(context, LinkService::class.java).setAction(LinkService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title(state, peer))
            .setContentText(text(state))
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.action_go_offline), goOffline)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun update(state: LinkState, peer: SavedPeer?) {
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, build(state, peer))
        }.onFailure { Timber.w(it, "notification update failed") }
    }

    private fun title(state: LinkState, peer: SavedPeer?): String {
        val name = (state as? LinkState.Connected)?.peer?.displayName ?: peer?.name ?: peer?.host
        return when (state) {
            is LinkState.Connected -> when (state.floor) {
                is FloorState.Listening -> context.getString(R.string.notification_peer_talking, name)
                is FloorState.Talking -> context.getString(R.string.status_you_are_talking)
                else -> context.getString(R.string.notification_connected_to, name)
            }
            is LinkState.Connecting, is LinkState.Reconnecting ->
                context.getString(R.string.notification_connecting_to, name)
            is LinkState.Waiting -> context.getString(R.string.status_waiting_for_device)
            LinkState.Stopped -> context.getString(R.string.status_offline)
        }
    }

    private fun text(state: LinkState): String = when (state) {
        is LinkState.Connected -> context.getString(R.string.notification_ready)
        is LinkState.Reconnecting -> context.getString(R.string.notification_reconnecting)
        else -> context.getString(R.string.notification_online)
    }

    companion object {
        const val NOTIFICATION_ID = 233
        const val MESSAGE_NOTIFICATION_ID = 234
        private const val MESSAGE_CHANNEL_ID = "messages"
        private const val CHANNEL_ID = "link"
    }
}
