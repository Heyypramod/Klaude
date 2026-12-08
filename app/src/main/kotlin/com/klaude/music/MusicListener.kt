package com.klaude.music

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import com.klaude.security.SafeLog
import com.klaude.widget.UsageWidget
import com.mochi.engine.Playback

/**
 * Music detection through Android's media-session API (spec §15). Android only shares active media
 * sessions with an app the user has enabled as a notification listener, so that is the opt-in.
 * Only the playing / not-playing state is read: no track names, no notification contents, and no
 * microphone. Nothing is stored except one boolean and its time.
 */
class MusicListener : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())
    private val controllers = mutableListOf<MediaController>()
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = recompute()
        override fun onMetadataChanged(metadata: MediaMetadata?) = Unit
        override fun onSessionDestroyed() = recompute()
    }
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> watch(list.orEmpty()) }

    override fun onListenerConnected() {
        val manager = getSystemService(MediaSessionManager::class.java) ?: return
        try {
            val me = ComponentName(this, MusicListener::class.java)
            manager.addOnActiveSessionsChangedListener(sessionsChanged, me, main)
            watch(manager.getActiveSessions(me))
        } catch (e: SecurityException) {
            SafeLog.warn("Media sessions unavailable", e)
        }
    }

    override fun onListenerDisconnected() {
        runCatching { getSystemService(MediaSessionManager::class.java)?.removeOnActiveSessionsChangedListener(sessionsChanged) }
        watch(emptyList())
        MusicState.set(this, false)
    }

    private fun watch(list: List<MediaController>) {
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers.clear()
        list.forEach { it.registerCallback(callback, main); controllers += it }
        recompute()
    }

    private fun recompute() {
        val playing = controllers.any { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        if (MusicState.set(this, playing)) UsageWidget.refreshAsync(applicationContext)
    }
}

/** The last playback state MusicListener saw. UNKNOWN when the user has not enabled it. */
internal object MusicState {
    private const val FILE = "klaude_music"

    /** False in Klaude Lite, which is built without the notification-access service. */
    fun available(context: Context): Boolean = runCatching {
        context.packageManager.getServiceInfo(ComponentName(context, MusicListener::class.java), 0); true
    }.getOrDefault(false)

    fun enabled(context: Context): Boolean {
        if (!available(context)) return false
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(context, MusicListener::class.java)
        return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun playback(context: Context): Playback {
        if (!enabled(context)) return Playback.UNKNOWN
        return if (context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("playing", false)) Playback.PLAYING
            else Playback.STOPPED
    }

    /** Returns true if the state changed. */
    fun set(context: Context, playing: Boolean): Boolean {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (p.getBoolean("playing", false) == playing && p.contains("playing")) return false
        p.edit().putBoolean("playing", playing).putLong("at", System.currentTimeMillis()).apply()
        return true
    }

    fun clear(context: Context) { context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply() }
}
