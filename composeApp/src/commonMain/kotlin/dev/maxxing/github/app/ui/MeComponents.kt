package dev.maxxing.github.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.CircleDot
import com.composables.icons.lucide.Compass
import com.composables.icons.lucide.FileCode
import com.composables.icons.lucide.GitMerge
import com.composables.icons.lucide.GitPullRequest
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Users
import dev.maxxing.github.model.IssueFilterPreset
import dev.maxxing.github.model.IssueOrPullKind
import dev.maxxing.github.model.IssueOrPullState
import dev.maxxing.github.model.IssueOrPullSummary
import dev.maxxing.github.model.IssueStateFilter
import dev.maxxing.github.model.ViewerProfile
import dev.maxxing.github.ui.components.ExpressiveStatusPill
import dev.maxxing.github.ui.components.MaxxingConnectedButtonGroup
import dev.maxxing.github.ui.components.MaxxingWavyProgress
import dev.maxxing.github.ui.components.UserAvatar
import dev.maxxing.github.ui.components.formatCompactCount
import dev.maxxing.github.ui.i18n.AppStrings
import dev.maxxing.github.ui.i18n.appStrings

@Composable
internal fun MeProfileHeaderCard(
    profile: ViewerProfile?,
    login: String,
    onOpenUser: () -> Unit
) {
    val strings = appStrings()
    val displayLogin = profile?.login ?: login
    ElevatedCard(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = displayLogin.isNotBlank(), onClick = onOpenUser)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                UserAvatar(
                    avatarUrl = profile?.avatarUrl.orEmpty(),
                    login = displayLogin.ifBlank { "?" },
                    sizeDp = 64
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = profile?.name?.takeIf { it.isNotBlank() } ?: "@${displayLogin.ifBlank { strings.unknownUser }}",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (displayLogin.isNotBlank()) {
                        Text(
                            text = "@$displayLogin",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!profile?.bio.isNullOrBlank()) {
                        Text(
                            text = profile!!.bio!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Lucide.Users,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MeStatTile(
                    label = strings.profileTabRepos,
                    value = formatCompactCount(profile?.publicReposCount ?: 0),
                    modifier = Modifier.weight(1f)
                )
                MeStatTile(
                    label = strings.profileTabFollowers,
                    value = formatCompactCount(profile?.followersCount ?: 0),
                    modifier = Modifier.weight(1f)
                )
                MeStatTile(
                    label = strings.profileTabFollowing,
                    value = formatCompactCount(profile?.followingCount ?: 0),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MeStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun MeQuickAccessCard(
    showGists: Boolean,
    onOpenGists: () -> Unit,
    onOpenFeedSources: () -> Unit
) {
    val strings = appStrings()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = strings.meQuickAccess,
            style = MaterialTheme.typography.titleMedium
        )
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                if (showGists) {
                    MeQuickRow(
                        icon = Lucide.FileCode,
                        label = strings.gistsAction,
                        onClick = onOpenGists
                    )
                }
                MeQuickRow(
                    icon = Lucide.Compass,
                    label = strings.feedSourcesTitle,
                    onClick = onOpenFeedSources
                )
            }
        }
    }
}

@Composable
private fun MeQuickRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun MeWorkbenchCard(
    preset: IssueFilterPreset,
    items: List<IssueOrPullSummary>,
    isLoading: Boolean,
    errorMsg: String?,
    onSelectPreset: (IssueFilterPreset) -> Unit,
    onRetry: () -> Unit,
    onOpenItem: (IssueOrPullSummary) -> Unit,
    onOpenAll: (IssueFilterPreset) -> Unit
) {
    val strings = appStrings()
    val workbenchTabs = listOf(
        IssueFilterPreset.ASSIGNED,
        IssueFilterPreset.MENTIONED,
        IssueFilterPreset.CREATED,
        IssueFilterPreset.INVOLVED
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.issuesAndPrsTitle,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { onOpenAll(preset) }) {
                Text(strings.meViewAll)
            }
        }
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MaxxingConnectedButtonGroup(
                    options = workbenchTabs,
                    selected = preset,
                    onSelect = onSelectPreset,
                    labelProvider = { strings.issueFilterPresetLabel(it) }
                )
                if (isLoading && items.isEmpty()) {
                    MaxxingWavyProgress()
                } else if (errorMsg != null && items.isEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(errorMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Button(onClick = onRetry) { Text(strings.retry) }
                    }
                } else if (items.isEmpty()) {
                    Text(
                        text = strings.noIssuesOrPrsBody(IssueStateFilter.OPEN, preset),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    items.take(5).forEach { item ->
                        MeWorkbenchRow(item = item, onClick = { onOpenItem(item) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MeWorkbenchRow(
    item: IssueOrPullSummary,
    onClick: () -> Unit
) {
    val strings = appStrings()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = when {
                item.kind == IssueOrPullKind.PULL_REQUEST -> Lucide.GitPullRequest
                item.state == IssueOrPullState.CLOSED -> Lucide.CircleCheck
                else -> Lucide.CircleDot
            },
            contentDescription = null,
            tint = if (item.state == IssueOrPullState.OPEN) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.tertiary
            },
            modifier = Modifier.size(16.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.repoFullName} #${item.number}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        ExpressiveStatusPill(
            label = when {
                item.isDraft -> strings.statusDraft
                item.state == IssueOrPullState.OPEN -> strings.statusOpen
                item.state == IssueOrPullState.MERGED -> strings.statusMerged
                else -> strings.statusClosed
            },
            icon = when {
                item.isDraft -> Lucide.Pencil
                item.state == IssueOrPullState.MERGED -> Lucide.GitMerge
                item.state == IssueOrPullState.CLOSED -> Lucide.CircleCheck
                item.kind == IssueOrPullKind.PULL_REQUEST -> Lucide.GitPullRequest
                else -> Lucide.CircleDot
            },
            containerColor = if (item.state == IssueOrPullState.OPEN) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
            contentColor = if (item.state == IssueOrPullState.OPEN) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }
        )
    }
}
