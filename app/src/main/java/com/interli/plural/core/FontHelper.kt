package com.interli.plural.core

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.interli.plural.R
import java.io.File
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class UploadedFont(
    val id: String,
    val name: String,
    val path: String
)
object FontHelper {

    private var cachedCustomFontPath: String? = null
    private var cachedCustomTypeface: Typeface? = null

    fun typeface(context: Context, style: Int = Typeface.NORMAL): Typeface {
        val family = context
            .getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)
            .getString("font_family", "system") ?: "system"

        return typefaceForFamily(context, family, style)
    }

    fun typefaceForFamily(
        context: Context,
        family: String,
        style: Int = Typeface.NORMAL
    ): Typeface {
        val baseTypeface = when {
            family.startsWith("custom:") ->
                loadCustomTypeface(context, family.removePrefix("custom:"))

            family == "custom" ->
                loadCustomTypeface(context, null)

            family == "atkinson" -> ResourcesCompat.getFont(context, R.font.atkinson_hyperlegible)
            family == "noto_sans" || family == "sans" -> ResourcesCompat.getFont(context, R.font.noto_sans)
            family == "noto_serif" || family == "serif" -> ResourcesCompat.getFont(context, R.font.noto_serif)
            else -> Typeface.DEFAULT
        } ?: Typeface.DEFAULT

        return Typeface.create(baseTypeface, style)
    }

    @Synchronized
    private fun loadCustomTypeface(context: Context, fontId: String?): Typeface? {
        val preferences =
            context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)

        val path = if (fontId == null) {
            preferences.getString("custom_font_path", null)
        } else {
            val fonts: List<UploadedFont> = try {
                Gson().fromJson(
                    preferences.getString("custom_fonts", "[]"),
                    object : TypeToken<List<UploadedFont>>() {}.type
                ) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }

            fonts.firstOrNull { it.id == fontId }?.path
        } ?: return null

        if (cachedCustomFontPath == path) return cachedCustomTypeface

        val file = File(path)
        val loadedTypeface = if (file.isFile) {
            try {
                Typeface.createFromFile(file)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }

        cachedCustomFontPath = path
        cachedCustomTypeface = loadedTypeface
        return loadedTypeface
    }

    fun applyTo(view: View) {
        if (view is TextView) {
            val style = view.typeface?.style ?: Typeface.NORMAL
            view.typeface = typeface(view.context, style)
        }

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyTo(view.getChildAt(index))
            }
        }
    }
}