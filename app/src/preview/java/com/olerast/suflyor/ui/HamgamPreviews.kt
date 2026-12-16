package com.olerast.suflyor.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.olerast.suflyor.R
import com.olerast.suflyor.data.ScriptRepository
import com.olerast.suflyor.doc.Paragraph
import com.olerast.suflyor.doc.ScriptDocument
import com.olerast.suflyor.script.ScriptLayout
import com.olerast.suflyor.script.SpeechLang
import com.olerast.suflyor.session.SessionEngine

@Preview(name = "FA light", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "FA dark", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "EN light", locale = "en", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "EN dark", locale = "en", uiMode = Configuration.UI_MODE_NIGHT_YES)
private annotation class HamgamPreview

private val setup = Readiness(false, false, false, false, false)

@Composable
private fun sample() = ScriptDocument(
    stringResource(R.string.sample_title),
    ScriptDocument.FORMAT_SAMPLE,
    stringResource(R.string.sample_script).split("\n\n").map { Paragraph(it.removePrefix("# ")) },
)

@HamgamPreview
@Composable
private fun IntroPreview() {
    SuflyorTheme { IntroScreen(setup, {}, {}, {}) }
}

@HamgamPreview
@Composable
private fun LibraryPreview() {
    SuflyorTheme {
        val doc = sample()
        val lang = SpeechLang.detect(doc)
        val count = ScriptLayout.build(doc, phraseMode = false, lang = lang).spokenWords
        LibraryScreen(
            readiness = setup, query = "", onQueryChange = {}, onOpen = {}, onSettings = {},
            onFixReadiness = {}, onPickFile = {}, onPaste = {}, onWrite = {}, onBackup = {}, onRestore = {},
            scripts = listOf(ScriptRepository.Meta("sample", doc.title, doc.format, count, 0L, lang)),
            currentId = "sample", wpm = 130,
        )
    }
}

@HamgamPreview
@Composable
private fun EditorPreview() {
    SuflyorTheme {
        EditorScreen(
            draft = null, onDraft = {}, onKeepDraft = {}, isNew = false,
            initialTitle = stringResource(R.string.sample_title),
            initialText = stringResource(R.string.sample_script),
            wpm = 130, onCancel = {}, onSave = { _, _ -> },
        )
    }
}

@HamgamPreview
@Composable
private fun PracticePreview() {
    SuflyorTheme(dark = true) {
        val doc = sample()
        val model = ScriptLayout.build(doc, phraseMode = true, lang = SpeechLang.detect(doc))
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            StatusIndicator(SessionEngine.State(mode = SessionEngine.Mode.IN_APP, levelDb = -24f), Modifier.padding(16.dp))
            Prompter(model, nextToken = 3, fontSp = 34, linesAbove = 1f, modifier = Modifier.fillMaxWidth().weight(1f)) {}
        }
    }
}
