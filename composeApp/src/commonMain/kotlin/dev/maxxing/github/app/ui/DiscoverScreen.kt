package dev.maxxing.github.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Activity
import com.composables.icons.lucide.Bookmark
import com.composables.icons.lucide.CircleDot
import com.composables.icons.lucide.Flame
import com.composables.icons.lucide.FolderGit2
import com.composables.icons.lucide.GitBranch
import com.composables.icons.lucide.GitCommitHorizontal
import com.composables.icons.lucide.GitFork
import com.composables.icons.lucide.GitPullRequest
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Lock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Tag
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Users
import dev.maxxing.github.app.AppContainer
import dev.maxxing.github.app.IssuePullTarget
import dev.maxxing.github.model.ActivityEvent
import dev.maxxing.github.model.ActivityEventKind
import dev.maxxing.github.model.CommunitySignal
import dev.maxxing.github.model.DiscoverItem
import dev.maxxing.github.model.FeedSourceConfig
import dev.maxxing.github.model.FeedSourceOption
import dev.maxxing.github.model.FeedTab
import dev.maxxing.github.model.RepoSummary
import dev.maxxing.github.ui.components.ExpressiveStatusPill
import dev.maxxing.github.ui.components.MaxxingConnectedButtonGroup
import dev.maxxing.github.ui.components.MaxxingFilledIcons
import dev.maxxing.github.ui.components.MaxxingLoadingState
import dev.maxxing.github.ui.components.MaxxingWavyProgress
import dev.maxxing.github.ui.components.UserAvatar
import dev.maxxing.github.ui.components.formatCompactCount
import dev.maxxing.github.ui.i18n.appStrings
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val DISCOVER_LANGUAGES = listOf("All", "Kotlin", "TypeScript", "Python", "Rust", "Go", "Swift")
private val DISCOVER_RANGES = listOf("Daily", "Weekly", "Monthly")
private val KOMI_CATEGORIES = listOf("trending", "new-releases", "most-popular")
private val KOMI_PLATFORMS = listOf("android", "windows", "macos", "linux")
private val KOMI_DISCOVER_PLATFORMS = KOMI_PLATFORMS + "all"

private enum class FeedSection(val tab: FeedTab) {
    TRENDING(FeedTab.TRENDING),
    FEATURED(FeedTab.FEATURED),
    FOLLOWING(FeedTab.FOLLOWING)
}

private enum class FollowingScope {
    FOLLOWING,
    MY_ACTIVITY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    container: AppContainer,
    isTabActive: Boolean = true,
    onNavigateRepos: () -> Unit,
    onNavigateInbox: () -> Unit,
    onNavigateMe: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFeedSources: () -> Unit,
    onOpenRepo: (owner: String, name: String) -> Unit,
    onOpenIssueOrPull: (IssuePullTarget) -> Unit,
    onOpenUser: (String) -> Unit = {},
    onOpenBranch: ((owner: String, repo: String, branch: String) -> Unit)? = null,
    accountSwitcherPill: @Composable () -> Unit = {},
    onMessage: (String) -> Unit
) {
    val profile by container.viewerProfile.collectAsState()
    val session by container.sessionManager.session.collectAsState()
    val feedPrefs by container.sessionManager.feedPreferences.collectAsState()
    val pinnedRepoNames by container.sessionManager.pinnedRepos.collectAsState()
    val login = profile?.login ?: session?.userLogin.orEmpty()
    val strings = appStrings()
    val scope = rememberCoroutineScope()

    var section by remember { mutableStateOf(FeedSection.TRENDING) }
    var followingScope by remember { mutableStateOf(FollowingScope.FOLLOWING) }
    var trendingItems by remember { mutableStateOf<List<DiscoverItem>>(emptyList()) }
    var featuredItems by remember { mutableStateOf<List<DiscoverItem>>(emptyList()) }
    var feedEvents by remember { mutableStateOf<List<ActivityEvent>>(emptyList()) }
    var recentRepos by remember { mutableStateOf(container.repository.peekViewerRepositories().orEmpty()) }
    var isLoading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var requestSeq by remember { mutableStateOf(0) }

    val activeConfig = feedPrefs.configFor(section.tab)
    val activeSource = activeConfig.source
    val sourceConfigured = container.feedSourceService.isConfigured(activeSource, activeConfig.customBaseUrl)

    fun updateConfig(transform: (FeedSourceConfig) -> FeedSourceConfig) {
        val tab = section.tab
        scope.launch {
            // Read the latest preferences inside the coroutine so rapid chip taps do not
            // overwrite each other with a stale composition snapshot.
            val current = container.sessionManager.feedPreferences.value
            val updated = transform(current.configFor(tab))
            container.sessionManager.updateFeedPreferences(current.withConfig(tab, updated))
        }
    }

    fun load(forceRefresh: Boolean) {
        val currentSection = section
        val currentScope = followingScope
        val seq = ++requestSeq
        errorMsg = null
        if (currentSection == FeedSection.FOLLOWING) {
            if (login.isBlank()) {
                feedEvents = emptyList()
                isLoading = false
                isRefreshing = false
                return
            }
            val cached = when (currentScope) {
                FollowingScope.FOLLOWING -> container.repository.peekReceivedEvents(login)
                FollowingScope.MY_ACTIVITY -> container.repository.peekUserEvents(login)
            }
            if (cached != null) {
                feedEvents = cached
                isLoading = false
            } else if (feedEvents.isEmpty()) {
                isLoading = true
            }
            isRefreshing = forceRefresh
            scope.launch {
                val result = when (currentScope) {
                    FollowingScope.FOLLOWING -> container.repository.getReceivedEvents(login, forceRefresh = forceRefresh)
                    FollowingScope.MY_ACTIVITY -> container.repository.getUserEvents(login, forceRefresh = forceRefresh)
                }
                if (seq != requestSeq) return@launch
                result.onSuccess {
                    feedEvents = it
                    isLoading = false
                    isRefreshing = false
                }.onFailure {
                    val msg = strings.errorMessage(it, strings.failedLoadActivity)
                    errorMsg = msg
                    isLoading = false
                    isRefreshing = false
                    if (forceRefresh) onMessage(msg)
                }
            }
            return
        }

        val cfg = container.sessionManager.feedPreferences.value.configFor(currentSection.tab)
        val existing = when (currentSection) {
            FeedSection.TRENDING -> trendingItems
            FeedSection.FEATURED -> featuredItems
            FeedSection.FOLLOWING -> emptyList()
        }
        isLoading = existing.isEmpty()
        isRefreshing = forceRefresh && existing.isNotEmpty()
        scope.launch {
            coroutineScope {
                val reposJob = async { container.repository.getViewerRepositories(forceRefresh = false) }
                reposJob.await().onSuccess { if (seq == requestSeq) recentRepos = it }
            }
            val result = when (currentSection) {
                FeedSection.TRENDING -> container.feedSourceService.loadTrending(cfg, forceRefresh)
                FeedSection.FEATURED -> container.feedSourceService.loadFeatured(cfg, forceRefresh)
                FeedSection.FOLLOWING -> Result.success(emptyList())
            }
            if (seq != requestSeq) return@launch
            result.onSuccess { items ->
                when (currentSection) {
                    FeedSection.TRENDING -> trendingItems = items
                    FeedSection.FEATURED -> featuredItems = items
                    FeedSection.FOLLOWING -> Unit
                }
                isLoading = false
                isRefreshing = false
            }.onFailure {
                val msg = strings.errorMessage(it, strings.failedLoadTrending)
                errorMsg = msg
                isLoading = false
                isRefreshing = false
                if (forceRefresh) onMessage(msg)
            }
        }
    }

    LaunchedEffect(login, section, feedPrefs, followingScope) {
        load(forceRefresh = false)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UserAvatar(
                        avatarUrl = profile?.avatarUrl.orEmpty(),
                        login = login.ifBlank { "?" },
                        sizeDp = 36,
                        modifier = Modifier.clickable(enabled = login.isNotBlank()) { onOpenUser(login) }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = login.isNotBlank()) { onOpenUser(login) }
                    ) {
                        Text(
                            text = strings.navDiscover,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (login.isNotBlank()) {
                            Text(
                                text = "@$login",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Lucide.Search, contentDescription = strings.searchAction, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { load(forceRefresh = true) }) {
                        Icon(Lucide.RefreshCw, contentDescription = strings.refresh, modifier = Modifier.size(18.dp))
                    }
                }

                MaxxingConnectedButtonGroup(
                    options = FeedSection.entries,
                    selected = section,
                    onSelect = { section = it },
                    labelProvider = {
                        when (it) {
                            FeedSection.TRENDING -> strings.feedSectionTrending
                            FeedSection.FEATURED -> strings.feedSectionFeatured
                            FeedSection.FOLLOWING -> strings.feedTabFollowing
                        }
                    },
                    iconProvider = {
                        when (it) {
                            FeedSection.TRENDING -> Lucide.Flame
                            FeedSection.FEATURED -> MaxxingFilledIcons.Star
                            FeedSection.FOLLOWING -> Lucide.Users
                        }
                    }
                )

                if (section == FeedSection.FOLLOWING) {
                    MaxxingConnectedButtonGroup(
                        options = FollowingScope.entries,
                        selected = followingScope,
                        onSelect = { followingScope = it },
                        labelProvider = {
                            when (it) {
                                FollowingScope.FOLLOWING -> strings.feedTabFollowing
                                FollowingScope.MY_ACTIVITY -> strings.feedTabMyActivity
                            }
                        }
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(onClick = onOpenFeedSources)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = feedSourceLabel(strings, activeSource),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!sourceConfigured) {
                                    Text(
                                        text = strings.feedSourceNotConfigured,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        TextButton(onClick = onOpenFeedSources) {
                            Text(strings.feedSourceChange)
                        }
                    }

                    if (!sourceConfigured) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = strings.feedSourceNotConfigured,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        when {
                            activeSource == FeedSourceOption.KOMI_TOP_CHARTS -> {
                                KomiFilterRows(
                                    config = activeConfig,
                                    includeAllPlatform = false,
                                    strings = strings,
                                    onUpdate = { updated -> updateConfig { updated } }
                                )
                            }
                            activeSource == FeedSourceOption.KOMI_DISCOVER -> {
                                KomiFilterRows(
                                    config = activeConfig,
                                    includeAllPlatform = true,
                                    strings = strings,
                                    onUpdate = { updated -> updateConfig { updated } }
                                )
                            }
                            activeSource.supportsTrendingFilters -> {
                                TrendingFilterRows(
                                    config = activeConfig,
                                    strings = strings,
                                    onUpdate = { updated -> updateConfig { updated } }
                                )
                            }
                        }
                    }
                }
            }

            if ((isLoading || isRefreshing) && (trendingItems.isNotEmpty() || featuredItems.isNotEmpty() || feedEvents.isNotEmpty())) {
                MaxxingWavyProgress(modifier = Modifier.padding(horizontal = 16.dp))
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { load(forceRefresh = true) },
                modifier = Modifier.fillMaxSize()
            ) {
                val activeItems = when (section) {
                    FeedSection.TRENDING -> trendingItems
                    FeedSection.FEATURED -> featuredItems
                    FeedSection.FOLLOWING -> emptyList()
                }
                val hasItems = if (section == FeedSection.FOLLOWING) feedEvents.isNotEmpty() else activeItems.isNotEmpty()
                when {
                    isLoading && !hasItems -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            MaxxingLoadingState(
                                message = if (section == FeedSection.FOLLOWING) strings.loading else strings.loadingTrending
                            )
                        }
                    }
                    errorMsg != null && !hasItems -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { load(forceRefresh = true) }) {
                                Text(strings.retry)
                            }
                        }
                    }
                    !hasItems -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = when (section) {
                                    FeedSection.FOLLOWING -> strings.discoverEmptyFollowing
                                    else -> strings.noTrendingFound
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                top = 10.dp,
                                end = 16.dp,
                                bottom = rememberMaxxingDockBottomPadding(legacyBottom = 84.dp)
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (section != FeedSection.FOLLOWING) {
                                if (pinnedRepoNames.isNotEmpty()) {
                                    item(key = "discover_pinned", contentType = "pinned") {
                                        PinnedBookmarksSection(
                                            pinnedRepoNames = pinnedRepoNames,
                                            recentRepos = recentRepos,
                                            onOpenRepo = onOpenRepo
                                        )
                                    }
                                }
                                if (recentRepos.isNotEmpty()) {
                                    item(key = "discover_recent", contentType = "recent") {
                                        RecentRepositoriesSection(
                                            recentRepos = recentRepos.take(8),
                                            onOpenRepo = onOpenRepo
                                        )
                                    }
                                }
                            }
                            if (section == FeedSection.FOLLOWING) {
                                items(
                                    items = feedEvents,
                                    key = { "event_${it.id}" },
                                    contentType = { "activity_event" }
                                ) { event ->
                                    ActivityEventCard(
                                        event = event,
                                        onOpenActor = { onOpenUser(event.actor.login) },
                                        onClick = {
                                            val targetNumber = event.targetIssueNumber
                                            if (targetNumber != null && event.repoOwner.isNotBlank()) {
                                                onOpenIssueOrPull(
                                                    IssuePullTarget(
                                                        owner = event.repoOwner,
                                                        repo = event.repoName,
                                                        number = targetNumber,
                                                        hintTitle = event.detailTitle,
                                                        kindHint = if (event.kind == ActivityEventKind.PULL_REQUEST ||
                                                            event.kind == ActivityEventKind.PULL_REQUEST_REVIEW
                                                        ) dev.maxxing.github.model.IssueOrPullKind.PULL_REQUEST
                                                        else dev.maxxing.github.model.IssueOrPullKind.ISSUE
                                                    )
                                                )
                                            } else if (event.kind == ActivityEventKind.FORK &&
                                                !event.detailTitle.isNullOrBlank() &&
                                                '/' in event.detailTitle!!
                                            ) {
                                                val forkFull = event.detailTitle!!.trim()
                                                onOpenRepo(forkFull.substringBefore('/'), forkFull.substringAfter('/'))
                                            } else if (event.repoOwner.isNotBlank()) {
                                                onOpenRepo(event.repoOwner, event.repoName)
                                            }
                                        }
                                    )
                                }
                            } else {
                                items(
                                    items = activeItems,
                                    key = { "discover_${it.source.id}_${it.id}" },
                                    contentType = { "discover_item" }
                                ) { item ->
                                    DiscoverItemCard(
                                        item = item,
                                        onOpenRepo = onOpenRepo,
                                        onOpenUser = onOpenUser
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (LocalExpressiveUiEnabled.current) {
            MaxxingDiscoverBottomDock(
                unreadCount = container.unreadNotificationCount.collectAsState().value,
                onOpenRepos = onNavigateRepos,
                onOpenInbox = onNavigateInbox,
                onOpenMe = onNavigateMe,
                visible = isTabActive,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
            ) {
                accountSwitcherPill()
            }
        }
    }
}

@Composable
private fun TrendingFilterRows(
    config: FeedSourceConfig,
    strings: dev.maxxing.github.ui.i18n.AppStrings,
    onUpdate: (FeedSourceConfig) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DISCOVER_LANGUAGES, key = { it }) { language ->
                FilterChip(
                    selected = config.trendingLanguage == language,
                    onClick = { onUpdate(config.copy(trendingLanguage = language)) },
                    label = { Text(if (language == "All") strings.trendingAll else language) }
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DISCOVER_RANGES, key = { it }) { range ->
                FilterChip(
                    selected = config.trendingRange == range,
                    onClick = { onUpdate(config.copy(trendingRange = range)) },
                    label = { Text(feedRangeLabel(strings, range)) }
                )
            }
        }
    }
}

@Composable
private fun KomiFilterRows(
    config: FeedSourceConfig,
    includeAllPlatform: Boolean,
    strings: dev.maxxing.github.ui.i18n.AppStrings,
    onUpdate: (FeedSourceConfig) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!includeAllPlatform) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(KOMI_CATEGORIES, key = { it }) { category ->
                    FilterChip(
                        selected = config.komiCategory == category,
                        onClick = { onUpdate(config.copy(komiCategory = category)) },
                        label = {
                            Text(
                                when (category) {
                                    "new-releases" -> strings.feedCategoryNewReleases
                                    "most-popular" -> strings.feedCategoryMostPopular
                                    else -> strings.feedCategoryTrending
                                }
                            )
                        }
                    )
                }
            }
        }
        val platforms = if (includeAllPlatform) KOMI_DISCOVER_PLATFORMS else KOMI_PLATFORMS
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(platforms, key = { it }) { platform ->
                FilterChip(
                    selected = config.komiPlatform == platform,
                    onClick = { onUpdate(config.copy(komiPlatform = platform)) },
                    label = {
                        Text(
                            when (platform) {
                                "windows" -> strings.feedPlatformWindows
                                "macos" -> strings.feedPlatformMacos
                                "linux" -> strings.feedPlatformLinux
                                "all" -> strings.feedPlatformAll
                                else -> strings.feedPlatformAndroid
                            }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun DiscoverItemCard(
    item: DiscoverItem,
    onOpenRepo: (owner: String, name: String) -> Unit,
    onOpenUser: (String) -> Unit
) {
    val strings = appStrings()
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().clickable { onOpenRepo(item.owner, item.repo) }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UserAvatar(
                    avatarUrl = item.ownerAvatarUrl.orEmpty(),
                    login = item.owner,
                    sizeDp = 26,
                    modifier = Modifier.clickable { onOpenUser(item.owner) }
                )
                Text(
                    text = item.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                ExpressiveStatusPill(
                    label = feedSourceLabel(strings, item.source),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            if (!item.description.isNullOrBlank()) {
                Text(
                    text = item.description!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item.language?.let { language ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(language, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Lucide.Star, contentDescription = strings.stars, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(formatCompactCount(item.stars), style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Lucide.GitFork, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(formatCompactCount(item.forks), style = MaterialTheme.typography.labelMedium)
                }
                item.starDelta?.let { delta ->
                    Text(
                        text = strings.feedStarDelta(delta.delta, feedPeriodLabel(strings, delta.periodLabel)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            item.communitySignal?.let { signal ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val platformLabel = feedCommunityPlatformLabel(strings, signal.platform.name)
                    Text(
                        // Some sources (Reddit's Atom feed) carry no score; show just the platform then.
                        text = if (signal.score > 0) strings.feedCommunitySignal(platformLabel, signal.score)
                        else platformLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!signal.postTitle.isNullOrBlank()) {
                        Text(
                            text = signal.postTitle!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentRepositoriesSection(
    recentRepos: List<RepoSummary>,
    onOpenRepo: (owner: String, name: String) -> Unit
) {
    val strings = appStrings()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Lucide.FolderGit2, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(strings.recentRepositories, style = MaterialTheme.typography.titleMedium)
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            recentRepos.forEach { repo ->
                AssistChip(
                    onClick = { onOpenRepo(repo.owner, repo.name) },
                    modifier = Modifier.widthIn(max = 240.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = if (repo.isPrivate) Lucide.Lock else Lucide.FolderGit2,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    label = { Text(repo.fullName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }
}

internal fun pinnedBookmarksCollapsedLimit(availableWidth: Dp): Int =
    if (availableWidth < 600.dp) 3 else 6

internal fun <T> pinnedBookmarksPreviewItems(items: List<T>, limit: Int): List<T> =
    if (items.size <= limit) items else items.take(limit)

internal fun pinnedBookmarkOwnerAndName(fullName: String): Pair<String, String>? {
    val owner = fullName.substringBefore('/', "")
    if (owner.isBlank()) return null
    return owner to fullName.substringAfter('/', fullName)
}

@Composable
private fun PinnedBookmarksSection(
    pinnedRepoNames: List<String>,
    recentRepos: List<RepoSummary>,
    onOpenRepo: (String, String) -> Unit
) {
    val repoByFullName = remember(recentRepos) { recentRepos.associateBy { it.fullName.lowercase() } }
    val strings = appStrings()
    var showAllDialog by rememberSaveable { mutableStateOf(false) }
    val openPinned: (String) -> Unit = { fullName ->
        pinnedBookmarkOwnerAndName(fullName)?.let { (owner, name) -> onOpenRepo(owner, name) }
    }
    val isPrivate: (String) -> Boolean = { fullName -> repoByFullName[fullName.lowercase()]?.isPrivate == true }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val limit = pinnedBookmarksCollapsedLimit(maxWidth)
        val previewNames = pinnedBookmarksPreviewItems(pinnedRepoNames, limit)
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = MaxxingFilledIcons.Bookmark,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(text = strings.pinnedBookmarks, style = MaterialTheme.typography.titleMedium)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    previewNames.forEach { fullName ->
                        AssistChip(
                            onClick = { openPinned(fullName) },
                            modifier = Modifier.widthIn(max = 240.dp),
                            leadingIcon = { PinnedBookmarkIcon(isPrivate(fullName)) },
                            label = { Text(fullName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
                if (pinnedRepoNames.size > limit) {
                    TextButton(onClick = { showAllDialog = true }) {
                        Text(
                            text = strings.pinnedBookmarksShowAll(pinnedRepoNames.size),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    if (showAllDialog) {
        PinnedBookmarksDialog(
            pinnedRepoNames = pinnedRepoNames,
            isPrivate = isPrivate,
            onOpen = { fullName ->
                if (pinnedBookmarkOwnerAndName(fullName) != null) {
                    showAllDialog = false
                    openPinned(fullName)
                }
            },
            onDismiss = { showAllDialog = false }
        )
    }
}

@Composable
private fun PinnedBookmarkIcon(isPrivate: Boolean) {
    Icon(
        imageVector = if (isPrivate) Lucide.Lock else Lucide.Bookmark,
        contentDescription = null,
        modifier = Modifier.size(15.dp),
        tint = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun PinnedBookmarksDialog(
    pinnedRepoNames: List<String>,
    isPrivate: (String) -> Boolean,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = appStrings()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.pinnedBookmarks) },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(pinnedRepoNames) { fullName ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(fullName) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PinnedBookmarkIcon(isPrivate(fullName))
                            Text(
                                text = fullName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.closeAction) }
        }
    )
}

@Composable
fun ActivityEventCard(
    event: ActivityEvent,
    onOpenActor: () -> Unit = {},
    onClick: () -> Unit
) {
    val (icon: ImageVector, iconTint: Color) = when (event.kind) {
        ActivityEventKind.PUSH -> Lucide.GitCommitHorizontal to MaterialTheme.colorScheme.primary
        ActivityEventKind.PULL_REQUEST, ActivityEventKind.PULL_REQUEST_REVIEW -> Lucide.GitPullRequest to Color(0xFF7C3AED)
        ActivityEventKind.ISSUES -> Lucide.CircleDot to Color(0xFF16A34A)
        ActivityEventKind.ISSUE_COMMENT -> Lucide.MessageSquare to MaterialTheme.colorScheme.secondary
        ActivityEventKind.WATCH -> MaxxingFilledIcons.Star to Color(0xFFEAB308)
        ActivityEventKind.FORK -> Lucide.GitFork to Color(0xFF0284C7)
        ActivityEventKind.CREATE -> Lucide.GitBranch to Color(0xFF16A34A)
        ActivityEventKind.DELETE -> Lucide.Trash2 to MaterialTheme.colorScheme.error
        ActivityEventKind.RELEASE -> Lucide.Tag to MaterialTheme.colorScheme.tertiary
        ActivityEventKind.PUBLIC -> Lucide.Globe to MaterialTheme.colorScheme.primary
        ActivityEventKind.MEMBER -> Lucide.Users to MaterialTheme.colorScheme.secondary
        ActivityEventKind.OTHER -> Lucide.Activity to MaterialTheme.colorScheme.primary
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserAvatar(
                event.actor.avatarUrl,
                event.actor.login,
                sizeDp = 32,
                modifier = Modifier.clickable(onClick = onOpenActor)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = iconTint.copy(alpha = 0.14f),
                        shape = CircleShape,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = iconTint)
                        }
                    }
                    Text(
                        text = appStrings().formatActivityEventLine(event),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (event.createdAt.length >= 10) {
                        Text(
                            text = event.createdAt.take(10),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = event.repoFullName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!event.detailTitle.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = event.detailTitle!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
