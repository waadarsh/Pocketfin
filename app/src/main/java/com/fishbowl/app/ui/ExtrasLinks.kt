package com.fishbowl.app.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.fishbowl.app.ServerExtrasActivity

/** The Server page's way to the pages that have a screen of their own. */
@Composable
internal fun ServerExtrasLinks() {
    val context = LocalContext.current
    SectionTitle("More")
    Group {
        ExtrasPage.entries.forEach { page ->
            NavRow(null, page.title, page.detail, onClick = {
                context.startActivity(
                    Intent(context, ServerExtrasActivity::class.java)
                        .putExtra(ServerExtrasActivity.PAGE, page.name),
                )
            })
        }
    }
}
