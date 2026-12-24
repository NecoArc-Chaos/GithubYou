package dev.maxxing.github.app

import androidx.compose.runtime.saveable.SaverScope
import dev.maxxing.github.model.IssueFilterPreset
import dev.maxxing.github.model.RepoSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShellNavStateTest {
    private val sampleRepo = RepoSummary(id = "r1", name = "app", owner = "hubot", fullName = "hubot/app")

    @Test
    fun defaultsToDiscoverAndSelectionClearsProfileAndOverlays() {
        val initial = ShellNavState()
        assertEquals(ShellDestination.DISCOVER, initial.currentDestination)
        assertFalse(initial.hasOverlay)

        var state = initial
            .openUserProfile("hubot")
            .copy(
                overlayRepo = sampleRepo,
                overlayIssue = IssuePullTarget("hubot", "app", 9),
                overlayGistsUser = "hubot",
                overlayIssues = true,
                showSearch = true
            )

        assertTrue(state.hasOverlay)

        // Switching to another bottom nav destination prioritizes bottom nav and clears profile stack/overlays
        state = state.selectBottomDestination(ShellDestination.REPOS)
        assertEquals(ShellDestination.REPOS, state.currentDestination)
        assertFalse(state.hasOverlay)
        assertTrue(state.profileBackStack.isEmpty())
        assertNull(state.overlayRepo)
        assertNull(state.overlayIssue)
        assertNull(state.overlayGistsUser)
        assertFalse(state.overlayIssues)
        assertFalse(state.showSearch)

        // Even re-tapping the currently active bottom destination while inside a profile returns to that root tab
        state = state.openUserProfile("alice")
        assertTrue(state.hasOverlay)
        state = state.selectBottomDestination(ShellDestination.REPOS)
        assertEquals(ShellDestination.REPOS, state.currentDestination)
        assertFalse(state.hasOverlay)
        assertTrue(state.tabReselectNonce > 0)
    }

    @Test
    fun repoStackPushesForkAndPopsBackToUpstreamBeforeClosingOverlay() {
        val upstream = RepoSummary(id = "r1", name = "app", owner = "upstream", fullName = "upstream/app")
        val fork = RepoSummary(id = "r2", name = "app", owner = "forker", fullName = "forker/app", isFork = true)

        var state = ShellNavState(currentDestination = ShellDestination.DISCOVER)
            .openRepo(upstream)
            .openRepo(fork)

        assertEquals("forker/app", state.activeRepo?.fullName)
        assertEquals(listOf("upstream/app", "forker/app"), state.repoBackStack.map { it.fullName })

        state = state.popBackOrReturnRoot()
        assertEquals("upstream/app", state.activeRepo?.fullName)

        state = state.popBackOrReturnRoot()
        assertNull(state.activeRepo)
        assertFalse(state.hasOverlay)
        assertEquals(ShellDestination.DISCOVER, state.currentDestination)
    }

    @Test
    fun repoStackTracksInitialBranchAcrossPushAndPop() {
        val mainRepo = RepoSummary(id = "r1", name = "app", owner = "hubot", fullName = "hubot/app")
        val forkRepo = RepoSummary(id = "r2", name = "app", owner = "alice", fullName = "alice/app")

        var state = ShellNavState(currentDestination = ShellDestination.DISCOVER)
            .openRepo(mainRepo, initialBranch = "main")
            .openRepo(forkRepo, initialBranch = "feat/long-branch")

        assertEquals("feat/long-branch", state.activeRepoInitialBranch)

        state = state.popRepo()
        assertEquals("hubot/app", state.activeRepo?.fullName)
        assertEquals("main", state.activeRepoInitialBranch)

        state = state.popRepo()
        assertNull(state.activeRepo)
        assertNull(state.activeRepoInitialBranch)
    }

    @Test
    fun saverRoundTripsDestinationAndSettingsSection() {
        val scope = SaverScope { true }
        val state = ShellNavState(currentDestination = ShellDestination.ME)
            .openSettingsSection(SettingsSection.FEEDS)
            .openUserProfile("hubot")
            .openRepo(sampleRepo)
        val saved = with(ShellNavStateSaver) { scope.save(state) }
        assertEquals("ME:FEEDS", saved)
        assertEquals(
            ShellNavState(currentDestination = ShellDestination.ME, settingsSection = SettingsSection.FEEDS),
            ShellNavStateSaver.restore(saved!!)
        )
        assertEquals(
            ShellNavState(currentDestination = ShellDestination.DISCOVER),
            ShellNavStateSaver.restore("REMOVED_TAB")
        )
    }

    @Test
    fun saverMigratesLegacyDestinations() {
        assertEquals(
            ShellNavState(currentDestination = ShellDestination.DISCOVER),
            ShellNavStateSaver.restore("HOME")
        )
        assertEquals(
            ShellNavState(currentDestination = ShellDestination.ME),
            ShellNavStateSaver.restore("ISSUES_PRS")
        )
        assertEquals(
            ShellNavState(currentDestination = ShellDestination.ME),
            ShellNavStateSaver.restore("SETTINGS")
        )
        assertEquals(
            ShellNavState(currentDestination = ShellDestination.ME, settingsSection = SettingsSection.APPEARANCE),
            ShellNavStateSaver.restore("SETTINGS:APPEARANCE")
        )
        assertEquals(
            ShellNavState(currentDestination = ShellDestination.ME, settingsSection = null),
            ShellNavStateSaver.restore("ME:UNKNOWN_SECTION")
        )
    }

    @Test
    fun settingsSectionOpenedFromMePopsToMeHubBeforeDiscover() {
        var state = ShellNavState(currentDestination = ShellDestination.ME)
            .openSettingsSection(SettingsSection.APPEARANCE)

        assertEquals(ShellDestination.ME, state.currentDestination)
        assertEquals(SettingsSection.APPEARANCE, state.settingsSection)
        assertFalse(state.hasOverlay)

        // Back inside a settings sub-page returns to the Me hub first.
        state = state.popBackOrReturnRoot()
        assertEquals(ShellDestination.ME, state.currentDestination)
        assertNull(state.settingsSection)

        // Next back from the Me hub returns to Discover.
        state = state.popBackOrReturnRoot()
        assertEquals(ShellDestination.DISCOVER, state.currentDestination)
        assertNull(state.settingsSection)
    }

    @Test
    fun feedSourcesOpenedFromDiscoverReturnToDiscoverOnBack() {
        var state = ShellNavState(currentDestination = ShellDestination.DISCOVER)
            .openSettingsSection(SettingsSection.FEEDS)

        assertEquals(ShellDestination.ME, state.currentDestination)
        assertEquals(SettingsSection.FEEDS, state.settingsSection)

        state = state.popSettingsSection()
        assertEquals(ShellDestination.DISCOVER, state.currentDestination)
        assertNull(state.settingsSection)

        state = state.popBackOrReturnRoot()
        assertEquals(ShellDestination.DISCOVER, state.currentDestination)
    }

    @Test
    fun bottomDestinationSelectionClearsSettingsSectionAndResetsTab() {
        val inSection = ShellNavState(currentDestination = ShellDestination.ME)
            .openSettingsSection(SettingsSection.NOTIFICATIONS)

        val reselected = inSection.selectBottomDestination(ShellDestination.ME)
        assertEquals(ShellDestination.ME, reselected.currentDestination)
        assertNull(reselected.settingsSection)
        assertEquals(inSection.tabReselectNonce + 1, reselected.tabReselectNonce)

        val switchedDiscover = inSection.selectBottomDestination(ShellDestination.DISCOVER)
        assertEquals(ShellDestination.DISCOVER, switchedDiscover.currentDestination)
        assertNull(switchedDiscover.settingsSection)
    }

    @Test
    fun searchAndIssuesOverlaysOpenAndPopInOrder() {
        var state = ShellNavState(currentDestination = ShellDestination.ME)
            .openSearch()
        assertTrue(state.showSearch)
        assertTrue(state.hasOverlay)

        state = state.popBackOrReturnRoot()
        assertFalse(state.showSearch)
        assertEquals(ShellDestination.ME, state.currentDestination)

        state = state.openAllIssues(IssueFilterPreset.INVOLVED)
        assertTrue(state.overlayIssues)
        assertEquals(IssueFilterPreset.INVOLVED, state.issuesPreset)
        assertTrue(state.hasOverlay)

        state = state.popBackOrReturnRoot()
        assertFalse(state.overlayIssues)
        assertEquals(ShellDestination.ME, state.currentDestination)
    }
}
