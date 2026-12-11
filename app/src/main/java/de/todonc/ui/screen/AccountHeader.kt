package de.todonc.ui.screen

import de.todonc.ui.t
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import de.todonc.ui.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val BADGE_COLORS = listOf(
    Color(0xFFE91E63),
    Color(0xFF3F51B5),
    Color(0xFF009688),
    Color(0xFFFF9800),
    Color(0xFF9C27B0),
    Color(0xFF00BCD4),
)

fun accountInitials(name: String): String {
    val parts = name.trim().split(Regex("[\\s._-]+")).filter(String::isNotBlank)
    if (parts.size >= 2) {
        return (parts.first().take(1) + parts.last().take(1)).uppercase()
    }
    return name.trim().take(2).uppercase().ifBlank { "?" }
}

fun accountBadgeColor(name: String): Color =
    BADGE_COLORS[(name.hashCode() and Int.MAX_VALUE) % BADGE_COLORS.size]

@Composable
fun AccountBadge(name: String, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(accountBadgeColor(name)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            accountInitials(name),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            style = if (size > 50.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
fun AccountHeader(
    name: String,
    url: String,
    expanded: Boolean,
    onToggleAccountMenu: () -> Unit,
    onCloseAccountMenu: () -> Unit,
    onOpenSearch: () -> Unit,
    onBoundsChanged: (androidx.compose.ui.geometry.Rect) -> Unit = {},
) {
    val badgeSize by animateDpAsState(if (expanded) 64.dp else 44.dp, tween(250), label = "account badge size")
    val arrowRotation by animateFloatAsState(if (expanded) 180f else 0f, tween(250), label = "account menu arrow")

    Box(
        Modifier.testTag("account-header")
            .onGloballyPositioned { onBoundsChanged(it.boundsInWindow()) },
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
            Column(
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onToggleAccountMenu)
                            .testTag("account-header-toggle")
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                            AccountBadge(name, size = badgeSize)
                        }
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = if (expanded) t("Kontomenü schließen") else t("Kontomenü öffnen"),
                                    modifier = Modifier.size(24.dp).rotate(arrowRotation),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = if (expanded) onCloseAccountMenu else onOpenSearch,
                        modifier = Modifier.size(48.dp).testTag(if (expanded) "account-menu-close" else "account-search"),
                    ) {
                        if (expanded) {
                            Icon(Icons.Default.Close, contentDescription = t("Kontomenü schließen"))
                        } else {
                            Icon(Icons.Default.Search, contentDescription = t("Suche öffnen"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccountMenu(
    modifier: Modifier = Modifier,
    onAddAccount: () -> Unit,
    onManageAccounts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
    ) {
        Column(
            Modifier.fillMaxSize().testTag("account-menu-options"),
        ) {
            AccountMenuItem("Konto hinzufügen", Icons.Default.PersonAdd, onAddAccount, "account-menu-add")
            AccountMenuItem("Konten verwalten", Icons.Default.ManageAccounts, onManageAccounts, "account-menu-manage")
            AccountMenuItem("Einstellungen", Icons.Default.Settings, onOpenSettings, "account-menu-settings")
        }
    }
}

@Composable
private fun AccountMenuItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .then(if (testTag == null) Modifier else Modifier.testTag(testTag)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
