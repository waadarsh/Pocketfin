package com.fishbowl.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.fishbowl.app.R
import io.github.waadarsh.expressivecharts.skeleton

/** The server's name and metadata settings, the keys other programs use, and its plugins. */
@Composable
internal fun ServerPage(ui: AdminUi, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        General(ui.server, actions)
        ApiKeys(ui.apiKeys, actions)
        Plugins(ui.plugins, actions)
        ServerExtrasLinks()
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = Dimens.xs, top = Dimens.s),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Waiting(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(Dimens.skeletonRow).skeleton(true, MaterialTheme.shapes.extraLarge))
}

@Composable
private fun General(server: ServerInfoRow?, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SectionTitle("General")
        if (server == null) {
            Waiting()
            return@Column
        }
        Group {
            SettingRow("Server name", server.name, onClick = actions::renameServer)
            SettingRow("Details language", server.language, onClick = actions::metadataLanguage)
            SettingRow("Details country", server.country, onClick = actions::metadataCountry)
            SettingRow(
                "Quick Connect",
                "Sign in a TV with the code it shows",
                trailing = { Switch(checked = server.quickConnect, onCheckedChange = actions::setQuickConnect) },
            )
            SettingRow(
                "Web client",
                "Off: no web pages, and some Jellyfin apps stop working. Applies when the server restarts.",
                trailing = { Switch(checked = server.webClient, onCheckedChange = actions::setWebClient) },
            )
        }
    }
}

@Composable
private fun ApiKeys(keys: List<ApiKeyRow>?, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SectionTitle("API keys")
        if (keys == null) {
            Waiting()
            return@Column
        }
        if (keys.isNotEmpty()) {
            Group {
                keys.forEach { key ->
                    SettingRow(
                        key.app,
                        if (key.own) "Used by these screens" else "Made ${key.created}",
                        trailing = { if (!key.own) KeyButtons(key.token, actions) },
                    )
                }
            }
        }
        FilledTonalButton(onClick = actions::newApiKey, Modifier.fillMaxWidth()) { Text("New API key") }
    }
}

@Composable
private fun KeyButtons(token: String, actions: AdminActions, modifier: Modifier = Modifier) {
    Row(modifier) {
        IconButton(onClick = { actions.copyApiKey(token) }) {
            Icon(painterResource(R.drawable.ic_copy), "Copy key", Modifier.size(Dimens.icon))
        }
        IconButton(onClick = { actions.revokeApiKey(token) }) {
            Icon(painterResource(R.drawable.ic_close), "Revoke key", Modifier.size(Dimens.icon))
        }
    }
}

@Composable
private fun Plugins(plugins: List<PluginRow>?, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        SectionTitle("Plugins")
        if (plugins == null) {
            Waiting()
            return@Column
        }
        Group {
            if (plugins.isEmpty()) SettingRow("No plugins are installed", null)
            plugins.forEach { plugin ->
                SettingRow(
                    plugin.name,
                    "${plugin.version} · ${plugin.status}",
                    trailing = { PluginMenu(plugin, actions) },
                )
            }
        }
        Text(
            "A change takes effect after the server is restarted from Home.",
            Modifier.padding(start = Dimens.xs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PluginMenu(plugin: PluginRow, actions: AdminActions, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More for ${plugin.name}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(if (plugin.disabled) "Turn on" else "Turn off") }, onClick = {
                open = false
                actions.setPluginEnabled(plugin, plugin.disabled)
            })
            if (plugin.canUninstall) {
                DropdownMenuItem(text = { Text("Uninstall") }, onClick = {
                    open = false
                    actions.uninstallPlugin(plugin)
                })
            }
        }
    }
}
