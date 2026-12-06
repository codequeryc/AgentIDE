package com.personal.freellm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.freellm.data.Provider

@Composable
fun ProvidersScreen(vm: MainViewModel) {
    val providers by vm.providers.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Provider?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Provider?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "Upar wala provider pehle try hota hai. Fail ya rate-limit par router agla try karta hai. " +
                    "Har provider mein comma se kai models likh sakte hain.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row {
                TextButton(onClick = {
                    editingIsNew = true
                    editing = Provider(
                        id = "custom-${System.currentTimeMillis()}",
                        name = "Custom",
                        baseUrl = "https://",
                        modelsCsv = "",
                    )
                }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Custom provider")
                }
                TextButton(onClick = { vm.restoreDefaults() }) {
                    Icon(Icons.Rounded.Restore, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore defaults")
                }
            }
        }
        items(providers, key = { it.id }) { p ->
            ProviderCard(
                p = p,
                keyCount = vm.keyCount(p),
                testResult = vm.testResults[p.id],
                onToggle = { vm.setEnabled(p.id, it) },
                onUp = { vm.moveProvider(p.id, -1) },
                onDown = { vm.moveProvider(p.id, 1) },
                onEdit = { editingIsNew = false; editing = p },
                onTest = { vm.testProvider(p) },
                onDelete = { confirmDelete = p },
            )
        }
    }

    editing?.let { p ->
        EditProviderDialog(
            initial = p,
            isNew = editingIsNew,
            onDismiss = { editing = null },
            onSave = { updated, key, append ->
                vm.saveProvider(updated, key, append)
                editing = null
            },
        )
    }

    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${p.name}?") },
            text = { Text("Is ki saved API key bhi delete ho jayegi.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteProvider(p.id); confirmDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ProviderCard(
    p: Provider,
    keyCount: Int,
    testResult: String?,
    onToggle: (Boolean) -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        p.models.joinToString(", ").ifEmpty { "No model set" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val tint = if (p.hasKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        Icon(
                            if (p.hasKey) Icons.Rounded.Lock else Icons.Rounded.WarningAmber,
                            contentDescription = null, tint = tint, modifier = Modifier.size(14.dp),
                        )
                        Text(
                            if (p.hasKey) "$keyCount key${if (keyCount == 1) "" else "s"} saved (encrypted)" else "No API key",
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
                Switch(checked = p.enabled, onCheckedChange = onToggle)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                IconButton(onClick = onUp) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up") }
                IconButton(onClick = onDown) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down") }
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edit") }
                IconButton(onClick = onTest, enabled = p.hasKey) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Test") }
                IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete") }
            }
            if (p.signupUrl.isNotBlank() && !p.hasKey) {
                TextButton(onClick = { runCatching { uriHandler.openUri(p.signupUrl) } }) {
                    Text("Free key yahan se lein")
                }
            }
            testResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun EditProviderDialog(
    initial: Provider,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (Provider, String?, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var models by remember { mutableStateOf(initial.modelsCsv) }
    var key by remember { mutableStateOf("") }
    var append by remember { mutableStateOf(initial.hasKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add provider" else "Edit ${initial.name}") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(
                    baseUrl, { baseUrl = it },
                    label = { Text("Base URL (…/v1)") }, singleLine = true,
                )
                OutlinedTextField(
                    models, { models = it },
                    label = { Text("Model ids (comma separated)") },
                )
                OutlinedTextField(
                    key, { key = it },
                    label = { Text(if (initial.hasKey) "Nayi API keys (blank = purani rakho)" else "API keys (ek line mein ek)") },
                    minLines = 3,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Text(
                    "Kai keys daal sakte ho (alag Gmail accounts ki) — har key ek nayi line mein. " +
                        "Router keys ko baari-baari use karta hai aur ek ka limit khatam ho to agli par chala jata hai.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (initial.hasKey) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = append, onCheckedChange = { append = it })
                        Text(
                            if (append) "Purani keys ke saath jodo" else "Purani keys ki jagah replace karo",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                Text(
                    "Provider OpenAI-compatible hona chahiye (/chat/completions).",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && baseUrl.startsWith("http") && models.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(name = name.trim(), baseUrl = baseUrl.trim(), modelsCsv = models.trim()),
                        key.trim().ifEmpty { null },
                        append,
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
