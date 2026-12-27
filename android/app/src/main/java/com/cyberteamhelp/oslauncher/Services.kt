package com.cyberteamhelp.oslauncher

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import org.json.JSONObject

class NotifListener : NotificationListenerService() {
    private var mediaCallback: MediaController.Callback? = null
    private var watchedToken: android.media.session.MediaSession.Token? = null

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
        if (sbn != null) publishIsland(sbn)
        updateMedia()
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { refresh(); updateMedia() }
    override fun onListenerConnected() { refresh(); updateMedia() }

    private fun publishIsland(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
            val n = sbn.notification ?: return
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            val ex = n.extras
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
            val body = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                ?: ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                ?: ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""
            if (title.isEmpty() && body.isEmpty()) return
            val appLabel = try {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (e: Exception) { sbn.packageName }
            val progress = ex.getInt(Notification.EXTRA_PROGRESS, 0)
            val progressMax = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val indeterminate = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
            val chronometerBase = if (ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) {
                // Notification chronometer counts from post time (elapsed realtime based
                // when EXTRA_CHRONOMETER_COUNT_DOWN / when is set); approximate with when.
                if (n.`when` > 0) SystemClock.elapsedRealtime() +
                    (n.`when` - System.currentTimeMillis()) else 0L
            } else 0L
            IslandState.publish(IslandState.NotifEvent(
                pkg = sbn.packageName, appLabel = appLabel, title = title, body = body,
                category = n.category, pendingIntent = n.contentIntent,
                progress = progress, progressMax = progressMax,
                indeterminate = indeterminate, chronometerBase = chronometerBase,
                whenMs = n.`when`))
        } catch (e: Exception) { }
    }

    private fun updateMedia() {
        try {
            val msm = getSystemService(MediaSessionManager::class.java) ?: return
            val controllers = msm.getActiveSessions(
                ComponentName(this, NotifListener::class.java))
            val chosen = controllers.firstOrNull {
                it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
            } ?: controllers.firstOrNull()
            IslandState.media = chosen
            if (chosen != null && chosen.sessionToken != watchedToken) {
                watchedToken = chosen.sessionToken
                mediaCallback = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) {
                        IslandState.poke()
                    }
                    override fun onMetadataChanged(metadata: android.media.MediaMetadata?) {
                        IslandState.poke()
                    }
                }
                chosen.registerCallback(mediaCallback!!)
            }
            IslandState.poke()
        } catch (e: Exception) { }
    }

    private fun refresh() {
        try {
            val counts = HashMap<String, Int>()
            for (n in activeNotifications ?: emptyArray()) {
                if (n.isOngoing) continue
                counts[n.packageName] = (counts[n.packageName] ?: 0) + 1
            }
            val o = JSONObject()
            for ((k, v) in counts) o.put(k, v)
            Store.prefs(this).edit().putString("notif_counts", o.toString()).apply()
        } catch (e: Exception) { }
    }
}

class GestureService : AccessibilityService() {
    companion object {
        @Volatile var instance: GestureService? = null
        fun notifications(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) ?: false
        fun lock(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) ?: false
        fun recents(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_RECENTS) ?: false
    }
    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Optional fake-lock re-lock when another app comes to front.
        // Only the foreground package name is checked; no content is read.
        try {
            if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
            val pkg = event.packageName?.toString() ?: return
            if (pkg == packageName || pkg == "com.android.systemui") return
            if (FakeLockPrefs.onAppOpen(this) && !FakeLockPrefs.unlockedNow(this))
                FakeLockPrefs.show(this)
        } catch (e: Exception) { }
    }
    override fun onInterrupt() { }
}
