package com.rcmiku.music.recognize

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Records the microphone as mono PCM at the 8 kHz the fingerprint code expects. */
object AudioRecorder {

    const val SAMPLE_RATE = 8000

    /**
     * Records [chunkCount] back-to-back chunks of [chunkSeconds] each, handing every finished chunk
     * to [onChunk] as floats in -1..1 while recording goes on. Stops early when cancelled.
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    suspend fun record(chunkSeconds: Int, chunkCount: Int, onChunk: suspend (FloatArray) -> Unit) {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBuffer > 0) { "8 kHz recording is not supported on this device" }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, SAMPLE_RATE * 2)
        )
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone is not available" }
            recorder.startRecording()
            val chunkSize = SAMPLE_RATE * chunkSeconds
            repeat(chunkCount) {
                val samples = ShortArray(chunkSize)
                var offset = 0
                while (offset < chunkSize) {
                    currentCoroutineContext().ensureActive()
                    val read = recorder.read(samples, offset, chunkSize - offset)
                    check(read >= 0) { "Microphone read failed: $read" }
                    offset += read
                }
                onChunk(FloatArray(chunkSize) { samples[it] / 32768f })
            }
        } finally {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
            recorder.release()
        }
    }
}
