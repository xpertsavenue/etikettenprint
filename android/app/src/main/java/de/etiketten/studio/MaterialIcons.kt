package de.etiketten.studio

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector

/** The icons of material-icons-extended, looked up by the name a label stores (e.g. "LocalShipping"). */
object MaterialIcons {
    private val NAME = Regex("[A-Za-z0-9_]+")

    /** All names, from assets/material-icons.txt (MaterialIconsTest checks it against the library). */
    fun names(ctx: Context): List<String> = ctx.assets.open("material-icons.txt").bufferedReader().use { it.readLines() }

    /** Null when the library has no such icon. */
    // shortcut: found by reflection; add keep rules for androidx.compose.material.icons before turning on minification.
    fun load(name: String, outline: Boolean): ImageVector? {
        // The name comes from a file, so only plain names may reach the class loader.
        if (!NAME.matches(name)) return null
        val style: Any = if (outline) Icons.Outlined else Icons.Filled
        val pkg = if (outline) "outlined" else "filled"
        return runCatching {
            Class.forName("androidx.compose.material.icons.$pkg.${name}Kt")
                .getMethod("get$name", style.javaClass).invoke(null, style) as ImageVector
        }.getOrNull()
    }

    /** Every word of the query occurs in the name; names that start with the query come first. */
    fun search(names: List<String>, query: String): List<String> {
        val words = query.trim().split(' ', '_', '-').filter { it.isNotEmpty() }
        val joined = words.joinToString("")
        return names.filter { n -> words.all { n.contains(it, ignoreCase = true) } }
            .sortedByDescending { it.startsWith(joined, ignoreCase = true) }
    }
}
