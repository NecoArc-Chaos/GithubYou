package dev.maxxing.github.app

import androidx.compose.runtime.saveable.Saver
import dev.maxxing.github.model.IssueFilterPreset
import dev.maxxing.github.model.RepoSummary

enum class ShellDestination {
    DISCOVER,
    REPOS,
    INBOX,
    ME
}

enum class SettingsSection {
    APPEARANCE,
    NOTIFICATIONS,
    GENERAL,
    FEEDS,
    EXPERIMENTAL,
    APP_INFO
}

data class ShellNavState(
    val currentDestination: ShellDestination = ShellDestination.DISCOVER,
    val settingsSection: SettingsSection? = null,
    /** Tab that opened a settings sub-page while it was not Me, so Back returns there. */
    val settingsOrigin: ShellDestination? = null,
    val profileBackStack: List<String> = emptyList(),
    val repoBackStack: List<RepoSummary> = emptyList(),
    val repoBranchStack: List<String?> = emptyList(),
    val overlayRepo: RepoSummary? = null,
    val overlayIssue: IssuePullTarget? = null,
    val overlayGistsUser: String? = null,
    val overlayIssues: Boolean = false,
    val issuesPreset: IssueFilterPreset = IssueFilterPreset.CREATED,
    val showSearch: Boolean = false,
    val tabReselectNonce: Int = 0
) {
    val activeRepo: RepoSummary?
        get() = repoBackStack.lastOrNull() ?: overlayRepo

    val activeRepoInitialBranch: String?
        get() = if (repoBackStack.isNotEmpty()) repoBranchStack.lastOrNull() else null

    val hasOverlay: Boolean
        get() = overlayGistsUser != null ||
            overlayIssue != null ||
            activeRepo != null ||
            profileBackStack.isNotEmpty() ||
            overlayIssues ||
            showSearch

    fun selectBottomDestination(destination: ShellDestination): ShellNavState {
        val cleared = copy(
            currentDestination = destination,
            settingsSection = null,
            settingsOrigin = null,
            profileBackStack = emptyList(),
            repoBackStack = emptyList(),
            repoBranchStack = emptyList(),
            overlayRepo = null,
            overlayIssue = null,
            overlayGistsUser = null,
            overlayIssues = false,
            showSearch = false,
            tabReselectNonce = if (currentDestination == destination || hasOverlay || settingsSection != null) {
                tabReselectNonce + 1
            } else {
                tabReselectNonce
            }
        )
        return cleared
    }

    fun openSettingsSection(section: SettingsSection): ShellNavState = copy(
        currentDestination = ShellDestination.ME,
        settingsSection = section,
        settingsOrigin = if (currentDestination == ShellDestination.ME) settingsOrigin else currentDestination,
        profileBackStack = emptyList(),
        repoBackStack = emptyList(),
        repoBranchStack = emptyList(),
        overlayRepo = null,
        overlayIssue = null,
        overlayGistsUser = null,
        overlayIssues = false,
        showSearch = false
    )

    fun popSettingsSection(): ShellNavState = copy(
        currentDestination = settingsOrigin ?: currentDestination,
        settingsSection = null,
        settingsOrigin = null
    )

    fun openSearch(): ShellNavState = copy(showSearch = true)

    fun closeSearch(): ShellNavState = copy(showSearch = false)

    fun openAllIssues(preset: IssueFilterPreset = IssueFilterPreset.CREATED): ShellNavState =
        copy(overlayIssues = true, issuesPreset = preset)

    fun closeAllIssues(): ShellNavState = copy(overlayIssues = false)

    fun openUserProfile(login: String): ShellNavState {
        if (login.isBlank()) return this
        return copy(
            repoBackStack = emptyList(),
            repoBranchStack = emptyList(),
            overlayRepo = null,
            overlayIssue = null,
            overlayGistsUser = null,
            overlayIssues = false,
            showSearch = false,
            profileBackStack = profileBackStack + login
        )
    }

    fun openRepo(repo: RepoSummary, initialBranch: String? = null): ShellNavState {
        val base = if (repoBackStack.isNotEmpty()) repoBackStack else listOfNotNull(overlayRepo)
        val baseBranches = if (repoBackStack.isNotEmpty()) {
            List(base.size) { idx -> repoBranchStack.getOrNull(idx) }
        } else {
            List(base.size) { null }
        }
        val cleanBranch = initialBranch?.trim()?.takeIf { it.isNotEmpty() }
        val replacingTop = base.lastOrNull()?.fullName?.equals(repo.fullName, ignoreCase = true) == true
        val next = if (replacingTop) base.dropLast(1) + repo else base + repo
        val nextBranches = if (replacingTop) baseBranches.dropLast(1) + cleanBranch else baseBranches + cleanBranch
        return copy(
            repoBackStack = next,
            repoBranchStack = nextBranches,
            overlayRepo = next.lastOrNull(),
            showSearch = false,
            overlayIssues = false
        )
    }

    fun popRepo(): ShellNavState {
        val base = if (repoBackStack.isNotEmpty()) repoBackStack else listOfNotNull(overlayRepo)
        val baseBranches = if (repoBackStack.isNotEmpty()) {
            List(base.size) { idx -> repoBranchStack.getOrNull(idx) }
        } else {
            List(base.size) { null }
        }
        val next = if (base.isNotEmpty()) base.dropLast(1) else emptyList()
        val nextBranches = if (baseBranches.isNotEmpty()) baseBranches.dropLast(1) else emptyList()
        return copy(
            repoBackStack = next,
            repoBranchStack = nextBranches,
            overlayRepo = next.lastOrNull()
        )
    }

    fun popBackOrReturnRoot(): ShellNavState = when {
        showSearch -> copy(showSearch = false)
        overlayGistsUser != null -> copy(overlayGistsUser = null)
        overlayIssue != null -> copy(overlayIssue = null)
        overlayIssues -> copy(overlayIssues = false)
        activeRepo != null -> popRepo()
        profileBackStack.isNotEmpty() -> copy(profileBackStack = profileBackStack.dropLast(1))
        currentDestination == ShellDestination.ME && settingsSection != null -> popSettingsSection()
        currentDestination != ShellDestination.DISCOVER -> copy(
            currentDestination = ShellDestination.DISCOVER,
            settingsSection = null,
            settingsOrigin = null
        )
        else -> this
    }
}

/**
 * Saves the bottom destination and active Settings sub-page, so the app comes back on the same
 * Settings view after Android recreates the process (for example while the system file picker is
 * open from Appearance Settings, whose result is then still delivered). Back stacks and overlays
 * start empty. Legacy destination names (HOME / ISSUES_PRS / SETTINGS) migrate transparently.
 */
internal val ShellNavStateSaver: Saver<ShellNavState, String> = Saver(
    save = { state ->
        if (state.currentDestination == ShellDestination.ME && state.settingsSection != null) {
            "${state.currentDestination.name}:${state.settingsSection.name}"
        } else {
            state.currentDestination.name
        }
    },
    restore = { raw ->
        val parts = raw.split(':', limit = 2)
        val rawDestination = parts[0]
        val destination = when (rawDestination) {
            ShellDestination.DISCOVER.name -> ShellDestination.DISCOVER
            ShellDestination.REPOS.name -> ShellDestination.REPOS
            ShellDestination.INBOX.name -> ShellDestination.INBOX
            ShellDestination.ME.name -> ShellDestination.ME
            // Legacy saved states from the pre-Discover/Me shell.
            "HOME" -> ShellDestination.DISCOVER
            "ISSUES_PRS", "SETTINGS" -> ShellDestination.ME
            else -> ShellDestination.DISCOVER
        }
        val section = if (destination == ShellDestination.ME && parts.size == 2) {
            SettingsSection.entries.firstOrNull { it.name == parts[1] }
        } else {
            null
        }
        ShellNavState(
            currentDestination = destination,
            settingsSection = section
        )
    }
)
