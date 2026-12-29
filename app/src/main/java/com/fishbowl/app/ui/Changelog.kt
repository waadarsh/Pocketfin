package com.fishbowl.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/** One published version as the changelog shows it. */
data class ChangelogEntry(val version: String, val date: String, val build: Int, val lines: List<String>)

/** "What's new" for the installed version, then every older version folded under "Earlier versions". */
@Composable
internal fun Changelog(current: ChangelogEntry?, earlier: List<ChangelogEntry>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        if (current != null) {
            val shape = MaterialTheme.shapes.large
            Fold(
                "What's new in ${current.version}",
                "Build ${current.build}",
                Modifier.clip(shape).border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), shape),
                inset = true,
            ) { Lines(current.lines) }
        }
        if (earlier.isNotEmpty()) {
            Fold("Earlier versions", if (earlier.size == 1) "1 release" else "${earlier.size} releases") {
                earlier.forEach { entry ->
                    key(entry.version) {
                        Fold(entry.version, listOf(entry.date, "build ${entry.build}").filter { it.isNotEmpty() }
                            .joinToString(" \u00b7 ")) { Lines(entry.lines) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Fold(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    inset: Boolean = false,
    content: @Composable () -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth()
            .clickable(onClickLabel = if (open) "Hide" else "Show") { open = !open }
            .padding(horizontal = if (inset) Dimens.m else Dimens.xs, vertical = Dimens.s)
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(Dimens.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        if (open) content()
    }
}

@Composable
private fun Lines(lines: List<String>) {
    if (lines.isEmpty()) Text("No release notes.", style = MaterialTheme.typography.bodyMedium)
    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
}
