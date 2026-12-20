package dev.ehekufa.dropload.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ehekufa.dropload.install.InstallOutcome
import dev.ehekufa.dropload.install.ProgressInfo
import dev.ehekufa.dropload.install.ShellInstaller
import dev.ehekufa.dropload.install.SystemInstaller
import dev.ehekufa.dropload.packageinfo.BundlePreparer
import dev.ehekufa.dropload.packageinfo.PreparedPackage
import dev.ehekufa.dropload.shizuku.ShizukuGateway
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

enum class InstallStage { IDLE, PREPARING, READY, INSTALLING, SUCCESS, FAILED }

data class InstallerUiState(
    val stage: InstallStage = InstallStage.IDLE,
    val prepared: PreparedPackage? = null,
    val message: String? = null,
    val messageIsError: Boolean = false,
    val progress: Float? = null,
    val progressLabel: String = "",
    val log: List<String> = emptyList(),
)

class InstallerController(private val context: Context) {

    val shizuku = ShizukuGateway(context)

    private val preparer = BundlePreparer(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var prepareJob: Job? = null

    var state by mutableStateOf(InstallerUiState())
        private set

    fun attach() = shizuku.start()

    fun detach() {
        shizuku.stop()
        scope.cancel()
    }

    fun refreshShizuku() = shizuku.refresh()

    fun requestShizukuPermission() {
        shizuku.requestPermission()
        log("Запрошено разрешение Shizuku")
    }

    fun openShizuku() {
        if (!shizuku.openShizuku()) log("Приложение Shizuku не найдено — сначала установите его")
    }

    fun openDeveloperSettings() {
        if (!shizuku.openWirelessDebuggingSettings()) log("Не удалось открыть настройки разработчика")
    }

    fun openShizukuSite() {
        if (!shizuku.openProjectPage()) log("Не удалось открыть ссылку")
    }

    /** @return true if the intent carried something to install. */
    fun handleIntent(intent: Intent?): Boolean {
        val uris = extractUris(intent)
        if (uris.isEmpty()) return false
        prepare(uris)
        return true
    }

    fun prepare(uris: List<Uri>) {
        prepareJob?.cancel()
        state.prepared?.cleanup()
        state = state.copy(
            stage = InstallStage.PREPARING,
            prepared = null,
            message = null,
            progress = null,
            progressLabel = "",
        )
        prepareJob = scope.launch {
            try {
                val pkg = preparer.prepare(uris) { stage -> log(stage) }
                state = state.copy(stage = InstallStage.READY, prepared = pkg)
                log("Пакет: ${pkg.packageName}, APK внутри: ${pkg.entries.size}")
            } catch (t: Throwable) {
                state = state.copy(
                    stage = InstallStage.FAILED,
                    message = t.message ?: "Не удалось прочитать файл",
                    messageIsError = true,
                )
            }
        }
    }

    fun installWithShizuku() {
        val pkg = state.prepared ?: return
        if (state.stage == InstallStage.INSTALLING) return
        state = state.copy(
            stage = InstallStage.INSTALLING,
            message = null,
            progress = 0f,
            progressLabel = "Готовлю сессию установки…",
        )
        log("Установка через Shizuku (uid 2000 / shell)")
        scope.launch {
            val outcome = ShellInstaller.install(
                context = context,
                pkg = pkg,
                onProgress = progressUpdater(),
                onUserAction = userActionHandler(),
            )
            finish(outcome, pkg)
        }
    }

    fun installWithSystem() {
        val pkg = state.prepared ?: return
        if (state.stage == InstallStage.INSTALLING) return
        state = state.copy(
            stage = InstallStage.INSTALLING,
            message = null,
            progress = 0f,
            progressLabel = "Готовлю системную сессию…",
        )
        log("Установка системным установщиком (может появиться проверка Google)")
        scope.launch {
            val outcome = SystemInstaller.install(
                context = context,
                pkg = pkg,
                onProgress = progressUpdater(),
                onUserAction = userActionHandler(),
            )
            finish(outcome, pkg)
        }
    }

    fun reset() {
        state.prepared?.cleanup()
        state = InstallerUiState(log = state.log)
    }

    private fun finish(outcome: InstallOutcome, pkg: PreparedPackage) {
        if (outcome.success) {
            pkg.cleanup()
            state = state.copy(
                stage = InstallStage.SUCCESS,
                prepared = null,
                message = outcome.message,
                messageIsError = false,
                progress = null,
                progressLabel = "",
            )
            log("Готово: ${outcome.message}")
        } else {
            state = state.copy(
                stage = InstallStage.FAILED,
                message = outcome.message,
                messageIsError = true,
                progress = null,
                progressLabel = "",
            )
            log("Ошибка: ${outcome.message}")
        }
    }

    private fun progressUpdater(): (ProgressInfo) -> Unit = { info ->
        val fraction = ((info.fraction * 1000).toInt() / 1000f)
        val current = state.progress ?: 0f
        if (abs(current - fraction) >= 0.005f || info.copiedBytes == info.totalBytes) {
            state = state.copy(
                progress = fraction,
                progressLabel = "${info.currentFile} · " +
                    "${BundlePreparer.formatBytes(info.copiedBytes)} из ${BundlePreparer.formatBytes(info.totalBytes)}",
            )
        }
    }

    private fun userActionHandler(): (Intent) -> Unit = { action ->
        scope.launch {
            val launched = runCatching {
                action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(action)
            }.isSuccess
            log(if (launched) "Система показала своё окно подтверждения" else "Не удалось открыть окно подтверждения")
        }
    }

    private fun log(line: String) {
        val time = TIME_FORMAT.format(Date())
        state = state.copy(log = (state.log + "[$time] $line").takeLast(80))
    }

    @Suppress("DEPRECATION")
    private fun extractUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                uris?.filterNotNull().orEmpty()
            }
            else -> emptyList()
        }
    }

    companion object {
        private val TIME_FORMAT = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    }
}
