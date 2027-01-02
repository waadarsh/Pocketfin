@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

data class TrackRow(val language: String, val detail: String, val canRemove: Boolean)

data class FoundRow(val name: String, val detail: String)

class SubtitlesUi {
    var title by mutableStateOf("")
    /** Null while the item is being read. */
    var tracks by mutableStateOf<List<TrackRow>?>(null)
    var languageCode by mutableStateOf("")
    var language by mutableStateOf("")
    var canSearch by mutableStateOf(false)
    /** Null until a search has answered. */
    var found by mutableStateOf<List<FoundRow>?>(null)
    /** What the owner can do when there is nothing to show. */
    var advice by mutableStateOf("")
    var busy by mutableStateOf(false)
    var problem by mutableStateOf("")
}

interface SubtitlesActions {
    fun reload()
    fun language()
    fun search()
    fun download(index: Int)
    fun remove(index: Int)
    fun close()
}

/** One film's or episode's subtitles: what it has, and a search for more. */
object SubtitlesViews {
    @JvmStatic
    fun show(context: Context, ui: SubtitlesUi, actions: SubtitlesActions): ComponentDialog =
        fullScreen(context, actions::close) { SubtitlesScreen(ui, actions) }
}

@Composable
private fun SubtitlesScreen(ui: SubtitlesUi, actions: SubtitlesActions) {
    Column(Modifier.fillMaxSize().padding(top = Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        PageTitle("Subtitles", onBack = actions::close)
        if (ui.busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        if (ui.problem.isNotEmpty()) Problem(ui.problem)
        LazyColumn(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(Dimens.hair),
            contentPadding = PaddingValues(bottom = Dimens.xl),
        ) {
            item { Muted(ui.title) }
            val tracks = ui.tracks
            if (tracks != null) {
                if (tracks.isEmpty()) {
                    item { Muted("No subtitles yet.") }
                }
                itemsIndexed(tracks) { index, track ->
                    SettingRow(
                        track.language,
                        track.detail,
                        trailing = if (track.canRemove) {
                            {
                                TextButton(
                                    { actions.remove(index) },
                                    shapes = ButtonDefaults.shapes(),
                                    enabled = !ui.busy,
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                ) { Text("Remove") }
                            }
                        } else {
                            null
                        },
                        shape = groupShape(index, tracks.size),
                    )
                }
                if (tracks.any { !it.canRemove }) {
                    item { Muted("Subtitles inside the video file cannot be removed.") }
                }
            }
            item {
                Column(
                    Modifier.padding(vertical = Dimens.s),
                    verticalArrangement = Arrangement.spacedBy(Dimens.s),
                ) {
                    SectionTitle("Find more")
                    SettingRow("Language", ui.language, onClick = actions::language)
                    Button(
                        actions::search,
                        shapes = ButtonDefaults.shapes(),
                        Modifier.pageButton(),
                        enabled = !ui.busy && ui.canSearch,
                    ) { Text("Search") }
                    if (ui.advice.isNotEmpty()) SectionCard { Text(ui.advice) }
                    if (ui.problem.isNotEmpty() && tracks == null) {
                        Button(actions::reload, shapes = ButtonDefaults.shapes(), Modifier.pageButton()) { Text("Reload") }
                    } else {
                        TextButton(actions::reload, shapes = ButtonDefaults.shapes(), enabled = !ui.busy) { Text("Reload") }
                    }
                }
            }
            val found = ui.found ?: return@LazyColumn
            itemsIndexed(found) { index, result ->
                SettingRow(
                    result.name,
                    result.detail,
                    onClick = { if (!ui.busy) actions.download(index) },
                    shape = groupShape(index, found.size),
                )
            }
        }
    }
}
