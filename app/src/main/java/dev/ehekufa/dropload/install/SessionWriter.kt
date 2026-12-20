package dev.ehekufa.dropload.install

import android.content.pm.PackageInstaller
import dev.ehekufa.dropload.packageinfo.ApkEntry

/** Streams APK bytes into an install session. Works for both shell and app sessions. */
internal object SessionWriter {

    private const val BUFFER_SIZE = 128 * 1024

    fun write(
        session: PackageInstaller.Session,
        entries: List<ApkEntry>,
        onProgress: (ProgressInfo) -> Unit,
    ) {
        val total = entries.sumOf { it.file.length() }
        var copied = 0L
        val buffer = ByteArray(BUFFER_SIZE)

        entries.forEach { entry ->
            val size = entry.file.length()
            val out = session.openWrite(entry.sessionName, 0, size)
            try {
                entry.file.inputStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        out.write(buffer, 0, read)
                        copied += read
                        onProgress(ProgressInfo(entry.sessionName, copied, total))
                    }
                }
                out.flush()
                session.fsync(out)
            } finally {
                runCatching { out.close() }
            }
        }
    }
}
