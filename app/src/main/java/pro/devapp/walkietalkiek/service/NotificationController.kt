package pro.devapp.walkietalkiek.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import pro.devapp.walkietalkiek.MainActivity
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.link.SavedPeer
import pro.devapp.walkietalkiek.protocol.FloorState
import timber.log.Timber

/**
 * The two notifications of the app.
 *
 * Status (ongoing, silent): one glance tells the state. The small icon follows it (mic, speaker,
 * sync, power), the large icon is the contact's avatar, the title is who you talk to and the text is
 * one short line. While someone is talking, the card takes a color (red = you, blue = them).
 *
 * Messages: a conversation card with the avatar, the last few messages and a count.
 */
class NotificationController(private val context: Context) {

    /** Audio encryption is on: shown as a lock in the status line. Set by the service. */
    @Volatile var encrypted: Boolean = false

    private val recent = ArrayDeque<Pair<String, Long>>()
    private val avatarCache = HashMap<String, Bitmap>()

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
        ).apply { lightColor = BRAND }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    // ------------------------------------------------------------------ messages

    /** A message arrived while the chat was not on screen. Unread ones stack into one conversation card. */
    fun notifyMessage(from: String, text: String) {
        ensureMessageChannel()
        val messages = synchronized(recent) {
            recent.addLast(text to System.currentTimeMillis())
            while (recent.size > MAX_STACKED) recent.removeFirst()
            recent.toList()
        }
        val avatar = avatar(from)
        val sender = Person.Builder().setName(from).setIcon(IconCompat.createWithBitmap(avatar)).build()
        val me = Person.Builder().setName(context.getString(R.string.notif_you)).build()
        val style = NotificationCompat.MessagingStyle(me)
        messages.forEach { (body, time) -> style.addMessage(body, time, sender) }

        val open = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_CHAT, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, MESSAGE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_message)
            .setColor(BRAND)
            .setLargeIcon(avatar)
            .setContentTitle(from)
            .setContentText(
                if (messages.size > 1) context.getString(R.string.notif_new_messages, messages.size) else text
            )
            .setSubText(context.getString(R.string.app_name))
            .setNumber(messages.size)
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, MESSAGE_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notif_message)
                    .setColor(BRAND)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.notif_new_messages, messages.size))
                    .build()
            )
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(MESSAGE_NOTIFICATION_ID, notification) }
            .onFailure { Timber.w(it, "message notification failed") }
    }

    /** An unknown phone asks to connect: accept or decline right from the notification. */
    fun notifyRequest(request: pro.devapp.walkietalkiek.link.ConnectionRequest) {
        ensureMessageChannel()
        val name = request.name.ifBlank { request.address }
        val id = requestNotificationId(request.keyHex)
        fun action(action: String, code: Int) = PendingIntent.getService(
            context,
            code,
            Intent(context, LinkService::class.java).setAction(action).putExtra(LinkService.EXTRA_KEY, request.keyHex),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, MESSAGE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_mic)
            .setColor(BRAND)
            .setLargeIcon(avatar(name))
            .setContentTitle(context.getString(R.string.request_title, name))
            .setContentText(context.getString(R.string.request_body))
            .setSubText(request.fingerprint)
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.request_body_long, request.fingerprint)))
            .setContentIntent(open)
            .addAction(R.drawable.ic_notif_mic, context.getString(R.string.request_accept), action(LinkService.ACTION_ACCEPT_REQUEST, id * 2))
            .addAction(R.drawable.ic_notif_off, context.getString(R.string.request_decline), action(LinkService.ACTION_DECLINE_REQUEST, id * 2 + 1))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
            .onFailure { Timber.w(it, "request notification failed") }
    }

    /** Someone asks for a session: accept or decline right from the notification. */
    fun notifyIncomingCall(name: String) {
        ensureMessageChannel()
        fun action(action: String, code: Int) = PendingIntent.getService(
            context, code,
            Intent(context, LinkService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            context, CALL_NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, MESSAGE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_mic)
            .setColor(BRAND)
            .setLargeIcon(avatar(name))
            .setContentTitle(context.getString(R.string.ring_title, name))
            .setContentText(context.getString(R.string.ring_body))
            .setContentIntent(open)
            .addAction(R.drawable.ic_notif_mic, context.getString(R.string.ring_accept), action(LinkService.ACTION_ACCEPT_CALL, 9001))
            .addAction(R.drawable.ic_notif_off, context.getString(R.string.ring_decline), action(LinkService.ACTION_DECLINE_CALL, 9002))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(true) // the sound is the user's chosen request tone, played by the service
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(CALL_NOTIFICATION_ID, notification) }
            .onFailure { Timber.w(it, "call notification failed") }
    }

    fun cancelIncomingCall() = NotificationManagerCompat.from(context).cancel(CALL_NOTIFICATION_ID)

    fun cancelRequest(keyHex: String) = NotificationManagerCompat.from(context).cancel(requestNotificationId(keyHex))

    private fun requestNotificationId(keyHex: String) = REQUEST_ID_BASE + (keyHex.hashCode() and 0x3FF)

    fun cancelMessage() {
        synchronized(recent) { recent.clear() }
        NotificationManagerCompat.from(context).cancel(MESSAGE_NOTIFICATION_ID)
    }

    // ------------------------------------------------------------------ status

    private data class Look(
        @DrawableRes val icon: Int,
        val title: String,
        val text: String,
        val color: Int,
        val colorized: Boolean
    )

    fun build(state: LinkState, peer: SavedPeer?): Notification {
        val name = (state as? LinkState.Connected)?.peer?.displayName
            ?: peer?.name?.takeIf { it.isNotBlank() }
            ?: peer?.host
        val look = look(state, name)

        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val turnOff = PendingIntent.getService(
            context,
            1,
            Intent(context, LinkService::class.java).setAction(LinkService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(look.icon)
            .setColor(look.color)
            .setColorized(look.colorized)
            .setContentTitle(look.title)
            .setContentText(look.text)
            .setContentIntent(open)
            .addAction(R.drawable.ic_notif_mic, context.getString(R.string.notif_action_open), open)
            .addAction(R.drawable.ic_notif_off, context.getString(R.string.notif_action_off), turnOff)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (name != null) builder.setLargeIcon(avatar(name))
        if (encrypted) builder.setSubText(context.getString(R.string.notif_encrypted))
        return builder.build()
    }

    fun update(state: LinkState, peer: SavedPeer?) {
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, build(state, peer))
        }.onFailure { Timber.w(it, "notification update failed") }
    }

    private fun look(state: LinkState, name: String?): Look {
        val contact = name ?: context.getString(R.string.notif_no_contact)
        return when (state) {
            is LinkState.Connected -> when (state.floor) {
                is FloorState.Listening ->
                    Look(R.drawable.ic_notif_listen, contact, context.getString(R.string.notif_listening), LISTENING, true)
                is FloorState.Talking, is FloorState.Requesting ->
                    Look(R.drawable.ic_notif_mic, contact, context.getString(R.string.notif_talking), TALKING, true)
                else -> Look(
                    R.drawable.ic_notif_mic,
                    contact,
                    context.getString(R.string.notif_connected),
                    BRAND,
                    false
                )
            }
            is LinkState.Connecting ->
                Look(R.drawable.ic_notif_sync, contact, context.getString(R.string.notif_connecting), BRAND, false)
            is LinkState.Calling ->
                Look(R.drawable.ic_notif_sync, contact, context.getString(R.string.notif_calling), BRAND, false)
            is LinkState.Ringing ->
                Look(R.drawable.ic_notif_sync, contact, context.getString(R.string.notif_ringing), BRAND, false)
            is LinkState.Reconnecting ->
                Look(R.drawable.ic_notif_sync, contact, context.getString(R.string.notif_reconnecting), WARNING, false)
            is LinkState.Waiting ->
                Look(R.drawable.ic_notif_sync, contact, context.getString(R.string.notif_idle), BRAND, false)
            LinkState.Stopped ->
                Look(R.drawable.ic_notif_off, context.getString(R.string.app_name), context.getString(R.string.notif_offline), BRAND, false)
        }
    }

    // ------------------------------------------------------------------ avatar

    /** Round avatar with the contact's initial on a violet-to-pink gradient picked from the name. */
    private fun avatar(name: String): Bitmap = synchronized(avatarCache) {
        avatarCache.getOrPut(name) {
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val (start, end) = GRADIENTS[(name.hashCode() and Int.MAX_VALUE) % GRADIENTS.size]
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), start, end, Shader.TileMode.CLAMP)
            }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = size * 0.46f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val initial = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
            canvas.drawText(initial, size / 2f, size / 2f - (text.descent() + text.ascent()) / 2f, text)
            bitmap
        }
    }

    companion object {
        const val NOTIFICATION_ID = 233
        const val MESSAGE_NOTIFICATION_ID = 234
        private const val REQUEST_ID_BASE = 1000
        private const val CALL_NOTIFICATION_ID = 4711
        private const val MESSAGE_CHANNEL_ID = "messages"
        private const val CHANNEL_ID = "link"
        private const val MAX_STACKED = 6

        private const val BRAND = 0xFF7C3AED.toInt()
        private const val TALKING = 0xFFE11D48.toInt()
        private const val LISTENING = 0xFF0369A1.toInt()
        private const val WARNING = 0xFFB45309.toInt()

        private val GRADIENTS = listOf(
            0xFF8B5CF6.toInt() to 0xFFC084FC.toInt(),
            0xFF6366F1.toInt() to 0xFF8B5CF6.toInt(),
            0xFFEC4899.toInt() to 0xFF8B5CF6.toInt(),
            0xFF0EA5E9.toInt() to 0xFF6366F1.toInt(),
            0xFFF43F5E.toInt() to 0xFFF59E0B.toInt()
        )
    }
}
