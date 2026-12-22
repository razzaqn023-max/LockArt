package app.lockart

import android.app.KeyguardManager
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Android only lets an app see another app's media session if it has notification access, so this
 * service exists to hold that access. It never reads notification text; it only counts them.
 */
class SpotifyListenerService : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private var connected = false

    private val openPlayer = Runnable { openPlayerIfNeeded() }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            main.removeCallbacks(openPlayer)
            when (intent.action) {
                // Opening it while the screen is off means it is already there on wake.
                Intent.ACTION_SCREEN_OFF -> main.postDelayed(openPlayer, 500)
                Intent.ACTION_SCREEN_ON -> openPlayerIfNeeded()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
    }

    override fun onDestroy() {
        main.removeCallbacks(openPlayer)
        unregisterReceiver(screenReceiver)
        PlaybackHub.disconnect()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        connected = true
        PlaybackHub.connect(this, ComponentName(this, SpotifyListenerService::class.java))
        updateCount()
    }

    override fun onListenerDisconnected() {
        connected = false
        PlaybackHub.disconnect()
        requestRebind(ComponentName(this, SpotifyListenerService::class.java))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = updateCount()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = updateCount()

    private fun updateCount() {
        if (!connected) return
        val active = try {
            activeNotifications ?: return
        } catch (e: SecurityException) {
            return
        }
        PlaybackHub.setNotificationCount(active.count {
            it.isClearable &&
                it.packageName != SPOTIFY_PACKAGE &&
                (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        })
    }

    private fun openPlayerIfNeeded() {
        if (!prefs.fullPlayer || PlayerActivity.isOpen) return
        if (!PlaybackHub.isPlaying || PlaybackHub.track == null) return
        if (!Settings.canDrawOverlays(this)) return
        if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }
}
