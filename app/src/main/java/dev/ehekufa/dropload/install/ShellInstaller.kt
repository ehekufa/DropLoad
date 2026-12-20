package dev.ehekufa.dropload.install

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Process
import dev.ehekufa.dropload.packageinfo.PreparedPackage
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Installs through the shell (adb) identity that Shizuku provides.
 *
 * Nothing here touches the developer-verification flow: the session is created by
 * uid 2000 directly against PackageInstallerService, no system dialog, no 24h wait.
 */
object ShellInstaller {

    private const val RESULT_TIMEOUT_MS = 180_000L

    suspend fun install(
        context: Context,
        pkg: PreparedPackage,
        onProgress: (ProgressInfo) -> Unit,
        onUserAction: (Intent) -> Unit,
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val token = UUID.randomUUID().toString()
        var session: PackageInstaller.Session? = null
        try {
            val installerBinder = ShellApi.packageInstaller()
            val isRoot = runCatching { Shizuku.getUid() == 0 }.getOrDefault(false)
            // "com.android.shell" is what `pm install` reports; the service checks who owns the session.
            val installerPackageName = if (isRoot) context.packageName else "com.android.shell"
            val userId = if (isRoot) Process.myUserHandle().hashCode() else 0

            val packageInstaller = ShellApi.newPackageInstaller(installerBinder, installerPackageName, userId)
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(pkg.packageName)
                setInstallFlags(FLAG_REPLACE_EXISTING or FLAG_ALLOW_TEST)
            }

            val sessionId = packageInstaller.createSession(params)
            val created = ShellApi.newSession(installerBinder, sessionId)
            session = created

            SessionWriter.write(created, pkg.entries, onProgress)

            val deferred = InstallResults.register(token, onUserAction)
            created.commit(InstallResultReceiver.pendingIntent(context, token).intentSender)

            val outcome = withTimeoutOrNull(RESULT_TIMEOUT_MS) { deferred.await() }
                ?: InstallOutcome(false, "Система не вернула результат установки за 3 минуты")
            InstallResults.forget(token)
            outcome
        } catch (t: Throwable) {
            runCatching { session?.abandon() }
            InstallOutcome(false, t.readableMessage())
        } finally {
            runCatching { session?.close() }
        }
    }
}
