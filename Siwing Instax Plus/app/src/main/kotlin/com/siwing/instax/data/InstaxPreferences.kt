package com.siwing.instax.data

import android.content.Context
import android.content.SharedPreferences

enum class InstaxFormat(val storageKey: String) {
    /** Classic portrait Instax Mini (3:4 image, 54x86mm card) */
    MINI("mini"),

    /** Classic square Instax SQUARE (1:1 image, 72x86mm card) */
    SQUARE("square"),

    /** Wide landscape Instax Wide (16:10 image, 108x86mm card) */
    WIDE("wide");

    companion object {
        fun fromStorageKey(key: String?): InstaxFormat {
            return entries.firstOrNull { it.storageKey == key } ?: MINI
        }
    }
}

enum class InstaxBodyColor(val storageKey: String, val displayName: String) {
    CREAM_WHITE("cream_white", "奶油白"),
    CLASSIC_BLACK("classic_black", "复古黑"),
    MINT_GREEN("mint_green", "薄荷绿"),
    BLOSSOM_PINK("blossom_pink", "樱花粉"),
    SAGE_OLIVE("sage_olive", "森林绿");

    companion object {
        fun fromStorageKey(key: String?): InstaxBodyColor {
            return entries.firstOrNull { it.storageKey == key } ?: CREAM_WHITE
        }
    }
}

/**
 * Persists minimalist Instax camera state across app restarts so the user
 * can open the app and shoot immediately with their last settings intact.
 */
class InstaxPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isFlashEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLASH_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_FLASH_ENABLED, value).apply()

    var isClassic35mmCrop: Boolean
        get() = prefs.getBoolean(KEY_CLASSIC_35MM_CROP, true)
        set(value) = prefs.edit().putBoolean(KEY_CLASSIC_35MM_CROP, value).apply()

    var useFrontCamera: Boolean
        get() = prefs.getBoolean(KEY_USE_FRONT_CAMERA, false)
        set(value) = prefs.edit().putBoolean(KEY_USE_FRONT_CAMERA, value).apply()

    var filmFormat: InstaxFormat
        get() = InstaxFormat.fromStorageKey(prefs.getString(KEY_FILM_FORMAT, null))
        set(value) = prefs.edit().putString(KEY_FILM_FORMAT, value.storageKey).apply()

    var bodyColor: InstaxBodyColor
        get() = InstaxBodyColor.fromStorageKey(prefs.getString(KEY_BODY_COLOR, null))
        set(value) = prefs.edit().putString(KEY_BODY_COLOR, value.storageKey).apply()

    private companion object {
        const val PREFS_NAME = "siwing_instax_prefs"
        const val KEY_FLASH_ENABLED = "flash_enabled"
        const val KEY_CLASSIC_35MM_CROP = "classic_35mm_crop"
        const val KEY_USE_FRONT_CAMERA = "use_front_camera"
        const val KEY_FILM_FORMAT = "film_format"
        const val KEY_BODY_COLOR = "body_color"
    }
}
