package com.personal.freellm.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.freellm.agent.AgentViewModel
import com.personal.freellm.agent.ShizukuShell
import com.personal.freellm.data.AppSettings
import rikka.shizuku.Shizuku

enum class SettingsPage(val title: String) {
    Root("Settings"),
    Keys("API keys"),
    Agent("Agent"),
    Memory("Memory"),
    Server("Local API server"),
    Stats("Usage"),
    Appearance("Appearance"),
    Linux("Linux environment"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, agent: AgentViewModel, start: SettingsPage, onBack: () -> Unit) {
    var page by rememberSaveable(start) { mutableStateOf(start) }
    val startedOnRoot = start == SettingsPage.Root

    fun goBack() {
        // Opened straight on a sub page (e.g. "Add key" banner): back returns to the agent.
        if (page == SettingsPage.Root || !startedOnRoot) onBack() else page = SettingsPage.Root
    }
    BackHandler { goBack() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(page.title) },
                navigationIcon = {
                    IconButton(onClick = { goBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            when (page) {
                SettingsPage.Root -> SettingsRoot(vm, agent, onOpen = { page = it })
                SettingsPage.Keys -> ProvidersScreen(vm)
                SettingsPage.Agent -> AgentSettingsPage(agent)
                SettingsPage.Memory -> MemoryPage(agent)
                SettingsPage.Server -> ServerScreen(vm)
                SettingsPage.Stats -> StatsScreen(vm)
                SettingsPage.Appearance -> AppearancePage(agent.settings)
                SettingsPage.Linux -> LinuxSetupScreen(showSkip = false, onFinished = {})
            }
        }
    }
}

@Composable
private fun SettingsRoot(vm: MainViewModel, agent: AgentViewModel, onOpen: (SettingsPage) -> Unit) {
    val providers by vm.providers.collectAsStateWithLifecycle()
    val running by vm.serverRunning.collectAsStateWithLifecycle()
    val ready = providers.count { it.enabled && it.hasKey }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        SettingsItem(
            Icons.Rounded.Key, "API keys",
            "$ready / ${providers.size} providers tayyar",
            onClick = { onOpen(SettingsPage.Keys) },
        )
        SettingsItem(
            Icons.Rounded.SmartToy, "Agent",
            "Model, workspace, skills, phone control, chats",
            onClick = { onOpen(SettingsPage.Agent) },
        )
        SettingsItem(
            Icons.Rounded.Psychology, "Memory",
            if (agent.memory.items.isEmpty()) "Agent ki yaadein aur custom instructions"
            else "${agent.memory.items.size} yaadein saved",
            onClick = { onOpen(SettingsPage.Memory) },
        )
        SettingsItem(
            Icons.Rounded.Dns, "Local API server",
            if (running) "Chal raha hai" else "Band hai",
            onClick = { onOpen(SettingsPage.Server) },
        )
        SettingsItem(Icons.Rounded.BarChart, "Usage", "Requests, tokens, cooldowns", onClick = { onOpen(SettingsPage.Stats) })
        SettingsItem(Icons.Rounded.Terminal, "Linux environment", "APK build ke liye app ka apna Linux", onClick = { onOpen(SettingsPage.Linux) })
        SettingsItem(Icons.Rounded.Palette, "Appearance", "Material You theme", onClick = { onOpen(SettingsPage.Appearance) })
    }
}

@Composable
private fun AgentSettingsPage(vm: AgentViewModel) {
    val context = LocalContext.current
    val providers by vm.providers.collectAsStateWithLifecycle()
    val usable = providers.filter { it.enabled && it.hasKey }
    var hasAccess by remember { mutableStateOf(hasStorageAccess(context)) }
    var shizuku by remember { mutableStateOf(ShizukuShell.state()) }
    var editWorkspace by remember { mutableStateOf(false) }
    var showSkills by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val refresh = { shizuku = ShizukuShell.state() }
        val onBinder = Shizuku.OnBinderReceivedListener { refresh() }
        val onDead = Shizuku.OnBinderDeadListener { refresh() }
        val onPerm = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }
        Shizuku.addBinderReceivedListenerSticky(onBinder)
        Shizuku.addBinderDeadListener(onDead)
        Shizuku.addRequestPermissionResultListener(onPerm)
        onDispose {
            Shizuku.removeBinderReceivedListener(onBinder)
            Shizuku.removeBinderDeadListener(onDead)
            Shizuku.removeRequestPermissionResultListener(onPerm)
        }
    }
    LifecycleResumeEffect(Unit) {
        hasAccess = hasStorageAccess(context)
        shizuku = ShizukuShell.state()
        if (hasAccess) vm.refreshSkills()
        onPauseOrDispose { }
    }
    val legacyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { hasAccess = hasStorageAccess(context) }

    val options = modelOptions(usable)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        // Model
        Box {
            SettingsItem(
                Icons.Rounded.Tune, "Model",
                options.firstOrNull { it.first == vm.model }?.second ?: "Auto",
                onClick = { modelMenu = true },
            )
            DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                options.forEach { (id, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { vm.updateModel(id); modelMenu = false })
                }
            }
        }

        // Storage
        SettingsItem(
            Icons.Rounded.Storage, "Storage access",
            if (hasAccess) "Mili hui hai" else "Projects banane ke liye \"All files access\" chahiye",
            trailing = {
                if (hasAccess) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                } else {
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= 30) openAllFilesSettings(context)
                        else legacyPermission.launch(
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        )
                    }) { Text("Allow") }
                }
            },
        )

        // Shizuku
        SettingsItem(
            Icons.Rounded.Smartphone, "Phone control (Shizuku)",
            when (shizuku) {
                ShizukuShell.State.READY -> "ON: agent apps aur screen control kar sakta hai"
                ShizukuShell.State.NOT_RUNNING ->
                    "Shizuku chal nahi raha. Shizuku app kholein, Wireless debugging ya root se Start karein."
                else -> "Shizuku chal raha hai, agent ko permission dein."
            },
            trailing = {
                when (shizuku) {
                    ShizukuShell.State.READY -> Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    ShizukuShell.State.NOT_RUNNING -> {}
                    else -> Button(onClick = { ShizukuShell.requestPermission() }) { Text("Allow") }
                }
            },
        )

        // Workspace
        SettingsItem(
            Icons.Rounded.Folder, "Workspace folder",
            vm.workspacePath.substringAfter("/storage/emulated/0/"),
            onClick = { editWorkspace = true },
        )

        // Skills
        SettingsItem(
            Icons.Rounded.School, "Skills",
            "${vm.skillSources.values.sum()} installed (GitHub se install karein)",
            onClick = { vm.refreshSkills(); showSkills = true },
        )

        // Chats
        SettingsItem(
            Icons.Rounded.History, "Saved chats",
            "${vm.sessions.size} chats: sab khud save hoti hain",
            trailing = {
                TextButton(onClick = { confirmDeleteAll = true }, enabled = vm.sessions.isNotEmpty() && !vm.running) {
                    Text("Delete all")
                }
            },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Saari chats delete karein?") },
            text = { Text("Ye wapas nahi aayengi. Agent ki memory delete nahi hogi.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteAllSessions(); confirmDeleteAll = false }) { Text("Delete all") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel") } },
        )
    }

    if (showSkills) {
        var url by rememberSaveable { mutableStateOf("") }
        var confirmRemove by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showSkills = false },
            title = { Text("Skills") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "GitHub repo ka link dein jis mein SKILL.md wale skills hon. App download karke " +
                            "${vm.skillManager.skillsDir.path} mein install karegi. Agent zaroorat par khud sahi skill parhega.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("GitHub link") },
                        placeholder = { Text("https://github.com/owner/repo") },
                        singleLine = true,
                        enabled = hasAccess && !vm.installingSkills,
                    )
                    Button(
                        onClick = { vm.installSkills(url) },
                        enabled = hasAccess && url.isNotBlank() && !vm.installingSkills,
                    ) { Text(if (vm.installingSkills) "Installing…" else "Install / Update") }
                    if (vm.installingSkills) LinearProgressIndicator(Modifier.fillMaxWidth())
                    vm.skillStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (!hasAccess) {
                        Text("Pehle storage permission dein.", color = MaterialTheme.colorScheme.error)
                    }
                    Text("Installed", style = MaterialTheme.typography.titleSmall)
                    if (vm.skillSources.isEmpty()) {
                        Text("Abhi koi skill install nahi.", style = MaterialTheme.typography.bodySmall)
                    }
                    vm.skillSources.forEach { (source, count) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$source ($count)", modifier = Modifier.weight(1f))
                            TextButton(onClick = { confirmRemove = source }) { Text("Remove") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSkills = false }) { Text("Done") } },
        )
        confirmRemove?.let { source ->
            AlertDialog(
                onDismissRequest = { confirmRemove = null },
                title = { Text("Remove $source?") },
                text = { Text("Is ke saare skills phone se delete ho jayenge.") },
                confirmButton = {
                    TextButton(onClick = { vm.deleteSkillSource(source); confirmRemove = null }) { Text("Remove") }
                },
                dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
            )
        }
    }

    if (editWorkspace) {
        var path by remember { mutableStateOf(vm.workspacePath) }
        AlertDialog(
            onDismissRequest = { editWorkspace = false },
            title = { Text("Workspace folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(path, { path = it }, singleLine = false)
                    Text(
                        "Agent naye projects isi folder mein banayega. Ye /storage/emulated/0 ke andar hona chahiye.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.updateWorkspace(path); editWorkspace = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editWorkspace = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MemoryPage(agent: AgentViewModel) {
    val memory = agent.memory
    val settings = agent.settings
    var custom by remember { mutableStateOf(settings.customInstructions) }
    var newFact by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Agent jo cheezein yaad rakhta hai wo har nayi chat mein saath rehti hain. " +
                    "Agent khud bhi \"yaad rakho\" kehne par yahan save karta hai.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            OutlinedTextField(
                value = custom,
                onValueChange = { custom = it; settings.updateCustomInstructions(it) },
                label = { Text("Custom instructions") },
                placeholder = { Text("Jaise: mujhe Roman Urdu mein short jawab do") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item { SectionLabel("Yaadein (${memory.items.size})") }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newFact,
                    onValueChange = { newFact = it },
                    label = { Text("Nayi yaad add karein") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    onClick = { memory.add(newFact); newFact = "" },
                    enabled = newFact.isNotBlank(),
                    modifier = Modifier.padding(start = 8.dp),
                ) { Icon(Icons.Rounded.Add, contentDescription = "Add") }
            }
        }
        if (memory.items.isEmpty()) {
            item {
                Text(
                    "Abhi kuch yaad nahi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(memory.items.toList().asReversed(), key = { it.id }) { m ->
            AppCard(Modifier.fillMaxWidth()) {
                ListItem(
                    headlineContent = { Text(m.text) },
                    trailingContent = {
                        IconButton(onClick = { memory.remove(m.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Forget")
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
        if (memory.items.isNotEmpty()) {
            item {
                OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Saari yaadein mita dein")
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Saari yaadein mita dein?") },
            text = { Text("Agent in cheezon ko bhool jayega.") },
            confirmButton = { TextButton(onClick = { memory.clear(); confirmClear = false }) { Text("Mita do") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AppearancePage(settings: AppSettings) {
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionLabel("Theme")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
                FilterChip(
                    selected = settings.themeMode == key,
                    onClick = { settings.updateThemeMode(key) },
                    label = { Text(label) },
                    leadingIcon = if (settings.themeMode == key) {
                        { Icon(Icons.Rounded.Done, null, Modifier.size(18.dp)) }
                    } else null,
                )
            }
        }
        AppCard(Modifier.fillMaxWidth()) {
            SettingsItem(
                Icons.Rounded.Palette, "Dynamic color",
                if (dynamicAvailable) "Wallpaper ke rang se poori app ka theme (Material You)"
                else "Android 12 ya naya chahiye",
                trailing = {
                    Switch(
                        checked = settings.dynamicColor && dynamicAvailable,
                        onCheckedChange = { settings.updateDynamicColor(it) },
                        enabled = dynamicAvailable,
                    )
                },
            )
        }
    }
}
