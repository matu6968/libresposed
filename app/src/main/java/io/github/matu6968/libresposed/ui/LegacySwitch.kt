package io.github.matu6968.libresposed.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private val TrackWidth = 52.dp
private val TrackHeight = 28.dp
private val ThumbSize = 20.dp
private val ThumbInset = 4.dp

/**
 * Switch styled like the Android 12+ platform switch used by MACsposed 1.2.x:
 * no outline when off, same-size thumb in both states, muted track + bright thumb when on.
 *
 * Pass [onCheckedChange] = null when the parent row already handles toggling.
 */
@Composable
fun LegacySwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) TrackWidth - ThumbSize - ThumbInset else ThumbInset,
        label = "thumbOffset",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.primary.copy(alpha = 0.5f) else colors.surfaceVariant,
        label = "trackColor",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) colors.primary else colors.outline,
        label = "thumbColor",
    )

    val toggleModifier = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(toggleModifier)
            .padding(vertical = 10.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .size(TrackWidth, TrackHeight)
            .clip(RoundedCornerShape(50))
            .background(trackColor),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = thumbOffset)
                .size(ThumbSize)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}
