package me.zincbox.tscs.data.repository

import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.Version
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI

/**
 * Fetches a chain of Markdown changelog files linked by `previous` frontmatter keys.
 *
 * Each changelog Markdown may start with a YAML-like frontmatter block:
 * ```
 * ---
 * published_at: "2026-12-16T12:00:00Z"
 * previous: "./v2.2076.0.md"
 * artifact_url: "https://dl.example.com/app-v2.2077.0.apk"
 * ---
 * ```
 *
 * Only top-level `key: value` pairs are parsed (no nested YAML).
 * The `previous` value may be a relative path, absolute path, or full URL;
 * it is resolved against the current document's URL via standard URI resolution.
 * The filename must match `v{version}.md` to extract the version number.
 * Fetching stops when there is no `previous`, the previous version is
 * `<= currentAppVersion`, or the depth limit is reached.
 *
 * Fetches the changelog chain starting from [descriptionUrl], following
 * `previous` links until termination. Returns a single concatenated Markdown
 * string with the newest entry first.
 *
 * @param descriptionUrl URL of the latest changelog Markdown.
 * @param currentAppVersion The currently installed app version; changelogs
 *   for versions `<= currentAppVersion` are excluded.
 * @param maxDepth Maximum number of documents to fetch (including the first).
 */
fun fetchChangelogChain(
    descriptionUrl: String,
    currentAppVersion: String,
    httpClient: OkHttpClient,
    logger: AppLogger,
    maxDepth: Int = MAX_DEPTH,
): String {
    val currentVersion = try {
        Version(currentAppVersion)
    } catch (_: Exception) {
        null
    }

    val bodies = mutableListOf<String>()
    var url: String? = descriptionUrl
    var depth = 0

    while (url != null && depth < maxDepth) {
        val markdown = try {
            fetchString(url, httpClient)
        } catch (e: Exception) {
            logger.warn(TAG, "Changelog fetch failed at depth $depth ($url): ${e.message}")
            break
        }

        val frontmatter = parseFrontmatter(markdown)
        val body = stripFrontmatter(markdown).trim()
        if (body.isNotEmpty()) {
            bodies.add(body)
        }

        val previousRef = frontmatter["previous"]
        if (previousRef.isNullOrBlank()) break

        val resolvedUrl = resolveUrl(url, previousRef)
        if (resolvedUrl == null) {
            logger.warn(TAG, "Could not resolve previous ref '$previousRef' against '$url'")
            break
        }

        val previousVersion = extractVersionFromFilename(resolvedUrl)
        if (previousVersion != null && currentVersion != null) {
            if (previousVersion <= currentVersion) {
                logger.debug(TAG, "Previous version $previousVersion <= current $currentVersion, stopping chain")
                break
            }
        }

        url = resolvedUrl
        depth++
    }

    return bodies.joinToString("\n\n")
}

private fun fetchString(url: String, httpClient: OkHttpClient): String {
    val request = Request.Builder().url(url).build()
    httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
            throw RuntimeException("HTTP ${response.code} for $url")
        }
        return response.body.string()
    }
}

private const val TAG = "ChangelogFetcher"
private const val MAX_DEPTH = 10

private const val FRONTMATTER_FENCE = "---"

/**
 * Parses the YAML-like frontmatter into a flat key-value map.
 * Only supports top-level `key: value` or `key: "value"` pairs.
 */
internal fun parseFrontmatter(markdown: String): Map<String, String> {
    val lines = markdown.lines()
    if (lines.isEmpty() || lines[0].trim() != FRONTMATTER_FENCE) return emptyMap()

    val closeIdx = (1 until lines.size).firstOrNull { lines[it].trim() == FRONTMATTER_FENCE }
        ?: return emptyMap()

    val result = mutableMapOf<String, String>()
    for (i in 1 until closeIdx) {
        val line = lines[i]
        val colonIdx = line.indexOf(':')
        if (colonIdx <= 0) continue
        val key = line.substring(0, colonIdx).trim()
        val rawValue = line.substring(colonIdx + 1).trim()
        val value = rawValue.removeSurrounding("\"")
        if (key.isNotEmpty()) {
            result[key] = value
        }
    }
    return result
}

/** Removes the frontmatter block (if present) and returns the remaining content.
 *  MarkdownBlockParser already does this, doesn't hurt doing it here though.
 */
internal fun stripFrontmatter(markdown: String): String {
    val lines = markdown.lines()
    if (lines.isEmpty() || lines[0].trim() != FRONTMATTER_FENCE) return markdown

    val closeIdx = (1 until lines.size).firstOrNull { lines[it].trim() == FRONTMATTER_FENCE }
        ?: return markdown

    return lines.subList(closeIdx + 1, lines.size).joinToString("\n")
}

/** Resolves [ref] (relative path, absolute path, or full URL) against [baseUrl]. */
internal fun resolveUrl(baseUrl: String, ref: String): String? = try {
    URI(baseUrl).resolve(ref).toString()
} catch (_: Exception) {
    null
}

/**
 * Extracts a [Version] from the filename portion of a URL.
 * Expects the filename to be `v{version}.md` (e.g. `v2.2076.0.md`).
 */
internal fun extractVersionFromFilename(url: String): Version? {
    val path = try {
        URI(url).path ?: return null
    } catch (_: Exception) {
        return null
    }
    val filename = path.substringAfterLast('/')
    val match = VERSION_FILENAME_RE.matchEntire(filename) ?: return null
    return try {
        Version(match.groupValues[1])
    } catch (_: Exception) {
        null
    }
}

private val VERSION_FILENAME_RE = Regex("""v(.+)\.md""", RegexOption.IGNORE_CASE)
