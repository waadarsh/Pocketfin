package dev.waadarsh.pocketfin.ui

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import dev.waadarsh.pocketfin.ServerExtrasActivity

internal fun openExtras(context: Context, page: ExtrasPage) {
    context.startActivity(
        Intent(context, ServerExtrasActivity::class.java).putExtra(ServerExtrasActivity.PAGE, page.name),
    )
}

/** The Server page's way to the pages that have a screen of their own. */
@Composable
internal fun ServerExtrasLinks() {
    val context = LocalContext.current
    SectionTitle("More")
    Group {
        ExtrasPage.entries.filter { it != ExtrasPage.LOGS }.forEach { page ->
            NavRow(null, page.title, page.detail, onClick = { openExtras(context, page) })
        }
    }
}
