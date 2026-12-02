package de.etiketten.studio

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// shortcut: fixed to the A421's paper series; pick it by printer model once other series print.
private const val PAPER_SERIES = "M110/M120/M100"

private fun asset(ctx: Context, path: String) = ctx.assets.open(path).bufferedReader().use { it.readText() }

/** Label sizes (width to height in mm) of the A421's papers, from the original's paper list. */
fun paperSizes(ctx: Context): List<Pair<Float, Float>> {
    val all = JSONArray(asset(ctx, "papers.json"))
    return (0 until all.length()).map { all.getJSONObject(it) }
        .filter { it.getString("series") == PAPER_SERIES }
        .map { it.getDouble("width").toFloat() to it.getDouble("height").toFloat() }
        .distinct() // white and transparent paper share sizes
}

/** Built-in (assets/templates) and own (files/templates) templates, in the same JSON as saved labels. */
object Templates {
    /** [file] is null for built-in templates. */
    class Template(val label: Label, val file: File?)

    private fun dir(ctx: Context) = File(ctx.filesDir, "templates").apply { mkdirs() }

    /** Own templates first, newest on top, then the built-in ones. */
    fun list(ctx: Context): List<Template> {
        val own = dir(ctx).listFiles { f -> f.extension == "json" }.orEmpty().sortedByDescending { it.lastModified() }
            .mapNotNull { f -> parse(f.readText())?.let { Template(it, f) } }
        val builtIn = ctx.assets.list("templates").orEmpty().sorted()
            .mapNotNull { name -> parse(asset(ctx, "templates/$name"))?.let { Template(it, null) } }
        return own + builtIn
    }

    /** Null when the text is no label design; checked because shared files come from outside. */
    private fun parse(json: String): Label? = runCatching {
        val o = JSONObject(json)
        require(o.has("elements"))
        // A size of 0 or NaN would crash the preview on every start.
        Label.fromJson(o).takeIf { it.widthMm in 5f..300f && it.heightMm in 5f..300f }
    }.getOrNull()

    // shortcut: photos stay on this phone (the JSON holds their path); embed them when templates with photos get shared.
    fun save(ctx: Context, label: Label) = File(dir(ctx), "${Storage.newId()}.json").writeText(label.toJson().toString(1))

    /** Adds a shared .json file to the own templates; false when it is none. */
    fun import(ctx: Context, uri: Uri): Boolean {
        val label = runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
            .getOrNull()?.let(::parse) ?: return false
        save(ctx, label)
        return true
    }
}
