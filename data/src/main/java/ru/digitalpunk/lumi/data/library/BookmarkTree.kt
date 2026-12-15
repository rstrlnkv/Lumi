package ru.digitalpunk.lumi.data.library

import ru.digitalpunk.lumi.data.library.LibraryIds.FAVORITES
import ru.digitalpunk.lumi.data.library.LibraryIds.ROOT
import java.net.URI
import java.net.URISyntaxException

/** A folder row of the picker: [node] is null for the root. */
data class FolderRow(val id: String, val depth: Int, val node: BookmarkNodeEntity?)

private val nodeOrder = compareBy<BookmarkNodeEntity>({ it.position }, { it.createdAt }, { it.id })

/** Children by parent id. A node whose parent is not an existing folder (an orphan) is put under the root. */
private fun childMap(nodes: List<BookmarkNodeEntity>): Map<String, List<BookmarkNodeEntity>> {
    val folders = nodes.filter { it.isFolder }.mapTo(HashSet()) { it.id }
    return nodes.groupBy { if (it.parentId in folders) it.parentId else ROOT }.mapValues { (_, list) -> list.sortedWith(nodeOrder) }
}

fun children(nodes: List<BookmarkNodeEntity>, parent: String): List<BookmarkNodeEntity> = childMap(nodes)[parent].orEmpty()

/** [ids] with [id] moved to [toIndex] (clamped to the list); an unknown id leaves the list as it is. */
fun moveToIndex(ids: List<String>, id: String, toIndex: Int): List<String> {
    if (id !in ids) return ids
    val rest = ids - id
    return rest.toMutableList().apply { add(toIndex.coerceIn(0, rest.size), id) }
}

/**
 * The siblings of [id] whose position changes when [id] moves to [toIndex] and they are renumbered 0..n-1 in display order.
 * Empty for an unknown id, an orphan or no change.
 */
fun reordered(nodes: List<BookmarkNodeEntity>, id: String, toIndex: Int): List<BookmarkNodeEntity> {
    val parent = nodes.firstOrNull { it.id == id }?.parentId ?: return emptyList()
    val siblings = children(nodes, parent)
    if (siblings.none { it.id == id }) return emptyList()
    val byId = siblings.associateBy { it.id }
    return moveToIndex(siblings.map { it.id }, id, toIndex).mapIndexedNotNull { index, key ->
        byId.getValue(key).takeIf { it.position != index }?.copy(position = index)
    }
}

/** Preorder traversal with an explicit stack. A damaged cycle stops at the first repeat. */
private fun walkTree(nodes: List<BookmarkNodeEntity>, start: String, visit: (BookmarkNodeEntity, Int) -> Unit) {
    val map = childMap(nodes)
    val seen = hashSetOf(start)
    val stack = ArrayDeque<Pair<BookmarkNodeEntity, Int>>()
    fun pushChildren(parent: String, depth: Int) {
        map[parent]?.asReversed()?.forEach { stack.addLast(it to depth) }
    }
    pushChildren(start, 1)
    while (stack.isNotEmpty()) {
        val (node, depth) = stack.removeLast()
        if (!seen.add(node.id)) continue
        visit(node, depth)
        if (node.isFolder) pushChildren(node.id, depth + 1)
    }
}

private fun descendants(nodes: List<BookmarkNodeEntity>, id: String): List<BookmarkNodeEntity> = buildList {
    walkTree(nodes, id) { node, _ -> add(node) }
}

/** The root, then every folder reachable from it, depth first in order. Bookmarks are left out. */
fun flatten(nodes: List<BookmarkNodeEntity>): List<FolderRow> = buildList {
    add(FolderRow(ROOT, 0, null))
    walkTree(nodes, ROOT) { node, depth -> if (node.isFolder) add(FolderRow(node.id, depth, node)) }
}

fun descendantFolderIds(nodes: List<BookmarkNodeEntity>, id: String): Set<String> =
    descendants(nodes, id).filter { it.isFolder }.mapTo(HashSet()) { it.id }

/** [id] and everything below it; empty for an unknown id. */
fun subtree(nodes: List<BookmarkNodeEntity>, id: String): List<BookmarkNodeEntity> {
    val node = nodes.firstOrNull { it.id == id } ?: return emptyList()
    return listOf(node) + descendants(nodes, id)
}

fun bookmarkCount(nodes: List<BookmarkNodeEntity>, folder: String): Int = descendants(nodes, folder).count { !it.isFolder }

/** The start page's folder: [stored] while it is an existing folder other than the root, otherwise Favorites. */
fun effectiveStartFolder(nodes: List<BookmarkNodeEntity>, stored: String): String =
    if (stored != ROOT && nodes.any { it.id == stored && it.isFolder }) stored else FAVORITES

fun canDelete(id: String): Boolean = id != FAVORITES

/** Whether [id] may go into [newParent]: the root or an existing folder, never Favorites itself, never a folder into its own subtree. */
fun canMoveNode(nodes: List<BookmarkNodeEntity>, id: String, newParent: String): Boolean {
    val node = nodes.firstOrNull { it.id == id } ?: return false
    if (id == FAVORITES || id == newParent) return false
    if (newParent != ROOT && nodes.none { it.id == newParent && it.isFolder }) return false
    return !node.isFolder || newParent !in descendantFolderIds(nodes, id)
}

/** The newest bookmark for the same page as [url] (by [bookmarkUrlKey]), in any folder. */
fun findBookmarkByUrl(nodes: List<BookmarkNodeEntity>, url: String): BookmarkNodeEntity? {
    val key = bookmarkUrlKey(url)
    return nodes.filter { !it.isFolder && it.url != null && bookmarkUrlKey(it.url) == key }.maxByOrNull { it.createdAt }
}

/**
 * The page identity of [url]: scheme and host in lower case, no trailing dot on the host, no default port,
 * an empty path read as "/", the query kept and the fragment dropped. `www.` is kept: another host is another page.
 * A host that is not a strict DNS name (an underscore, non-ASCII letters) is read from the authority.
 * A string that does not parse is its own trimmed key.
 */
fun bookmarkUrlKey(url: String): String {
    val raw = url.trim()
    val uri = try { URI(raw) } catch (_: URISyntaxException) { return raw }
    val scheme = uri.scheme?.lowercase() ?: return raw
    val authority = uri.rawAuthority ?: return raw
    val user = if ('@' in authority) authority.substringBeforeLast('@') + "@" else ""
    val hostPort = authority.substringAfterLast('@')
    val portText = hostPort.substringAfterLast(':', "").takeIf { it.all(Char::isDigit) }
    val host = (if (portText == null) hostPort else hostPort.substringBeforeLast(':')).lowercase().removeSuffix(".")
    val port = portText?.toIntOrNull()?.takeIf { it != defaultPort(scheme) }?.let { ":$it" }.orEmpty()
    val path = uri.rawPath.orEmpty().ifEmpty { "/" }
    val query = uri.rawQuery?.let { "?$it" }.orEmpty()
    return "$scheme://$user$host$port$path$query"
}

private fun defaultPort(scheme: String) = when (scheme) {
    "http" -> 80
    "https" -> 443
    else -> -2
}
