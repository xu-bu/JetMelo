package com.rcmiku.ncmapi.api.recognize

import com.rcmiku.ncmapi.api.apiGet
import com.rcmiku.ncmapi.api.requestNeteasePlainGet
import com.rcmiku.ncmapi.model.Song
import com.rcmiku.ncmapi.utils.json
import kotlinx.serialization.Serializable

/** Song recognition (听歌识曲): match an audio fingerprint against NetEase's catalog. */
object RecognizeApi {

    @Serializable
    data class MatchResponse(val code: Int = 0, val data: MatchData? = null)

    @Serializable
    data class MatchData(val result: List<MatchResult>? = null, val noMatchReason: Int? = null)

    @Serializable
    data class MatchResult(val song: MatchSong? = null, val startTime: Long = 0)

    @Serializable
    data class MatchSong(val id: Long = 0, val name: String = "")

    @Serializable
    data class SongDetailResponse(val songs: List<Song> = emptyList())

    /**
     * Sends one fingerprint of [durationSeconds] of audio. [attempt] counts the queries of one
     * listening session, starting at 1, as the official client does with its "times" field.
     * Returns the matched song ids, best match first; empty when nothing matched.
     */
    suspend fun match(fingerprint: String, durationSeconds: Int, attempt: Int): Result<List<Long>> =
        runCatching {
            val body = requestNeteasePlainGet(
                "/api/music/audio/match",
                mapOf(
                    "sessionId" to "0123456789abcdef",
                    "algorithmCode" to "shazam_v2",
                    "duration" to durationSeconds,
                    "rawdata" to fingerprint,
                    "times" to attempt,
                    "decrypt" to 1,
                )
            )
            json.decodeFromString<MatchResponse>(body).data?.result.orEmpty()
                .mapNotNull { it.song?.id?.takeIf { id -> id > 0 } }
                .distinct()
        }

    /** Full song records (artists, album, cover) for playing the matched songs. */
    suspend fun songDetails(ids: List<Long>): Result<List<Song>> =
        apiGet<SongDetailResponse>("/song/detail", mapOf("ids" to ids.joinToString(",")))
            .map { response -> ids.mapNotNull { id -> response.songs.firstOrNull { it.id == id } } }
}
