package org.olcbox.app.ui.sdui

import android.content.Context
import android.content.Intent

/** Android keeps its own in-app cabinet (WebView with the site's sign-in); JSON `open_cabinet` opens it. */
internal fun androidCabinetAction(context: Context): (SduiAction) -> Boolean = { a ->
    if (a.name == "open_cabinet") {
        runCatching {
            val i = Intent().setClassName(context.packageName, "org.olcbox.app.CabinetActivity")
            a.url?.takeIf { it.startsWith("/") }?.let { i.putExtra("path", it) }
            context.startActivity(i)
        }.isSuccess
    } else false
}
