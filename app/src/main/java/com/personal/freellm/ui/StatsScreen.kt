package com.personal.freellm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.freellm.data.ProviderStats
import kotlinx.coroutines.delay

@Composable
fun StatsScreen(vm: MainViewModel) {
    val providers by vm.providers.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()

    // Tick once a second so cooldown timers count down.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val cooldowns = remember(now) { vm.cooldowns() }

    val total = stats.values.fold(ProviderStats()) { acc, s ->
        acc.copy(requests = acc.requests + s.requests, ok = acc.ok + s.ok, failed = acc.failed + s.failed, tokens = acc.tokens + s.tokens)
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Is session ka total", fontWeight = FontWeight.SemiBold)
                    Text("Requests: ${total.requests}   ok ${total.ok}   failed ${total.failed}")
                    Text("Tokens: ${total.tokens}")
                    Row {
                        TextButton(onClick = { vm.resetStats() }) { Text("Reset stats") }
                        TextButton(onClick = { vm.clearCooldowns() }) { Text("Clear cooldowns") }
                    }
                }
            }
        }
        items(providers, key = { it.id }) { p ->
            val s = stats[p.id] ?: ProviderStats()
            val cooling = cooldowns.filterKeys { it.startsWith("${p.id}|") }
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    Text("Requests ${s.requests} · ok ${s.ok} · failed ${s.failed} · tokens ${s.tokens}",
                        style = MaterialTheme.typography.bodySmall)
                    if (s.requests > 0) {
                        Text("Last: ${s.lastModel ?: "-"} · ${s.lastLatencyMs} ms",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    cooling.forEach { (k, until) ->
                        val secs = ((until - now) / 1000).coerceAtLeast(0)
                        Text("${k.substringAfter('|')} cooldown: ${secs}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary)
                    }
                    s.lastError?.let {
                        Text("Last error: $it", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
