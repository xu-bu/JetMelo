package com.rcmiku.music.utils

import android.content.Context
import com.rcmiku.ncmapi.model.DailySongsResponse
import com.rcmiku.ncmapi.utils.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

/**
 * The last daily recommendation list, saved on disk so a cold start can show it without waiting
 * for the network. The list belongs to one account, so a copy saved for another user is ignored.
 */
object DailySongsCache {

    private const val FILE_NAME = "daily_songs.json"

    @Serializable
    private data class Entry(
        val userId: Long,
        /** When the list was downloaded, in epoch milliseconds. */
        val loadedAt: Long,
        val response: DailySongsResponse,
    )

    class Cached(val response: DailySongsResponse, val loadedAt: Long)

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    suspend fun load(context: Context, userId: Long): Cached? = withContext(Dispatchers.IO) {
        if (userId <= 0L) return@withContext null
        runCatching {
            json.decodeFromString<Entry>(file(context).readText())
        }.getOrNull()
            ?.takeIf { it.userId == userId }
            ?.let { Cached(it.response, it.loadedAt) }
    }

    suspend fun save(context: Context, userId: Long, response: DailySongsResponse, loadedAt: Long) {
        if (userId <= 0L) return
        withContext(Dispatchers.IO) {
            runCatching {
                file(context).writeText(json.encodeToString(Entry(userId, loadedAt, response)))
            }
        }
    }
}
