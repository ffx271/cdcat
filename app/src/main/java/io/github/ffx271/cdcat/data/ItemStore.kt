package io.github.ffx271.cdcat.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * All scanned items, persisted as one JSON file. A few hundred CDs is tiny, so a whole-file
 * rewrite on each change is simpler and safer than a database.
 */
class ItemStore(private val file: File) {

    @Serializable
    private data class Snapshot(val version: Int = 1, val items: List<Item> = emptyList())

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val mutex = Mutex()
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    sealed interface AddResult {
        data class Added(val item: Item) : AddResult
        data class Duplicate(val item: Item) : AddResult
    }

    fun get(barcode: String): Item? = _items.value.firstOrNull { it.barcode == barcode }

    suspend fun add(barcode: String): AddResult = mutex.withLock {
        val existing = _items.value.firstOrNull { it.barcode == barcode }
        if (existing != null) return@withLock AddResult.Duplicate(existing)
        val item = Item(barcode = barcode, scannedAt = System.currentTimeMillis())
        commit(_items.value + item)
        AddResult.Added(item)
    }

    /** Adds a photographed record (no barcode yet). */
    suspend fun addPhotoItem(id: String, photos: List<String>): Item = mutex.withLock {
        val item = Item(barcode = id, scannedAt = System.currentTimeMillis(), source = Source.PHOTO, photos = photos)
        commit(_items.value + item)
        item
    }

    /** Applies [transform] to the item if it exists; returns the updated item. */
    suspend fun update(barcode: String, transform: (Item) -> Item): Item? = mutex.withLock {
        var updated: Item? = null
        val list = _items.value.map {
            if (it.barcode == barcode) transform(it).copy(updatedAt = System.currentTimeMillis()).also { u -> updated = u } else it
        }
        if (updated != null) commit(list)
        updated
    }

    suspend fun delete(barcode: String) = mutex.withLock {
        commit(_items.value.filterNot { it.barcode == barcode })
    }

    private suspend fun commit(list: List<Item>) {
        _items.value = list
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(Snapshot.serializer(), Snapshot(items = list)))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    private fun load(): List<Item> {
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString(Snapshot.serializer(), file.readText()).items
        } catch (e: Exception) {
            // Keep the unreadable file for inspection rather than overwriting it.
            file.copyTo(File(file.parentFile, file.name + ".corrupt-${System.currentTimeMillis()}"), overwrite = true)
            emptyList()
        }
    }
}
