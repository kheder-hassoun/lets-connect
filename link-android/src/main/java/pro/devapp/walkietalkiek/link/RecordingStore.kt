package pro.devapp.walkietalkiek.link

import pro.devapp.walkietalkiek.engine.RecordingFormat
import java.io.File
import java.util.UUID

/** Voice recordings in the app's private folder; the database only keeps their file names. */
class RecordingStore(private val dir: File) {

    /** Writes the frames to a new file and returns its name, or null if it could not be written. */
    fun save(frames: List<ByteArray>): String? = runCatching {
        dir.mkdirs()
        val name = UUID.randomUUID().toString() + ".lcr"
        File(dir, name).outputStream().buffered().use { RecordingFormat.write(it, frames) }
        name
    }.getOrNull()

    fun load(name: String): List<ByteArray>? = runCatching {
        file(name).takeIf { it.isFile }?.inputStream()?.buffered()?.use(RecordingFormat::read)
    }.getOrNull()

    fun delete(names: Collection<String>) = names.forEach { runCatching { file(it).delete() } }

    /** Names come from the database, but never let one point outside the folder. */
    private fun file(name: String) = File(dir, File(name).name)
}
