package com.personal.freellm.ui

import android.Manifest
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.content.Context
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Settings as SettingsIcon
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.freellm.agent.AgentEvent
import com.personal.freellm.agent.AttachUtil
import com.personal.freellm.agent.AgentViewModel
import com.personal.freellm.agent.EventKind
import com.personal.freellm.data.ChatSummary
import java.text.DateFormat
import java.util.Date

internal fun hasStorageAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

internal fun openAllFilesSettings(context: Context) {
    val specific = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(specific) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

/** Copies an image URI into app cache right away (keyboard/clipboard URI permissions are short-lived). */
internal fun cacheImage(context: Context, uri: Uri): Uri? {
    val f = java.io.File(context.cacheDir, "paste_${System.nanoTime()}.img")
    val ok = runCatching {
        context.contentResolver.openInputStream(uri)?.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        f.length() > 0
    }.getOrDefault(false)
    return if (ok) Uri.fromFile(f) else null
}

/** (id, label) pairs for the model picker. */
internal fun modelOptions(usable: List<com.personal.freellm.data.Provider>): List<Pair<String, String>> = buildList {
    add("auto" to "Auto")
    usable.forEach { p ->
        add(p.id to "${p.name} (any)")
        p.models.forEach { m -> add("${p.id}/$m" to "${p.name} · $m") }
    }
}

private val defaultSuggestions = listOf(
    "Ek snake game banao HTML5 mein, touch controls ke saath",
    "Android to-do app banao Compose mein, data save ho",
    "WhatsApp kholo",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AgentScreen(vm: AgentViewModel, onOpenSettings: (SettingsPage) -> Unit) {
    val context = LocalContext.current
    val providers by vm.providers.collectAsStateWithLifecycle()
    val usable = providers.filter { it.enabled && it.hasKey }
    var hasAccess by remember { mutableStateOf(hasStorageAccess(context)) }
    val inputState = rememberTextFieldState()
    val input = inputState.text.toString()
    var pickedImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pickedFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var attachMenu by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    fun closeDrawer() { scope.launch { drawerState.close() } }
    BackHandler(enabled = drawerState.isOpen) { closeDrawer() }
    LaunchedEffect(drawerState.currentValue) {
        if (drawerState.currentValue == DrawerValue.Open) vm.refreshSessions()
    }
    var confirmDelete by remember { mutableStateOf<ChatSummary?>(null) }
    var modelMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        pickedImages = (pickedImages + uris).distinct().take(AgentViewModel.MAX_IMAGES)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        pickedFiles = (pickedFiles + uris).distinct().take(AgentViewModel.MAX_FILES)
    }

    // Images sent by the keyboard (e.g. Samsung/Gboard clipboard panel) or dragged in land here.
    val imageReceiver = object : ReceiveContentListener {
        override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
            val clip = transferableContent.clipEntry.clipData
            var got = false
            for (i in 0 until clip.itemCount) {
                val uri = clip.getItemAt(i).uri ?: continue
                val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                if (type?.startsWith("image/") != true) continue
                cacheImage(context, uri)?.let {
                    if (pickedImages.size < AgentViewModel.MAX_IMAGES) pickedImages = pickedImages + it
                    got = true
                }
            }
            // Consumed if we took an image; otherwise let the field handle it (plain text).
            return if (got) null else transferableContent
        }
    }

    val legacyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { hasAccess = hasStorageAccess(context) }

    // Re-check permission when coming back from the system settings screen.
    LifecycleResumeEffect(Unit) {
        hasAccess = hasStorageAccess(context)
        if (hasAccess) vm.refreshSkills()
        onPauseOrDispose { }
    }

    LaunchedEffect(vm.events.size, vm.sessionId) {
        if (vm.events.isNotEmpty()) listState.animateScrollToItem(vm.events.size - 1)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    "MyAgent",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                )
                NavigationDrawerItem(
                    label = { Text("New chat") },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    selected = false,
                    onClick = { vm.newSession(); closeDrawer() },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
                Text(
                    "Chats",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                )
                if (vm.sessions.isEmpty()) {
                    Text(
                        "Abhi koi saved chat nahi. Pehla message bhejte hi chat khud save ho jati hai.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 28.dp),
                    )
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(vm.sessions, key = { it.id }) { s ->
                        NavigationDrawerItem(
                            label = { Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = s.id == vm.sessionId,
                            onClick = { vm.openSession(s.id); closeDrawer() },
                            badge = {
                                IconButton(onClick = { confirmDelete = s }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete chat")
                                }
                            },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                NavigationDrawerItem(
                    label = { Text("Settings") },
                    icon = { Icon(Icons.Rounded.SettingsIcon, contentDescription = null) },
                    selected = false,
                    onClick = { closeDrawer(); onOpenSettings(SettingsPage.Root) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).padding(bottom = 8.dp),
                )
            }
        },
    ) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (vm.events.isEmpty()) "MyAgent" else vm.sessionTitle,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        TwoLineMenuIcon()
                    }
                },
                actions = {
                    IconButton(onClick = { vm.newSession() }, enabled = !vm.running) {
                        Icon(Icons.Rounded.Add, contentDescription = "New chat")
                    }
                    IconButton(onClick = { onOpenSettings(SettingsPage.Root) }) {
                        Icon(Icons.Rounded.SettingsIcon, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            if (!hasAccess) {
                AppCard(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Storage permission chahiye", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Agent ko projects banane ke liye \"All files access\" dein. Settings khulegi: " +
                                "wahan \"Allow access to manage all files\" on karein aur wapas aayein.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= 30) {
                                openAllFilesSettings(context)
                            } else {
                                legacyPermission.launch(
                                    arrayOf(
                                        Manifest.permission.READ_EXTERNAL_STORAGE,
                                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                    )
                                )
                            }
                        }) { Text("Permission dein") }
                    }
                }
            } else if (usable.isEmpty()) {
                AppCard(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Koi API key nahi", style = MaterialTheme.typography.titleSmall)
                            Text("Settings mein kam az kam ek provider ki key add karein.", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { onOpenSettings(SettingsPage.Keys) }) {
                            Icon(Icons.Rounded.Key, null, Modifier.size(18.dp))
                            Text("Add key", Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (vm.events.isEmpty()) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome, null,
                            Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "Hello!",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Text(
                            "Aaj main aap ki kya madad karun?",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            (vm.recent.take(2) + defaultSuggestions).distinct().take(4).forEach { s ->
                                SuggestionChip(
                                    onClick = { inputState.setTextAndPlaceCursorAtEnd(s) },
                                    label = { Text(s, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 280.dp)) },
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(vm.events.size) { i -> AgentEventRow(vm.events[i]) }
                    }
                }
            }

            BuildLogPanel(vm)

            if (vm.running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))

            if (pickedImages.isNotEmpty()) {
                LazyRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(pickedImages) { uri ->
                        val bmp = remember(uri) { com.personal.freellm.agent.ImageUtil.decode(context, uri, 200) }
                        Box {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(), contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.align(Alignment.TopEnd).size(22.dp)
                                    .clickable { pickedImages = pickedImages - uri },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Close, "Remove", Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (pickedFiles.isNotEmpty()) {
                LazyRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(pickedFiles) { uri ->
                        val name = remember(uri) { AttachUtil.displayName(context, uri) }
                        InputChip(
                            selected = false,
                            onClick = { pickedFiles = pickedFiles - uri },
                            label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)) },
                            leadingIcon = { Icon(Icons.Rounded.InsertDriveFile, null, Modifier.size(18.dp)) },
                            trailingIcon = { Icon(Icons.Rounded.Close, "Remove", Modifier.size(18.dp)) },
                        )
                    }
                }
            }

            // Input bar
            val options = modelOptions(usable)
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
            ) {
                Column(Modifier.padding(top = 8.dp)) {
                    Box(Modifier.padding(start = 12.dp)) {
                        AssistChip(
                            onClick = { modelMenu = true },
                            label = {
                                Text(
                                    options.firstOrNull { it.first == vm.model }?.second ?: "Auto",
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 220.dp),
                                )
                            },
                            leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                        DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                            options.forEach { (id, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = { vm.updateModel(id); modelMenu = false },
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.padding(start = 4.dp, end = 8.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Box {
                            IconButton(onClick = { attachMenu = true }, enabled = !vm.running) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = "Attach")
                            }
                            DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Images") },
                                    leadingIcon = { Icon(Icons.Rounded.Image, null) },
                                    onClick = { attachMenu = false; pickImages.launch("image/*") },
                                )
                                DropdownMenuItem(
                                    text = { Text("Files") },
                                    leadingIcon = { Icon(Icons.Rounded.InsertDriveFile, null) },
                                    onClick = { attachMenu = false; pickFiles.launch("*/*") },
                                )
                            }
                        }
                        TextField(
                            state = inputState,
                            placeholder = {
                                Text(if (pickedImages.isEmpty() && pickedFiles.isEmpty()) "Kya karna hai?" else "Attachments ke baare mein poochein…")
                            },
                            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                            modifier = Modifier.weight(1f).contentReceiver(imageReceiver),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                            ),
                        )
                        if (vm.running) {
                            FilledTonalIconButton(onClick = { vm.stop() }) {
                                Icon(Icons.Rounded.Stop, contentDescription = "Stop")
                            }
                        } else {
                            FilledIconButton(
                                onClick = { vm.send(input, pickedImages, pickedFiles); inputState.clearText(); pickedImages = emptyList(); pickedFiles = emptyList() },
                                enabled = (input.isNotBlank() || pickedImages.isNotEmpty() || pickedFiles.isNotEmpty()) && hasAccess,
                            ) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send") }
                        }
                    }
                }
            }
        }
    }
    }

    vm.pendingConfirm?.let { req ->
        var left by remember(req) { mutableIntStateOf(req.timeoutSec) }
        LaunchedEffect(req) {
            while (req.timeoutSec > 0 && left > 0) { delay(1000); left-- }
        }
        AlertDialog(
            onDismissRequest = { vm.answerConfirm(false) },
            title = { Text(req.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(req.message)
                    if (req.timeoutSec > 0) {
                        Text(
                            "$left sec mein khud cancel ho jayega",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.answerConfirm(true) }) { Text(req.yesLabel) } },
            dismissButton = { TextButton(onClick = { vm.answerConfirm(false) }) { Text(req.noLabel) } },
        )
    }

    confirmDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Chat delete karein?") },
            text = { Text("\"${s.title}\" hamesha ke liye hat jayegi.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteSession(s.id); confirmDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

/** Two-line "menu" icon (long line over a short one), like the Claude app. */
@Composable
private fun TwoLineMenuIcon() {
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        drawLine(color, Offset(w * 0.17f, h * 0.38f), Offset(w * 0.83f, h * 0.38f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.17f, h * 0.62f), Offset(w * 0.55f, h * 0.62f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

/** Drops leading emoji/symbols so the log shows plain text next to a Material icon. */
private fun plain(text: String): String = text.dropWhile { it.code > 0x2000 || it == ' ' }

@Composable
private fun AgentEventRow(e: AgentEvent) {
    when (e.kind) {
        EventKind.User -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
                modifier = Modifier.widthIn(max = 340.dp),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Thumbs(e)
                    SelectionContainer { Text(e.text) }
                }
            }
        }
        EventKind.Assistant -> Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                SelectionContainer { Text(e.text) }
                e.meta?.let {
                    Text(
                        it, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        EventKind.Tool -> {
            val failed = e.text.startsWith("❌")
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    if (failed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.padding(top = 2.dp).size(14.dp),
                    tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Text(
                    plain(e.text.removePrefix("❌").removePrefix("✓").trimStart()),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        EventKind.Error -> Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(20.dp))
                SelectionContainer { Text(e.text, Modifier.padding(start = 8.dp)) }
            }
        }
        EventKind.Info -> Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                plain(e.text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Thumbs(e)
        }
    }
}

@Composable
private fun Thumbs(e: AgentEvent) {
    if (e.thumbs.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        e.thumbs.forEach { b ->
            Image(
                bitmap = b.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(120.dp).clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}


/** Terminal-style live view of the Gradle build the agent is running in its own Linux environment. */
@Composable
private fun BuildLogPanel(vm: AgentViewModel) {
    val log = vm.buildLog ?: return
    var big by remember { mutableStateOf(false) }
    val scroll = androidx.compose.foundation.rememberScrollState()
    val lines = remember(log) { log.lines().takeLast(120) }
    LaunchedEffect(lines.size, log.length) { scroll.scrollTo(scroll.maxValue) }

    val red = Color(0xFFFF6B6B)
    val green = Color(0xFF7EE787)
    val amber = Color(0xFFE3B341)
    val grey = Color(0xFF8B949E)
    val text = androidx.compose.ui.text.buildAnnotatedString {
        lines.forEachIndexed { i, line ->
            val c = when {
                line.startsWith("e: ") || line.contains("FAILED") || line.contains("error:", true) ||
                    line.startsWith("BUILD FAILED") || line.startsWith("FAILURE") -> red
                line.startsWith("BUILD SUCCESSFUL") -> green
                line.startsWith("w: ") || line.startsWith("WARNING") -> amber
                line.startsWith("> Task") || line.startsWith("> Configure") -> grey
                else -> Color(0xFFE6EDF3)
            }
            pushStyle(androidx.compose.ui.text.SpanStyle(color = c))
            append(line)
            pop()
            if (i != lines.lastIndex) append("\n")
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .background(Color(0xFF0D1117)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (vm.buildRunning) {
                androidx.compose.material3.CircularProgressIndicator(
                    Modifier.size(12.dp), strokeWidth = 2.dp, color = Color(0xFF58A6FF),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                vm.buildTitle,
                color = Color(0xFFE6EDF3),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { big = !big }) {
                Text(if (big) "▼ chhota" else "▲ bada", color = Color(0xFF58A6FF), fontSize = 12.sp)
            }
            if (!vm.buildRunning) {
                IconButton(onClick = { vm.dismissBuildLog() }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, "Band karo", tint = Color(0xFF8B949E), modifier = Modifier.size(16.dp))
                }
            }
        }
        SelectionContainer {
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (big) 420.dp else 150.dp)
                    .verticalScroll(scroll)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
