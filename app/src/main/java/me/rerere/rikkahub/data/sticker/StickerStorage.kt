package me.rerere.rikkahub.data.sticker

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID

data class Sticker(val id: String, val name: String, val tags: List<String>, val mimeType: String)

data class StickerLibraryState(val aiAllowed: Boolean = false, val stickers: List<Sticker> = emptyList())

class StickerAccessDeniedException : IllegalStateException("AI sticker access is disabled")

class StickerNotFoundException : NoSuchElementException("Sticker not found")

private const val MAX_STICKERS = 128
private const val MAX_NAME_LENGTH = 80
private const val MAX_TAG_LENGTH = 32
private const val MAX_TAGS = 12
private const val MAX_IMAGE_BYTES = 10L * 1024 * 1024
private const val MAX_LIBRARY_BYTES = 150L * 1024 * 1024

internal enum class StickerFormat(val mime: String, val extension: String) {
    Jpeg("image/jpeg", "jpg"),
    Png("image/png", "png"),
    Webp("image/webp", "webp"),
    Gif("image/gif", "gif"),
}

/** File-only persistence. A single repository instance serializes operations on this namespace. */
internal class StickerStorage(private val directory: File) {
    private val index = File(directory, "index.properties")
    var state = StickerLibraryState()
        private set

    fun load() {
        val properties = Properties()
        if (index.isFile) index.inputStream().buffered().use(properties::load)
        val ids = properties.getProperty("ids", "").split(',').filter(::isStickerId).distinct().take(MAX_STICKERS)
        val stickers = ids.mapNotNull { id ->
            val format = StickerFormat.entries.find { it.mime == properties.getProperty("$id.mime") }
                ?: return@mapNotNull null
            val name = properties.getProperty("$id.name")
                ?.let { clean(it, MAX_NAME_LENGTH) }?.takeIf(String::isNotEmpty)
                ?: return@mapNotNull null
            val tagCount = properties.getProperty("$id.tags")?.toIntOrNull()?.coerceIn(0, MAX_TAGS) ?: 0
            val tags = (0 until tagCount).mapNotNull { properties.getProperty("$id.tag.$it") }
            Sticker(id, name, cleanTags(tags), format.mime).takeIf { imageFile(it)?.isFile == true }
        }
        state = StickerLibraryState(properties.getProperty("aiAllowed") == "true", stickers)
        val activeFiles = stickers.mapNotNull { imageFile(it)?.name }.toSet()
        directory.listFiles()?.forEach { file ->
            if (
                file.name.startsWith(".sticker-temp-") ||
                (file.name !in activeFiles && isStickerImageName(file.name))
            ) {
                file.delete()
            }
        }
    }

    fun setAiAllowed(allowed: Boolean) {
        if (allowed != state.aiAllowed) persist(state.copy(aiAllowed = allowed))
    }

    fun listForAi(): List<Sticker> {
        requireAiAllowed()
        return state.stickers.filter { imageFile(it)?.isFile == true }
    }

    fun imageFile(id: String): File? =
        state.stickers.find { it.id == id }?.let(::imageFile)?.takeIf(File::isFile)

    fun forSend(id: String, fromAi: Boolean): Pair<File, Sticker> {
        if (fromAi) requireAiAllowed()
        val sticker = state.stickers.find { it.id == id } ?: throw StickerNotFoundException()
        val file = imageFile(sticker)?.takeIf(File::isFile) ?: throw StickerNotFoundException()
        return file to sticker
    }

    fun importSticker(
        displayName: String?,
        open: () -> InputStream,
        validate: (File) -> StickerFormat,
    ): Sticker {
        require(state.stickers.size < MAX_STICKERS) { "Sticker library is full" }
        val existingBytes = state.stickers.sumOf { imageFile(it)?.length() ?: 0 }
        val name = displayName.orEmpty().substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
        ensureDirectory()
        val temp = File.createTempFile(".sticker-temp-", ".image", directory)
        try {
            open().buffered().use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var bytes = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        bytes += read
                        require(bytes <= MAX_IMAGE_BYTES && existingBytes + bytes <= MAX_LIBRARY_BYTES) {
                            "Sticker exceeds the size limit"
                        }
                        output.write(buffer, 0, read)
                    }
                    require(bytes > 0) { "Sticker is empty" }
                    output.fd.sync()
                }
            }
            val format = validate(temp)
            val sticker = Sticker(
                UUID.randomUUID().toString(),
                clean(name, MAX_NAME_LENGTH).ifBlank { "Sticker" },
                emptyList(),
                format.mime,
            )
            val file = checkNotNull(imageFile(sticker))
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
            try {
                persist(state.copy(stickers = listOf(sticker) + state.stickers))
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            return sticker
        } finally {
            temp.delete()
        }
    }

    fun updateSticker(id: String, name: String, tags: List<String>) {
        val sticker = state.stickers.find { it.id == id } ?: throw StickerNotFoundException()
        val sanitized = clean(name, MAX_NAME_LENGTH)
        require(sanitized.isNotEmpty()) { "Sticker name must not be blank" }
        val updated = sticker.copy(name = sanitized, tags = cleanTags(tags))
        if (updated != sticker) {
            persist(state.copy(stickers = state.stickers.map { if (it.id == id) updated else it }))
        }
    }

    fun deleteSticker(id: String) {
        val sticker = state.stickers.find { it.id == id } ?: throw StickerNotFoundException()
        // Publish deletion first: even if the process stops now, the ID cannot be sent.
        persist(state.copy(stickers = state.stickers.filterNot { it.id == id }))
        imageFile(sticker)?.delete()
    }

    private fun requireAiAllowed() {
        if (!state.aiAllowed) throw StickerAccessDeniedException()
    }

    private fun imageFile(sticker: Sticker): File? {
        if (!isStickerId(sticker.id)) return null
        val format = StickerFormat.entries.find { it.mime == sticker.mimeType } ?: return null
        return File(directory, "${sticker.id}.${format.extension}")
    }

    private fun isStickerImageName(fileName: String): Boolean =
        isStickerId(fileName.substringBeforeLast('.')) &&
            StickerFormat.entries.any { it.extension == fileName.substringAfterLast('.') }

    private fun ensureDirectory() {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Could not create sticker storage")
        }
    }

    private fun persist(next: StickerLibraryState) {
        ensureDirectory()
        val properties = Properties().apply {
            setProperty("version", "1")
            setProperty("aiAllowed", next.aiAllowed.toString())
            setProperty("ids", next.stickers.joinToString(",") { it.id })
            for (sticker in next.stickers) {
                val id = sticker.id
                setProperty("$id.name", sticker.name)
                setProperty("$id.mime", sticker.mimeType)
                setProperty("$id.tags", sticker.tags.size.toString())
                sticker.tags.forEachIndexed { index, tag -> setProperty("$id.tag.$index", tag) }
            }
        }
        val temp = File.createTempFile(".sticker-temp-", ".properties", directory)
        try {
            FileOutputStream(temp).use { output ->
                properties.store(output, null)
                output.fd.sync()
            }
            Files.move(temp.toPath(), index.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            state = next
        } finally {
            temp.delete()
        }
    }
}

private val stickerIdPattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

private fun isStickerId(id: String): Boolean = stickerIdPattern.matches(id)

private fun clean(value: String, maxLength: Int): String =
    value.filterNot(Char::isISOControl).trim().take(maxLength).trim()

private fun cleanTags(tags: List<String>): List<String> =
    tags.asSequence().map { clean(it, MAX_TAG_LENGTH) }.filter(String::isNotEmpty).distinct().take(MAX_TAGS).toList()
