package com.interli.plural.core

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView
import com.google.android.material.card.MaterialCardView
import com.interli.plural.R

class FontSettingsActivity : BaseActivity() {

    private lateinit var pageRoot: View
    private lateinit var toolbar: MaterialToolbar
    private lateinit var titleView: TextView
    private lateinit var cardContainer: LinearLayout

    private val families = listOf(
        "system" to R.string.font_family_system,
        "atkinson" to R.string.font_family_atkinson,
        "noto_sans" to R.string.font_family_noto_sans,
        "noto_serif" to R.string.font_family_noto_serif
    )

    private val cards = mutableMapOf<String, MaterialCardView>()
    private val radioButtons = mutableMapOf<String, RadioButton>()
    private val previews = mutableMapOf<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_font_settings)

        pageRoot = findViewById(R.id.fontSettingsRoot)
        toolbar = findViewById(R.id.topAppBar)
        titleView = findViewById(R.id.tvFontSettingsTitle)
        cardContainer = findViewById(R.id.fontCardsContainer)

        families.forEach { (familyKey, labelResource) ->
            cardContainer.addView(createFontCard(familyKey, labelResource))
        }

        setupNavigationDrawer()
        updatePageColors()
        updateSelectedFont()
    }

    override fun onResume() {
        super.onResume()
        updatePageColors()
        updateSelectedFont()
        applyPreviewFonts()
    }

    private fun createFontCard(
        familyKey: String,
        labelResource: Int
    ): MaterialCardView {
        val card = MaterialCardView(this).apply {
            radius = dp(12).toFloat()
            cardElevation = dp(2).toFloat()
            useCompatPadding = true
        }

        val cardContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        val radioButton = RadioButton(this).apply {
            text = getString(labelResource)
            textSize = 18f
            buttonTintList = ColorStateList.valueOf(ColorHelper.getBtnColor(this@FontSettingsActivity))
        }

        val preview = TextView(this).apply {
            text = getString(R.string.font_preview_sample)
            textSize = 18f
            setPadding(0, dp(12), 0, dp(4))
        }

        cardContent.addView(
            radioButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        cardContent.addView(
            preview,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        card.addView(cardContent)

        val cardLayoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(12)
        }
        card.layoutParams = cardLayoutParams

        cards[familyKey] = card
        radioButtons[familyKey] = radioButton
        previews[familyKey] = preview

        card.setOnClickListener { selectFont(familyKey) }
        radioButton.setOnClickListener { selectFont(familyKey) }

        return card
    }

    private fun selectFont(familyKey: String) {
        getSharedPreferences("settings_prefs", MODE_PRIVATE)
            .edit()
            .putString("font_family", familyKey)
            .apply()

        applySelectedFontToScreen()
        updatePageColors()
        updateSelectedFont()
        applyPreviewFonts()
    }

    private fun updateSelectedFont() {
        val selectedFamily = getSharedPreferences("settings_prefs", MODE_PRIVATE)
            .getString("font_family", "system") ?: "system"

        families.forEach { (familyKey, _) ->
            radioButtons[familyKey]?.isChecked = familyKey == selectedFamily
        }
    }

    private fun applyPreviewFonts() {
        families.forEach { (familyKey, _) ->
            previews[familyKey]?.typeface =
                FontHelper.typefaceForFamily(this, familyKey)
        }
    }

    private fun updatePageColors() {
        val backgroundColor = ColorHelper.getBgColor(this)
        val cardColor = ColorHelper.getFrontColor(this)
        val textColor = ColorHelper.getTextColor(this)
        val buttonColor = ColorHelper.getBtnColor(this)

        pageRoot.setBackgroundColor(backgroundColor)

        toolbar.setBackgroundColor(backgroundColor)
        titleView.setTextColor(textColor)
        toolbar.setNavigationIconTint(textColor)

        cards.forEach { (familyKey, card) ->
            card.setCardBackgroundColor(cardColor)
            card.strokeColor = buttonColor
            card.strokeWidth = dp(
                if (radioButtons[familyKey]?.isChecked == true) 2 else 1
            )

            radioButtons[familyKey]?.apply {
                setTextColor(textColor)
                buttonTintList = ColorStateList.valueOf(buttonColor)
            }

            previews[familyKey]?.setTextColor(textColor)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}