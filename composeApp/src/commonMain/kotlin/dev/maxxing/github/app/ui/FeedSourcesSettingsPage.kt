package dev.maxxing.github.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import dev.maxxing.github.model.FeedPreferences
import dev.maxxing.github.model.FeedSourceConfig
import dev.maxxing.github.model.FeedSourceOption
import dev.maxxing.github.model.FeedTab
import dev.maxxing.github.ui.i18n.AppStrings
import dev.maxxing.github.ui.i18n.appStrings

@Composable
fun FeedSourcesSettingsPage(
    preferences: FeedPreferences,
    onBack: () -> Unit,
    onUpdate: (FeedPreferences) -> Unit
) {
    val strings = appStrings()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Lucide.ArrowLeft, contentDescription = strings.backAction, modifier = Modifier.size(20.dp))
            }
            Text(
                text = strings.feedSourcesTitle,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = strings.feedSourcesIntro,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FeedSourceTabSection(
            tab = FeedTab.TRENDING,
            config = preferences.trending,
            onUpdateConfig = { updated ->
                onUpdate(preferences.withConfig(FeedTab.TRENDING, updated))
            }
        )
        FeedSourceTabSection(
            tab = FeedTab.FEATURED,
            config = preferences.featured,
            onUpdateConfig = { updated ->
                onUpdate(preferences.withConfig(FeedTab.FEATURED, updated))
            }
        )
    }
}

@Composable
private fun FeedSourceTabSection(
    tab: FeedTab,
    config: FeedSourceConfig,
    onUpdateConfig: (FeedSourceConfig) -> Unit
) {
    val strings = appStrings()
    val title = when (tab) {
        FeedTab.TRENDING -> strings.feedSectionTrending
        FeedTab.FEATURED -> strings.feedSectionFeatured
        FeedTab.FOLLOWING -> strings.feedTabFollowing
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        FeedSourceOption.optionsFor(tab).forEach { option ->
            val selected = config.source == option
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!selected) {
                            // Switching sources starts with a clean URL instead of leaking the previous host.
                            onUpdateConfig(config.copy(sourceId = option.id, customBaseUrl = ""))
                        }
                    }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    onUpdateConfig(config.copy(sourceId = option.id, customBaseUrl = ""))
                                }
                            }
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = feedSourceLabel(strings, option),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = feedSourceDescription(strings, option),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (selected) {
                        if (option.urlModifiable) {
                            FeedCustomUrlEditor(
                                config = config,
                                strings = strings,
                                onApply = { url -> onUpdateConfig(config.copy(customBaseUrl = url)) }
                            )
                        }
                        if (option == FeedSourceOption.GITHUB_SEARCH) {
                            FeedGithubOptionsEditor(
                                config = config,
                                strings = strings,
                                onUpdate = onUpdateConfig
                            )
                        }
                        if (option == FeedSourceOption.KOMI_TOP_CHARTS || option == FeedSourceOption.KOMI_DISCOVER) {
                            FeedKomiOptionsEditor(
                                config = config,
                                strings = strings,
                                includeAllPlatform = option == FeedSourceOption.KOMI_DISCOVER,
                                onUpdate = onUpdateConfig
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = { onUpdateConfig(FeedSourceConfig.defaultFor(tab)) }) {
                Icon(Lucide.RefreshCw, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(strings.feedSourceReset)
            }
        }
    }
}

@Composable
private fun FeedCustomUrlEditor(
    config: FeedSourceConfig,
    strings: AppStrings,
    onApply: (String) -> Unit
) {
    var url by remember(config.sourceId, config.customBaseUrl) { mutableStateOf(config.customBaseUrl) }
    val trimmed = url.trim()
    val valid = trimmed.isEmpty() || trimmed.startsWith("https://", ignoreCase = true)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text(strings.feedSourceCustomUrl) },
            supportingText = {
                Text(if (valid) strings.feedSourceCustomUrlHint else strings.feedSourceCustomUrlInvalid)
            },
            isError = !valid,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Button(onClick = { onApply(trimmed) }, enabled = valid) {
                Text(strings.feedSourceApply)
            }
        }
    }
}

@Composable
private fun FeedGithubOptionsEditor(
    config: FeedSourceConfig,
    strings: AppStrings,
    onUpdate: (FeedSourceConfig) -> Unit
) {
    var minStars by remember(config.githubMinStars, config.githubMaxStars) {
        mutableStateOf(config.githubMinStars.toString())
    }
    var maxStars by remember(config.githubMinStars, config.githubMaxStars) {
        mutableStateOf(config.githubMaxStars.toString())
    }
    val parsedMin = minStars.toIntOrNull()?.coerceAtLeast(0)
    val parsedMax = maxStars.toIntOrNull()?.coerceAtLeast(0)
    val canApply = parsedMin != null && parsedMax != null && parsedMax >= parsedMin

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = strings.feedGithubOptions,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "stars" to strings.feedSortStars,
                "forks" to strings.feedSortForks,
                "updated" to strings.feedSortUpdated
            ).forEach { (value, label) ->
                FilterChip(
                    selected = config.githubSort == value,
                    onClick = { onUpdate(config.copy(githubSort = value)) },
                    label = { Text(label) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = minStars,
                onValueChange = { value -> minStars = value.filter(Char::isDigit) },
                label = { Text(strings.feedMinStars) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = maxStars,
                onValueChange = { value -> maxStars = value.filter(Char::isDigit) },
                label = { Text(strings.feedMaxStars) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = config.githubIncludeArchived,
                onCheckedChange = { checked ->
                    onUpdate(config.copy(githubIncludeArchived = checked))
                }
            )
            Text(
                text = strings.feedIncludeArchived,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                enabled = canApply,
                onClick = {
                    if (parsedMin != null && parsedMax != null) {
                        onUpdate(
                            config.copy(
                                githubMinStars = parsedMin,
                                githubMaxStars = parsedMax
                            )
                        )
                    }
                }
            ) {
                Text(strings.feedSourceApply)
            }
        }
    }
}

@Composable
private fun FeedKomiOptionsEditor(
    config: FeedSourceConfig,
    strings: AppStrings,
    includeAllPlatform: Boolean,
    onUpdate: (FeedSourceConfig) -> Unit
) {
    val categories = listOf("trending", "new-releases", "most-popular")
    val platforms = if (includeAllPlatform) {
        listOf("android", "windows", "macos", "linux", "all")
    } else {
        listOf("android", "windows", "macos", "linux")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!includeAllPlatform) {
            Text(
                text = strings.feedKomiCategory,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { category ->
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
        Text(
            text = strings.feedKomiPlatform,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            platforms.forEach { platform ->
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
