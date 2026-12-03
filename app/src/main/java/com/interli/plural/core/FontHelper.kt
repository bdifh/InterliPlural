package com.interli.plural.core

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.interli.plural.R

object FontHelper {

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
        val fontResource = when (family) {
            "atkinson" -> R.font.atkinson_hyperlegible
            "noto_sans", "sans" -> R.font.noto_sans
            "noto_serif", "serif" -> R.font.noto_serif
            else -> null
        }

        val baseTypeface = fontResource?.let {
            ResourcesCompat.getFont(context, it)
        } ?: Typeface.DEFAULT

        return Typeface.create(baseTypeface, style)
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