package com.chatify.accessible.data

import android.content.Context
import android.content.SharedPreferences

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("accessible_messenger_prefs", Context.MODE_PRIVATE)

    var savedUsername: String
        get() = prefs.getString(KEY_USERNAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USERNAME, value).apply()

    var savedPassword: String
        get() = prefs.getString(KEY_PASSWORD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PASSWORD, value).apply()

    var rememberMe: Boolean
        get() = prefs.getBoolean(KEY_REMEMBER, true)
        set(value) = prefs.edit().putBoolean(KEY_REMEMBER, value).apply()

    var isSessionActive: Boolean
        get() = prefs.getBoolean(KEY_SESSION_ACTIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_SESSION_ACTIVE, value).apply()

    var notifySoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_SOUND, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFY_SOUND, value).apply()

    var notifyVibrateEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_VIBRATE, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFY_VIBRATE, value).apply()

    var notifyPublicLobbyEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_PUBLIC, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFY_PUBLIC, value).apply()

    var lastNotifiedUpdateCode: Int
        get() = prefs.getInt(KEY_LAST_UPDATE_CODE, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_UPDATE_CODE, value).apply()

    fun saveCredentials(username: String, password: String, remember: Boolean) {
        if (remember) {
            prefs.edit()
                .putString(KEY_USERNAME, username)
                .putString(KEY_PASSWORD, password)
                .putBoolean(KEY_REMEMBER, true)
                .putBoolean(KEY_SESSION_ACTIVE, true)
                .apply()
        } else {
            clearCredentials()
        }
    }

    fun clearCredentials() {
        prefs.edit()
            .remove(KEY_USERNAME)
            .remove(KEY_PASSWORD)
            .putBoolean(KEY_REMEMBER, false)
            .putBoolean(KEY_SESSION_ACTIVE, false)
            .apply()
    }

    fun getContacts(): Set<String> {
        return prefs.getStringSet(KEY_CONTACTS, emptySet())?.toSet() ?: emptySet()
    }

    fun addContact(username: String) {
        val clean = username.trim()
        if (clean.isEmpty()) return
        val updated = getContacts().toMutableSet()
        updated.add(clean)
        prefs.edit().putStringSet(KEY_CONTACTS, updated).apply()
    }

    companion object {
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_REMEMBER = "remember_me"
        private const val KEY_CONTACTS = "contacts"
        private const val KEY_NOTIFY_SOUND = "notify_sound"
        private const val KEY_NOTIFY_VIBRATE = "notify_vibrate"
        private const val KEY_NOTIFY_PUBLIC = "notify_public"
        private const val KEY_LAST_UPDATE_CODE = "last_notified_update_code"
        private const val KEY_SESSION_ACTIVE = "is_session_active"
    }
}
