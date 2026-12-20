package dev.ehekufa.dropload.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.ehekufa.dropload.packageinfo.BundlePreparer
import dev.ehekufa.dropload.packageinfo.PreparedPackage
import dev.ehekufa.dropload.shizuku.ShizukuStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallerScreen(
    state: InstallerUiState,
    shizukuStatus: ShizukuStatus,
    onPickFiles: () -> Unit,
    onInstallShell: () -> Unit,
    onInstallSystem: () -> Unit,
    onGrantShizuku: () -> Unit,
    onReloadShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onOpenShizukuSite: () -> Unit,
    onReset: () -> Unit,
) {
    var showHelp by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("DropLoad", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "установщик APK через Shizuku",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShizukuCard(
                status = shizukuStatus,
                onGrant = onGrantShizuku,
                onReload = onReloadShizuku,
                onOpenShizuku = onOpenShizuku,
                onOpenDeveloperSettings = onOpenDeveloperSettings,
                onOpenSite = onOpenShizukuSite,
            )

            val prepared = state.prepared
            if (prepared == null) {
                PickerCard(stage = state.stage, onPickFiles = onPickFiles)
            } else {
                PackageCard(prepared)
            }

            if (prepared != null) {
                ActionCard(
                    stage = state.stage,
                    shizukuReady = shizukuStatus == ShizukuStatus.READY,
                    onInstallShell = onInstallShell,
                    onInstallSystem = onInstallSystem,
                    onPickFiles = onPickFiles,
                    onReset = onReset,
                )
            }

            if (state.stage == InstallStage.INSTALLING) {
                ProgressCard(progress = state.progress, label = state.progressLabel)
            }

            state.message?.let { message ->
                MessageCard(message = message, isError = state.messageIsError, onReset = onReset)
            }

            WhyCard(onShowHelp = { showHelp = true })

            if (state.log.isNotEmpty()) {
                LogCard(state.log)
            }
        }
    }

    if (showHelp) {
        ShizukuHelpDialog(
            onDismiss = { showHelp = false },
            onOpenSite = {
                showHelp = false
                onOpenShizukuSite()
            },
        )
    }
}

@Composable
private fun BaseCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(18.dp)) { content() }
    }
}

@Composable
private fun ShizukuCard(
    status: ShizukuStatus,
    onGrant: () -> Unit,
    onReload: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onOpenSite: () -> Unit,
) {
    val accent = when (status) {
        ShizukuStatus.READY -> MaterialTheme.colorScheme.primary
        ShizukuStatus.PERMISSION_REQUIRED, ShizukuStatus.NOT_RUNNING -> MaterialTheme.colorScheme.tertiary
        ShizukuStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.error
    }
    val title = when (status) {
        ShizukuStatus.READY -> "Shizuku готов"
        ShizukuStatus.PERMISSION_REQUIRED -> "Нужно разрешение Shizuku"
        ShizukuStatus.NOT_RUNNING -> "Shizuku не запущен"
        ShizukuStatus.NOT_INSTALLED -> "Shizuku не установлен"
    }
    val subtitle = when (status) {
        ShizukuStatus.READY -> "Установка пойдёт от имени shell (uid 2000) — как adb install, без окон проверки."
        ShizukuStatus.PERMISSION_REQUIRED -> "Shizuku запущен. Выдайте DropLoad доступ в его диалоге."
        ShizukuStatus.NOT_RUNNING -> "Запустите Shizuku через «Отладку по Wi-Fi» — ПК не нужен."
        ShizukuStatus.NOT_INSTALLED -> "Без Shizuku останется только системный установщик с проверкой Google."
    }

    BaseCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(Modifier.size(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = accent)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                ShizukuStatus.READY -> TextButton(onClick = onReload) { Text("Обновить") }
                ShizukuStatus.PERMISSION_REQUIRED -> Button(onClick = onGrant) { Text("Разрешить") }
                ShizukuStatus.NOT_RUNNING -> {
                    Button(onClick = onOpenShizuku) { Text("Открыть Shizuku") }
                    OutlinedButton(onClick = onReload) { Text("Проверить") }
                }
                ShizukuStatus.NOT_INSTALLED -> {
                    Button(onClick = onOpenSite) { Text("Скачать Shizuku") }
                    OutlinedButton(onClick = onOpenDeveloperSettings) { Text("Настройки") }
                }
            }
        }
    }
}

@Composable
private fun PickerCard(stage: InstallStage, onPickFiles: () -> Unit) {
    BaseCard {
        Text("Файл не выбран", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "Поддерживаются .apk, .apks, .xapk и .zip с APK-сплитами. " +
                "Файл также можно открыть напрямую из браузера или Telegram через «Открыть с помощью».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        if (stage == InstallStage.PREPARING) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(10.dp))
                Text("Читаю файл…", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Button(onClick = onPickFiles) { Text("Выбрать APK / XAPK / APKS") }
        }
    }
}

@Composable
private fun PackageCard(pkg: PreparedPackage) {
    BaseCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            pkg.icon?.let { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
                Spacer(Modifier.size(14.dp))
            }
            Column {
                Text(
                    pkg.appLabel,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                )
                Text(
                    pkg.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(14.dp))

        InfoRow("Версия", "${pkg.versionName.ifBlank { "—" }} (${pkg.versionCode})")
        InfoRow("targetSdk", if (pkg.targetSdk > 0) pkg.targetSdk.toString() else "—")
        InfoRow("minSdk", if (pkg.minSdk > 0) pkg.minSdk.toString() else "—")
        InfoRow(
            "Размер",
            "${BundlePreparer.formatBytes(pkg.totalBytes)} · " +
                if (pkg.isSplit) "${pkg.entries.size} APK (сплиты)" else "один APK",
        )
        InfoRow("Файл", pkg.displayName)

        if (pkg.permissions.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Разрешения (${pkg.permissions.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            pkg.permissions.take(6).forEach { permission ->
                Text(
                    "• " + permission.substringAfterLast('.'),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (pkg.permissions.size > 6) {
                Text(
                    "и ещё ${pkg.permissions.size - 6}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun ActionCard(
    stage: InstallStage,
    shizukuReady: Boolean,
    onInstallShell: () -> Unit,
    onInstallSystem: () -> Unit,
    onPickFiles: () -> Unit,
    onReset: () -> Unit,
) {
    val busy = stage == InstallStage.INSTALLING || stage == InstallStage.PREPARING
    val primaryLabel = if (shizukuReady) "Установить через Shizuku" else "Нужен Shizuku"

    BaseCard {
        Button(
            onClick = onInstallShell,
            enabled = shizukuReady && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(primaryLabel)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onInstallSystem, enabled = !busy) {
                Text(if (shizukuReady) "Через систему" else "Системный установщик")
            }
            TextButton(onClick = onPickFiles, enabled = !busy) { Text("Другой файл") }
            TextButton(onClick = onReset, enabled = !busy) { Text("Сбросить") }
        }
        if (!shizukuReady) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Системный установщик запускает стандартную проверку Google — на Android 14+ " +
                    "неверифицированное приложение может не установиться.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProgressCard(progress: Float?, label: String) {
    BaseCard {
        Text("Установка", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        val fraction = progress
        if (fraction == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label.ifBlank { "Копирую APK в сессию установки…" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MessageCard(message: String, isError: Boolean, onReset: () -> Unit) {
    val container = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val content = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                if (isError) "Не получилось" else "Готово",
                style = MaterialTheme.typography.titleMedium,
                color = content,
            )
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = content)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onReset) { Text("Выбрать другой файл", color = content) }
        }
    }
}

@Composable
private fun WhyCard(onShowHelp: () -> Unit) {
    BaseCard {
        Text("Почему это обходит проверку", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "DropLoad не открывает системный диалог установки. Через Shizuku создаётся сессия " +
                "PackageInstaller от имени shell (uid 2000) — тем же способом, что и команда " +
                "adb install. Проверка разработчика Google, 24-часовое ожидание и диалоги " +
                "«неизвестное приложение» относятся к установкам из интерфейса Android, " +
                "а установка через shell идёт мимо них.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onShowHelp) { Text("Как включить Shizuku") }
    }
}

@Composable
private fun LogCard(log: List<String>) {
    BaseCard {
        Text("Журнал", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        log.takeLast(10).forEach { line ->
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShizukuHelpDialog(onDismiss: () -> Unit, onOpenSite: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onOpenSite) { Text("Открыть shizuku.rikka.app") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Понятно") }
        },
        title = { Text("Как включить Shizuku") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "1. Установите Shizuku (Google Play или shizuku.rikka.app) и откройте его.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "2. Включите «Параметры разработчика» → «Отладка по Wi-Fi» на телефоне.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "3. В Shizuku нажмите «Запустить» → «Сопряжение». ПК не нужен.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "4. Вернитесь в DropLoad: статус станет «Нужно разрешение» → нажмите «Разрешить».",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "5. Готово: установка идёт от имени shell, без окон проверки Google.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
    )
}
