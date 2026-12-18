package com.rcmiku.music.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.pavi2410.appupdater.ReleaseInfo
import com.rcmiku.music.R
import com.rcmiku.music.update.findNewerRelease
import com.rcmiku.music.update.isDebuggableBuild
import com.rcmiku.music.update.pageUrl

/** Checks GitHub releases once per launch and offers to open the newest release's page. */
@Composable
fun UpdateDialog() {
    val context = LocalContext.current.applicationContext
    val uriHandler = LocalUriHandler.current
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    var dismissed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!context.isDebuggableBuild()) release = findNewerRelease(context)
    }

    val current = release
    if (dismissed || current == null) return
    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text(stringResource(R.string.update_available)) },
        text = {
            Column {
                Text(current.tagName)
                current.changelog.takeIf { it.isNotBlank() }?.let { Text(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                dismissed = true
                uriHandler.openUri(current.pageUrl())
            }) { Text(stringResource(R.string.update_now)) }
        },
        dismissButton = {
            TextButton(onClick = { dismissed = true }) {
                Text(stringResource(R.string.update_later))
            }
        }
    )
}
