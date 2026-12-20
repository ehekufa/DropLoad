package dev.ehekufa.dropload.install

import android.content.Context
import android.content.pm.IPackageInstaller
import android.content.pm.IPackageInstallerSession
import android.content.pm.IPackageManager
import android.content.pm.PackageInstaller
import android.os.Build
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

/**
 * Bridge to the hidden package-installer service.
 *
 * Every binder is wrapped in [ShizukuBinderWrapper], so the calls are executed by the
 * Shizuku server (uid 2000 / shell) instead of our app. That is the same identity
 * `adb shell pm install` uses — which is the whole point: the session is never handed
 * over to the Google verifier and no "unknown app" dialog appears.
 */
internal object ShellApi {

    private val INT = Int::class.javaPrimitiveType!!

    fun packageInstaller(): IPackageInstaller {
        val packageManager = IPackageManager.Stub.asInterface(
            ShizukuBinderWrapper(SystemServiceHelper.getSystemService("package"))
        )
        val installer = packageManager.packageInstaller
        // Re-wrap: the proxy the service returned would route calls through our app again.
        return IPackageInstaller.Stub.asInterface(ShizukuBinderWrapper(installer.asBinder()))
    }

    @Suppress("UNCHECKED_CAST")
    fun newPackageInstaller(
        installer: IPackageInstaller,
        installerPackageName: String,
        userId: Int,
    ): PackageInstaller {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val constructor = PackageInstaller::class.java.getConstructor(
                IPackageInstaller::class.java,
                String::class.java,
                String::class.java,
                INT,
            )
            return constructor.newInstance(installer, installerPackageName, null, userId) as PackageInstaller
        }
        val constructor = PackageInstaller::class.java.getConstructor(
            IPackageInstaller::class.java,
            String::class.java,
            INT,
        )
        return constructor.newInstance(installer, installerPackageName, userId) as PackageInstaller
    }

    @Suppress("UNCHECKED_CAST")
    fun newSession(installer: IPackageInstaller, sessionId: Int): PackageInstaller.Session {
        val raw = installer.openSession(sessionId)
        val wrapped: IPackageInstallerSession = IPackageInstallerSession.Stub.asInterface(
            ShizukuBinderWrapper(raw.asBinder())
        )
        val constructor = PackageInstaller.Session::class.java
            .getConstructor(IPackageInstallerSession::class.java)
        return constructor.newInstance(wrapped) as PackageInstaller.Session
    }

    fun resultPendingIntent(context: Context, token: String) =
        InstallResultReceiver.pendingIntent(context, token)
}

/** PackageInstaller.SessionParams keeps the install flags in a private int field. */
internal fun PackageInstaller.SessionParams.setInstallFlags(value: Int) {
    val field = PackageInstaller.SessionParams::class.java.getDeclaredField("installFlags")
    field.isAccessible = true
    field.setInt(this, value)
}

/** PackageManager.INSTALL_REPLACE_EXISTING | PackageManager.INSTALL_ALLOW_TEST */
internal const val FLAG_REPLACE_EXISTING = 0x00000002
internal const val FLAG_ALLOW_TEST = 0x00000004
internal const val FLAG_ALLOW_DOWNGRADE = 0x00000080
