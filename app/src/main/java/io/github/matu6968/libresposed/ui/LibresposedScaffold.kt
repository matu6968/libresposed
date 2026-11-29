package io.github.matu6968.libresposed.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.matu6968.libresposed.R

enum class AppSection {
    Home,
    Settings,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibresposedScaffold(
    section: AppSection,
    onSection: (AppSection) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable (PaddingValues) -> Unit,
) {
    val title = when (section) {
        AppSection.Home -> stringResource(R.string.app_name)
        AppSection.Settings -> stringResource(R.string.settings_title)
    }
    // Pinned behavior: the bar stays put but tints when content scrolls under it.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Normal,
                    )
                },
                navigationIcon = { AppLogo() },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            val keypad = LocalHexKeypad.current
            val onKey = keypad.onKey
            Column {
                // While the keypad is open it sits below the navigation bar and takes over the
                // system navigation bar inset, so the bar itself gets none.
                NavigationBar(windowInsets = if (onKey != null) WindowInsets(0) else NavigationBarDefaults.windowInsets) {
                    NavItem(
                        selected = section == AppSection.Home,
                        selectedIcon = Icons.Filled.Home,
                        unselectedIcon = Icons.Outlined.Home,
                        label = stringResource(R.string.nav_home),
                        onClick = { onSection(AppSection.Home) },
                    )
                    NavItem(
                        selected = section == AppSection.Settings,
                        selectedIcon = Icons.Filled.Settings,
                        unselectedIcon = Icons.Outlined.Settings,
                        label = stringResource(R.string.nav_settings),
                        onClick = { onSection(AppSection.Settings) },
                    )
                }
                if (onKey != null) {
                    HexKeypad(onKey = onKey, modifier = Modifier.navigationBarsPadding())
                }
            }
        },
        content = content,
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavItem(
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(if (selected) selectedIcon else unselectedIcon, contentDescription = null) },
        label = {
            Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        },
    )
}

/** App logo in a 32dp primary-colored circle; places the title at ~62dp like the original. */
@Composable
private fun AppLogo() {
    Box(
        modifier = Modifier
            .padding(start = 12.dp, end = 10.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_logo_mono),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            // The glyph only fills ~40% of the launcher viewport; 44dp gives an ~18dp glyph.
            modifier = Modifier.requiredSize(44.dp),
        )
    }
}
