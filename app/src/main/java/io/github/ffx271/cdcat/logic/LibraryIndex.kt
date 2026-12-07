package io.github.ffx271.cdcat.logic

/**
 * In-memory snapshot of the user's saved Spotify albums, used to skip CDs when the
 * same album (any edition) is already in the library.
 */
class LibraryIndex(albums: List<Entry>) {

    data class Entry(val id: String, val name: String, val artists: List<String>)

    private val byId = HashMap<String, Entry>()
    private val byCoreTitle = HashMap<String, MutableList<Entry>>()

    init {
        albums.forEach { add(it) }
    }

    val size: Int get() = byId.size

    fun add(e: Entry) {
        byId[e.id] = e
        byCoreTitle.getOrPut(key(e.name)) { mutableListOf() } += e
    }

    fun containsId(id: String): Boolean = byId.containsKey(id)

    /** A saved album with the same core title (editions stripped) and a matching artist, if any. */
    fun findEdition(title: String, artists: List<String>): Entry? {
        if (artists.isEmpty()) return null
        val list = byCoreTitle[key(title)] ?: return null
        return list.firstOrNull { TextNorm.artistSim(artists, it.artists) >= 0.9 }
    }

    private fun key(title: String) = TextNorm.normalize(TextNorm.coreTitle(title))
}
