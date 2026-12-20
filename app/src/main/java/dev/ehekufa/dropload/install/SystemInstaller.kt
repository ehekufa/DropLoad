package dev.ehekufa.dropload.install

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import dev.ehekufa.dropload.packageinfo.PreparedPackage
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fallback for devices without Shizuku: the ordinary PackageInstaller session,
 * created with our own identity. Here the platform is free to show its own
 * verification dialog / block the install — that is why it is only the fallback.
 */
object SystemInstaller {

    private const val RESULT_TIMEOUT_MS = 180_000L

    suspend fun install(
        context: Context,
        pkg: PreparedPackage,
        onProgress: (ProgressInfo) -> Unit,
        onUserAction: (Intent) -> Unit,
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        if (!context.packageManager.canRequestPackageInstalls()) {
            return@withContext InstallOutcome(
                false,
                "Android не разрешает DropLoad устанавливать приложения. " +
                    "Откройте настройки и включите «Установка неизвестных приложений» для DropLoad.",
            )
        }

        val token = UUID.randomUUID().toString()
        var session: PackageInstaller.Session? = null
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(pkg.packageName)
                setInstallFlags(FLAG_REPLACE_EXISTING or FLAG_ALLOW_TEST)
            }
            val sessionId = installer.createSession(params)
            val created = installer.openSession(sessionId)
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
