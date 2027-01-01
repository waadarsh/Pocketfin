package com.fishbowl.app.ui

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** One library's language, country and sources. */
object SourcesViews {
    @JvmStatic
    fun show(context: Context, library: String, ui: SourcesUi, actions: SourcesActions): ComponentDialog =
        fullScreen(context, actions::close) { SourcesScreen(library, ui, actions) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SourcesScreen(library: String, ui: SourcesUi, actions: SourcesActions) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        PageTitle(library, onBack = actions::close)
        if (ui.loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        if (ui.problem.isNotEmpty()) Text(ui.problem, color = MaterialTheme.colorScheme.error)
        if (ui.loading || ui.problem.isNotEmpty()) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Dimens.s),
        ) {
            Group {
                SettingRow("Details language", ui.language, onClick = actions::language)
                SettingRow("Details country", ui.country, onClick = actions::country)
            }
            Muted("Sources are asked from the top down. Refresh an item to apply a change to it.")
            ui.groups.forEachIndexed { index, group -> Sources(index, group, actions) }
        }
        Button(actions::save, Modifier.fillMaxWidth().padding(bottom = Dimens.m).heightIn(min = Dimens.button)) {
            Text("Save")
        }
    }
}

@Composable
private fun Sources(group: Int, list: SourceGroup, actions: SourcesActions) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Text(
            list.title,
            Modifier.padding(start = Dimens.xs, top = Dimens.s),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Group {
            list.sources.forEachIndexed { index, source ->
                SettingRow(
                    source.name,
                    null,
                    leading = { Switch(source.on, { actions.turn(group, index, it) }) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ actions.move(group, index, -1) }, enabled = index > 0) {
                                Icon(Icons.Filled.KeyboardArrowUp, "Move ${source.name} up", Modifier.size(Dimens.icon))
                            }
                            IconButton({ actions.move(group, index, 1) }, enabled = index < list.sources.lastIndex) {
                                Icon(Icons.Filled.KeyboardArrowDown, "Move ${source.name} down", Modifier.size(Dimens.icon))
                            }
                        }
                    },
                )
            }
        }
    }
}
