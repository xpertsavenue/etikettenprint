package de.etiketten.studio

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import java.io.File

/** Fonts: the phone's own families, free fonts shipped in assets/fonts (Google Fonts) and files the person adds. */
object Fonts {
    const val DEFAULT = "Sans"

    private val builtIn = linkedMapOf(
        "Sans" to "sans-serif",
        "Sans Schmal" to "sans-serif-condensed",
        "Sans Leicht" to "sans-serif-light",
        "Sans Mittel" to "sans-serif-medium",
        "Sans Dünn" to "sans-serif-thin",
        "Sans Schwarz" to "sans-serif-black",
        "Serif" to "serif",
        "Schreibmaschine" to "monospace",
        "Serif Schreibmaschine" to "serif-monospace",
        "Lässig" to "casual",
        "Schreibschrift" to "cursive",
        "Kapitälchen" to "sans-serif-smallcaps",
    )
    /** Name → file in assets/fonts; "_var" files are variable fonts and get an explicit weight. */
    private val shipped = linkedMapOf(
        "Nunito" to "nunito_var", "Fredoka" to "fredoka_var", "Oswald" to "oswald_var", "Anton" to "anton",
        "Bebas Neue" to "bebasneue", "Roboto Slab" to "robotoslab_var", "Playfair Display" to "playfairdisplay_var",
        "Courier Prime" to "courierprime", "Special Elite" to "specialelite", "Caveat" to "caveat_var",
        "Patrick Hand" to "patrickhand", "Dancing Script" to "dancingscript_var", "Pacifico" to "pacifico",
        "Lobster" to "lobster", "Permanent Marker" to "permanentmarker", "Amatic SC" to "amaticsc",
    )
    private var assets: AssetManager? = null
    private val loaded = HashMap<String, Typeface>()
    private val custom = linkedMapOf<String, Typeface>()
    private var dir: File? = null

    fun init(ctx: Context) {
        assets = ctx.applicationContext.assets
        val d = File(ctx.filesDir, "fonts").apply { mkdirs() }
        dir = d
        custom.clear()
        d.listFiles()?.sortedBy { it.name }?.forEach { f ->
            runCatching { Typeface.createFromFile(f) }.getOrNull()?.let { custom[f.nameWithoutExtension] = it }
        }
    }

    fun names(): List<String> = builtIn.keys.toList() + shipped.keys.toList() + custom.keys.toList()

    /** For previews in the picker. */
    fun family(name: String) = FontFamily(typeface(name, bold = false, italic = false))

    fun isCustom(name: String) = custom.containsKey(name)

    /** Copies a font file into the app and returns its name, or null when it can't be read. */
    fun add(ctx: Context, uri: android.net.Uri): String? {
        val d = dir ?: return null
        val raw = queryName(ctx, uri) ?: "Schrift"
        val base = raw.substringBeforeLast('.').ifBlank { "Schrift" }
        val ext = raw.substringAfterLast('.', "ttf").lowercase().let { if (it == "otf") "otf" else "ttf" }
        val f = File(d, "$base.$ext")
        return runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { inp -> f.outputStream().use { inp.copyTo(it) } }
            val tf = Typeface.createFromFile(f)
            custom[base] = tf
            base
        }.getOrElse { f.delete(); null }
    }

    private fun queryName(ctx: Context, uri: android.net.Uri): String? =
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    fun typeface(name: String, bold: Boolean, italic: Boolean): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        shipped[name]?.let { file ->
            val face = shippedFace(file, bold)
            return if (italic) Typeface.create(face, if (bold) Typeface.BOLD_ITALIC else Typeface.ITALIC) else face
        }
        val base = custom[name] ?: Typeface.create(builtIn[name] ?: "sans-serif", Typeface.NORMAL)
        return Typeface.create(base, style)
    }

    // Variable fonts open at their default instance (Nunito: ExtraLight) – too thin for thermal printing.
    private fun shippedFace(file: String, bold: Boolean): Typeface = synchronized(loaded) {
        loaded.getOrPut("$file/$bold") {
            val am = assets ?: return Typeface.DEFAULT
            val path = "fonts/$file.ttf"
            if (file.endsWith("_var")) Typeface.Builder(am, path).setFontVariationSettings("'wght' ${if (bold) 700 else 400}").build()
            else Typeface.create(Typeface.createFromAsset(am, path), if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}
