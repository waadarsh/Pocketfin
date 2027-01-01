@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import dev.waadarsh.pocketfin.R

/** Rows that belong together: round at the outer corners, barely rounded between them. */
@Composable
internal fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge),
        verticalArrangement = Arrangement.spacedBy(Dimens.hair),
        content = content,
    )
}

/** The shape of one row of a group made in a lazy list, where [Group] cannot clip the whole. */
@Composable
@ReadOnlyComposable
internal fun groupShape(index: Int, count: Int): Shape {
    val outer = MaterialTheme.shapes.extraLarge
    val inner = MaterialTheme.shapes.extraSmall
    return outer.copy(
        topStart = if (index == 0) outer.topStart else inner.topStart,
        topEnd = if (index == 0) outer.topEnd else inner.topEnd,
        bottomStart = if (index == count - 1) outer.bottomStart else inner.bottomStart,
        bottomEnd = if (index == count - 1) outer.bottomEnd else inner.bottomEnd,
    )
}

/**
 * One row of a [Group]: a title and explanation with something to act on at the end. What leads and
 * what ends a row stay in its middle, however many lines its text takes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingRow(
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.extraSmall,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val shapes = ListItemDefaults.shapes(shape = shape)
    val colors = ListItemDefaults.colors(containerColor = container)
    val supporting: (@Composable () -> Unit)? = detail?.let { { Text(it) } }
    if (onClick != null) {
        ListItem(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            verticalAlignment = Alignment.CenterVertically,
            shapes = shapes,
            colors = colors,
        ) { Text(title) }
    } else {
        ListItem(
            modifier = modifier.fillMaxWidth(),
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            verticalAlignment = Alignment.CenterVertically,
            shapes = shapes,
            colors = colors,
        ) { Text(title) }
    }
}

/** A row that leads to another page. */
@Composable
internal fun NavRow(icon: ImageVector?, title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    SettingRow(
        title, detail, modifier, onClick,
        leading = icon?.let {
            {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Box(Modifier.size(Dimens.navBadge), contentAlignment = Alignment.Center) {
                        Icon(it, contentDescription = null, Modifier.size(Dimens.icon))
                    }
                }
            }
        },
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    )
}

/** The heading of a page reached from another, with the way back. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PageTitle(title: String, modifier: Modifier = Modifier, onBack: () -> Unit) {
    Row(modifier.padding(vertical = Dimens.s), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.ic_back), "Back") }
        Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
    }
}

/** The heading over a part of a page. */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = Dimens.xs, top = Dimens.s),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** The size of a button that acts for a whole page or part of one. */
internal fun Modifier.pageButton(): Modifier = fillMaxWidth().heightIn(min = Dimens.button)

/** What went wrong. */
@Composable
internal fun Problem(text: String, modifier: Modifier = Modifier) {
    SectionCard(modifier) { Text(text, color = MaterialTheme.colorScheme.error) }
}

/** Something is being read. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        LoadingIndicator(Modifier.size(Dimens.statusBadge))
    }
}
