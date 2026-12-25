package dev.maxxing.github.network

import dev.maxxing.github.model.DiscoverItem
import dev.maxxing.github.model.FeedSourceOption
import dev.maxxing.github.model.StarDelta

/**
 * Reads GitHub's own Trending page (github.com/trending) — the canonical ranking, which carries
 * real "stars today / this week / this month" deltas. GitHub exposes no JSON API for it, so the
 * public HTML is parsed: [articleRegex] isolates each `Box-row`, then a handful of anchored
 * patterns pull the repository, description, language, totals and the period delta.
 *
 * Parsing is total: anything that does not match is skipped, so a markup tweak degrades to an
 * empty/partial list rather than a crash.
 */
internal object GitHubTrendingHtmlParser {
    private val articleRegex = Regex(
        """<article[^>]*class="[^"]*Box-row[^"]*"[^>]*>([\s\S]*?)</article>""",
        RegexOption.IGNORE_CASE
    )
    private val repoHrefRegex = Regex(
        "<h2[^>]*>[\\s\\S]*?<a[^>]*href=\"/([^/\"]+)/([^\"/]+)\"",
        RegexOption.IGNORE_CASE
    )
    private val descriptionRegex = Regex(
        """<p[^>]*class="[^"]*col-9[^"]*"[^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val languageRegex = Regex(
        """itemprop="programmingLanguage"[^>]*>([^<]+)<""",
        RegexOption.IGNORE_CASE
    )
    private val stargazersRegex = Regex(
        """/stargazers"[^>]*>[\s\S]*?</svg>\s*([\d,]+)""",
        RegexOption.IGNORE_CASE
    )
    private val forksRegex = Regex(
        """/forks"[^>]*>[\s\S]*?</svg>\s*([\d,]+)""",
        RegexOption.IGNORE_CASE
    )
    private val deltaSpanRegex = Regex(
        """<span[^>]*float-sm-right[^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val deltaTextRegex = Regex(
        """([\d,]+)\s*stars?\s+(today|this week|this month)""",
        RegexOption.IGNORE_CASE
    )
    private val tagRegex = Regex("""<[^>]+>""")

    private val blockedOwners = setOf("about", "features", "pricing", "login", "signup", "settings")

    /**
     * @param periodLabel "day" | "week" | "month" used for the parsed star delta, matching
     * the config's time range rather than whatever wording the page happens to use.
     */
    fun parse(html: String, source: FeedSourceOption, periodLabel: String): List<DiscoverItem> {
        if (html.isBlank()) return emptyList()
        return articleRegex.findAll(html).mapNotNull { match ->
            val block = match.groupValues[1]
            val repoMatch = repoHrefRegex.find(block) ?: return@mapNotNull null
            val owner = repoMatch.groupValues[1].takeIf { it.lowercase() !in blockedOwners }
                ?: return@mapNotNull null
            val repo = repoMatch.groupValues[2].trim().trimEnd('/')
            if (repo.isBlank()) return@mapNotNull null
            val description = descriptionRegex.find(block)?.groupValues?.get(1)
                ?.let { decodeEntities(tagRegex.replace(it, "")) }
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            val language = languageRegex.find(block)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
            val stars = stargazersRegex.find(block)?.groupValues?.get(1)?.extractDigits() ?: 0
            val forks = forksRegex.find(block)?.groupValues?.get(1)?.extractDigits() ?: 0
            val periodStars = deltaSpanRegex.find(block)
                ?.let { deltaTextRegex.find(it.groupValues[1]) }
                ?.groupValues?.get(1)?.extractDigits() ?: 0
            DiscoverItem(
                id = DiscoverItem.stableId(owner, repo),
                source = source,
                owner = owner,
                repo = repo,
                htmlUrl = "https://github.com/$owner/$repo",
                description = description,
                language = language,
                stars = stars,
                forks = forks,
                ownerAvatarUrl = "https://avatars.githubusercontent.com/$owner",
                starDelta = if (periodStars > 0) StarDelta(periodStars, periodLabel) else null
            )
        }.distinctBy { it.id }.toList()
    }

    private fun String.extractDigits(): Int = filter { it.isDigit() }.toIntOrNull() ?: 0

    private fun decodeEntities(raw: String): String = buildString(raw.length) {
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '&') {
                append(c)
                i++
                continue
            }
            val semi = raw.indexOf(';', i)
            if (semi < 0 || semi - i > 8) {
                append(c)
                i++
                continue
            }
            val body = raw.substring(i + 1, semi)
            val decoded = when {
                body == "amp" -> "&"
                body == "lt" -> "<"
                body == "gt" -> ">"
                body == "quot" -> "\""
                body == "apos" || body == "#39" || body == "#x27" || body == "#X27" -> "'"
                body == "nbsp" -> " "
                body.startsWith("#x") || body.startsWith("#X") -> body.drop(2).toIntOrNull(16)?.toChar()
                body.startsWith("#") -> body.drop(1).toIntOrNull()?.toChar()
                else -> null
            }
            if (decoded != null) {
                append(decoded)
                i = semi + 1
            } else {
                append(c)
                i++
            }
        }
    }
}
