@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType

/** One item's details and artwork. */
object ItemEditViews {
    @JvmStatic
    fun show(context: Context, ui: ItemEditUi, actions: ItemEditActions): ComponentDialog =
        fullScreen(context, actions::back) { ItemEditScreen(ui, actions) }
}

private val kinds = listOf("Primary" to "Poster", "Backdrop" to "Backdrop", "Logo" to "Logo")

private fun kindName(type: String) = kinds.firstOrNull { it.first == type }?.second ?: type

@Composable
private fun ItemEditScreen(ui: ItemEditUi, actions: ItemEditActions) {
    val online = ui.online
    val form = ui.form
    // Each tab keeps its own place
    val detailsScroll = rememberScrollState()
    val artScroll = rememberScrollState()
    Column(Modifier.fillMaxSize().padding(top = Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        PageTitle(if (online != null) "${kindName(online.type)} online" else "Edit", onBack = actions::back)
        if (ui.busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        if (ui.problem.isNotEmpty()) Problem(ui.problem)
        if (online != null) {
            OnlineView(ui, online, actions, Modifier.weight(1f))
        } else {
            Muted(ui.heading)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                FilterChip(!ui.artwork, { ui.artwork = false }, { Text("Details") })
                FilterChip(ui.artwork, { ui.artwork = true }, { Text("Artwork") })
            }
            if (ui.artwork) {
                ArtworkView(ui, actions, Modifier.weight(1f).verticalScroll(artScroll))
            } else if (form != null) {
                DetailsForm(ui, form, Modifier.weight(1f).verticalScroll(detailsScroll))
                Button(
                    actions::save,
                    shapes = ButtonDefaults.shapes(),
                    Modifier.pageButton().padding(bottom = Dimens.s),
                    enabled = !ui.busy && ui.changed,
                ) { Text("Save") }
            }
        }
    }
}

@Composable
private fun DetailsForm(ui: ItemEditUi, form: ItemForm, modifier: Modifier = Modifier) {
    fun set(next: ItemForm) {
        ui.form = next
    }
    Column(modifier.padding(bottom = Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        AppTextField(form.name, { set(form.copy(name = it)) }, "Title")
        AppTextField(form.originalTitle, { set(form.copy(originalTitle = it)) }, "Original title")
        AppTextField(form.sortTitle, { set(form.copy(sortTitle = it)) }, "Sort title")
        LongField("Overview", form.overview, { set(form.copy(overview = it)) }, lines = 4)
        AppTextField(form.tagline, { set(form.copy(tagline = it)) }, "Tagline")
        NumberField("Year", form.year) { set(form.copy(year = it)) }
        AppTextField(form.premiered, { set(form.copy(premiered = it)) }, "Premiere date (YYYY-MM-DD)")
        AppTextField(form.officialRating, { set(form.copy(officialRating = it)) }, "Age rating")
        NumberField("Community rating (0 to 10)", form.communityRating, KeyboardType.Decimal) {
            set(form.copy(communityRating = it))
        }
        LongField("Genres (one per line)", form.genres, { set(form.copy(genres = it)) })
        LongField("Tags (one per line)", form.tags, { set(form.copy(tags = it)) })
        LongField("Studios (one per line)", form.studios, { set(form.copy(studios = it)) })
        if (form.ids.isNotEmpty()) SectionTitle("Database ids")
        form.ids.forEach { id ->
            AppTextField(
                id.value,
                { typed -> set(form.copy(ids = form.ids.map { if (it.key == id.key) it.copy(value = typed) else it })) },
                id.label,
            )
        }
        SectionTitle("Locks")
        SettingRow(
            "Lock this item",
            "A refresh leaves all its details alone",
            trailing = { Switch(form.lockItem, { set(form.copy(lockItem = it)) }) },
            shape = MaterialTheme.shapes.extraLarge,
        )
        Muted("Or keep single fields as they are when refreshing:")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            lockable.forEach { (key, label) ->
                val on = key in form.lockedFields
                FilterChip(
                    on,
                    { set(form.copy(lockedFields = if (on) form.lockedFields - key else form.lockedFields + key)) },
                    { Text(label) },
                    enabled = !form.lockItem,
                )
            }
        }
    }
}

/** The server's names for the fields that can be locked. */
private val lockable = listOf(
    "Name" to "Title",
    "Overview" to "Overview",
    "Genres" to "Genres",
    "Tags" to "Tags",
    "Studios" to "Studios",
    "Cast" to "Cast",
    "OfficialRating" to "Age rating",
    "Runtime" to "Runtime",
    "ProductionLocations" to "Countries",
)

@Composable
private fun NumberField(label: String, value: String, type: KeyboardType = KeyboardType.Number, onChange: (String) -> Unit) {
    AppTextField(value, onChange, label, keyboardOptions = KeyboardOptions(keyboardType = type))
}

/** [AppTextField] over several lines. */
@Composable
private fun LongField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, lines: Int = 1) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value,
        onChange,
        modifier.fillMaxWidth(),
        label = { Text(label) },
        minLines = lines,
        maxLines = 10,
        shape = MaterialTheme.shapes.large,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun ArtworkView(ui: ItemEditUi, actions: ItemEditActions, modifier: Modifier = Modifier) {
    var wanted by rememberSaveable { mutableStateOf("Primary") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) actions.upload(wanted, uri.toString())
    }
    Column(modifier.padding(bottom = Dimens.xl), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        val images = ui.images ?: return@Column
        kinds.forEach { (type, label) ->
            SectionTitle(label)
            val own = images.filter { it.type == type }
            if (own.isEmpty()) Muted("None yet.")
            own.forEach { image ->
                SectionCard {
                    Picture(image.picture, Modifier.fillMaxWidth().height(Dimens.posterHeight))
                    Muted(image.detail)
                    OutlinedButton(
                        { actions.deleteImage(image.type, image.index) },
                        shapes = ButtonDefaults.shapes(),
                        Modifier.pageButton(),
                        enabled = !ui.busy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete") }
                }
            }
            FilledTonalButton(
                { actions.findOnline(type) },
                shapes = ButtonDefaults.shapes(),
                Modifier.pageButton(),
                enabled = !ui.busy,
            ) { Text("Find online") }
            FilledTonalButton(
                {
                    wanted = type
                    picker.launch(arrayOf("image/jpeg", "image/png", "image/webp", "image/gif"))
                },
                shapes = ButtonDefaults.shapes(),
                Modifier.pageButton(),
                enabled = !ui.busy,
            ) { Text("Upload from phone") }
        }
    }
}

@Composable
private fun OnlineView(ui: ItemEditUi, online: OnlinePictures, actions: ItemEditActions, modifier: Modifier = Modifier) {
    val rows = online.rows ?: return
    LazyColumn(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Dimens.hair),
        contentPadding = PaddingValues(bottom = Dimens.xl),
    ) {
        if (rows.isEmpty()) {
            item { Muted("No pictures found online.") }
        }
        itemsIndexed(rows) { index, row ->
            SettingRow(
                row.title,
                row.detail,
                onClick = { if (!ui.busy) actions.useOnline(index) },
                leading = { Picture(row.picture, Modifier.width(Dimens.posterWidth).height(Dimens.posterWidth)) },
                shape = groupShape(index, rows.size),
            )
        }
    }
}

@Composable
private fun Picture(bitmap: android.graphics.Bitmap?, modifier: Modifier = Modifier) {
    val picture = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(
        modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Text("No preview", style = MaterialTheme.typography.labelSmall)
        }
    }
}
