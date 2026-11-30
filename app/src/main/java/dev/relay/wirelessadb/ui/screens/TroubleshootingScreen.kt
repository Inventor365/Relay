package dev.relay.wirelessadb.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.core.model.TroubleshootingActionType
import dev.relay.wirelessadb.core.model.TroubleshootingCategory
import dev.relay.wirelessadb.ui.RelayUiState
import dev.relay.wirelessadb.ui.components.DiagnosticCard
import dev.relay.wirelessadb.ui.components.StatusPill
import dev.relay.wirelessadb.ui.components.StatusTone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TroubleshootingScreen(
    state: RelayUiState,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onAction: (TroubleshootingActionType) -> Unit,
    onCopyCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedCategory by rememberSaveable { mutableStateOf(TroubleshootingCategory.All) }

    val activeCount = remember(state.troubleshootingItems) {
        state.troubleshootingItems.count { it.isActiveOnDevice }
    }

    val filteredItems = remember(state.troubleshootingItems, selectedCategory) {
        when (selectedCategory) {
            TroubleshootingCategory.All -> state.troubleshootingItems
            TroubleshootingCategory.Active -> state.troubleshootingItems.filter { it.isActiveOnDevice }
            else -> state.troubleshootingItems.filter { it.category == selectedCategory }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Troubleshooting") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-check diagnostics")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live Diagnostic Summary Header
            item(key = "diag_summary") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = if (activeCount > 0) {
                                "$activeCount active issue${if (activeCount > 1) "s" else ""} detected"
                            } else {
                                "Device checks healthy"
                            },
                            tone = if (activeCount > 0) StatusTone.Warning else StatusTone.Success,
                            icon = if (activeCount > 0) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                        )
                        Text(
                            text = if (activeCount > 0) {
                                "Active issues are automatically pinned to the top. Tap any card to view root causes and step-by-step fixes."
                            } else {
                                "Root, Wi-Fi, and Wireless Debugging checks look clear. Browse Windows-side or pairing guides below if your PC cannot connect."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Category Filter Row
            item(key = "diag_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TroubleshootingCategory.entries.forEach { cat ->
                        val label = if (cat == TroubleshootingCategory.Active && activeCount > 0) {
                            "${cat.label} ($activeCount)"
                        } else {
                            cat.label
                        }
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(label) },
                        )
                    }
                }
            }

            if (filteredItems.isEmpty()) {
                item(key = "diag_empty") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "No active issues detected",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Switch to All to browse every Android & Windows Wireless ADB diagnostic guide.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(filteredItems, key = { it.id }) { item ->
                    DiagnosticCard(
                        item = item,
                        onAction = onAction,
                        onCopyCommand = onCopyCommand,
                    )
                }
            }

            item(key = "diag_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
