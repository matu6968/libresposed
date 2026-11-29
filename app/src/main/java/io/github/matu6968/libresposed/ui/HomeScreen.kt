package io.github.matu6968.libresposed.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ExtensionOff
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.matu6968.libresposed.R
import io.github.matu6968.libresposed.utils.InstallState
import io.github.matu6968.libresposed.utils.LocalState
import io.github.matu6968.libresposed.utils.MacAddresses
import io.github.matu6968.libresposed.utils.MacController
import io.github.matu6968.libresposed.utils.ModuleSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    snapshot: ModuleSnapshot,
    onSnapshot: (ModuleSnapshot) -> Unit,
    reload: suspend () -> ModuleSnapshot,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var macField by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var busy by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val bootFallbackTemplate = stringResource(R.string.mac_boot_fallback)
    LaunchedEffect(Unit) {
        // Set by BootCheckJob when a restored spoofed MAC couldn't connect after boot.
        LocalState.takeBootFallback(context)?.let { mac ->
            dialog = String.format(bootFallbackTemplate, mac)
        }
    }
    val malformed = stringResource(R.string.mac_malformed)
    val allZeros = stringResource(R.string.mac_all_zeros)
    val multicast = stringResource(R.string.mac_multicast)
    val setSuccess = stringResource(R.string.mac_set_success)
    val messages = ResultMessages(
        applyFailed = stringResource(R.string.mac_apply_failed),
        permanentUnavailable = stringResource(R.string.mac_permanent_unavailable),
        moduleUnavailable = stringResource(R.string.mac_module_unavailable),
        reverted = stringResource(R.string.mac_reverted),
        restoreFailed = stringResource(R.string.mac_restore_failed),
    )

    if (snapshot.installState == InstallState.Checking) {
        Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        StatusBanner(snapshot)
        if (snapshot.hookStale) {
            Spacer(Modifier.height(12.dp))
            DebugStaleNotice()
        }
        if (snapshot.installState == InstallState.Activated) {
            Spacer(Modifier.height(20.dp))
            OverrideRow(
                checked = snapshot.hookActive,
                enabled = !busy,
                onChecked = { enabled ->
                    scope.launch {
                        busy = true
                        val behavior = snapshot.behavior
                        val result = withContext(Dispatchers.IO) {
                            if (enabled) {
                                MacController.enableOverride(behavior)
                            } else {
                                MacController.disableOverride()
                            }
                        }
                        onSnapshot(reload())
                        busy = false
                        messages.forResult(result)?.let {
                            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
                        }
                    }
                },
            )
            if (snapshot.hookActive) {
                Spacer(Modifier.height(20.dp))
                MacCard(
                    currentMac = snapshot.currentMac,
                    macField = macField,
                    busy = busy,
                    onMacField = { value ->
                        // The field holds raw hex digits only; colons are added by MacVisualTransformation.
                        // Keypad edits are already clean; pasted text (e.g. "aa-bb-cc…") is reduced to
                        // its hex digits, keeping the cursor and selection when nothing was dropped.
                        val digits = MacAddresses.hexDigits(value.text)
                        macField = if (digits == value.text) value else TextFieldValue(digits, TextRange(digits.length))
                    },
                    // Like upstream, this only fills the field; nothing is applied yet.
                    onGenerate = {
                        val digits = MacAddresses.hexDigits(MacAddresses.random())
                        macField = TextFieldValue(digits, TextRange(digits.length))
                    },
                    onSet = {
                        // Validation problems get a dialog; apply outcomes get a snackbar (as upstream).
                        when (val validation = MacAddresses.validate(macField.text)) {
                            MacAddresses.Validation.Malformed -> dialog = malformed
                            MacAddresses.Validation.AllZeros -> dialog = allZeros
                            MacAddresses.Validation.Multicast -> dialog = multicast
                            is MacAddresses.Validation.Ok -> {
                                focusManager.clearFocus()
                                scope.launch {
                                    busy = true
                                    val result = withContext(Dispatchers.IO) {
                                        MacController.applyStoredMac(validation.mac)
                                    }
                                    onSnapshot(reload())
                                    busy = false
                                    val failure = messages.forResult(result)
                                    snackbarHostState.showSnackbar(
                                        failure ?: String.format(setSuccess, validation.mac),
                                        duration = if (failure == null) SnackbarDuration.Short else SnackbarDuration.Long,
                                    )
                                }
                            }
                        }
                    },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (dialog != null) {
        AlertDialog(
            onDismissRequest = { dialog = null },
            text = { Text(dialog.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { dialog = null }) {
                    Text(stringResource(R.string.ok))
                }
            },
        )
    }
}

/**
 * Displays the raw hex digits of the MAC field uppercased and grouped as "AA:BB:CC:DD:EE:FF"
 * (the input mask), without changing the digits the keypad edits.
 */
private object MacVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val shown = raw.uppercase().chunked(2).joinToString(":")
        // A colon follows every second digit except the last group.
        val colons = if (raw.isEmpty()) 0 else (raw.length - 1) / 2
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset + minOf(offset / 2, colons)
            override fun transformedToOriginal(offset: Int): Int = offset - minOf(offset / 3, colons)
        }
        return TransformedText(AnnotatedString(shown), mapping)
    }
}

private class ResultMessages(
    private val applyFailed: String,
    private val permanentUnavailable: String,
    private val moduleUnavailable: String,
    private val reverted: String,
    private val restoreFailed: String,
) {
    fun forResult(result: MacController.ApplyResult): String? = when (result) {
        MacController.ApplyResult.Applied -> null
        MacController.ApplyResult.NotReady -> moduleUnavailable
        MacController.ApplyResult.PermanentUnavailable -> permanentUnavailable
        MacController.ApplyResult.Failed -> applyFailed
        MacController.ApplyResult.Reverted -> reverted
        MacController.ApplyResult.RestoreFailed -> restoreFailed
    }
}

/** Debug builds only, see [ModuleSnapshot.hookStale]. */
@Composable
private fun DebugStaleNotice() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(R.string.debug_hook_stale),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun StatusBanner(snapshot: ModuleSnapshot) {
    val (icon, title, body) = when (snapshot.installState) {
        InstallState.RootUnavailable -> Triple(
            rememberVectorPainter(Icons.Outlined.Tag),
            stringResource(R.string.status_root_title),
            stringResource(R.string.status_root_body),
        )
        InstallState.ModuleNotActivated -> Triple(
            rememberVectorPainter(Icons.Outlined.ExtensionOff),
            stringResource(R.string.status_inactive_title),
            stringResource(R.string.status_inactive_body),
        )
        InstallState.ScopeIncomplete -> Triple(
            rememberVectorPainter(Icons.Outlined.Checklist),
            stringResource(R.string.status_scope_title),
            stringResource(R.string.status_scope_body),
        )
        InstallState.RebootRequired -> Triple(
            rememberVectorPainter(Icons.Outlined.RestartAlt),
            stringResource(R.string.status_reboot_title),
            stringResource(R.string.status_reboot_body),
        )
        InstallState.Activated -> Triple(
            painterResource(if (snapshot.hookActive) R.drawable.ic_router else R.drawable.ic_router_no_wifi),
            stringResource(R.string.status_active_title),
            stringResource(
                if (snapshot.hookActive) R.string.status_active_blocking else R.string.status_active_allowing
            ),
        )
        InstallState.Checking -> return
    }
    Banner(icon, title, body)
}

@Composable
private fun Banner(icon: Painter, title: String, body: String) {
    Surface(
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun OverrideRow(checked: Boolean, enabled: Boolean, onChecked: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onChecked,
                )
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_override),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = stringResource(R.string.override_mac),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 28.dp, end = 24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            LegacySwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MacCard(
    currentMac: String?,
    macField: TextFieldValue,
    busy: Boolean,
    onMacField: (TextFieldValue) -> Unit,
    onGenerate: () -> Unit,
    onSet: () -> Unit,
) {
    val inputArea = remember { BringIntoViewRequester() }
    var fieldFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keypad = LocalHexKeypad.current

    // The field is edited with the app's hex keypad instead of the system keyboard. The handler
    // always edits the latest value, and Close drops focus, which hides the keypad.
    val field by rememberUpdatedState(macField)
    val onField by rememberUpdatedState(onMacField)
    val keyHandler = remember {
        { key: HexKey ->
            when (key) {
                is HexKey.Digit -> onField(insertDigit(field, key.char))
                HexKey.Backspace -> onField(deleteBackward(field))
                HexKey.Close -> focusManager.clearFocus()
            }
        }
    }
    DisposableEffect(fieldFocused) {
        if (fieldFocused) {
            keypad.show(keyHandler)
        }
        onDispose { keypad.hide(keyHandler) }
    }
    BackHandler(enabled = fieldFocused) { focusManager.clearFocus() }
    // Once the keypad is up (and the content area has shrunk for it), bring the whole input area
    // (field and both buttons) into view above it.
    LaunchedEffect(fieldFocused, keypad.visible) {
        if (fieldFocused && keypad.visible) {
            delay(KEYPAD_SETTLE_MS)  // let the shrunk layout pass run first
            inputArea.bringIntoView()
        }
    }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.current_mac),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = currentMac?.let(MacAddresses::pretty) ?: stringResource(R.string.current_mac_unknown),
                style = MaterialTheme.typography.bodyLarge,
            )
            Divider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.new_mac),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.bringIntoViewRequester(inputArea),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // No text input service: the system keyboard never opens for this field. Cursor,
                // selection and paste still work; keys come from the hex keypad.
                CompositionLocalProvider(LocalTextInputService provides null) {
                BasicTextField(
                    value = macField,
                    onValueChange = onMacField,
                    singleLine = true,
                    enabled = !busy,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                    ),
                    visualTransformation = MacVisualTransformation,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .onFocusEvent { state -> fieldFocused = state.isFocused },
                )
                }
                Divider(
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ActionButton(stringResource(R.string.generate_mac), enabled = !busy, onClick = onGenerate)
                Spacer(Modifier.height(8.dp))
                ActionButton(stringResource(R.string.set_mac), enabled = !busy, onClick = onSet)
            }
        }
    }
}

private const val KEYPAD_SETTLE_MS = 50L

/** [value] with [digit] typed at the cursor (replacing any selection); unchanged once 12 digits are in. */
private fun insertDigit(value: TextFieldValue, digit: Char): TextFieldValue {
    val start = value.selection.min
    val end = value.selection.max
    val text = value.text.substring(0, start) + digit + value.text.substring(end)
    if (MacAddresses.hexDigits(text) != text) {
        return value  // would exceed 12 digits
    }
    return TextFieldValue(text, TextRange(start + 1))
}

/** [value] with the selection, or the digit before the cursor, deleted. */
private fun deleteBackward(value: TextFieldValue): TextFieldValue {
    val start = value.selection.min
    val end = value.selection.max
    if (start == end) {
        if (start == 0) {
            return value
        }
        return TextFieldValue(value.text.removeRange(start - 1, start), TextRange(start - 1))
    }
    return TextFieldValue(value.text.removeRange(start, end), TextRange(start))
}

@Composable
private fun ActionButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
