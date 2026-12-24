package net.prototux.aare.media

/** A track in a framework media session's queue, with the session's own queue id. */
internal data class QueueTrack(val id: Long, val title: String, val subtitle: String)

/**
 * The part of a queue to show around its current track, with the session's queue ids preserved.
 *
 * Some legacy apps publish a queue but leave the active queue item unknown (-1) while updating
 * only their metadata (NetEase Cloud Music does). Media3 then guesses the current track from the
 * queue and puts it at queue index 0, where it can differ from the track in the metadata. Here
 * such a queue is anchored by matching the metadata title (then artist) against the queue items
 * instead; when no unique match exists the queue starts at the first track and nothing is marked
 * current, which is still stable and lets every entry be selected by queue id.
 */
internal fun queueAround(
    items: List<QueueTrack>,
    activeId: Long,
    title: String?,
    artist: String?,
    max: Int = 200,
    before: Int = 20,
): List<QueueEntry> {
    if (items.size < 2) return emptyList()
    val active = items.indexOfFirst { it.id == activeId }.takeIf { it >= 0 }
        ?: matchingTrack(items, title, artist)
    val start = if (active != null) (active - before).coerceAtLeast(0) else 0
    val end = (start + max).coerceAtMost(items.size)
    return (start until end).map { i ->
        val item = items[i]
        QueueEntry(id = item.id, title = item.title, subtitle = item.subtitle, current = i == active)
    }
}

/** The queue index whose title matches, using the artist only to break ties. Null when unknown. */
private fun matchingTrack(items: List<QueueTrack>, title: String?, artist: String?): Int? {
    val wantedTitle = normalized(title) ?: return null
    val byTitle = items.withIndex().filter { normalized(it.value.title) == wantedTitle }
    if (byTitle.size == 1) return byTitle.single().index
    val wantedArtist = normalized(artist) ?: return null
    return byTitle.filter { normalized(it.value.subtitle) == wantedArtist }.singleOrNull()?.index
}

private fun normalized(text: String?): String? =
    text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
