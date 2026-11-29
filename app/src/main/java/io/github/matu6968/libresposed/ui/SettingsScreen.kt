package io.github.matu6968.libresposed.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import io.github.matu6968.libresposed.R
import io.github.matu6968.libresposed.utils.AppSettings
import io.github.matu6968.libresposed.utils.InstallState
import io.github.matu6968.libresposed.utils.ModuleMarker
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.matu6968.libresposed.utils.ModuleSnapshot
import io.github.matu6968.libresposed.utils.PrefManager
import io.github.matu6968.libresposed.utils.TileRequester
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    snapshot: ModuleSnapshot,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmUninstall by rememberSaveable { mutableStateOf(false) }
    val activated = snapshot.installState == InstallState.Activated

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ChoiceRow(
            icon = Icons.Outlined.Language,
            title = stringResource(R.string.setting_language),
            selected = AppSettings.language(context),
            value = languageLabel(AppSettings.language(context)),
            options = listOf(AppSettings.SYSTEM to stringResource(R.string.setting_follow_system)) +
                AppSettings.bundledLanguages(context).map { it to AppSettings.displayName(it) },
            onSelect = { AppSettings.setLanguage(context, it) },
        )
        ChoiceRow(
            icon = Icons.Outlined.DarkMode,
            title = stringResource(R.string.setting_dark_mode),
            selected = AppSettings.darkMode(context),
            value = darkLabel(AppSettings.darkMode(context)),
            options = listOf(
                AppSettings.SYSTEM to stringResource(R.string.setting_follow_system),
                AppSettings.DARK_ON to stringResource(R.string.setting_dark_on),
                AppSettings.DARK_OFF to stringResource(R.string.setting_dark_off),
            ),
            onSelect = { AppSettings.setDarkMode(context, it) },
        )
        if (activated) {
            ChoiceRow(
                icon = Icons.Outlined.Wifi,
                title = stringResource(R.string.setting_hook_behavior),
                selected = snapshot.behavior,
                value = behaviorLabel(snapshot.behavior),
                options = listOf(
                    ModulePrefs.BEHAVIOR_NONE to stringResource(R.string.setting_behavior_none),
                    ModulePrefs.BEHAVIOR_REAL to stringResource(R.string.setting_behavior_real),
                    ModulePrefs.BEHAVIOR_RANDOM to stringResource(R.string.setting_behavior_random),
                ),
                onSelect = { value ->
                    PrefManager.commit { putString(ModulePrefs.HOOK_BEHAVIOR, value) }
                    onChanged()
                },
            )
            SwitchRow(
                icon = Icons.Outlined.PowerSettingsNew,
                title = stringResource(R.string.setting_restore),
                summary = stringResource(R.string.setting_restore_summary),
                checked = snapshot.restoreOnBoot,
                onChecked = { checked ->
                    PrefManager.commit { putBoolean(ModulePrefs.RESTORE_ON_BOOT, checked) }
                    onChanged()
                },
            )
            SwitchRow(
                icon = Icons.Outlined.Article,
                title = stringResource(R.string.setting_log),
                summary = stringResource(R.string.setting_log_summary),
                checked = snapshot.logAttempts,
                onChecked = { checked ->
                    PrefManager.commit { putBoolean(ModulePrefs.LOG_ATTEMPTS, checked) }
                    onChanged()
                },
            )
            // Hidden once the tile is in Quick Settings or an add is pending, like upstream.
            if (!snapshot.tileAdded) {
                ClickRow(
                    icon = Icons.Outlined.GridView,
                    title = stringResource(R.string.setting_add_tile),
                    summary = stringResource(R.string.setting_add_tile_summary),
                    // The confirmation and status refresh are handled by InstructionsActivity, so
                    // they still happen if this screen is recreated while Android's dialog is open.
                    onClick = { scope.launch { TileRequester.request(context) } },
                )
            }
            ClickRow(
                icon = Icons.Outlined.DeleteForever,
                title = stringResource(R.string.setting_uninstall),
                summary = stringResource(R.string.setting_uninstall_summary),
                onClick = { confirmUninstall = true },
            )
        }
    }

    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text(stringResource(R.string.uninstall_title)) },
            text = { Text(stringResource(R.string.uninstall_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstall = false
                    // As upstream: clean up our root-owned files, then uninstall as root.
                    ModuleMarker.uninstall(context.packageName)
                }) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun languageLabel(value: String): String {
    return if (value == AppSettings.SYSTEM || value.isBlank()) {
        stringResource(R.string.setting_follow_system)
    } else {
        AppSettings.displayName(value)
    }
}

@Composable
private fun darkLabel(value: String): String {
    return when (value) {
        AppSettings.DARK_ON -> stringResource(R.string.setting_dark_on)
        AppSettings.DARK_OFF -> stringResource(R.string.setting_dark_off)
        else -> stringResource(R.string.setting_follow_system)
    }
}

@Composable
private fun behaviorLabel(value: String): String {
    return when (value) {
        ModulePrefs.BEHAVIOR_REAL -> stringResource(R.string.setting_behavior_real)
        ModulePrefs.BEHAVIOR_RANDOM -> stringResource(R.string.setting_behavior_random)
        else -> stringResource(R.string.setting_behavior_none)
    }
}

private val RowPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)

/** Leading 24dp icon; text starts at 72dp like an AndroidX Preference row. */
@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(
        icon,
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RowText(title: String, summary: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = 32.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChoiceRow(
    icon: ImageVector,
    title: String,
    selected: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        // Anchor the menu to the text so it pops up over the row like the original spinner.
        Box {
            RowText(title, value)
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                offset = DpOffset(32.dp, (-48).dp),
            ) {
                options.forEach { (id, label) ->
                    DropdownMenuItem(
                        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            expanded = false
                            onSelect(id)
                        },
                        modifier = if (id == selected) {
                            Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    summary: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChecked)
            .padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        RowText(
            title,
            summary,
            Modifier
                .weight(1f)
                .padding(end = 16.dp),
        )
        LegacySwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ClickRow(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        RowText(title, summary)
    }
}
