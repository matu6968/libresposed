package io.github.matu6968.libresposed.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.matu6968.libresposed.R

/** A key on [HexKeypad]. */
sealed interface HexKey {
    data class Digit(val char: Char) : HexKey
    data object Backspace : HexKey
    data object Close : HexKey
}

/**
 * Connects the MAC field to the keypad drawn under the navigation bar: the field registers a key
 * handler while it is focused, and the scaffold shows the keypad while one is registered.
 */
@Stable
class HexKeypadController {
    var onKey: ((HexKey) -> Unit)? by mutableStateOf(null)
        private set

    val visible: Boolean
        get() = onKey != null

    fun show(handler: (HexKey) -> Unit) {
        onKey = handler
    }

    /** Hides the keypad if [handler] is still the one showing it. */
    fun hide(handler: (HexKey) -> Unit) {
        if (onKey === handler) {
            onKey = null
        }
    }
}

val LocalHexKeypad = staticCompositionLocalOf { HexKeypadController() }

private val ROWS = listOf("123456", "7890AB", "CDEF")

/**
 * Hex-only keypad for MAC entry: 0-9 and A-F, backspace and close. Replaces the system keyboard,
 * which offers keys a MAC can't contain and composes words that the field then has to filter.
 */
@Composable
fun HexKeypad(onKey: (HexKey) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            ROWS.forEachIndexed { index, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { char ->
                        KeypadKey(onClick = { onKey(HexKey.Digit(char)) }) {
                            Text(char.toString(), fontSize = 28.sp)
                        }
                    }
                    if (index == ROWS.lastIndex) {
                        KeypadKey(onClick = { onKey(HexKey.Backspace) }) {
                            Icon(Icons.Outlined.Backspace, contentDescription = stringResource(R.string.keypad_backspace))
                        }
                        KeypadKey(onClick = { onKey(HexKey.Close) }) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.keypad_close))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.KeypadKey(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
