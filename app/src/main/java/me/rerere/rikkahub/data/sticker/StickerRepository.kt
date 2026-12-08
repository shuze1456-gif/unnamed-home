package me.rerere.rikkahub.data.sticker

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class StickerRepository(context: Context) {
    private val appContext = context.applicationContext
    private val storage = StickerStorage(File(appContext.noBackupFilesDir, "sticker-library-v1"))
    private val mutex = Mutex()
    private var loaded = false
    private val mutableState = MutableStateFlow(StickerLibraryState())
    val state = mutableState.asStateFlow()

    suspend fun refresh() = access { Unit }

    suspend fun setAiAllowed(allowed: Boolean) = access { storage.setAiAllowed(allowed) }

    suspend fun importSticker(uri: Uri): Sticker = access {
        // Only document-provider grants are accepted, never web URLs or filesystem paths.
        require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "Choose an image through the system picker" }
        val resolver = appContext.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        storage.importSticker(
            displayName = name,
            open = { resolver.openInputStream(uri) ?: throw IOException("Could not open selected image") },
            validate = ::validateImage,
        )
    }

    suspend fun updateSticker(id: String, name: String, tags: List<String>) = access {
        storage.updateSticker(id, name, tags)
    }

    suspend fun deleteSticker(id: String) = access { storage.deleteSticker(id) }

    suspend fun imageFile(id: String): File? = access { storage.imageFile(id) }

    suspend fun listForAi(): List<Sticker> = access { storage.listForAi() }

    /** The callback promptly copies the image while permission and existence are held stable. */
    suspend fun <T> withStickerForSend(
        id: String,
        fromAi: Boolean,
        send: suspend (File, Sticker) -> T,
    ): T = access {
        val (file, sticker) = storage.forSend(id, fromAi)
        send(file, sticker)
    }

    private suspend fun <T> access(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                storage.load()
                loaded = true
            }
            try {
                block()
            } finally {
                mutableState.value = storage.state
            }
        }
    }

    private fun validateImage(file: File): StickerFormat {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        val format = StickerFormat.entries.find { it.mime == options.outMimeType }
        require(
            format != null &&
                options.outWidth in 1..4096 &&
                options.outHeight in 1..4096 &&
                options.outWidth.toLong() * options.outHeight <= 12_000_000,
        ) { "Unsupported or oversized sticker image" }
        val sample = BitmapFactory.Options().apply {
            inSampleSize = when (maxOf(options.outWidth, options.outHeight)) {
                in 2049..4096 -> 4
                in 1025..2048 -> 2
                else -> 1
            }
        }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, sample)
        requireNotNull(bitmap) { "Selected sticker is not decodable" }.recycle()
        return format
    }
}
