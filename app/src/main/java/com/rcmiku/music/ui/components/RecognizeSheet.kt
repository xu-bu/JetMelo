package com.rcmiku.music.ui.components

import android.Manifest
import androidx.annotation.RequiresPermission
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rcmiku.music.LocalPlayerController
import com.rcmiku.music.R
import com.rcmiku.music.extensions.addSong
import com.rcmiku.music.recognize.RecognizeState
import com.rcmiku.music.recognize.SongRecognizer
import com.rcmiku.music.ui.icons.Mic

/**
 * 听歌识曲 sheet: listens through the microphone (permission must already be granted) and shows
 * the matched songs; tapping one plays it. The app's own playback is paused while listening and
 * resumed on close unless a recognized song was picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RequiresPermission(Manifest.permission.RECORD_AUDIO)
@Composable
fun RecognizeSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val controller = LocalPlayerController.current.controller
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var run by remember { mutableIntStateOf(0) }
    var state by remember {
        mutableStateOf<RecognizeState>(RecognizeState.Listening(1, SongRecognizer.MAX_ATTEMPTS))
    }
    val picked = remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val wasPlaying = controller?.isPlaying == true
        if (wasPlaying) controller?.pause()
        onDispose { if (wasPlaying && !picked.value) controller?.play() }
    }
    LaunchedEffect(run) {
        SongRecognizer.recognize(context).collect { state = it }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.recognize_title),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(16.dp))
            when (val current = state) {
                is RecognizeState.Listening -> Listening(current)

                is RecognizeState.Found -> LazyColumn(Modifier.fillMaxWidth()) {
                    items(current.songs, key = { it.id }) { song ->
                        SongListItem(
                            song = song,
                            modifier = Modifier.clickable {
                                picked.value = true
                                controller?.addSong(song)
                                onDismiss()
                            }
                        )
                    }
                }

                RecognizeState.NotFound -> Retry(R.string.recognize_not_found) { run++ }

                RecognizeState.Failed -> Retry(R.string.recognize_failed) { run++ }
            }
        }
    }
}

@Composable
private fun Listening(state: RecognizeState.Listening) {
    val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulseScale"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(96.dp)
            .scale(pulse.value)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
    ) {
        Icon(
            imageVector = Mic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(40.dp)
        )
    }
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.recognize_listening, state.listenedSeconds, state.maxSeconds),
        style = MaterialTheme.typography.bodyMedium
    )
    Spacer(Modifier.height(8.dp))
    LinearProgressIndicator(
        progress = { state.listenedSeconds.toFloat() / state.maxSeconds },
        modifier = Modifier.padding(horizontal = 48.dp).fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.recognize_hint),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.secondary
    )
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Retry(messageRes: Int, onRetry: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Text(
            text = stringResource(messageRes),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium
        )
        Button(onClick = onRetry) { Text(stringResource(R.string.recognize_retry)) }
    }
}
