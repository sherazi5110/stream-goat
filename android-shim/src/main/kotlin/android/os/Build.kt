@file:Suppress("unused")

package android.os

/**
 * android.os.Build for extensions: many read Build.VERSION.SDK_INT (to pick an API) or the device name. Without it,
 * the generated placeholder class had no such field and those extensions failed to load ("Class
 * android.os.Build$VERSION does not have member field 'int SDK_INT'": NetMirror, Eclipsia, LiveSports…).
 * The desktop app answers as a recent Android phone.
 */
open class Build {
    companion object {
        @JvmField val MANUFACTURER: String = "Stream Goat"
        @JvmField val BRAND: String = "streamgoat"
        @JvmField val MODEL: String = "Desktop"
        @JvmField val DEVICE: String = "desktop"
        @JvmField val PRODUCT: String = "desktop"
        @JvmField val HARDWARE: String = "desktop"
        @JvmField val BOARD: String = "desktop"
        @JvmField val HOST: String = "localhost"
        @JvmField val ID: String = "UP1A"
        @JvmField val DISPLAY: String = "UP1A"
        @JvmField val TAGS: String = "release-keys"
        @JvmField val TYPE: String = "user"
        @JvmField val USER: String = "user"
        @JvmField val BOOTLOADER: String = "unknown"
        @JvmField val FINGERPRINT: String = "streamgoat/desktop/desktop:14/UP1A/1:user/release-keys"
        @JvmField val SUPPORTED_ABIS: Array<String> = arrayOf(if (System.getProperty("os.arch").orEmpty().contains("aarch64")) "arm64-v8a" else "x86_64")
        @JvmField val SUPPORTED_64_BIT_ABIS: Array<String> = SUPPORTED_ABIS
        @JvmField val SUPPORTED_32_BIT_ABIS: Array<String> = emptyArray()
        @JvmField val CPU_ABI: String = SUPPORTED_ABIS[0]
        @JvmField val TIME: Long = 0L
        const val UNKNOWN: String = "unknown"

        @JvmStatic fun getSerial(): String = UNKNOWN
        @JvmStatic fun getRadioVersion(): String? = null
    }

    open class VERSION {
        companion object {
            @JvmField val SDK_INT: Int = 34
            @JvmField val PREVIEW_SDK_INT: Int = 0
            @JvmField val RELEASE: String = "14"
            @JvmField val RELEASE_OR_CODENAME: String = "14"
            @JvmField val CODENAME: String = "REL"
            @JvmField val INCREMENTAL: String = "1"
            @JvmField val SECURITY_PATCH: String = "2026-12-01"
            @JvmField val BASE_OS: String = ""
            @JvmField val SDK: String = "34"
        }
    }

    open class VERSION_CODES {
        companion object {
            const val BASE = 1; const val KITKAT = 19; const val LOLLIPOP = 21; const val LOLLIPOP_MR1 = 22; const val M = 23
            const val N = 24; const val N_MR1 = 25; const val O = 26; const val O_MR1 = 27; const val P = 28; const val Q = 29
            const val R = 30; const val S = 31; const val S_V2 = 32; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34
            const val VANILLA_ICE_CREAM = 35; const val BAKLAVA = 36; const val CUR_DEVELOPMENT = 10000
        }
    }
}
