package com.example.morgenbriefing.data.storage

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Thread-safe, atomic JSON persistence for lists and single objects.
 * Writes first to a `.tmp` file under a [Mutex] lock before replacing the target file,
 * and backs up corrupted files to `.defekt.json` instead of silently discarding them.
 */
class AtomicJsonStore<T>(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val backupCorruptFile: Boolean = true,
    private val fromJson: (JSONObject) -> T,
    private val toJson: (T) -> JSONObject
) {
    private val writeMutex = Mutex()

    fun loadList(defaultValue: () -> List<T> = { emptyList() }): List<T> {
        if (!file.exists()) return defaultValue()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            List(arr.length()) { index -> fromJson(arr.getJSONObject(index)) }
        } catch (_: Exception) {
            if (backupCorruptFile) {
                val backup = File(file.parentFile, "${file.nameWithoutExtension}.defekt.json")
                if (backup.exists()) backup.delete()
                file.renameTo(backup)
            }
            defaultValue()
        }
    }

    suspend fun saveList(items: List<T>) = withContext(ioDispatcher) {
        writeMutex.withLock {
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            items.forEach { arr.put(toJson(it)) }
            writeAtomically(arr.toString())
        }
    }

    fun loadObject(): T? {
        if (!file.exists()) return null
        return try {
            fromJson(JSONObject(file.readText(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveObject(item: T?) = withContext(ioDispatcher) {
        writeMutex.withLock {
            if (item == null) {
                if (file.exists()) file.delete()
                return@withLock
            }
            file.parentFile?.mkdirs()
            writeAtomically(toJson(item).toString())
        }
    }

    private fun writeAtomically(payload: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(payload, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
