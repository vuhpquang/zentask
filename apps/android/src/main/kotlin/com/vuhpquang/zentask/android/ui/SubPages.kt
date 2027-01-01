package com.vuhpquang.zentask.android.ui

import androidx.compose.runtime.Composable
import com.vuhpquang.zentask.android.ZenApp

/** Names of the pages behind the Subs tab. */
object SubPage {
    const val CARDS = "cards"
    /** Not a page: the details with the question about cancelling over them. */
    const val CANCEL = "cancel:"
    fun one(id: String) = "one:$id"
    fun edit(id: String) = "edit:$id"
    fun payments(id: String) = "payments:$id"
    fun cancel(id: String) = CANCEL + id
}

/** One page behind the Subs tab, by its [SubPage] name. */
@Composable
fun SubPageScreen(app: ZenApp, page: String, go: (String) -> Unit, openSettings: () -> Unit, back: () -> Unit) {
    val id = page.substringAfter(':', "")
    when (page.substringBefore(':')) {
        "one" -> SubDetailScreen(app, id, go, openSettings, back)
        "edit" -> SubEditorScreen(app, id, back)
        "payments" -> SubPaymentsScreen(app, id, back)
        "cards" -> SubCardsScreen(app, back)
    }
}
