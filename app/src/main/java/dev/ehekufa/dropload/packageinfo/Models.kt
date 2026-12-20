package dev.ehekufa.dropload.packageinfo

import android.graphics.Bitmap
import java.io.File

/** One APK that will be written into a single install session. */
data class ApkEntry(
    val file: File,
    /** Name inside the session; must end with ".apk". "base.apk" is the base APK. */
    val sessionName: String,
    val splitName: String?,
    val sizeBytes: Long,
)

/** Everything parsed from a picked file before the user presses "Install". */
data class PreparedPackage(
    val displayName: String,
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>,
    val icon: Bitmap?,
    val entries: List<ApkEntry>,
    val totalBytes: Long,
    val workDir: File,
) {
    val isSplit: Boolean get() = entries.size > 1

    fun cleanup() {
        runCatching { workDir.deleteRecursively() }
    }
}
