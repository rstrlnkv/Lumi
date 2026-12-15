package ru.digitalpunk.lumi.address

import java.net.URLEncoder
import ru.digitalpunk.lumi.data.search.SearchEngine

val DEFAULT_SEARCH_URL = SearchEngine.Google.searchPrefix

private val WEB_URL_WITH_HOST = Regex("^https?://[^/?#]", RegexOption.IGNORE_CASE)
internal val PLAIN_HTTP_HOST = Regex("""^(localhost|\d{1,3}(\.\d{1,3}){3}|\[[0-9a-fA-F:.]+])(:\d+)?([/?#].*)?$""")
// Consume labels without recursive backtracking. Leave a final root dot for the optional suffix.
private val DOTTED_HOST =
    Regex("""^([^\s@/?#]+@)?(?:[\p{L}\p{N}-]+\.(?=[\p{L}\p{N}-]))++(xn--[a-zA-Z0-9-]+|\p{L}{2,})\.?(:\d+)?([/?#].*)?$""")

/**
 * Turns what the user typed into a URL to load, or null when there is nothing to load.
 * Only `about:blank` is loaded from the `about:` family; [debugPages] also allows `about:crashcontent`.
 */
fun resolveInput(input: String, searchUrl: String = DEFAULT_SEARCH_URL, debugPages: Boolean = false): String? {
    val text = input.trim()
    return when {
        text.isEmpty() -> null
        text.any { it.isWhitespace() } -> searchUrl(searchUrl, text)
        text.lowercase() == "about:blank" || (debugPages && text.lowercase() == "about:crashcontent") -> text
        WEB_URL_WITH_HOST.containsMatchIn(text) -> text
        PLAIN_HTTP_HOST.matches(text) -> "http://$text"
        DOTTED_HOST.matches(text) -> "https://$text"
        else -> searchUrl(searchUrl, text)
    }
}

/** A search for [query] with the engine whose prefix is [prefix], even when [query] looks like an address. */
fun searchUrl(prefix: String, query: String): String = prefix + URLEncoder.encode(query, "UTF-8")
