package dev.ehekufa.dropload.packageinfo

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns whatever the user picked (content:// from a browser/Telegram, a real file path,
 * a .xapk/.apks/.zip bundle) into a list of APK files plus preview metadata.
 */
class BundlePreparer(private val context: Context) {

    suspend fun prepare(uris: List<Uri>, onStage: (String) -> Unit): PreparedPackage =
        withContext(Dispatchers.IO) {
            require(uris.isNotEmpty()) { "Файл не выбран" }
            val workDir = File(context.cacheDir, "dropload/${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val incoming = File(workDir, "incoming").apply { mkdirs() }
                onStage("Читаю файл…")
                val localFiles = uris.mapIndexed { index, uri -> materialize(uri, index, incoming) }
                ensureFreeSpace(localFiles, workDir)

                val displayName = queryDisplayName(uris.first()) ?: localFiles.first().name

                val archive = localFiles.firstOrNull { it.extension.lowercase() in ARCHIVE_EXTENSIONS }
                val sources: List<File> = when {
                    archive != null -> {
                        if (archive.extension.equals("apkm", true)) {
                            throw IOException(
                                ".apkm от APKMirror зашифрован и не поддерживается. " +
                                    "Используйте .apks, .xapk или обычный .apk."
                            )
                        }
                        onStage("Распаковываю ${archive.name}…")
                        extractApks(archive, File(workDir, "splits"))
                    }

                    localFiles.any { it.extension.lowercase() != "apk" } ->
                        throw IOException("Неизвестный формат файла: ${localFiles.first().name}")

                    else -> localFiles
                }

                onStage("Читаю манифест…")
                val profile = SplitRules.profile(context)
                val compatible = sources.filter { SplitRules.isCompatible(it.name, profile) }
                if (compatible.isEmpty()) throw IOException("В архиве не нашлось APK")

                val exactBase = compatible.firstOrNull {
                    val name = SplitRules.splitNameOf(it.name).lowercase()
                    name == "base" || name == "base-master"
                }
                val base = exactBase
                    ?: compatible.firstOrNull { SplitRules.isBaseApk(it.name) }
                    ?: compatible.maxByOrNull { it.length() }
                    ?: throw IOException("Не удалось определить базовый APK")

                val others = compatible.filter { it != base }
                if (archive == null && others.isNotEmpty() && others.none { isSplitOf(it) }) {
                    // Several independent APKs picked at once: refuse instead of a confusing failure.
                    throw IOException("Выбрано несколько разных APK. Выберите один файл или архив .xapk/.apks.")
                }

                val meta = parseMetadata(base, displayName)
                val entries = buildEntries(base, others)

                PreparedPackage(
                    displayName = displayName,
                    packageName = meta.packageName,
                    appLabel = meta.label,
                    versionName = meta.versionName,
                    versionCode = meta.versionCode,
                    minSdk = meta.minSdk,
                    targetSdk = meta.targetSdk,
                    permissions = meta.permissions,
                    icon = meta.icon,
                    entries = entries,
                    totalBytes = entries.sumOf { it.sizeBytes },
                    workDir = workDir,
                )
            } catch (t: Throwable) {
                runCatching { workDir.deleteRecursively() }
                throw t
            }
        }

    private fun isSplitOf(file: File): Boolean {
        val name = SplitRules.splitNameOf(file.name).lowercase()
        return name.startsWith("config.") || name.startsWith("split_") || name.startsWith("base-")
    }

    private fun buildEntries(base: File, others: List<File>): List<ApkEntry> {
        val used = HashSet<String>()
        val entries = ArrayList<ApkEntry>()
        entries += ApkEntry(base, "base.apk", null, base.length())
        used += "base.apk"
        others.forEach { file ->
            val splitName = SplitRules.splitNameOf(file.name)
            var sessionName = sanitizeName(splitName).ifBlank { "split" } + ".apk"
            var counter = 2
            while (sessionName in used) {
                sessionName = sanitizeName(splitName) + "-${counter}.apk"
                counter++
            }
            used += sessionName
            entries += ApkEntry(file, sessionName, splitName, file.length())
        }
        return entries
    }

    private fun materialize(uri: Uri, index: Int, incoming: File): File {
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val direct = File(path)
                if (direct.isFile && direct.canRead()) return direct
            }
        }
        val name = queryDisplayName(uri) ?: "package-$index.apk"
        val target = File(incoming, "$index/${sanitizeName(name)}")
        target.parentFile?.mkdirs()
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Не удалось открыть файл: $uri")
        input.use { source ->
            target.outputStream().use { sink -> source.copyTo(sink, 128 * 1024) }
        }
        return target
    }

    private fun extractApks(archive: File, targetDir: File): List<File> {
        targetDir.mkdirs()
        val result = ArrayList<File>()
        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            var index = 0
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || !entry.name.endsWith(".apk", ignoreCase = true)) continue
                val fileName = entry.name.substringAfterLast('/')
                val target = File(targetDir, "$index/${sanitizeName(fileName)}")
                target.parentFile?.mkdirs()
                index++
                zip.getInputStream(entry).use { source ->
                    target.outputStream().use { sink -> source.copyTo(sink, 128 * 1024) }
                }
                result += target
            }
        }
        if (result.isEmpty()) throw IOException("В архиве нет ни одного .apk")
        return result
    }

    private fun ensureFreeSpace(files: List<File>, workDir: File) {
        val needed = files.sumOf { it.length() } + files.sumOf { it.length() } / 4
        if (workDir.usableSpace < needed) {
            throw IOException("Недостаточно свободного места в кэше (нужно ${formatBytes(needed)})")
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    private class Metadata(
        val packageName: String,
        val label: String,
        val versionName: String,
        val versionCode: Long,
        val minSdk: Int,
        val targetSdk: Int,
        val permissions: List<String>,
        val icon: Bitmap?,
    )

    private fun parseMetadata(base: File, fallbackName: String): Metadata {
        val pm = context.packageManager
        val info = readPackageInfo(pm, base)
            ?: throw IOException("Не удалось прочитать манифест APK. Файл повреждён или это не APK.")

        val appInfo = info.applicationInfo
        if (appInfo != null) {
            appInfo.sourceDir = base.absolutePath
            appInfo.publicSourceDir = base.absolutePath
        }

        val label = runCatching { appInfo?.loadLabel(pm)?.toString() }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: fallbackName

        val icon = appInfo?.let { ai -> runCatching { pm.getApplicationIcon(ai) }.getOrNull() }?.toBitmap()

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

        return Metadata(
            packageName = info.packageName ?: throw IOException("APK без имени пакета"),
            label = label,
            versionName = info.versionName.orEmpty(),
            versionCode = versionCode,
            minSdk = appInfo?.minSdkVersion ?: 0,
            targetSdk = appInfo?.targetSdkVersion ?: 0,
            permissions = info.requestedPermissions?.toList().orEmpty(),
            icon = icon,
        )
    }

    @Suppress("DEPRECATION")
    private fun readPackageInfo(pm: PackageManager, file: File): PackageInfo? {
        val flags = PackageManager.GET_META_DATA or PackageManager.GET_PERMISSIONS
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(file.absolutePath, flags)
        }
    }

    private fun Drawable.toBitmap(): Bitmap? = when (this) {
        is BitmapDrawable -> bitmap
        else -> {
            val width = intrinsicWidth.coerceAtLeast(1)
            val height = intrinsicHeight.coerceAtLeast(1)
            runCatching {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                setBounds(0, 0, width, height)
                draw(canvas)
                bitmap
            }.getOrNull()
        }
    }

    companion object {
        private val ARCHIVE_EXTENSIONS = setOf("xapk", "apks", "apkm", "zip")
        private val SAFE_CHARS = Regex("[^A-Za-z0-9._-]")

        fun sanitizeName(name: String): String =
            name.replace(SAFE_CHARS, "_").trim('_').takeLast(96).ifBlank { "file" }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0) return "0 Б"
            val units = arrayOf("Б", "КБ", "МБ", "ГБ")
            var value = bytes.toDouble()
            var unit = 0
            while (value >= 1024 && unit < units.lastIndex) {
                value /= 1024
                unit++
            }
            return if (unit == 0) "${bytes} Б" else String.format("%.1f %s", value, units[unit])
        }
    }
}
