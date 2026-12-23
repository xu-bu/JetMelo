package com.rcmiku.music.utils

import android.content.Context
import com.rcmiku.music.constants.userIdKye
import com.rcmiku.ncmapi.model.PlaylistDetailResponse
import com.rcmiku.ncmapi.utils.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

/**
 * The "liked music" playlist (its id and last loaded song list), saved on disk so the page opens
 * without a network connection. A copy saved for another account is ignored.
 */
object FavoritePlaylistCache {

    private const val FILE_NAME = "favorite_playlist.json"

    /** One read or write at a time, so a save cannot overwrite a newer list with an older one. */
    private val lock = Mutex()

    @Serializable
    private data class Entry(
        val userId: Long,
        val playlistId: Long,
        val detail: PlaylistDetailResponse? = null,
    )

    class Cached(val playlistId: Long, val detail: PlaylistDetailResponse?)

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private suspend fun userId(context: Context): Long =
        context.dataStore.data.first()[userIdKye] ?: 0L

    private suspend fun read(context: Context, userId: Long): Entry? = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<Entry>(file(context).readText()) }.getOrNull()
            ?.takeIf { it.userId == userId }
    }

    suspend fun load(context: Context): Cached? {
        val userId = userId(context).takeIf { it > 0L } ?: return null
        return lock.withLock { read(context, userId) }?.let { Cached(it.playlistId, it.detail) }
    }

    /** Saves the playlist id, and the song list when given (otherwise the saved list is kept). */
    suspend fun save(context: Context, playlistId: Long, detail: PlaylistDetailResponse? = null) {
        val userId = userId(context).takeIf { it > 0L } ?: return
        lock.withLock {
            val keptDetail = detail
                ?: read(context, userId)?.takeIf { it.playlistId == playlistId }?.detail
            withContext(Dispatchers.IO) {
                runCatching {
                    file(context).writeText(json.encodeToString(Entry(userId, playlistId, keptDetail)))
                }
            }
        }
    }
}
