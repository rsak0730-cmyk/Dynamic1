package com.example.dynamicisland

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper
import androidx.palette.graphics.Palette

class MediaSessionMonitor(
    private val context: Context,
    private val listener: (IslandEvent?) -> Unit
) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val component = ComponentName(context, NotificationMonitorService::class.java)
    private val callbacks = mutableMapOf<String, Pair<MediaController, MediaController.Callback>>()
    private var lastPackage: String? = null
    private var running = false

    fun start() {
        if (running) return
        running = true
        refresh()
        handler.post(refreshRunnable)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(refreshRunnable)
        callbacks.values.forEach { (controller, callback) ->
            try { controller.unregisterCallback(callback) } catch (_: Exception) { }
        }
        callbacks.clear()
        lastPackage = null
    }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    private fun refresh() {
        val sessions = try {
            manager.getActiveSessions(component)
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: IllegalStateException) {
            emptyList()
        }

        val activePackages = sessions.map { it.packageName }.toSet()
        val stale = callbacks.keys.filter { it !in activePackages }
        stale.forEach { key ->
            callbacks.remove(key)?.let { (controller, callback) ->
                try { controller.unregisterCallback(callback) } catch (_: Exception) { }
            }
        }

        val playing = sessions.firstOrNull {
            it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING ||
                it.playbackState?.state == android.media.session.PlaybackState.STATE_BUFFERING
        }

        if (playing == null) {
            if (lastPackage != null) {
                lastPackage = null
                listener(null)
            }
            return
        }

        val pkg = playing.packageName
        if (callbacks[pkg]?.first?.sessionToken != playing.sessionToken) {
            callbacks.remove(pkg)?.let { (oldController, oldCallback) ->
                try { oldController.unregisterCallback(oldCallback) } catch (_: Exception) { }
            }
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = emit(playing)
                override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) = refresh()
            }
            callbacks[pkg] = playing to callback
            try { playing.registerCallback(callback, handler) } catch (_: Exception) { }
        }
        emit(playing)
    }

    private fun emit(controller: MediaController) {
        val metadata = controller.metadata
        val art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            .ifBlank { "Now Playing" }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(1L) ?: 1L
        val position = controller.playbackState?.position?.coerceAtLeast(0L) ?: 0L
        val accent = dominantColor(art)

        listener(
            IslandEvent(
                mode = IslandMode.MEDIA,
                title = title,
                subtitle = artist,
                progress = (position.toFloat() / duration).coerceIn(0f, 1f),
                accent = accent,
                icon = art,
                sourcePackage = controller.packageName,
                mediaController = controller,
                isPlaying = controller.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
            )
        )
        lastPackage = controller.packageName
    }

    private fun dominantColor(bitmap: Bitmap?): Int {
        if (bitmap == null) return 0xFFFFFFFF.toInt()
        return try {
            val palette = Palette.from(bitmap).generate()
            palette.getVibrantColor(palette.getDominantColor(0xFFFFFFFF.toInt()))
        } catch (_: RuntimeException) {
            0xFFFFFFFF.toInt()
        }
    }
}
