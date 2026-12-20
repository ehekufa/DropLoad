package dev.ehekufa.dropload.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    /** Shizuku app is not installed at all. */
    NOT_INSTALLED,

    /** Shizuku is installed, but its service (adb shell) is not running. */
    NOT_RUNNING,

    /** Service is running, our app has no permission yet. */
    PERMISSION_REQUIRED,

    /** Ready to install as uid 2000 (shell / adb). */
    READY,
}

/**
 * Thin wrapper over the Shizuku API: binder lifecycle + permission state as a StateFlow.
 */
class ShizukuGateway(private val context: Context) {

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private var listening = false

    private val binderReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDead = Shizuku.OnBinderDeadListener { refresh() }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    fun start() {
        if (!listening) {
            listening = true
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceived)
                Shizuku.addBinderDeadListener(binderDead)
                Shizuku.addRequestPermissionResultListener(permissionResult)
            }
        }
        refresh()
    }

    fun stop() {
        if (!listening) return
        listening = false
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceived)
            Shizuku.removeBinderDeadListener(binderDead)
            Shizuku.removeRequestPermissionResultListener(permissionResult)
        }
    }

    fun refresh() {
        _status.value = when {
            !ping() -> if (isInstalled()) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
            granted() -> ShizukuStatus.READY
            else -> ShizukuStatus.PERMISSION_REQUIRED
        }
    }

    fun requestPermission() {
        if (!ping()) {
            refresh()
            return
        }
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
    }

    fun isInstalled(): Boolean = SHIZUKU_PACKAGES.any { pkg ->
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
    }

    fun openShizuku(): Boolean {
        val intent = SHIZUKU_PACKAGES.firstNotNullOfOrNull { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)
        } ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openWirelessDebuggingSettings(): Boolean {
        val intent = Intent("android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openProjectPage(): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private fun ping(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    private fun granted(): Boolean = runCatching {
        !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    companion object {
        const val REQUEST_CODE = 4211
        private val SHIZUKU_PACKAGES = listOf("moe.shizuku.privileged.api", "moe.shizuku.manager")
    }
}
