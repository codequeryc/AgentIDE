package com.personal.freellm.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Suppress("DEPRECATION") // LocalClipboardManager is fine for plain text
@Composable
fun ServerScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val running by vm.serverRunning.collectAsStateWithLifecycle()
    val error by vm.serverError.collectAsStateWithLifecycle()
    val key by vm.unifiedKey.collectAsStateWithLifecycle()
    var portText by remember { mutableStateOf(vm.port.toString()) }
    val baseUrl = "http://127.0.0.1:${vm.port}/v1"

    fun copy(label: String, value: String) {
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    // Android 13+ needs notification permission to show the "server running" notice.
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.startServer(context)
    }

    fun start() {
        portText.toIntOrNull()?.let { vm.setPort(it) }
        val needsAsk = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsAsk) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.startServer(context)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Local API server", fontWeight = FontWeight.SemiBold)
                Text(
                    "Server on karne se isi phone ki doosri apps (Termux, chat apps, coding tools) " +
                        "is router ko OpenAI API ki tarah use kar sakti hain. Sirf 127.0.0.1 par sunta hai, " +
                        "WiFi par bahar se access nahi hota.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (running) "Running" else "Stopped",
                        modifier = Modifier.weight(1f),
                    )
                    if (running) {
                        OutlinedButton(onClick = { vm.stopServer(context) }) { Text("Stop") }
                    } else {
                        Button(onClick = { start() }) { Text("Start") }
                    }
                }
                if (!running) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }

        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Base URL", fontWeight = FontWeight.SemiBold)
                SelectionContainer { Text(baseUrl, fontFamily = FontFamily.Monospace) }
                TextButton(onClick = { copy("URL", baseUrl) }) { Text("Copy URL") }

                Text("API key", fontWeight = FontWeight.SemiBold)
                SelectionContainer { Text(key, fontFamily = FontFamily.Monospace) }
                Row {
                    TextButton(onClick = { copy("Key", key) }) { Text("Copy key") }
                    TextButton(onClick = { vm.regenerateKey() }) { Text("New key") }
                }
                Text(
                    "Model: \"auto\", ya provider id (jaise \"groq\"), ya \"groq/llama-3.3-70b-versatile\".",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Example (Termux)", fontWeight = FontWeight.SemiBold)
                val curl = """curl $baseUrl/chat/completions \
  -H "Authorization: Bearer $key" \
  -H "Content-Type: application/json" \
  -d '{"model":"auto","messages":[{"role":"user","content":"Salam!"}]}'"""
                SelectionContainer {
                    Text(curl, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { copy("Command", curl) }) { Text("Copy command") }
            }
        }

        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Background mein chalta rahe", fontWeight = FontWeight.SemiBold)
                Text(
                    "Kuch phones (Xiaomi, Oppo, Vivo, Samsung) background apps band kar dete hain. " +
                        "Is app ko battery optimization se nikal dein.",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text("Battery settings kholein") }
            }
        }
    }
}
