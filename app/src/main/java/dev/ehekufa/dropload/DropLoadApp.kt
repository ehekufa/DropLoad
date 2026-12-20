package dev.ehekufa.dropload

import android.app.Application
import android.content.Context
import android.os.Build
import org.lsposed.hiddenapibypass.LSPass

/**
 * Hidden API bypass must be installed before anything touches
 * android.content.pm.IPackageInstaller / the hidden PackageInstaller constructors.
 */
class DropLoadApp : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { LSPass.setHiddenApiExemptions("") }
        }
    }
}
