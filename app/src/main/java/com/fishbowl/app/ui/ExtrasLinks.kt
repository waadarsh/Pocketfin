package com.fishbowl.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.fishbowl.app.ServerExtrasActivity

/** The Server page's way to the pages that have a screen of their own. */
@Composable
internal fun ServerExtrasLinks() {
    val context = LocalContext.current
    Text(
        "More",
        Modifier.padding(start = Dimens.xs, top = Dimens.s),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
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
