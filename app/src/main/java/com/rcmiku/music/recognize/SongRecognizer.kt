package com.rcmiku.music.recognize

import android.Manifest
import android.content.Context
import android.util.Log
import androidx.annotation.RequiresPermission
import com.rcmiku.ncmapi.api.recognize.RecognizeApi
import com.rcmiku.ncmapi.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch

sealed interface RecognizeState {
    /** Recording and matching; [attempt] of [maxAttempts] 3-second clips is being listened to. */
    data class Listening(val attempt: Int, val maxAttempts: Int) : RecognizeState {
        val listenedSeconds: Int get() = (attempt - 1) * SongRecognizer.CLIP_SECONDS
        val maxSeconds: Int get() = maxAttempts * SongRecognizer.CLIP_SECONDS
    }
    /** Matched songs, best match first. */
    data class Found(val songs: List<Song>) : RecognizeState
    data object NotFound : RecognizeState
    data object Failed : RecognizeState
}

/**
 * 听歌识曲: records the microphone in 3-second clips (the length NetEase's fingerprint code is
 * built for) and sends each clip's fingerprint until one matches, up to [MAX_ATTEMPTS] clips
 * (30 seconds).
 * Recording continues while a clip is being matched, so no audio is skipped between tries.
 */
object SongRecognizer {

    const val CLIP_SECONDS = 3
    const val MAX_ATTEMPTS = 10
    private const val TAG = "SongRecognizer"

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun recognize(context: Context): Flow<RecognizeState> = channelFlow {
        send(RecognizeState.Listening(1, MAX_ATTEMPTS))
        var fingerprinter: Fingerprinter? = null
        try {
            val clips = Channel<FloatArray>(Channel.UNLIMITED)
            val recording = launch(Dispatchers.IO) {
                try {
                    AudioRecorder.record(CLIP_SECONDS, MAX_ATTEMPTS) { clips.send(it) }
                    clips.close()
                } catch (e: Throwable) {
                    clips.close(e)
                }
            }
            fingerprinter = Fingerprinter.create(context)
            var attempt = 0
            for (clip in clips) {
                attempt++
                val fingerprint = fingerprinter.generate(clip)
                val ids = RecognizeApi.match(fingerprint, CLIP_SECONDS, attempt).getOrThrow()
                if (ids.isNotEmpty()) {
                    recording.cancel()
                    val songs = RecognizeApi.songDetails(ids).getOrThrow()
                    send(if (songs.isEmpty()) RecognizeState.NotFound else RecognizeState.Found(songs))
                    return@channelFlow
                }
                if (attempt < MAX_ATTEMPTS) send(RecognizeState.Listening(attempt + 1, MAX_ATTEMPTS))
            }
            send(RecognizeState.NotFound)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "recognition failed", e)
            send(RecognizeState.Failed)
        } finally {
            fingerprinter?.close()
        }
    }
}
