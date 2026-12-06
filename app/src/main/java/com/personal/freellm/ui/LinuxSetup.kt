package com.personal.freellm.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.freellm.agent.BuildShell
import com.personal.freellm.agent.LinuxEnv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Remembers whether the user chose "Skip for now" on the first-launch screen. */
object LinuxSetupPrefs {
    private fun prefs(c: Context) = c.getSharedPreferences("linux_setup", Context.MODE_PRIVATE)
    fun needsSetup(c: Context): Boolean =
        !LinuxEnv(c).bootstrapInstalled() && !prefs(c).getBoolean("skipped", false)
    fun markSkipped(c: Context) = prefs(c).edit().putBoolean("skipped", true).apply()
}

enum class SetupChoice { Full, Minimal, Zip }

class LinuxSetupViewModel(app: Application) : AndroidViewModel(app) {
    private val shell = BuildShell(app)
    private val env get() = shell.env

    var choice by mutableStateOf(SetupChoice.Full)
    var zipFile by mutableStateOf<File?>(null)
        private set
    var zipName by mutableStateOf<String?>(null)
        private set

    var running by mutableStateOf(false)
        private set
    var step by mutableStateOf("")
        private set
    var log by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var baseInstalled by mutableStateOf(env.bootstrapInstalled())
        private set
    var finished by mutableStateOf(env.bootstrapInstalled() && env.toolchainReady())
        private set

    private var job: Job? = null

    fun pickZip(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            runCatching {
                val dest = File(app.cacheDir, "picked-bootstrap.zip")
                app.contentResolver.openInputStream(uri)!!.use { input -> dest.outputStream().use { input.copyTo(it) } }
                val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                withContext(Dispatchers.Main) {
                    zipFile = dest
                    zipName = name ?: "bootstrap.zip"
                    choice = SetupChoice.Zip
                    error = null
                }
            }.onFailure { e -> withContext(Dispatchers.Main) { error = "ZIP nahi padh saka: ${e.message}" } }
        }
    }

    fun start() {
        if (running) return
        job = viewModelScope.launch {
            running = true; error = null; log = ""
            try {
                if (!env.bootstrapInstalled()) {
                    step = "Linux base install ho raha hai"
                    val err = when (choice) {
                        SetupChoice.Full -> env.install(LinuxEnv.FULL_URL, LinuxEnv.FULL_SIDELOAD) { log = it }
                        SetupChoice.Minimal -> env.install(LinuxEnv.MINIMAL_URL, LinuxEnv.MINIMAL_SIDELOAD) { log = it }
                        SetupChoice.Zip -> zipFile?.let { env.installFromZip(it) { s -> log = s } } ?: "Pehle ZIP file chuno."
                    }
                    baseInstalled = env.bootstrapInstalled()
                    if (err != null) { error = err; return@launch }
                }
                baseInstalled = true
                if (choice == SetupChoice.Minimal) { finished = true; return@launch }
                if (!env.toolchainReady()) {
                    step = "Android SDK aur build tools set ho rahe hain"
                    val script = getApplication<Application>().assets.open("agent_setup.sh")
                        .bufferedReader().use { it.readText() }
                    val r = shell.run(script, 3600) { log = it.takeLast(2500) }
                    when {
                        !r.started -> error = r.log
                        r.exitCode == null -> error = "Setup abhi background mein chal raha hai (bada download). App khuli rakho aur thodi der baad phir Install dabao."
                        r.exitCode != 0 -> error = "Setup fail (exit ${r.exitCode}).\n" + r.log.lines().takeLast(12).joinToString("\n")
                    }
                }
                finished = env.toolchainReady()
            } finally {
                running = false
            }
        }
    }

    fun cancel() { job?.cancel() }

    fun reinstall() {
        if (running) return
        env.removePrefix()
        baseInstalled = false
        finished = false
        start()
    }
}

@Composable
fun LinuxSetupScreen(
    showSkip: Boolean,
    onFinished: () -> Unit,
    onSkip: () -> Unit = {},
    vm: LinuxSetupViewModel = viewModel(),
) {
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pickZip(uri)
    }
    val arm64 = Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a"
    val scroll = rememberScrollState()
    val frame = if (showSkip) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().then(frame)) {
            if (showSkip) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onSkip, enabled = !vm.running) { Text("Skip") }
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(if (showSkip) 8.dp else 20.dp))
                Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(84.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Terminal, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(42.dp))
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("Apna Linux environment set up karo", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Agent APK build, git aur shell commands app ke andar apne Linux mein chalata hai. Termux ki zaroorat nahi.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))

                if (vm.finished) {
                    DoneCard(vm)
                } else {
                    val locked = vm.running
                    OptionCard(
                        Icons.Rounded.CloudDownload, "Full environment", "Recommended · ~200 MB + Android SDK ~1 GB",
                        "bash, Java 17, git, aapt2 aur SDK setup: Gradle se APK banane ke liye tayyar.",
                        selected = vm.choice == SetupChoice.Full, enabled = !locked,
                    ) { vm.choice = SetupChoice.Full }
                    Spacer(Modifier.height(12.dp))
                    OptionCard(
                        Icons.Rounded.FlashOn, "Minimal", "~33 MB",
                        "Sirf saaf base: shell, coreutils, curl. APK build isse nahi hoti.",
                        selected = vm.choice == SetupChoice.Minimal, enabled = !locked,
                    ) { vm.choice = SetupChoice.Minimal }
                    Spacer(Modifier.height(12.dp))
                    OptionCard(
                        Icons.Rounded.FolderZip, "ZIP file se", vm.zipName,
                        "Apna banaya hua bootstrap ya backup is phone se chuno.",
                        selected = vm.choice == SetupChoice.Zip, enabled = !locked,
                    ) {
                        vm.choice = SetupChoice.Zip
                        if (vm.zipFile == null) zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                    }
                    if (vm.choice == SetupChoice.Zip && vm.zipFile != null && !locked) {
                        TextButton(onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }) {
                            Text("Dusri ZIP chuno")
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        (if (arm64) "arm64-v8a" else "⚠ ${Build.SUPPORTED_ABIS.firstOrNull()} — bootstrap sirf aarch64 ke liye hai") +
                            " · Ubuntu chroot (root) abhi nahi hai",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (vm.running || vm.error != null || (vm.log.isNotBlank() && !vm.finished)) {
                    Spacer(Modifier.height(16.dp))
                    ProgressCard(vm)
                }
                Spacer(Modifier.height(16.dp))
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                when {
                    vm.finished -> {
                        Button(onClick = onFinished, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text("Tayyar hai — aage chalo") }
                        if (!showSkip) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = vm::reinstall, enabled = !vm.running, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                Text("Dobara install karo")
                            }
                        }
                    }
                    vm.running -> OutlinedButton(onClick = vm::cancel, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text("Rokho") }
                    else -> {
                        Button(
                            onClick = vm::start,
                            enabled = arm64 && (vm.choice != SetupChoice.Zip || vm.zipFile != null || vm.baseInstalled),
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                        ) {
                            Icon(Icons.Rounded.Download, null)
                            Spacer(Modifier.size(8.dp))
                            Text(
                                when {
                                    vm.baseInstalled -> "SDK setup poora karo"
                                    vm.choice == SetupChoice.Minimal -> "Install (~33 MB)"
                                    vm.choice == SetupChoice.Zip -> "ZIP se install karo"
                                    else -> "Install (~200 MB + SDK)"
                                },
                            )
                        }
                        if (!showSkip && vm.baseInstalled) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = vm::reinstall, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                Text("Dobara install karo (upar ka option chuno)")
                            }
                        }
                        if (showSkip) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Skip for now") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = border,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
            }
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(4.dp))
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ProgressCard(vm: LinuxSetupViewModel) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (vm.running) {
                Text(vm.step, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
            }
            vm.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
            }
            if (vm.log.isNotBlank()) {
                Text(
                    vm.log.lines().takeLast(8).joinToString("\n"),
                    fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DoneCard(vm: LinuxSetupViewModel) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.size(14.dp))
            Column {
                Text("Linux environment tayyar hai", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (vm.choice == SetupChoice.Minimal) "Sirf base install hai (APK build ke liye Full chahiye)."
                    else "Ab agent se kaho: \"app banao aur build_apk karo\".",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
