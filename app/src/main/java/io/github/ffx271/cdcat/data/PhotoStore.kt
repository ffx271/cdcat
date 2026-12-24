package io.github.ffx271.cdcat.data

import java.io.File
import java.util.UUID

/** Photos of record sleeves, kept in the app's private storage only until the record is handled. */
class PhotoStore(filesDir: File) {
    private val dir = File(filesDir, "photos").apply { mkdirs() }

    /** A new, empty file for a photo of the given record. */
    fun newPhotoFile(itemId: String, side: String): File = File(dir, "$itemId-$side-${UUID.randomUUID().toString().take(8)}.jpg")

    fun newItemId(): String = "photo-" + UUID.randomUUID().toString()

    fun delete(paths: List<String>) {
        paths.forEach { runCatching { File(it).delete() } }
    }

    /** Removes photo files that no item refers to any more (e.g. after an interrupted capture). */
    fun cleanUp(inUse: Set<String>) {
        dir.listFiles()?.forEach { f -> if (f.absolutePath !in inUse) f.delete() }
    }
}
