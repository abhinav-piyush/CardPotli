package cardpotli.app

import android.content.SharedPreferences
import androidx.core.content.edit

enum class AppTheme { MINT, INDIGO, CORAL, TEAL }

enum class Appearance { SYSTEM, LIGHT, DARK }

/** How the app looks. It is saved outside the vault, because the lock screen needs it, and says nothing about the cards. */
data class Look(val theme: AppTheme = AppTheme.MINT, val appearance: Appearance = Appearance.SYSTEM, val carousel: Boolean = false) {
    fun save(preferences: SharedPreferences) = preferences.edit {
        putString("theme", theme.name)
        putString("appearance", appearance.name)
        putBoolean("carousel", carousel)
    }

    companion object {
        fun read(preferences: SharedPreferences) = Look(
            theme = AppTheme.entries.firstOrNull { it.name == preferences.getString("theme", null) } ?: AppTheme.MINT,
            appearance = Appearance.entries.firstOrNull { it.name == preferences.getString("appearance", null) } ?: Appearance.SYSTEM,
            carousel = preferences.getBoolean("carousel", false),
        )
    }
}
