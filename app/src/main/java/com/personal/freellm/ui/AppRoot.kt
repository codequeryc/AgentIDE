package com.personal.freellm.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.freellm.agent.AgentViewModel

/** The Agent is the whole app; Settings is a second screen opened from the top bar. */
@Composable
fun AppRoot(vm: MainViewModel = viewModel(), agent: AgentViewModel = viewModel()) {
    val context = LocalContext.current
    // First launch: offer the Linux build environment once (Skip remembers the choice).
    var showSetup by remember { mutableStateOf(LinuxSetupPrefs.needsSetup(context)) }
    var inSettings by rememberSaveable { mutableStateOf(false) }
    var startPage by rememberSaveable { mutableStateOf(SettingsPage.Root) }

    if (showSetup) {
        LinuxSetupScreen(
            showSkip = true,
            onFinished = { showSetup = false },
            onSkip = { LinuxSetupPrefs.markSkipped(context); showSetup = false },
        )
    } else if (inSettings) {
        SettingsScreen(vm, agent, start = startPage, onBack = { inSettings = false })
    } else {
        AgentScreen(agent, onOpenSettings = { page -> startPage = page; inSettings = true })
    }
}
