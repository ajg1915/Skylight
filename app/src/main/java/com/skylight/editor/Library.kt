package com.skylight.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Photoshop-style Library, stored on the phone: saved graphics (PNG files),
 * text styles and colors you can reuse in any project.
 */
class Library(context: Context) {

    data class Graphic(val file: File, val name: String)
    data class TextStyle(val name: String, val spec: TextSpec)

    private val dir = File(context.filesDir, "library").apply { mkdirs() }
    private val stylesFile = File(dir, "text_styles.json")
    private val colorsFile = File(dir, "colors.json")

    // ---------------- Graphics ----------------

    fun graphics(): List<Graphic> =
        dir.listFiles { f -> f.extension == "png" }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .map { Graphic(it, it.nameWithoutExtension.substringAfter('_').replace('-', ' ')) }

    fun addGraphic(bmp: Bitmap, name: String) {
        val safe = name.filter { it.isLetterOrDigit() || it == ' ' }.trim().ifBlank { "Graphic" }.replace(' ', '-').take(30)
        val f = File(dir, "${System.currentTimeMillis()}_$safe.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun loadGraphic(g: Graphic): Bitmap? = BitmapFactory.decodeFile(g.file.absolutePath)

    fun thumbnail(g: Graphic, size: Int = 160): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(g.file.absolutePath, o)
        var s = 1
        while (o.outWidth / (s * 2) >= size && o.outHeight / (s * 2) >= size) s *= 2
        return BitmapFactory.decodeFile(g.file.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
    }

    fun deleteGraphic(g: Graphic) { g.file.delete() }

    // ---------------- Text styles ----------------

    fun textStyles(): List<TextStyle> = runCatching {
        val arr = JSONArray(stylesFile.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            TextStyle(
                o.getString("name"),
                TextSpec(
                    text = "",
                    font = runCatching { FontChoice.valueOf(o.getString("font")) }.getOrDefault(FontChoice.Black),
                    size = o.getDouble("size").toFloat(),
                    color = o.getInt("color"),
                    strokeWidth = o.getDouble("strokeWidth").toFloat(),
                    strokeColor = o.getInt("strokeColor"),
                    shadow = o.getBoolean("shadow"),
                    align = o.getInt("align"),
                ),
            )
        }
    }.getOrDefault(emptyList())

    fun addTextStyle(name: String, spec: TextSpec) {
        val list = textStyles() + TextStyle(name, spec)
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().apply {
                put("name", s.name)
                put("font", s.spec.font.name)
                put("size", s.spec.size.toDouble())
                put("color", s.spec.color)
                put("strokeWidth", s.spec.strokeWidth.toDouble())
                put("strokeColor", s.spec.strokeColor)
                put("shadow", s.spec.shadow)
                put("align", s.spec.align)
            })
        }
        stylesFile.writeText(arr.toString())
    }

    fun deleteTextStyle(index: Int) {
        val list = textStyles().toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        stylesFile.delete()
        list.forEach { addTextStyle(it.name, it.spec) }
    }

    // ---------------- Colors ----------------

    fun colors(): List<Int> = runCatching {
        val arr = JSONArray(colorsFile.readText())
        (0 until arr.length()).map { arr.getInt(it) }
    }.getOrDefault(emptyList())

    fun setColors(list: List<Int>) {
        colorsFile.writeText(JSONArray().apply { list.forEach { put(it) } }.toString())
    }
}
