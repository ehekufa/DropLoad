package dev.ehekufa.dropload.packageinfo

import android.content.Context
import android.content.res.Configuration
import android.os.Build

/**
 * .xapk / .apks archives contain splits for *every* ABI, density and language.
 * Installing all of them fails with "split was defined multiple times", so we keep
 * only what matches the device.
 */
object SplitRules {

    private val ABI_TOKENS = linkedMapOf(
        "arm64_v8a" to "arm64-v8a",
        "armeabi_v7a" to "armeabi-v7a",
        "armeabi" to "armeabi",
        "x86_64" to "x86_64",
        "x86" to "x86",
        "mips64" to "mips64",
        "mips" to "mips",
        "riscv64" to "riscv64",
    )

    private val DENSITY_DPI = linkedMapOf(
        "ldpi" to 120,
        "mdpi" to 160,
        "tvdpi" to 213,
        "hdpi" to 240,
        "xhdpi" to 320,
        "xxhdpi" to 480,
        "xxxhdpi" to 640,
    )

    data class DeviceProfile(
        val abis: List<String>,
        val densityDpi: Int,
        val languages: Set<String>,
    )

    fun profile(context: Context): DeviceProfile {
        val config: Configuration = context.resources.configuration
        val density = if (config.densityDpi != Configuration.DENSITY_DPI_UNDEFINED) {
            config.densityDpi
        } else {
            context.resources.displayMetrics.densityDpi
        }
        val languages = buildSet {
            config.locales?.let { locales ->
                for (i in 0 until locales.size()) {
                    locales.get(i).language.lowercase().takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            if (isEmpty()) config.locale?.language?.lowercase()?.let(::add)
        }
        return DeviceProfile(
            abis = Build.SUPPORTED_ABIS.toList().ifEmpty { listOf(Build.CPU_ABI) },
            densityDpi = density,
            languages = languages,
        )
    }

    fun splitNameOf(fileName: String): String {
        val name = fileName.substringAfterLast('/')
        return if (name.endsWith(".apk", ignoreCase = true)) name.dropLast(4) else name
    }

    fun isBaseApk(fileName: String): Boolean {
        val name = splitNameOf(fileName).lowercase()
        if (name == "base" || name == "base-master") return true
        if (name.startsWith("config.") || name.startsWith("split_") || name.startsWith("base-")) return false
        return abiOf(name) == null && densityOf(name) == null
    }

    fun isCompatible(fileName: String, profile: DeviceProfile): Boolean {
        val name = splitNameOf(fileName).lowercase()
        abiOf(name)?.let { return profile.abis.contains(it) }
        densityOf(name)?.let { return it == bestDensity(profile.densityDpi) }
        languageOf(name)?.let { return profile.languages.contains(it) }
        return true
    }

    private fun abiOf(name: String): String? {
        ABI_TOKENS.forEach { (token, abi) ->
            if (name.matchesSuffix(token)) return abi
        }
        return null
    }

    private fun densityOf(name: String): String? =
        DENSITY_DPI.keys.firstOrNull { name.matchesSuffix(it) }

    private fun bestDensity(dpi: Int): String =
        DENSITY_DPI.entries.minBy { (_, value) -> kotlin.math.abs(value - dpi) }.key

    /**
     * Language splits are named "config.en" (XAPK) or "base-en" / "base-pt_BR" (bundletool).
     * Package names ("com.example.app") are never treated as a language split.
     */
    private fun languageOf(name: String): String? {
        val marker = when {
            name.startsWith("config.") -> name.removePrefix("config.")
            name.startsWith("base-") -> name.substringAfterLast('-')
            else -> return null
        }
        val language = marker.substringBefore('_').substringBefore('.')
        return language.takeIf { it.length in 2..3 && it.all { c -> c in 'a'..'z' } }
    }

    private fun String.matchesSuffix(token: String): Boolean =
        this == token || endsWith("-$token") || endsWith(".$token")
}
