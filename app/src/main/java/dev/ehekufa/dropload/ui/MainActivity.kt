package dev.ehekufa.dropload.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class MainActivity : ComponentActivity() {

    private lateinit var controller: InstallerController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        controller = InstallerController(this)
        controller.attach()

        setContent {
            DropLoadTheme {
                val shizukuStatus by controller.shizuku.status.collectAsState()
                val picker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenMultipleDocuments(),
                ) { uris ->
                    if (uris.isNotEmpty()) controller.prepare(uris)
                }

                InstallerScreen(
                    state = controller.state,
                    shizukuStatus = shizukuStatus,
                    onPickFiles = { picker.launch(arrayOf("*/*")) },
                    onInstallShell = controller::installWithShizuku,
                    onInstallSystem = controller::installWithSystem,
                    onGrantShizuku = controller::requestShizukuPermission,
                    onReloadShizuku = controller::refreshShizuku,
                    onOpenShizuku = controller::openShizuku,
                    onOpenDeveloperSettings = controller::openDeveloperSettings,
                    onOpenShizukuSite = controller::openShizukuSite,
                    onReset = controller::reset,
                )
            }
        }

        controller.handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        controller.handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        controller.refreshShizuku()
    }

    override fun onDestroy() {
        controller.detach()
        super.onDestroy()
    }
}
