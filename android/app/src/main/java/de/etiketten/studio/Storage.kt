package de.etiketten.studio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** Saved labels (JSON files in the app's own folder), photos and exports. */
object Storage {
    data class Saved(val id: String, val label: Label, val modified: Long)

    private fun labelsDir(ctx: Context) = File(ctx.filesDir, "labels").apply { mkdirs() }
    private fun imagesDir(ctx: Context) = File(ctx.filesDir, "images").apply { mkdirs() }

    fun list(ctx: Context): List<Saved> =
        labelsDir(ctx).listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { f -> runCatching { Saved(f.nameWithoutExtension, Label.parse(f.readText()), f.lastModified()) }.getOrNull() }
            .sortedByDescending { it.modified }

    fun load(ctx: Context, id: String): Label? =
        runCatching { Label.parse(File(labelsDir(ctx), "$id.json").readText()) }.getOrNull()

    fun save(ctx: Context, id: String, label: Label) {
        File(labelsDir(ctx), "$id.json").writeText(label.toJson().toString(1))
    }

    fun delete(ctx: Context, id: String) { File(labelsDir(ctx), "$id.json").delete() }

    fun newId(): String = UUID.randomUUID().toString().take(12)

    /** Copies a picked photo into the app so the label keeps working later. */
    fun importImage(ctx: Context, uri: Uri): String? = runCatching {
        val f = File(imagesDir(ctx), "foto-${newId()}.jpg")
        ctx.contentResolver.openInputStream(uri)!!.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        f.absolutePath
    }.getOrNull()

    fun savePng(ctx: Context, bmp: Bitmap, name: String): Boolean = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${safe(name)}-${System.currentTimeMillis() / 1000}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Etiketten")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        true
    }.getOrDefault(false)

    fun sharePng(ctx: Context, bmp: Bitmap, name: String) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "${safe(name)}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Etikett teilen"))
    }

    /** Shares the label design itself (.json) so it can be opened on another phone. */
    fun shareDesign(ctx: Context, label: Label) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "${safe(label.name)}.etikett.json")
        f.writeText(label.toJson().toString(1))
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Entwurf teilen"))
    }

    fun readDesign(ctx: Context, uri: Uri): Label? = runCatching {
        Label.parse(ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
    }.getOrNull()

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9ÄÖÜäöüß_-]+"), "_").trim('_').ifEmpty { "etikett" }
}
