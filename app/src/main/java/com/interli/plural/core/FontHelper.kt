package com.interli.plural.core

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.interli.plural.R
import java.io.File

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
        val baseTypeface = when (family) {
            "atkinson" -> ResourcesCompat.getFont(context, R.font.atkinson_hyperlegible)
            "noto_sans", "sans" -> ResourcesCompat.getFont(context, R.font.noto_sans)
            "noto_serif", "serif" -> ResourcesCompat.getFont(context, R.font.noto_serif)
            "custom" -> loadCustomTypeface(context)
            else -> Typeface.DEFAULT
        } ?: Typeface.DEFAULT

        return Typeface.create(baseTypeface, style)
    }

    @Synchronized
    private fun loadCustomTypeface(context: Context): Typeface? {
        val path = context
            .getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)
            .getString("custom_font_path", null)
            ?: return null

        if (cachedCustomFontPath == path) {
            return cachedCustomTypeface
        }

        val file = File(path)
        val loadedTypeface = if (file.isFile) {
            try {
                Typeface.createFromFile(file)
            } catch (exception: Exception) {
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