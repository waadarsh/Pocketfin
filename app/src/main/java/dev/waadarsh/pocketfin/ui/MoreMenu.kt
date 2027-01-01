@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** A card's or row's three dots and the menu behind them, each item a name and what it does. */
@Composable
internal fun MoreMenu(description: String, items: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.MoreVert, description)
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            // The default is all but invisible on the OLED black
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShapes(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                items.forEachIndexed { index, (text, action) ->
                    DropdownMenuItem(
                        onClick = {
                            open = false
                            action()
                        },
                        text = { Text(text) },
                        shape = MenuDefaults.itemShape(index, items.size).shape,
                    )
                }
            }
        }
    }
}
