package com.interli.plural.core

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import com.google.android.material.button.MaterialButton
import java.io.File
import android.provider.OpenableColumns
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.drawerlayout.widget.DrawerLayout
import android.widget.NumberPicker
import com.interli.plural.Group
import com.interli.plural.features.member.MemberHelper
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView
import com.google.android.material.card.MaterialCardView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID
import com.interli.plural.R

class FontSettingsActivity : BaseActivity() {

    private lateinit var pageRoot: View
    private lateinit var saveButton: MaterialButton
    private lateinit var toolbar: MaterialToolbar
    private lateinit var titleView: TextView
    private lateinit var cardContainer: LinearLayout
    private lateinit var uploadButton: MaterialButton
    private lateinit var supportInfoView: TextView
    private lateinit var fontInspirationLink: TextView

    private val families = listOf(
        "system" to R.string.font_family_system,
        "atkinson" to R.string.font_family_atkinson,
        "noto_sans" to R.string.font_family_noto_sans,
        "noto_serif" to R.string.font_family_noto_serif
    )

    private val cards = mutableMapOf<String, MaterialCardView>()
    private val radioButtons = mutableMapOf<String, RadioButton>()
    private val previews = mutableMapOf<String, TextView>()

    private val fontPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                importCustomFont(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_font_settings)

        pageRoot = findViewById(R.id.fontSettingsRoot)
        toolbar = findViewById(R.id.topAppBar)
        titleView = findViewById(R.id.tvFontSettingsTitle)
        cardContainer = findViewById(R.id.fontCardsContainer)
        supportInfoView = findViewById(R.id.tvFontUploadInfo)
        fontInspirationLink = findViewById(R.id.tvFontInspirationLink)
        uploadButton = findViewById(R.id.btnUploadFont)

        fontInspirationLink.setOnClickListener {
            startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    Uri.parse("https://www.dafont.com/")
                )
            )
        }

        uploadButton.setOnClickListener {
            fontPicker.launch(
                arrayOf(
                    "font/ttf",
                    "font/otf",
                    "application/x-font-ttf",
                    "application/x-font-opentype"
                )
            )
        }

        saveButton = findViewById(R.id.btnSaveFontSettings)
        saveButton.setOnClickListener {
            applySelectedFontToScreen()
            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            finish()
        }

        families.forEach { (familyKey, labelResource) ->
            cardContainer.addView(createFontCard(familyKey, labelResource))
        }

        loadCustomFonts().forEach { font ->
            val displayName = getString(
                R.string.font_uploaded_named,
                font.name
            )

            cardContainer.addView(
                createFontCard(
                    familyKey = "custom:${font.id}",
                    labelResource = R.string.font_family_custom,
                    labelOverride = displayName,
                    customFont = font
                )
            )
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
        labelResource: Int,
        labelOverride: String? = null,
        customFont: UploadedFont? = null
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
            text = labelOverride ?: getString(labelResource)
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

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        val sizeButton = MaterialButton(this).apply {
            text = getString(
                R.string.font_size_percent,
                (FontHelper.fontSizeMultiplierForFamily(
                    this@FontSettingsActivity,
                    familyKey
                ) * 100).toInt()
            )
            setOnClickListener {
                showFontSizeDialog(familyKey) { percent ->
                    text = getString(R.string.font_size_percent, percent)
                    applySelectedFontToScreen()
                    applyPreviewFonts()
                }
            }
        }

        val linkMembersButton = MaterialButton(this).apply {
            text = getString(R.string.font_link_members)
            setOnClickListener {
                showFontMemberDialog(familyKey)
            }
        }

        actionsRow.addView(
            sizeButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
        )
        actionsRow.addView(
            linkMembersButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
        )

        cardContent.addView(actionsRow)

        val linkedMembersText = TextView(this).apply {
            text = getLinkedMembersLabel(familyKey)
            setTextColor(ColorHelper.getTextColor(this@FontSettingsActivity))
            textSize = 14f
            setPadding(0, dp(4), 0, dp(4))
        }
        cardContent.addView(linkedMembersText)

        if (customFont != null) {
            val deleteButton = MaterialButton(this).apply {
                text = getString(R.string.delete)

                var deleteCountdown = 8

                setOnClickListener {
                    deleteCountdown--

                    if (deleteCountdown == 0) {
                        deleteCustomFont(customFont)
                    } else {
                        text = deleteCountdown.toString()
                    }
                }
            }

            cardContent.addView(deleteButton)
        }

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

        radioButtons.forEach { (familyKey, radioButton) ->
            radioButton.isChecked = familyKey == selectedFamily
        }
    }

    private fun applyPreviewFonts() {
        previews.forEach { (familyKey, preview) ->
            preview.typeface = FontHelper.typefaceForFamily(this, familyKey)
            preview.setTextSize(
                android.util.TypedValue.COMPLEX_UNIT_SP,
                18f * FontHelper.fontSizeMultiplierForFamily(this, familyKey)
            )
        }
    }

    private fun importCustomFont(uri: Uri) {
        val originalName = getFontDisplayName(uri) ?: "custom-font.ttf"
        val extension = originalName.substringAfterLast('.', "").lowercase()

        if (extension != "ttf" && extension != "otf") {
            Toast.makeText(
                this,
                R.string.font_upload_invalid,
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val fontDirectory = File(filesDir, "custom_fonts")
        if (!fontDirectory.exists() && !fontDirectory.mkdirs()) {
            Toast.makeText(
                this,
                R.string.font_upload_failed,
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val newFontFile = File(
            fontDirectory,
            "font_${System.currentTimeMillis()}.$extension"
        )

        try {
            val input = contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not open font file")

            input.use { inputStream ->
                newFontFile.outputStream().use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }

            Typeface.createFromFile(newFontFile)
        } catch (exception: Exception) {
            newFontFile.delete()
            Toast.makeText(
                this,
                R.string.font_upload_failed,
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val preferences = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val fonts = loadCustomFonts()

        val uploadedFont = UploadedFont(
            id = UUID.randomUUID().toString(),
            name = originalName,
            path = newFontFile.absolutePath
        )

        fonts.add(uploadedFont)

        preferences.edit {
            putString("custom_fonts", Gson().toJson(fonts))
            putString("font_family", "custom:${uploadedFont.id}")
        }

        Toast.makeText(
            this,
            R.string.font_upload_success,
            Toast.LENGTH_SHORT
        ).show()

        recreate()
    }

    private fun showFontSizeDialog(
        familyKey: String,
        onSaved: (Int) -> Unit
    ) {
        val preferences = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val preferenceKey = "font_size_multiplier_$familyKey"
        val currentMultiplier = preferences.getFloat(preferenceKey, 1f)

        val preview = TextView(this).apply {
            setTextColor(ColorHelper.getTextColor(this@FontSettingsActivity))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(20))
        }

        val seekBar = android.widget.SeekBar(this).apply {
            max = 100
            progress = ((currentMultiplier - 0.75f) * 100)
                .toInt()
                .coerceIn(0, 100)
        }

        fun updatePreview(progress: Int) {
            val multiplier = 0.75f + progress / 100f
            preview.text = getString(
                R.string.font_size_percent,
                (multiplier * 100).toInt()
            )
            preview.textSize = 16f * (multiplier / currentMultiplier)
        }

        updatePreview(seekBar.progress)

        seekBar.setOnSeekBarChangeListener(
            object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: android.widget.SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    updatePreview(progress)
                }

                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            }
        )

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
            addView(preview)
            addView(seekBar)
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.font_size_dialog_title)
            .setView(content)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val multiplier = 0.75f + seekBar.progress / 100f
                preferences.edit {
                    putFloat(preferenceKey, multiplier)
                }
                onSaved((multiplier * 100).toInt())
            }
            .show()
            .also { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun getLinkedMembersLabel(familyKey: String): String {
        val names = MemberHelper.loadAllPeople(this)
            .filter { it.linkedFontId == familyKey && !it.isArchived && !it.isSysmediaOnly }
            .map { it.name }

        return if (names.isEmpty()) {
            getString(R.string.font_linked_members_none)
        } else {
            getString(R.string.font_linked_members, names.joinToString(", "))
        }
    }

    private fun showFontMemberDialog(familyKey: String) {
        val people = MemberHelper.loadAllPeople(this)
        val appPreferences = getSharedPreferences("my_app", MODE_PRIVATE)

        val groups: List<Group> = try {
            Gson().fromJson(
                appPreferences.getString("groups_list", "[]"),
                object : TypeToken<List<Group>>() {}.type
            ) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val selectedIds = people
            .filter { it.linkedFontId == familyKey }
            .map { it.id }

        DialogHelper.showMemberSelectionDialog(
            this,
            getString(R.string.font_link_members),
            people,
            groups,
            selectedIds
        ) { newSelectedIds ->
            val allPeople = MemberHelper.loadAllPeople(this)

            allPeople.forEach { person ->
                if (person.linkedFontId == familyKey) {
                    person.linkedFontId = null
                }
                if (person.id in newSelectedIds) {
                    person.linkedFontId = familyKey
                }
            }

            MemberHelper.savePeople(this, allPeople)
            recreate()
        }
    }

    private fun loadCustomFonts(): MutableList<UploadedFont> {
        val preferences = getSharedPreferences("settings_prefs", MODE_PRIVATE)

        val fonts: MutableList<UploadedFont> = try {
            Gson().fromJson(
                preferences.getString("custom_fonts", "[]"),
                object : TypeToken<MutableList<UploadedFont>>() {}.type
            ) ?: mutableListOf()
        } catch (_: Exception) {
            mutableListOf()
        }

        val oldPath = preferences.getString("custom_font_path", null)
        if (!oldPath.isNullOrBlank() && File(oldPath).isFile &&
            fonts.none { it.path == oldPath }
        ) {
            val oldFont = UploadedFont(
                id = File(oldPath).name,
                name = preferences.getString("custom_font_name", null)
                    ?: getString(R.string.font_family_custom),
                path = oldPath
            )
            fonts.add(oldFont)

            preferences.edit {
                putString("custom_fonts", Gson().toJson(fonts))
                if (preferences.getString("font_family", null) == "custom") {
                    putString("font_family", "custom:${oldFont.id}")
                }
            }
        }

        return fonts.filter { File(it.path).isFile }.toMutableList()
    }

    private fun deleteCustomFont(font: UploadedFont) {
        val preferences = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val fonts = loadCustomFonts()
        fonts.removeAll { it.id == font.id }

        preferences.edit {
            putString("custom_fonts", Gson().toJson(fonts))

            if (preferences.getString("font_family", "system") == "custom:${font.id}") {
                putString("font_family", "system")
            }
        }

        val people = MemberHelper.loadAllPeople(this)
        people.filter { it.linkedFontId == "custom:${font.id}" }
            .forEach { it.linkedFontId = null }
        MemberHelper.savePeople(this, people)

        File(font.path).delete()
        recreate()
    }

    private fun getFontDisplayName(uri: Uri): String? {
        val cursor = contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )

        return cursor?.use {
            if (it.moveToFirst()) {
                it.getString(0)
            } else {
                null
            }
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
        supportInfoView.setTextColor(textColor)
        fontInspirationLink.setTextColor(buttonColor)

        uploadButton.backgroundTintList = ColorStateList.valueOf(buttonColor)
        uploadButton.setTextColor(ColorHelper.getBtnTextColor(this))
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