package pk.org.x.stickerport.data.local

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import pk.org.x.stickerport.engine.StickerQuality

/**
 * Persists user workflow preferences and update check metadata.
 */
class AppPreferences(context: Context) {

    companion object {
        const val PREFS_NAME = "stickerport_prefs"

        /** The app's name, as packs' author when none is set; matches app_name. */
        const val APP_AUTHOR = "StickerPort"
        private const val KEY_DEFAULT_AUTHOR = "default_author"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_PREFER_UNEXPORTED = "prefer_unexported_selection"
        private const val KEY_DEFAULT_FIRST_30 = "default_convert_first_30"
        private const val KEY_UPDATE_LAST_CHECK = "update_last_check_ms"
        private const val KEY_UPDATE_ETAG = "update_etag"
        private const val KEY_UPDATE_CACHED_JSON = "update_cached_json"
        private const val KEY_UPDATE_SKIPPED = "update_skipped_version"
        private const val KEY_QUALITY = "sticker_quality"
        private const val KEY_UPDATE_NOTIFICATIONS = "update_notifications"
        private const val KEY_OCCASION_REMINDERS = "occasion_reminders"
        private const val KEY_LAST_REMINDER = "occasion_last_reminder"
        private const val KEY_UPDATE_NOTIFIED = "update_notified_version"
        private const val KEY_UPDATE_SHEET_SHOWN = "update_sheet_shown_version"
        private const val KEY_LAST_SEEN_VERSION = "last_seen_version_code"
        private const val KEY_TELEGRAM_PACKS = "telegram_packs"
        private const val KEY_TELEGRAM_CODE = "telegram_link_code"
        private const val PREFIX_SKIPPED_STICKERS = "skipped_stickers_"

        const val THEME_SYSTEM = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        const val THEME_LIGHT = AppCompatDelegate.MODE_NIGHT_NO
        const val THEME_DARK = AppCompatDelegate.MODE_NIGHT_YES
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var defaultAuthor: String
        get() = prefs.getString(KEY_DEFAULT_AUTHOR, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_DEFAULT_AUTHOR, value.trim()) }

    /** The author new packs start with: the one set in Settings, else the app's name. Editable per pack. */
    val packAuthor: String
        get() = defaultAuthor.ifBlank { APP_AUTHOR }

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM)
        set(value) {
            prefs.edit { putInt(KEY_THEME_MODE, value) }
            AppCompatDelegate.setDefaultNightMode(value)
        }

    var preferUnexportedSelection: Boolean
        get() = prefs.getBoolean(KEY_PREFER_UNEXPORTED, true)
        set(value) = prefs.edit { putBoolean(KEY_PREFER_UNEXPORTED, value) }

    var defaultConvertFirst30: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_FIRST_30, false)
        set(value) = prefs.edit { putBoolean(KEY_DEFAULT_FIRST_30, value) }

    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_CHECK, 0L)
        set(value) = prefs.edit { putLong(KEY_UPDATE_LAST_CHECK, value) }

    var updateEtag: String?
        get() = prefs.getString(KEY_UPDATE_ETAG, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_ETAG, value) }

    var cachedReleaseJson: String?
        get() = prefs.getString(KEY_UPDATE_CACHED_JSON, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_CACHED_JSON, value) }

    var skippedUpdateVersion: String?
        get() = prefs.getString(KEY_UPDATE_SKIPPED, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_SKIPPED, value) }

    /** Whether a notification tells about a new version found by the background check. */
    var updateNotifications: Boolean
        get() = prefs.getBoolean(KEY_UPDATE_NOTIFICATIONS, true)
        set(value) = prefs.edit { putBoolean(KEY_UPDATE_NOTIFICATIONS, value) }

    /** Whether a notification comes before Jumma, Eid, Ramadan, 23 March and 14 August. Off until turned on. */
    var occasionReminders: Boolean
        get() = prefs.getBoolean(KEY_OCCASION_REMINDERS, false)
        set(value) = prefs.edit { putBoolean(KEY_OCCASION_REMINDERS, value) }

    /** The last reminder shown, as "date:reminder", so each one shows once. */
    var lastReminder: String?
        get() = prefs.getString(KEY_LAST_REMINDER, null)
        set(value) = prefs.edit { putString(KEY_LAST_REMINDER, value) }

    /** The version a notification was last shown for, so each version notifies once. */
    var notifiedUpdateVersion: String?
        get() = prefs.getString(KEY_UPDATE_NOTIFIED, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_NOTIFIED, value) }

    /** The version whose update sheet already opened at app start; after that the Home card and Settings dot remain. */
    var updateSheetShownVersion: String?
        get() = prefs.getString(KEY_UPDATE_SHEET_SHOWN, null)
        set(value) = prefs.edit { putString(KEY_UPDATE_SHEET_SHOWN, value) }

    /** The app version whose "what's new" was shown (or that was installed fresh); 0 before that existed. */
    var lastSeenVersionCode: Int
        get() = prefs.getInt(KEY_LAST_SEEN_VERSION, 0)
        set(value) = prefs.edit { putInt(KEY_LAST_SEEN_VERSION, value) }

    /** The code from StickerPort's Telegram bot that links the user's Telegram account; null until linked. */
    var telegramLinkCode: String?
        get() = prefs.getString(KEY_TELEGRAM_CODE, null)
        set(value) = prefs.edit { putString(KEY_TELEGRAM_CODE, value) }

    /** The Telegram packs made from saved packs, as JSON: which pack each became and which stickers went. */
    var telegramPacksJson: String?
        get() = prefs.getString(KEY_TELEGRAM_PACKS, null)
        set(value) = prefs.edit { putString(KEY_TELEGRAM_PACKS, value) }

    /** How new stickers are encoded: smaller files or sharper pictures. */
    var stickerQuality: StickerQuality
        get() = StickerQuality.entries.firstOrNull { it.name == prefs.getString(KEY_QUALITY, null) } ?: StickerQuality.BEST
        set(value) = prefs.edit { putString(KEY_QUALITY, value.name) }

    /**
     * Telegram stickers (by file name, which is Telegram's file id) that were removed, moved or replaced
     * in [packId], so checking Telegram for new stickers does not bring them back.
     */
    fun skippedStickers(packId: String): Set<String> = prefs.getStringSet(PREFIX_SKIPPED_STICKERS + packId, null).orEmpty()

    fun skipStickers(packId: String, names: Collection<String>) {
        if (names.isEmpty()) return
        prefs.edit { putStringSet(PREFIX_SKIPPED_STICKERS + packId, skippedStickers(packId) + names) }
    }

    fun forgetSkippedStickers(packId: String) = prefs.edit { remove(PREFIX_SKIPPED_STICKERS + packId) }

    fun applyTheme() {
        AppCompatDelegate.setDefaultNightMode(themeMode)
    }
}
