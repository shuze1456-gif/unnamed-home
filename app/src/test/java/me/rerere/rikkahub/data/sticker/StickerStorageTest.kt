package me.rerere.rikkahub.data.sticker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StickerStorageTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun aiAccessDefaultsOffAndResistsRevocationAfterListing() {
        val storage = open()
        val sticker = import(storage)
        assertFalse(storage.state.aiAllowed)
        assertThrows(StickerAccessDeniedException::class.java) { storage.listForAi() }
        assertThrows(StickerAccessDeniedException::class.java) { storage.forSend(sticker.id, fromAi = true) }
        assertEquals(sticker, storage.forSend(sticker.id, fromAi = false).second)

        storage.setAiAllowed(true)
        assertEquals(listOf(sticker), storage.listForAi())
        assertArrayEquals(byteArrayOf(1, 2, 3), storage.forSend(sticker.id, fromAi = true).first.readBytes())

        storage.setAiAllowed(false)
        assertThrows(StickerAccessDeniedException::class.java) { storage.listForAi() }
        assertThrows(StickerAccessDeniedException::class.java) { storage.forSend(sticker.id, fromAi = true) }
    }

    @Test
    fun onlyExactLibraryIdsCanBeSent() {
        val storage = open()
        val sticker = import(storage)
        val filename = storage.forSend(sticker.id, fromAi = false).first.name
        storage.setAiAllowed(true)
        for (invalidId in listOf("", "http://example.com/test.png", "../$filename", filename, sticker.name)) {
            assertThrows(StickerNotFoundException::class.java) { storage.forSend(invalidId, fromAi = true) }
            assertNull(storage.imageFile(invalidId))
        }
    }

    @Test
    fun reopensWithSameIdEditedMetadataBytesAndSavedPermission() {
        val path = temp.newFolder()
        val first = open(path)
        val sticker = import(first)
        first.updateSticker(sticker.id, "  新名字  ", listOf(" 开心 ", "开心", "", "庆祝"))
        first.setAiAllowed(true)

        val reopened = open(path)
        assertTrue(reopened.state.aiAllowed)
        val (file, saved) = reopened.forSend(sticker.id, fromAi = true)
        assertEquals(sticker.id, saved.id)
        assertEquals("新名字", saved.name)
        assertEquals(listOf("开心", "庆祝"), saved.tags)
        assertEquals("image/png", saved.mimeType)
        assertEquals(listOf(saved), reopened.listForAi())
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())

        reopened.setAiAllowed(false)
        val later = open(path)
        assertFalse(later.state.aiAllowed)
        assertThrows(StickerAccessDeniedException::class.java) { later.listForAi() }
    }

    @Test
    fun deletingRemovesOnlyTheLibraryCopyAndDisablesBothSendPaths() {
        val original = temp.newFile("original.png").apply { writeBytes(byteArrayOf(7, 8)) }
        val directory = temp.newFolder()
        val storage = open(directory)
        val sticker = storage.importSticker(original.name, original::inputStream) { StickerFormat.Png }
        val copy = storage.forSend(sticker.id, fromAi = false).first
        assertTrue(copy != original)

        storage.setAiAllowed(true)
        storage.deleteSticker(sticker.id)
        assertArrayEquals(byteArrayOf(7, 8), original.readBytes())
        assertFalse(copy.exists())
        assertTrue(storage.listForAi().isEmpty())
        assertThrows(StickerNotFoundException::class.java) { storage.forSend(sticker.id, fromAi = true) }
        assertThrows(StickerNotFoundException::class.java) { storage.forSend(sticker.id, fromAi = false) }
        assertTrue(open(directory).listForAi().isEmpty())
    }

    @Test
    fun invalidOrEmptyImageDoesNotPublishAnEntryOrLeaveAFile() {
        val path = temp.newFolder()
        val storage = open(path)
        assertThrows(IllegalArgumentException::class.java) {
            storage.importSticker("invalid.png", { byteArrayOf(9).inputStream() }) {
                throw IllegalArgumentException("Invalid image")
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            storage.importSticker("empty.png", { byteArrayOf().inputStream() }) { StickerFormat.Png }
        }
        assertTrue(storage.state.stickers.isEmpty())
        assertTrue(path.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun safeImportNameUsesFinalComponentAndEditsAreBounded() {
        val storage = open()
        val sticker = storage.importSticker("some/path/back\\文件 名.webp", { byteArrayOf(1).inputStream() }) {
            StickerFormat.Webp
        }
        assertEquals("文件 名", sticker.name)
        storage.updateSticker(sticker.id, "a".repeat(100), (0..20).map { "Tag-$it" + "b".repeat(40) })
        val edited = storage.state.stickers.single()
        assertEquals(80, edited.name.length)
        assertEquals(12, edited.tags.size)
        assertTrue(edited.tags.all { it.length <= 32 })
    }

    private fun open(path: File = temp.newFolder()) = StickerStorage(path).apply { load() }

    private fun import(storage: StickerStorage) =
        storage.importSticker("source.png", { byteArrayOf(1, 2, 3).inputStream() }) { StickerFormat.Png }
}
