package echo.music.iad1tya.constants

import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * Which of the five added "✦" Nothing themes is active.
 *
 * NONE (also used when the key is missing or holds an unknown value) means the original Nothing
 * dark/light behaviour, so every existing user keeps exactly what they have today.
 */
val NothingVariantKey = stringPreferencesKey("nothing_variant")

enum class NothingVariant(val isDark: Boolean) {
  NONE(true),
  BLACK(true),
  WHITE(false),
  AMOLED(true),
  RED(true),
  MINIMAL(false);

  companion object {
    fun fromName(name: String?): NothingVariant = entries.find { it.name == name } ?: NONE
  }
}
