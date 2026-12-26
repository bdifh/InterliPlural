package com.interli.plural.core

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.interli.plural.FrontSession
import com.interli.plural.Person
import com.interli.plural.R
import java.io.File

data class UploadedFont(
    val id: String,
    val name: String,
    val path: String
)

object FontHelper {
    private var cachedCustomFontPath: String? = null
    private var cachedCustomTypeface: Typeface? = null

    fun typeface(context: Context, style: Int = Typeface.NORMAL): Typeface {
        return typefaceForFamily(context, effectiveFamily(context), style)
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
                loadLegacyCustomTypeface(context)

            family == "atkinson" ->
                ResourcesCompat.getFont(context, R.font.atkinson_hyperlegible)

            family == "noto_sans" || family == "sans" ->
                ResourcesCompat.getFont(context, R.font.noto_sans)

            family == "noto_serif" || family == "serif" ->
                ResourcesCompat.getFont(context, R.font.noto_serif)

            else -> Typeface.DEFAULT
        } ?: Typeface.DEFAULT

        return Typeface.create(baseTypeface, style)
    }

    fun fontSizeMultiplierForFamily(context: Context, family: String): Float {
        val preferences =
            context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)

        return try {
            preferences.getFloat("font_size_multiplier_$family", 1f)
                .coerceIn(0.5f, 2f)
        } catch (_: Exception) {
            1f
        }
    }

    fun currentFontSizeMultiplier(context: Context): Float {
        return fontSizeMultiplierForFamily(context, effectiveFamily(context))
    }

    private fun effectiveFamily(context: Context): String {
        val settings = context.getSharedPreferences(
            "settings_prefs",
            Context.MODE_PRIVATE
        )
        val defaultFamily = settings.getString("font_family", "system") ?: "system"

        val app = context.getSharedPreferences("my_app", Context.MODE_PRIVATE)
        val people: List<Person> = try {
            Gson().fromJson(
                app.getString("people_list", "[]"),
                object : TypeToken<List<Person>>() {}.type
            ) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val activePeople = people.filter { it.isFront && !it.isArchived }
        if (activePeople.isEmpty()) return defaultFamily

        val activeIds = activePeople.map { it.id }.toSet()
        val sessions: List<FrontSession> = try {
            Gson().fromJson(
                app.getString("sessions_list", "[]"),
                object : TypeToken<List<FrontSession>>() {}.type
            ) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val priority = settings.getString("theme_priority", "newest")
        val activeSessions = sessions
            .filter { it.endTime == null && it.personId in activeIds }
            .let { if (priority == "oldest") it.sortedBy { s -> s.startTime }
            else it.sortedByDescending { s -> s.startTime } }

        activeSessions.forEach { session ->
            val linkedFont = activePeople
                .firstOrNull { it.id == session.personId }
                ?.linkedFontId

            if (!linkedFont.isNullOrBlank() && isFontAvailable(context, linkedFont)) {
                return linkedFont
            }
        }

        activePeople.forEach { person ->
            val linkedFont = person.linkedFontId
            if (!linkedFont.isNullOrBlank() && isFontAvailable(context, linkedFont)) {
                return linkedFont
            }
        }

        return defaultFamily
    }

    private fun isFontAvailable(context: Context, family: String): Boolean {
        if (!family.startsWith("custom:")) {
            return family in setOf("system", "atkinson", "noto_sans", "noto_serif")
        }

        val id = family.removePrefix("custom:")
        val preferences =
            context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)

        val fonts: List<UploadedFont> = try {
            Gson().fromJson(
                preferences.getString("custom_fonts", "[]"),
                object : TypeToken<List<UploadedFont>>() {}.type
            ) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        return fonts.firstOrNull { it.id == id }?.path?.let { File(it).isFile } == true
    }

    @Synchronized
    private fun loadCustomTypeface(context: Context, fontId: String): Typeface? {
        val preferences =
            context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)

        val fonts: List<UploadedFont> = try {
            Gson().fromJson(
                preferences.getString("custom_fonts", "[]"),
                object : TypeToken<List<UploadedFont>>() {}.type
            ) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val path = fonts.firstOrNull { it.id == fontId }?.path ?: return null
        return loadTypefaceFromPath(path)
    }

    @Synchronized
    private fun loadLegacyCustomTypeface(context: Context): Typeface? {
        val path = context
            .getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)
            .getString("custom_font_path", null)
            ?: return null

        return loadTypefaceFromPath(path)
    }

    private fun loadTypefaceFromPath(path: String): Typeface? {
        if (cachedCustomFontPath == path) return cachedCustomTypeface

        val file = File(path)
        val loaded = if (file.isFile) {
            try {
                Typeface.createFromFile(file)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }

        cachedCustomFontPath = path
        cachedCustomTypeface = loaded
        return loaded
    }

    fun applyTo(view: View) {
        applyTo(view, effectiveFamily(view.context))
    }

    private fun applyTo(view: View, family: String) {
        if (view is TextView) {
            val baseSizeSp = (view.getTag(R.id.font_base_size_sp) as? Float)
                ?: (view.textSize / view.resources.displayMetrics.scaledDensity).also {
                    view.setTag(R.id.font_base_size_sp, it)
                }

            view.typeface = typefaceForFamily(
                view.context,
                family,
                view.typeface?.style ?: Typeface.NORMAL
            )

            val multiplier = fontSizeMultiplierForFamily(view.context, family)
            view.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                baseSizeSp * multiplier
            )
        }

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyTo(view.getChildAt(index), family)
            }
        }
    }
}