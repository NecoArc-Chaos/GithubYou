package dev.maxxing.github.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.CircleDot
import com.composables.icons.lucide.FileCode
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Users
import com.composables.icons.lucide.X
import dev.maxxing.github.app.AppContainer
import dev.maxxing.github.app.IssuePullTarget
import dev.maxxing.github.model.CodeSearchHit
import dev.maxxing.github.model.GlobalSearchKind
import dev.maxxing.github.model.IssueOrPullSummary
import dev.maxxing.github.model.RepoSummary
import dev.maxxing.github.model.UserSummary
import dev.maxxing.github.ui.components.MaxxingDropdownSelector
import dev.maxxing.github.ui.components.MaxxingLoadingState
import dev.maxxing.github.ui.components.MaxxingTopHeaderDefaults
import dev.maxxing.github.ui.components.MaxxingWavyProgress
import dev.maxxing.github.ui.i18n.appStrings
import kotlinx.coroutines.launch

/**
 * Full-screen global search over repositories, issues/PRs, code and users.
 * Extracted from the old Repositories "Search" tab so Discover and Repositories can
 * share one search entry point.
 */
@Composable
fun GlobalSearchScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenRepo: (owner: String, name: String) -> Unit,
    onOpenIssueOrPull: (IssuePullTarget) -> Unit,
    onOpenUser: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val strings = appStrings()
    val providerCapabilities = remember(container) { container.repository.activeCapabilities() }
    val searchKinds = remember(providerCapabilities) {
        if (providerCapabilities.supportsGraphQl) GlobalSearchKind.entries
        else GlobalSearchKind.entries.filter { it != GlobalSearchKind.CODE }
    }
    var searchKind by remember { mutableStateOf(GlobalSearchKind.REPOSITORIES) }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var repos by remember { mutableStateOf<List<RepoSummary>>(emptyList()) }
    var issueHits by remember { mutableStateOf<List<IssueOrPullSummary>>(emptyList()) }
    var codeHits by remember { mutableStateOf<List<CodeSearchHit>>(emptyList()) }
    var userHits by remember { mutableStateOf<List<UserSummary>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var requestSeq by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    fun loadResults(kind: GlobalSearchKind, trimmed: String, forceRefresh: Boolean) {
        if (trimmed.isEmpty()) return
        val seq = ++requestSeq
        submittedQuery = trimmed
        errorMsg = null

        fun applyCached() {
            when (kind) {
                GlobalSearchKind.REPOSITORIES -> repos = container.repository.peekSearchRepositories(trimmed).orEmpty()
                GlobalSearchKind.ISSUES_PRS -> issueHits = container.repository.peekSearchIssuesAndPullsGlobal(trimmed).orEmpty()
                GlobalSearchKind.CODE -> codeHits = container.repository.peekSearchCode(trimmed).orEmpty()
                GlobalSearchKind.USERS -> userHits = container.repository.peekSearchUsers(trimmed).orEmpty()
            }
        }
        applyCached()
        val hasCached = when (kind) {
            GlobalSearchKind.REPOSITORIES -> repos.isNotEmpty()
            GlobalSearchKind.ISSUES_PRS -> issueHits.isNotEmpty()
            GlobalSearchKind.CODE -> codeHits.isNotEmpty()
            GlobalSearchKind.USERS -> userHits.isNotEmpty()
        }
        isLoading = !hasCached
        scope.launch {
            val result: Result<Unit> = when (kind) {
                GlobalSearchKind.REPOSITORIES -> container.repository.searchRepositories(trimmed, forceRefresh)
                    .onSuccess { if (seq == requestSeq) repos = it }
                    .map { }
                GlobalSearchKind.ISSUES_PRS -> container.repository.searchIssuesAndPullsGlobal(trimmed, forceRefresh)
                    .onSuccess { if (seq == requestSeq) issueHits = it }
                    .map { }
                GlobalSearchKind.CODE -> container.repository.searchCode(trimmed, forceRefresh)
                    .onSuccess { if (seq == requestSeq) codeHits = it }
                    .map { }
                GlobalSearchKind.USERS -> container.repository.searchUsers(trimmed, forceRefresh)
                    .onSuccess { if (seq == requestSeq) userHits = it }
                    .map { }
            }
            if (seq != requestSeq) return@launch
            isLoading = false
            result.onFailure {
                val msg = strings.errorMessage(it, strings.failedLoadResults)
                errorMsg = msg
                if (forceRefresh) onMessage(msg)
            }
        }
    }

    fun submitSearch(kind: GlobalSearchKind = searchKind) {
        focusManager.clearFocus()
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) loadResults(kind, trimmed, forceRefresh = true)
    }

    LaunchedEffect(searchKind) {
        if (query.isNotBlank()) {
            loadResults(searchKind, query.trim(), forceRefresh = false)
        }
    }

    val hasItems = submittedQuery.isNotBlank() && when (searchKind) {
        GlobalSearchKind.REPOSITORIES -> repos.isNotEmpty()
        GlobalSearchKind.ISSUES_PRS -> issueHits.isNotEmpty()
        GlobalSearchKind.CODE -> codeHits.isNotEmpty()
        GlobalSearchKind.USERS -> userHits.isNotEmpty()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                modifier = Modifier.padding(
                    horizontal = MaxxingTopHeaderDefaults.HorizontalPadding,
                    vertical = 10.dp
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Lucide.ArrowLeft, contentDescription = strings.backAction, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = strings.searchAction,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    MaxxingDropdownSelector(
                        options = searchKinds,
                        selected = searchKind,
                        onSelect = { searchKind = it },
                        labelProvider = { strings.searchKindLabel(it) },
                        iconProvider = {
                            when (it) {
                                GlobalSearchKind.REPOSITORIES -> Lucide.Folder
                                GlobalSearchKind.ISSUES_PRS -> Lucide.CircleDot
                                GlobalSearchKind.CODE -> Lucide.FileCode
                                GlobalSearchKind.USERS -> Lucide.Users
                            }
                        }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                when (searchKind) {
                                    GlobalSearchKind.REPOSITORIES -> strings.searchReposPlaceholder
                                    GlobalSearchKind.ISSUES_PRS -> strings.searchIssuesPlaceholder
                                    GlobalSearchKind.CODE -> strings.searchCodePlaceholder
                                    GlobalSearchKind.USERS -> strings.searchUsersPlaceholder
                                }
                            )
                        },
                        leadingIcon = { Icon(Lucide.Search, contentDescription = null) },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = {
                                        query = ""
                                        submittedQuery = ""
                                        errorMsg = null
                                        repos = emptyList()
                                        issueHits = emptyList()
                                        codeHits = emptyList()
                                        userHits = emptyList()
                                    }
                                ) {
                                    Icon(Lucide.X, contentDescription = strings.clear, modifier = Modifier.size(16.dp))
                                }
                            }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                        modifier = Modifier
                            .weight(1f)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyUp && event.key == androidx.compose.ui.input.key.Key.Enter) {
                                    submitSearch()
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                    Button(onClick = { submitSearch() }, enabled = query.isNotBlank()) {
                        Text(strings.searchAction)
                    }
                }
                if (isLoading && hasItems) {
                    Spacer(Modifier.height(8.dp))
                    MaxxingWavyProgress()
                }
            }

            when {
                query.isBlank() && submittedQuery.isBlank() -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = strings.searchInLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                isLoading && !hasItems -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        MaxxingLoadingState(message = strings.loadingResults)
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
                        Button(onClick = { loadResults(searchKind, query.trim(), forceRefresh = true) }) {
                            Text(strings.retry)
                        }
                    }
                }
                submittedQuery.isNotBlank() && !hasItems -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = strings.noSearchMatches(
                                strings.searchKindLabel(searchKind),
                                submittedQuery
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (searchKind) {
                            GlobalSearchKind.REPOSITORIES -> items(repos, key = { it.id }) { repo ->
                                RepoSummaryCard(
                                    repo = repo,
                                    onClick = { onOpenRepo(repo.owner, repo.name) }
                                )
                            }
                            GlobalSearchKind.ISSUES_PRS -> items(issueHits, key = { "issue_${it.id}" }) { item ->
                                SearchIssuePullCard(
                                    item = item,
                                    onOpenUser = onOpenUser,
                                    onClick = {
                                        onOpenIssueOrPull(
                                            IssuePullTarget(
                                                owner = item.repoOwner,
                                                repo = item.repoName,
                                                number = item.number,
                                                hintTitle = item.title,
                                                kindHint = item.kind
                                            )
                                        )
                                    }
                                )
                            }
                            GlobalSearchKind.CODE -> items(
                                codeHits,
                                key = { "${it.repoFullName}:${it.path}:${it.sha}" }
                            ) { hit ->
                                CodeSearchHitCard(
                                    hit = hit,
                                    onClick = { onOpenRepo(hit.repoOwner, hit.repoName) }
                                )
                            }
                            GlobalSearchKind.USERS -> items(userHits, key = { "user_${it.login}" }) { user ->
                                SearchUserCard(user = user, onClick = { onOpenUser(user.login) })
                            }
                        }
                    }
                }
            }
        }
    }
}
