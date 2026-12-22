package app.lockart

import android.content.Context
import android.content.SharedPreferences

/** Settings, stored only on the phone. */
class Prefs(context: Context) {
    val store: SharedPreferences =
        context.applicationContext.getSharedPreferences("lockart", Context.MODE_PRIVATE)

    /** Cover width as a percentage of the screen width. */
    var coverSize: Int
        get() = store.getInt(COVER_SIZE, 78)
        set(value) = store.edit().putInt(COVER_SIZE, value).apply()

    /** Vertical centre of the cover as a percentage of the screen height. */
    var coverPosition: Int
        get() = store.getInt(COVER_POSITION, 57)
        set(value) = store.edit().putInt(COVER_POSITION, value).apply()

    /** Whether the full player opens over the lock screen. */
    var fullPlayer: Boolean
        get() = store.getBoolean(FULL_PLAYER, false)
        set(value) = store.edit().putBoolean(FULL_PLAYER, value).apply()

    /** Whether the system clock and accent colours follow the album. */
    var matchColours: Boolean
        get() = store.getBoolean(MATCH_COLOURS, false)
        set(value) = store.edit().putBoolean(MATCH_COLOURS, value).apply()

    /** Changes each time a new idle photo is saved, so the wallpaper reloads it. */
    var idleVersion: Long
        get() = store.getLong(IDLE_VERSION, 0L)
        set(value) = store.edit().putLong(IDLE_VERSION, value).apply()

    companion object {
        const val COVER_SIZE = "cover_size"
        const val COVER_POSITION = "cover_position"
        const val FULL_PLAYER = "full_player"
        const val MATCH_COLOURS = "match_colours"
        const val IDLE_VERSION = "idle_version"
    }
}
