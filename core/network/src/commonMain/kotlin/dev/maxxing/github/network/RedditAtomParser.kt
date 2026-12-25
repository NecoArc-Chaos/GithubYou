package dev.maxxing.github.network

/**
 * Parses Reddit's Atom feeds (`/r/<sub>/top/.rss`).
 *
 * Reddit blocks unauthenticated JSON listing requests from most clients (403/429), while the
 * public Atom feed stays readable. RSS carries no score, so [Entry] only exposes what the feed
 * provides: title, permalink, author and the escaped HTML body (which is where the linked URL,
 * including any github.com repository, lives).
 */
internal object RedditAtomParser {
    data class Entry(
        val title: String,
        val permalink: String,
        val author: String?,
        val contentHtml: String
    )

    private val entryRegex = Regex("""<entry[^>]*>([\s\S]*?)</entry>""", RegexOption.IGNORE_CASE)
    private val titleRegex = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val linkRegex = Regex("""<link[^>]*href="([^"]+)"[^>]*/?>""", RegexOption.IGNORE_CASE)
    private val contentRegex = Regex("""<content[^>]*>([\s\S]*?)</content>""", RegexOption.IGNORE_CASE)
    private val authorRegex = Regex("""<author[^>]*>[\s\S]*?<name>([\s\S]*?)</name>""", RegexOption.IGNORE_CASE)

    fun parseEntries(body: String): List<Entry> {
        if (body.isBlank()) return emptyList()
        return entryRegex.findAll(body).mapNotNull { match ->
            val block = match.groupValues[1]
            val title = titleRegex.find(block)?.groupValues?.get(1)?.let(::readText).orEmpty()
            val content = contentRegex.find(block)?.groupValues?.get(1)?.let(::readText).orEmpty()
            val permalink = linkRegex.findAll(block)
                .map { it.groupValues[1] }
                .firstOrNull { it.contains("/comments/") }
                ?: linkRegex.find(block)?.groupValues?.get(1)
                ?: ""
            if (title.isBlank() && content.isBlank()) return@mapNotNull null
            Entry(
                title = title,
                permalink = decodeXmlEntities(permalink),
                author = authorRegex.find(block)?.groupValues?.get(1)?.let(::readText)
                    ?.removePrefix("/u/")
                    ?.takeIf { it.isNotBlank() },
                contentHtml = content
            )
        }.toList()
    }

    /** Atom text nodes are either CDATA or XML-escaped; collapse both to readable text. */
    private fun readText(raw: String): String {
        val stripped = raw.trim().removePrefix("<![CDATA[").removeSuffix("]]>")
        return decodeXmlEntities(stripped).trim()
    }

    private fun decodeXmlEntities(raw: String): String = buildString(raw.length) {
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '&') {
                append(c)
                i++
                continue
            }
            val semi = raw.indexOf(';', i)
            if (semi < 0 || semi - i > 10) {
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
                body == "apos" -> "'"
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
