package dev.waadarsh.pocketfin.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The details of one item as typed. Lists are one name to a line. */
data class ItemForm(
    val name: String,
    val originalTitle: String,
    val sortTitle: String,
    val overview: String,
    val tagline: String,
    val year: String,
    val premiered: String,
    val officialRating: String,
    val communityRating: String,
    val genres: String,
    val tags: String,
    val studios: String,
    val ids: List<IdField>,
    val lockedFields: List<String>,
    val lockItem: Boolean,
)

/** A picture the item has. [index] is null for the kinds an item has one of. */
data class ArtRow(val type: String, val index: Int?, val detail: String, val picture: Bitmap?)

data class OnlineRow(val title: String, val detail: String, val picture: Bitmap?)

/** The pictures offered online for one kind; [rows] is null until the server has answered. */
data class OnlinePictures(val type: String, val rows: List<OnlineRow>?)

class ItemEditUi {
    var heading by mutableStateOf("")
    var artwork by mutableStateOf(false)
    /** Null while the item is being read. */
    var form by mutableStateOf<ItemForm?>(null)
    /** The details as the server has them. */
    var saved by mutableStateOf<ItemForm?>(null)
    var images by mutableStateOf<List<ArtRow>?>(null)
    var online by mutableStateOf<OnlinePictures?>(null)
    var busy by mutableStateOf(false)
    var problem by mutableStateOf("")

    val changed: Boolean get() = form != saved
}

interface ItemEditActions {
    fun back()
    fun save()
    fun findOnline(type: String)
    fun useOnline(index: Int)
    fun upload(type: String, uri: String)
    fun deleteImage(type: String, index: Int?)
}
