package com.example.morgenbriefing

import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicJsonStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `saves and loads list atomically without leftover tmp file`() = runBlocking {
        val target = File(tempFolder.root, "items.json")
        val store = AtomicJsonStore(
            file = target,
            fromJson = { Artikel(it.getLong("id"), it.getString("name"), ArtikelStatus.valueOf(it.getString("status"))) },
            toJson = { JSONObject().put("id", it.id).put("name", it.name).put("status", it.status.name) }
        )

        val items = listOf(
            Artikel(1L, "Hafermilch", ArtikelStatus.AKTIV),
            Artikel(2L, "Kaffee", ArtikelStatus.ERLEDIGT)
        )
        store.saveList(items)

        assertTrue(target.exists())
        assertTrue(!File(tempFolder.root, "items.json.tmp").exists())
        assertEquals(items, store.loadList())
    }

    @Test
    fun `backs up corrupted file and returns default list`() {
        val target = File(tempFolder.root, "broken.json")
        target.writeText("{not valid json")

        val store = AtomicJsonStore(
            file = target,
            backupCorruptFile = true,
            fromJson = { Artikel(it.getLong("id"), it.getString("name"), ArtikelStatus.AKTIV) },
            toJson = { JSONObject() }
        )

        val loaded = store.loadList { listOf(Artikel(99L, "Fallback", ArtikelStatus.AKTIV)) }
        assertEquals(1, loaded.size)
        assertEquals("Fallback", loaded.first().name)
        assertTrue(File(tempFolder.root, "broken.defekt.json").exists())
    }
}
