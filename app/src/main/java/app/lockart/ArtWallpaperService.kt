package app.lockart

import android.app.KeyguardManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/** Paints the album cover onto the real lock screen, behind the system clock and media controls. */
class ArtWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = ArtEngine()

    private inner class ArtEngine : Engine(), PlaybackHub.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener {

        private val prefs = Prefs(this@ArtWallpaperService)
        private val scene = WallpaperScene()
        private val fader = ArtFader { drawFrame() }
        private val keyguard = getSystemService(KeyguardManager::class.java)
        private var width = 0
        private var height = 0
        private var shown = false
        private var goingAway = false

        private val lockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                goingAway = intent.action == Intent.ACTION_USER_PRESENT
                refresh(animate = shown)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            scene.idle = IdleImage.load(this@ArtWallpaperService)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            registerReceiver(lockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            prefs.store.registerOnSharedPreferenceChangeListener(this)
            PlaybackHub.addListener(this)
        }

        override fun onDestroy() {
            PlaybackHub.removeListener(this)
            prefs.store.unregisterOnSharedPreferenceChangeListener(this)
            unregisterReceiver(lockReceiver)
            shown = false
            fader.settle()
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            width = w
            height = h
            drawFrame()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            drawFrame(force = true)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            shown = false
            fader.settle()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            shown = visible
            if (visible) {
                refresh(animate = false)
                drawFrame()
            } else {
                fader.settle()
            }
        }

        /** The system announces an unlock slightly early, so the cover can fade out with it. */
        override fun onCommand(
            action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean
        ): Bundle? {
            if (action == "android.wallpaper.keyguardgoingaway") {
                goingAway = true
                refresh(animate = true)
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun onPlaybackChanged() = refresh(animate = shown)

        override fun onSharedPreferenceChanged(store: SharedPreferences?, key: String?) {
            when (key) {
                Prefs.IDLE_VERSION -> {
                    scene.idle = IdleImage.load(this@ArtWallpaperService)
                    notifyColorsChanged()
                }
                Prefs.MATCH_COLOURS -> notifyColorsChanged()
            }
            drawFrame()
        }

        override fun onComputeColors(): WallpaperColors {
            val art = PlaybackHub.artwork
            if (prefs.matchColours && art != null) return WallpaperColors.fromBitmap(art.cover)
            scene.idle?.let { return WallpaperColors.fromBitmap(it) }
            return WallpaperColors(Color.valueOf(0xFF2B2438.toInt()), null, null)
        }

        private fun refresh(animate: Boolean) {
            val before = fader.current?.key
            fader.show(artworkToShow(), animate)
            if (prefs.matchColours && fader.current != null && fader.current?.key != before) {
                notifyColorsChanged()
            }
        }

        private fun artworkToShow(): Artwork? {
            val playing = if (PlaybackHub.shouldShow) PlaybackHub.artwork else null
            if (isPreview) return playing ?: Artwork.demo
            return if (onLockScreen()) playing else null
        }

        /** The home screen keeps the normal photo; only the lock screen shows the cover. */
        private fun onLockScreen(): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                wallpaperFlags == WallpaperManager.FLAG_LOCK
            ) return true
            return !goingAway && (keyguard.isKeyguardLocked || !shown)
        }

        private fun drawFrame(force: Boolean = false) {
            if ((!shown && !force) || width == 0 || height == 0) return
            val holder = surfaceHolder
            if (!holder.surface.isValid) return
            val canvas = try {
                holder.lockHardwareCanvas()
            } catch (e: IllegalStateException) {
                null
            } ?: return
            try {
                scene.draw(
                    canvas, width.toFloat(), height.toFloat(),
                    fader, prefs.coverSize, prefs.coverPosition
                )
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }
    }
}
