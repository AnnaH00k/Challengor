package tech.hookin.challengor.ui.utils

/**
 * The groups matching what was typed into a search, ignoring case and surrounding spaces: a group whose
 * name matches keeps all its items, any other group keeps only its items whose name matches, and groups
 * left without items are dropped. An empty search keeps everything.
 *
 * [groupName] and [items] read a group, [itemName] an item, and [withItems] makes a group with fewer items.
 */
fun <G, T> List<G>.searchGroups(
    query: String,
    groupName: (G) -> String,
    items: (G) -> List<T>,
    itemName: (T) -> String,
    withItems: (G, List<T>) -> G,
): List<G> {
    val text = query.trim()
    if (text.isEmpty()) return this
    return mapNotNull { group ->
        if (groupName(group).contains(text, ignoreCase = true)) return@mapNotNull group
        val found = items(group).filter { itemName(it).contains(text, ignoreCase = true) }
        if (found.isEmpty()) null else withItems(group, found)
    }
}
