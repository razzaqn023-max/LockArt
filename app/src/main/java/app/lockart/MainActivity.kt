package app.lockart

import android.app.Activity
import android.app.NotificationManager
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.concurrent.Executors

/** Setup screen: grants, wallpaper, and the few settings the app has. */
class MainActivity : Activity(), PlaybackHub.Listener {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var accessButton: Button
    private lateinit var preview: WallpaperPreviewView
    private lateinit var fullPlayer: Switch
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.setDecorFitsSystemWindows(false)
        setContentView(R.layout.activity_main)

        findViewById<View>(R.id.scroll).setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        status = findViewById(R.id.status)
        accessButton = findViewById(R.id.access_button)
        preview = findViewById(R.id.preview)
        fullPlayer = findViewById(R.id.full_player)

        accessButton.setOnClickListener { openAccessSettings() }
        findViewById<View>(R.id.app_info_button).setOnClickListener { openAppInfo() }
        findViewById<View>(R.id.wallpaper_button).setOnClickListener { chooseWallpaper() }
        findViewById<View>(R.id.idle_button).setOnClickListener { pickIdlePhoto() }
        findViewById<View>(R.id.preview_button).setOnClickListener {
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .putExtra(PlayerActivity.EXTRA_PREVIEW, true)
            )
        }

        bindSlider(R.id.size_slider, 50, 94, prefs.coverSize) { prefs.coverSize = it }
        bindSlider(R.id.position_slider, 35, 75, prefs.coverPosition) { prefs.coverPosition = it }

        val match = findViewById<Switch>(R.id.match_colours)
        match.isChecked = prefs.matchColours
        match.setOnCheckedChangeListener { _, on -> prefs.matchColours = on }

        fullPlayer.setOnClickListener {
            val on = fullPlayer.isChecked
            prefs.fullPlayer = on
            if (on && !Settings.canDrawOverlays(this)) {
                launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri()))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        PlaybackHub.addListener(this)
    }

    override fun onResume() {
        super.onResume()
        // Coming back without granting the overlay permission leaves the switch off.
        if (!Settings.canDrawOverlays(this)) prefs.fullPlayer = false
        fullPlayer.isChecked = prefs.fullPlayer
        refresh()
    }

    override fun onStop() {
        PlaybackHub.removeListener(this)
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    override fun onPlaybackChanged() = refresh()

    private fun refresh() {
        val granted = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(listenerComponent())
        val track = PlaybackHub.track
        status.text = when {
            !granted -> getString(R.string.status_no_access)
            track == null -> getString(R.string.status_waiting)
            else -> getString(R.string.status_track, track.title, track.artist)
        }
        accessButton.setText(if (granted) R.string.access_manage else R.string.access_grant)
        updatePreview()
    }

    private fun updatePreview() {
        preview.update(
            PlaybackHub.artwork ?: Artwork.demo, prefs.coverSize, prefs.coverPosition
        )
    }

    private fun bindSlider(id: Int, min: Int, max: Int, value: Int, save: (Int) -> Unit) {
        val slider = findViewById<SeekBar>(id)
        slider.min = min
        slider.max = max
        slider.progress = value
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                save(progress)
                updatePreview()
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }

    private fun listenerComponent() = ComponentName(this, SpotifyListenerService::class.java)

    private fun packageUri(): Uri = Uri.fromParts("package", packageName, null)

    private fun openAccessSettings() {
        launch(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                listenerComponent().flattenToString()
            )
        )
    }

    private fun openAppInfo() {
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()))
    }

    private fun chooseWallpaper() {
        launch(
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this, ArtWallpaperService::class.java)
            )
        )
    }

    private fun launch(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.cannot_open)
        }
    }

    @Suppress("DEPRECATION") // The replacement needs an extra library.
    private fun pickIdlePhoto() {
        val intent = Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
        try {
            startActivityForResult(intent, PICK_PHOTO)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.cannot_open)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PICK_PHOTO || resultCode != RESULT_OK || uri == null) return
        val app = applicationContext
        worker.execute {
            val message = try {
                IdleImage.save(app, uri)
                Prefs(app).idleVersion = System.currentTimeMillis()
                R.string.idle_saved
            } catch (e: IOException) {
                R.string.idle_failed
            }
            main.post { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun toast(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val PICK_PHOTO = 1
    }
}
