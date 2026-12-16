package com.olerast.suflyor.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.olerast.suflyor.R

@Composable
internal fun IntroScreen(
    readiness: Readiness,
    onMic: () -> Unit,
    onAccessibility: () -> Unit,
    onFinish: () -> Unit,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) { step-- }
    val askMic = step == 1 && !readiness.mic
    val (icon, title, body) = when (step) {
        0 -> Triple(R.drawable.ic_file, R.string.intro_title, R.string.intro_body)
        1 -> Triple(R.drawable.ic_mic, R.string.intro_mic_title, R.string.intro_mic_body)
        else -> Triple(R.drawable.ic_layers, R.string.intro_camera_title, R.string.intro_camera_body)
    }
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.intro_step, step + 1), style = MaterialTheme.typography.labelMedium, color = Palette.TextSecondary)
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { i ->
                Spacer(Modifier.weight(1f).height(4.dp).background(if (i <= step) Palette.Accent else Palette.Outline))
            }
        }
        Spacer(Modifier.height(64.dp))
        Box(Modifier.size(64.dp).background(Palette.AccentSoft, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
            Ic(icon, null, tint = Palette.Accent, size = 32.dp)
        }
        Text(stringResource(title), Modifier.padding(top = 24.dp), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(body), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge, color = Palette.TextSecondary)
        Spacer(Modifier.height(48.dp))
        ActionButton(
            stringResource(when {
                askMic -> R.string.intro_mic_action
                step == 2 -> R.string.intro_library
                else -> R.string.intro_next
            }),
            if (askMic) R.drawable.ic_mic else R.drawable.ic_chevron,
            primary = true,
        ) {
            if (step == 2) onFinish() else {
                step++
                if (askMic) onMic()
            }
        }
        if (askMic || (step == 2 && !readiness.a11yEnabled)) {
            TextButton(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                onClick = {
                    if (askMic) step++ else {
                        onFinish()
                        onAccessibility()
                    }
                },
            ) {
                Text(stringResource(if (askMic) R.string.intro_later else R.string.intro_accessibility))
            }
        }
    }
}
