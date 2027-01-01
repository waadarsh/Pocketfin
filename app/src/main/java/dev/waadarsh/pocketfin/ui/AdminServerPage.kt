@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import dev.waadarsh.pocketfin.R
import io.github.waadarsh.expressivecharts.skeleton

/** The server's name and metadata settings, the keys other programs use, and the pages of its own. */
@Composable
internal fun ServerPage(ui: AdminUi, actions: AdminActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        General(ui.server, actions)
        ApiKeys(ui.apiKeys, actions)
        ServerExtrasLinks()
    }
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
                "HDR tone mapping",
                "Gives converted HDR video normal colours. When off, it looks washed out.",
                trailing = { Switch(checked = server.toneMapping, onCheckedChange = actions::setToneMapping) },
            )
            SettingRow(
                "Web client",
                "When off, there are no web pages and some Jellyfin apps stop working. A change applies when the server restarts.",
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
        FilledTonalButton(onClick = actions::newApiKey, shapes = ButtonDefaults.shapes(), Modifier.pageButton()) {
            Text("New API key")
        }
    }
}

@Composable
private fun KeyButtons(token: String, actions: AdminActions, modifier: Modifier = Modifier) {
    Row(modifier) {
        IconButton(onClick = { actions.copyApiKey(token) }, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_copy), "Copy key", Modifier.size(Dimens.icon))
        }
        IconButton(onClick = { actions.revokeApiKey(token) }, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_close), "Revoke key", Modifier.size(Dimens.icon))
        }
    }
}
