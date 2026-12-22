package app.lockart

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextClock
import android.widget.TextView

/**
 * The full iPhone-style player. It sits on top of the real lock screen and never unlocks anything
 * itself: leaving it always lands on the system's own lock screen or fingerprint/PIN prompt.
 */
class PlayerActivity : Activity(), PlaybackHub.Listener {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var keyguard: KeyguardManager
    private lateinit var audio: AudioManager
    private lateinit var camera: CameraManager

    private lateinit var backdrop: BackdropView
    private lateinit var cover: CoverView
    private lateinit var date: TextClock
    private lateinit var clock: TextClock
    private lateinit var card: View
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var elapsed: TextView
    private lateinit var remaining: TextView
    private lateinit var seek: SeekBar
    private lateinit var previous: ImageButton
    private lateinit var playPause: ImageButton
    private lateinit var next: ImageButton
    private lateinit var headphones: View
    private lateinit var notifications: TextView
    private lateinit var torch: ImageButton

    private lateinit var gestures: GestureDetector
    private var dragging = false
    private var started = false
    private var torchId: String? = null
    private var torchOn = false

    private val isPreview: Boolean get() = intent.getBooleanExtra(EXTRA_PREVIEW, false)

    private val tick = object : Runnable {
        override fun run() {
            showProgress()
            if (PlaybackHub.isPlaying) main.postDelayed(this, 500)
        }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!isPreview) finish()
        }
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != torchId) return
            torchOn = enabled
            torch.isActivated = enabled
            torch.imageTintList = ColorStateList.valueOf(if (enabled) Color.BLACK else Color.WHITE)
        }
    }

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = showOutput()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = showOutput()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isOpen = true
        setShowWhenLocked(true)
        window.setDecorFitsSystemWindows(false)
        setContentView(R.layout.activity_player)

        keyguard = getSystemService(KeyguardManager::class.java)
        audio = getSystemService(AudioManager::class.java)
        camera = getSystemService(CameraManager::class.java)
        bindViews()

        registerReceiver(
            unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED
        )
        PlaybackHub.addListener(this)
        torchId = findTorch()
        torch.visibility = if (torchId == null) View.INVISIBLE else View.VISIBLE
        camera.registerTorchCallback(torchCallback, main)
        audio.registerAudioDeviceCallback(audioCallback, main)
        render(animate = false)
    }

    override fun onStart() {
        super.onStart()
        // If the phone woke before it actually locked, do not cover whatever was on screen.
        if (!isPreview && !keyguard.isKeyguardLocked) {
            finish()
            return
        }
        started = true
        render(animate = false)
    }

    override fun onStop() {
        started = false
        main.removeCallbacks(tick)
        super.onStop()
    }

    override fun onDestroy() {
        isOpen = false
        PlaybackHub.removeListener(this)
        audio.unregisterAudioDeviceCallback(audioCallback)
        camera.unregisterTorchCallback(torchCallback)
        unregisterReceiver(unlockReceiver)
        super.onDestroy()
    }

    override fun onPlaybackChanged() {
        if (!isPreview && !PlaybackHub.shouldShow) finish() else render(animate = started)
    }

    /** Swipe up unlocks, swipe down returns to the normal lock screen. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // A recognised swipe cancels the touch, so it cannot also count as a tap on the cover.
        if (!dragging && gestures.onTouchEvent(event)) event.action = MotionEvent.ACTION_CANCEL
        return super.dispatchTouchEvent(event)
    }

    private fun bindViews() {
        backdrop = findViewById(R.id.backdrop)
        cover = findViewById(R.id.cover)
        date = findViewById(R.id.date)
        clock = findViewById(R.id.clock)
        card = findViewById(R.id.card)
        title = findViewById(R.id.title)
        subtitle = findViewById(R.id.subtitle)
        elapsed = findViewById(R.id.elapsed)
        remaining = findViewById(R.id.remaining)
        seek = findViewById(R.id.seek)
        previous = findViewById(R.id.previous)
        playPause = findViewById(R.id.play_pause)
        next = findViewById(R.id.next)
        headphones = findViewById(R.id.headphones)
        notifications = findViewById(R.id.notifications)
        torch = findViewById(R.id.torch)

        title.isSelected = true // starts the marquee for long titles

        findViewById<View>(R.id.content).setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        previous.setOnClickListener { PlaybackHub.previous() }
        playPause.setOnClickListener { PlaybackHub.togglePlay() }
        next.setOnClickListener { PlaybackHub.next() }
        cover.setOnClickListener { unlockThen { openSpotify() } }
        notifications.setOnClickListener { finish() }
        torch.setOnClickListener { toggleTorch() }
        findViewById<View>(R.id.camera).setOnClickListener { openCamera() }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) showTimes(progress.toLong())
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                dragging = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                PlaybackHub.seekTo(bar.progress.toLong())
            }
        })

        val flingDistance = 90 * resources.displayMetrics.density
        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float
            ): Boolean {
                val start = e1 ?: return false
                val dx = e2.rawX - start.rawX
                val dy = e2.rawY - start.rawY
                if (Math.abs(dy) < flingDistance || Math.abs(dy) < Math.abs(dx) * 1.5f) return false
                if (dy < 0) unlockThen { } else finish()
                return true
            }
        })
    }

    private fun render(animate: Boolean) {
        val track = PlaybackHub.track
        val art = PlaybackHub.artwork ?: if (isPreview) Artwork.demo else null
        backdrop.show(art, animate)
        cover.show(art, animate)

        val light = art?.lightTint ?: Color.WHITE
        date.setTextColor(light)
        clock.setTextColor(light)
        card.backgroundTintList = ColorStateList.valueOf(art?.cardTint ?: 0xA8201A2B.toInt())

        // Setting identical text would restart the marquee.
        setTextIfChanged(title, track?.title ?: getString(R.string.nothing_playing))
        setTextIfChanged(
            subtitle,
            listOf(track?.artist.orEmpty(), track?.album.orEmpty())
                .filter { it.isNotEmpty() }
                .joinToString(" \u2014 ")
        )

        val playing = PlaybackHub.isPlaying
        playPause.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        playPause.contentDescription = getString(if (playing) R.string.pause else R.string.play)
        setEnabled(playPause, track != null)
        setEnabled(previous, PlaybackHub.canSkipPrevious)
        setEnabled(next, PlaybackHub.canSkipNext)
        seek.isEnabled = PlaybackHub.canSeek && (track?.durationMs ?: 0L) > 0

        val count = PlaybackHub.notificationCount
        notifications.text = resources.getQuantityString(R.plurals.notifications, count, count)
        notifications.visibility = if (count > 0) View.VISIBLE else View.INVISIBLE
        showOutput()

        main.removeCallbacks(tick)
        if (started) tick.run() else showProgress()
    }

    private fun showProgress() {
        if (dragging) return
        val position = PlaybackHub.positionMs
        val duration = PlaybackHub.track?.durationMs ?: 0L
        seek.max = duration.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        seek.progress = position.coerceIn(0L, seek.max.toLong()).toInt()
        showTimes(position)
    }

    private fun showTimes(position: Long) {
        val duration = PlaybackHub.track?.durationMs ?: 0L
        elapsed.text = formatTime(position)
        remaining.text =
            if (duration > 0) "\u2212" + formatTime(maxOf(0L, duration - position)) else ""
    }

    private fun formatTime(ms: Long): String {
        val total = ms / 1000
        val hours = total / 3600
        val minutes = total / 60 % 60
        val seconds = (total % 60).toString().padStart(2, '0')
        return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$seconds"
        else "$minutes:$seconds"
    }

    private fun setTextIfChanged(view: TextView, value: String) {
        if (view.text.toString() != value) view.text = value
    }

    private fun setEnabled(button: View, enabled: Boolean) {
        button.isEnabled = enabled
        button.alpha = if (enabled) 1f else 0.35f
    }

    /** The headphone icon only appears while sound goes to headphones or earbuds. */
    private fun showOutput() {
        val connected = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .any { it.type in HEADPHONE_TYPES }
        headphones.visibility = if (connected) View.VISIBLE else View.INVISIBLE
    }

    /** Runs [action] only after the person has passed the system's own unlock prompt. */
    private fun unlockThen(action: () -> Unit) {
        if (!keyguard.isKeyguardLocked) {
            action()
            finish()
            return
        }
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                action()
                finish()
            }
        })
    }

    private fun openSpotify() {
        packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)?.let { startActivity(it) }
    }

    private fun openCamera() {
        // The "secure" camera hides existing photos until the phone is unlocked.
        val action =
            if (keyguard.isKeyguardLocked) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
            else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        try {
            startActivity(Intent(action))
        } catch (e: ActivityNotFoundException) {
            findViewById<View>(R.id.camera).visibility = View.INVISIBLE
        }
    }

    private fun findTorch(): String? = try {
        camera.cameraIdList.firstOrNull {
            camera.getCameraCharacteristics(it)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (e: CameraAccessException) {
        null
    }

    private fun toggleTorch() {
        val id = torchId ?: return
        try {
            camera.setTorchMode(id, !torchOn)
        } catch (e: CameraAccessException) {
            // Another app is using the camera; the button keeps showing the real state.
        }
    }

    companion object {
        const val EXTRA_PREVIEW = "preview"

        /** Read by the listener service so it does not open the player twice. */
        var isOpen = false
            private set

        private val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET
        )
    }
}
