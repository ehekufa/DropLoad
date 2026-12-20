package dev.ehekufa.dropload.install

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred

data class InstallOutcome(
    val success: Boolean,
    val message: String,
    val status: Int = -1,
)

data class ProgressInfo(
    val currentFile: String,
    val copiedBytes: Long,
    val totalBytes: Long,
) {
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f else (copiedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

/** Correlates a session commit() with the broadcast the platform sends back. */
object InstallResults {

    private class Pending(
        val result: CompletableDeferred<InstallOutcome>,
        val onUserAction: (Intent) -> Unit,
    )

    private val pending = ConcurrentHashMap<String, Pending>()

    fun register(token: String, onUserAction: (Intent) -> Unit): CompletableDeferred<InstallOutcome> {
        val deferred = CompletableDeferred<InstallOutcome>()
        pending[token] = Pending(deferred, onUserAction)
        return deferred
    }

    fun complete(token: String, outcome: InstallOutcome) {
        pending[token]?.result?.complete(outcome)
        pending.remove(token)
    }

    fun userAction(token: String, intent: Intent) {
        pending[token]?.onUserAction?.invoke(intent)
    }

    fun forget(token: String) {
        pending.remove(token)
    }
}

/**
 * Session results arrive as a broadcast sent with the installer's identity (shell),
 * but the PendingIntent belongs to us, so a non-exported receiver is enough.
 */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val token = intent.getStringExtra(EXTRA_TOKEN) ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Fallback (non-Shizuku) path: the platform wants to show its own confirmation UI.
            // PackageInstaller.EXTRA_INTENT is @hide, so the key is inlined.
            val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_INTENT)
            }
            if (action != null) {
                InstallResults.userAction(token, action)
                return
            }
        }

        InstallResults.complete(
            token,
            InstallOutcome(
                success = status == PackageInstaller.STATUS_SUCCESS,
                message = describe(status, message),
                status = status,
            ),
        )
    }

    companion object {
        const val ACTION = "dev.ehekufa.dropload.INSTALL_RESULT"
        private const val EXTRA_INTENT = "android.content.pm.extra.INTENT"
        const val EXTRA_TOKEN = "dev.ehekufa.dropload.extra.TOKEN"

        fun pendingIntent(context: Context, token: String): PendingIntent {
            val intent = Intent(context, InstallResultReceiver::class.java)
                .setAction(ACTION)
                .putExtra(EXTRA_TOKEN, token)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // The platform has to fill in EXTRA_STATUS / EXTRA_INTENT, so it must be mutable.
                flags = flags or PendingIntent.FLAG_MUTABLE
            }
            return PendingIntent.getBroadcast(context, token.hashCode(), intent, flags)
        }

        fun describe(status: Int, rawMessage: String): String {
            val human = when (status) {
                PackageInstaller.STATUS_SUCCESS -> "Установлено"
                PackageInstaller.STATUS_FAILURE -> "Установка не удалась"
                PackageInstaller.STATUS_FAILURE_BLOCKED -> "Установка заблокирована системой или антивирусом"
                PackageInstaller.STATUS_FAILURE_ABORTED -> "Установка прервана"
                PackageInstaller.STATUS_FAILURE_INVALID -> "Повреждённый или несовместимый APK"
                PackageInstaller.STATUS_FAILURE_CONFLICT ->
                    "Конфликт версий: не совпала подпись или версия ниже установленной"
                PackageInstaller.STATUS_FAILURE_STORAGE -> "Не хватает места или ошибка хранилища"
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Приложение несовместимо с устройством"
                else -> "Код результата $status"
            }
            return if (rawMessage.isBlank()) human else "$human\n$rawMessage"
        }
    }
}
