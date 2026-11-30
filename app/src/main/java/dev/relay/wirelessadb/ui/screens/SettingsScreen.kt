package dev.relay.wirelessadb.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import dev.relay.wirelessadb.BuildConfig
import dev.relay.wirelessadb.core.model.BatPairingCodePolicy
import dev.relay.wirelessadb.core.model.TerminalType
import dev.relay.wirelessadb.core.model.ThemeMode
import dev.relay.wirelessadb.ui.RelayUiState
import dev.relay.wirelessadb.ui.components.SectionLabel
import dev.relay.wirelessadb.ui.theme.RelayMonoStyle
import dev.relay.wirelessadb.ui.theme.RelayThemeTokens

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: RelayUiState,
    onRunRootDiagnostics: () -> Unit,
    onDisableDeveloperOptions: () -> Unit,
    onSetAutoRefreshInterval: (Int) -> Unit,
    onSetPreferredTerminal: (TerminalType) -> Unit,
    onSetIncludePathGuidance: (Boolean) -> Unit,
    onSetIncludeVerification: (Boolean) -> Unit,
    onSetBatPairingPolicy: (BatPairingCodePolicy) -> Unit,
    onSetKeepScreenAwake: (Boolean) -> Unit,
    onSetHapticFeedback: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onOpenTroubleshooting: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val ext = RelayThemeTokens.extendedColors
    val settings = state.settings
    val refreshOptions = listOf(0 to "Manual", 5 to "5s", 10 to "10s", 30 to "30s", 60 to "60s")

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
        topBar = {
            LargeTopAppBar(
                title = { Text(text = "Settings", maxLines = 1) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Root Access Diagnostics Section
            item(key = "settings_root_diag") {
                SectionLabel("Root & system integration")
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Root access diagnostics",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "${state.rootInfo.status.name} · ${state.rootInfo.provider.displayName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = onRunRootDiagnostics,
                            enabled = !state.isRunningRootDiagnostics,
                            shape = RoundedCornerShape(50),
                        ) {
                            if (state.isRunningRootDiagnostics) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Running diagnostics…")
                            } else {
                                Text("Run root diagnostics")
                            }
                        }

                        if (state.rootDiagnostics.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            state.rootDiagnostics.forEach { check ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = if (check.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (check.passed) ext.success else MaterialTheme.colorScheme.error,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = check.title,
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = check.detail,
                                            style = RelayMonoStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Column {
                                    Text(
                                        text = "Developer Options bypass",
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        text = if (state.wirelessState.developerOptionsEnabled) {
                                            "Currently On — Relay does not need it enabled"
                                        } else {
                                            "Off — Relay toggles USB & Wireless ADB directly"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (state.rootInfo.isGranted && state.wirelessState.developerOptionsEnabled) {
                                TextButton(onClick = onDisableDeveloperOptions) {
                                    Text("Turn off")
                                }
                            }
                        }
                    }
                }
            }

            // Monitoring & Setup Section
            item(key = "settings_monitoring") {
                SectionLabel("Monitoring & setup")
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Automatic refresh interval",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Foreground monitoring only — pauses automatically when Relay leaves the screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                refreshOptions.forEach { (sec, label) ->
                                    FilterChip(
                                        selected = settings.autoRefreshIntervalSeconds == sec,
                                        onClick = { onSetAutoRefreshInterval(sec) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.ScreenLockPortrait,
                            title = "Keep screen awake during setup",
                            subtitle = "Prevents screen timeout while reading ports or pairing codes",
                            checked = settings.keepScreenAwakeDuringSetup,
                            onCheckedChange = onSetKeepScreenAwake,
                        )
                    }
                }
            }

            // Windows Terminal & Export Preferences
            item(key = "settings_windows") {
                SectionLabel("Windows commands & .bat export")
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Preferred Windows terminal",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                TerminalType.entries.forEachIndexed { idx, term ->
                                    SegmentedButton(
                                        selected = settings.preferredTerminal == term,
                                        onClick = { onSetPreferredTerminal(term) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = TerminalType.entries.size,
                                        ),
                                    ) {
                                        Text(term.label)
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.Terminal,
                            title = "Include ADB PATH detection in .bat",
                            subtitle = "Automatically probes %LOCALAPPDATA%\\Android\\Sdk\\platform-tools if adb is missing from PATH",
                            checked = settings.includePathGuidanceInExport,
                            onCheckedChange = onSetIncludePathGuidance,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.CheckCircle,
                            title = "Include `adb devices -l` in .bat",
                            subtitle = "Verifies attached device status after connecting",
                            checked = settings.includeVerificationInExport,
                            onCheckedChange = onSetIncludeVerification,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Temporary pairing code handling in .bat",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Temporary pairing codes are never written into exported files.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            BatPairingCodePolicy.entries.forEach { policy ->
                                FilterChip(
                                    selected = settings.batPairingCodePolicy == policy,
                                    onClick = { onSetBatPairingPolicy(policy) },
                                    label = { Text(policy.label) },
                                )
                            }
                        }
                    }
                }
            }

            // Appearance & Feedback
            item(key = "settings_appearance") {
                SectionLabel("Appearance & feedback")
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DarkMode,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Theme",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                ThemeMode.entries.forEachIndexed { idx, mode ->
                                    SegmentedButton(
                                        selected = settings.themeMode == mode,
                                        onClick = { onSetThemeMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = ThemeMode.entries.size,
                                        ),
                                    ) {
                                        Text(
                                            when (mode) {
                                                ThemeMode.System -> "System"
                                                ThemeMode.Light -> "Light"
                                                ThemeMode.Dark -> "Dark"
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.ColorLens,
                            title = "Dynamic color (Material You)",
                            subtitle = "Derive color palette from your Android wallpaper",
                            checked = settings.dynamicColorEnabled,
                            onCheckedChange = onSetDynamicColor,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        SettingsSwitchRow(
                            icon = Icons.Rounded.Vibration,
                            title = "Haptic feedback",
                            subtitle = "Tactile confirmation on primary actions and copies",
                            checked = settings.hapticFeedbackEnabled,
                            onCheckedChange = onSetHapticFeedback,
                        )
                    }
                }
            }

            // Support & About
            item(key = "settings_about") {
                SectionLabel("Help & about")
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenTroubleshooting)
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Troubleshooting & ADB diagnostics",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = "Fixes for root, Wi-Fi, pairing, refused connections, and Windows PATH",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Relay ${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Package: ${BuildConfig.APPLICATION_ID}",
                                    style = RelayMonoStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Local-only Wireless ADB Manager. No telemetry, no background daemons, and temporary pairing codes are never stored.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
