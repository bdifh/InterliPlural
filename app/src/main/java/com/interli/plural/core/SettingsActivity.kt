package com.interli.plural.core

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.content.Intent
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.edit
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.interli.plural.BuildConfig
import com.interli.plural.core.BackupHelper
import com.interli.plural.core.BaseActivity
import com.interli.plural.core.ColorHelper
import com.interli.plural.core.CustomFieldsActivity
import com.interli.plural.core.DialogHelper
import com.interli.plural.core.LocaleHelper
import com.interli.plural.core.NotificationReceiver
import com.interli.plural.core.PdfExportHelper
import com.interli.plural.core.ThemesActivity
import com.interli.plural.CustomField
import com.interli.plural.SysmediaPoll
import com.interli.plural.SysmediaPost
import com.interli.plural.DiaryNote
import com.interli.plural.features.member.MemberHelper
import com.interli.plural.features.mood.MoodActivity
import com.interli.plural.features.mood.MoodThemesActivity
import com.interli.plural.FrontSession
import com.interli.plural.Group
import com.interli.plural.Person
import com.interli.plural.R
import com.interli.plural.SysmediaProfile
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.Collections

class SettingsActivity : BaseActivity() {
    private var bgHex = "#373045"
    private var btnHex = "#C3A6F7"
    private var btnTextHex = "#21182A"
    private var frontHex = "#5C502E"
    private var textHex = ""
    private val moodColors = mutableListOf("#fffa94", "#54bd44", "#8844bd", "#4446bd", "#3a3a47")
    private var selectedLangCode = "en"
    private var selectedStartPage = "members"
    private var pendingInterliSelections: BooleanArray? = null
    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            uri?.let { performExport(it) }
        }
    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { showImportModeDialog(it) }
        }
    private val pdfLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            uri?.let { performPdfExport(it) }
        }
    private val daylioLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let { importFromDaylio(it) }
        }
    private val thirdPartyFileLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let { autoDetectAndImport(it) }
        }

    private val autoBackupFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION

                try {
                    contentResolver.takePersistableUriPermission(uri, takeFlags)
                    getSharedPreferences("settings_prefs", MODE_PRIVATE)
                        .edit()
                        .putString("auto_backup_tree_uri", uri.toString())
                        .apply()

                    Toast.makeText(
                        this,
                        R.string.auto_backup_folder_saved,
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        this,
                        getString(R.string.auto_backup_folder_error, e.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

    private var initialBg = ""
    private var initialBtn = ""
    private var initialBtnText = ""
    private var initialFront = ""
    private var initialText = ""
    private var initialMoods = listOf<String>()
    private var initialFieldsJson = ""
    private var initialStartPage = ""
    private var initialLang = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        bgHex = sharedPref.getString("bg_color", "#373045") ?: "#373045"
        btnHex = sharedPref.getString("btn_color", "#C3A6F7") ?: "#C3A6F7"
        btnTextHex = sharedPref.getString("btn_text_color", "#21182A") ?: "#21182A"
        frontHex = sharedPref.getString("front_color", "#5C502E") ?: "#5C502E"
        textHex = sharedPref.getString("text_color", "#B097AC") ?: "#B097AC"
        moodColors[0] = sharedPref.getString("mood_color_1", "#fffa94") ?: "#fffa94"
        moodColors[1] = sharedPref.getString("mood_color_2", "#54bd44") ?: "#54bd44"
        moodColors[2] = sharedPref.getString("mood_color_3", "#8844bd") ?: "#8844bd"
        moodColors[3] = sharedPref.getString("mood_color_4", "#4446bd") ?: "#4446bd"
        moodColors[4] = sharedPref.getString("mood_color_5", "#3a3a47") ?: "#3a3a47"
        selectedLangCode = sharedPref.getString("app_language", "en") ?: "en"
        val rawStartPage = sharedPref.getString("start_page", "members") ?: "members"
        selectedStartPage = when (rawStartPage.uppercase()) {
            "FRONT" -> "members"
            "STATS" -> "stats"
            "DIARY" -> "diary"
            "TODO" -> "todo"
            "MOOD" -> "mood"
            "CALENDAR" -> "calendar"
            else -> rawStartPage.lowercase()
        }
        captureInitialState()

        findViewById<Button>(R.id.btnChangeLanguage).setOnClickListener { showLanguageDialog() }
        findViewById<Button>(R.id.btnChangeFontSize).setOnClickListener { showFontSizeDialog() }
        findViewById<Button>(R.id.btnChangeFont).setOnClickListener {
            startActivity(android.content.Intent(this, FontSettingsActivity::class.java))
        }
        findViewById<Button>(R.id.btnChangeStartPage).setOnClickListener { showStartPageDialog() }
        findViewById<Button>(R.id.btnManagePages).setOnClickListener { showManagePagesDialog() }
        findViewById<Button>(R.id.btnManageNotifications).setOnClickListener { showNotificationSettingsDialog() }
        findViewById<Button>(R.id.btnManageThemes).setOnClickListener {
            startActivity(android.content.Intent(this, ThemesActivity::class.java))
        }
        findViewById<Button>(R.id.btnManageMoodThemes).setOnClickListener {
            startActivity(android.content.Intent(this, MoodThemesActivity::class.java))
        }
        findViewById<Button>(R.id.btnThemePriority).setOnClickListener {
            showThemePriorityDialog()
        }
        findViewById<Button>(R.id.btnManageCustomFields).setOnClickListener {
            startActivity(android.content.Intent(this, CustomFieldsActivity::class.java))
        }
        findViewById<Button>(R.id.btnConfigAutoBackup).setOnClickListener {
            showBackupManagementDialog()
        }
        val swEnableGifs = findViewById<SwitchCompat>(R.id.swEnableGifs)
        swEnableGifs?.isChecked = sharedPref.getBoolean("enable_gifs", true)
        swEnableGifs?.setOnCheckedChangeListener { _, isChecked ->
            sharedPref.edit().putBoolean("enable_gifs", isChecked).apply()
            MainApplication.setupCoil(this)
        }
        findViewById<Button>(R.id.btnSaveSettings).setOnClickListener {
            val langChanged = selectedLangCode != initialLang
            sharedPref.edit(commit = true) {
                putString("bg_color", bgHex)
                putString("btn_color", btnHex)
                putString("btn_text_color", btnTextHex)
                putString("front_color", frontHex)
                putString("text_color", textHex)
                putString("mood_color_1", moodColors[0])
                putString("mood_color_2", moodColors[1])
                putString("mood_color_3", moodColors[2])
                putString("mood_color_4", moodColors[3])
                putString("mood_color_5", moodColors[4])
                putString("app_language", selectedLangCode)
                putString("start_page", selectedStartPage)
                putBoolean("enable_gifs", findViewById<SwitchCompat>(R.id.swEnableGifs)?.isChecked ?: true)
            }
            getSharedPreferences("my_app", MODE_PRIVATE).edit(commit = true) {
                putString("mood_color_1", moodColors[0])
                putString("mood_color_2", moodColors[1])
                putString("mood_color_3", moodColors[2])
                putString("mood_color_4", moodColors[3])
                putString("mood_color_5", moodColors[4])
            }
            MainApplication.setupCoil(this)
            BackupHelper.updateAutoBackupSchedule(this)
            Toast.makeText(this, getString(R.string.settings_saved), Toast.LENGTH_SHORT).show()
            if (langChanged) {
                LocaleHelper.applyLocale(this)
                val intent = intent
                finish()
                startActivity(intent)
            } else {
                navigateToStartPage()
            }
        }
        findViewById<Button>(R.id.btnExport).setOnClickListener { showInterliExportDialog() }
        findViewById<Button>(R.id.btnImport).setOnClickListener {
            importLauncher.launch(
                arrayOf(
                    "application/json",
                    "application/zip"
                )
            )
        }
        findViewById<Button>(R.id.btnOpenImportDialog).setOnClickListener { showImportDialog() }
        findViewById<Button>(R.id.btnBulkMove).setOnClickListener { showBulkMoveDialog() }
        findViewById<Button>(R.id.btnViewArchived).setOnClickListener { showArchivedMembersDialog() }
        findViewById<Button>(R.id.btnPdfExport).setOnClickListener { showPdfExportDialog() }
        findViewById<Button>(R.id.btnRestoreDeleted).setOnClickListener {
            restoreClicks++
            if (restoreClicks >= 5) {
                restoreClicks = 0
                showRestoreMemberDialog()
            } else {
                Toast.makeText(this, getString(R.string.restore_archived_deleted_clicks, 5 - restoreClicks), Toast.LENGTH_SHORT).show()
            }
        }
        val mainMenu = findViewById<LinearLayout>(R.id.settingsMainMenu)
        val layoutGroup = findViewById<LinearLayout>(R.id.layoutSettingsGroup)
        val appSettingsGroup = findViewById<LinearLayout>(R.id.appSettingsGroup)
        val backupGroup = findViewById<LinearLayout>(R.id.backupSettingsGroup)
        val membersGroup = findViewById<LinearLayout>(R.id.memberSettingsGroup)
        val topAppBar =
            findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.topAppBar)
        val topAppBarTitle = topAppBar.getChildAt(0) as? TextView
        fun showGroup(group: LinearLayout, title: String) {
            mainMenu.visibility = View.GONE
            layoutGroup.visibility = View.GONE
            appSettingsGroup.visibility = View.GONE
            backupGroup.visibility = View.GONE
            membersGroup.visibility = View.GONE
            group.visibility = View.VISIBLE
            topAppBarTitle?.text = title
            topAppBar.setNavigationIcon(android.R.drawable.ic_menu_revert)
            topAppBar.setNavigationOnClickListener {
                showGroup(mainMenu, getString(R.string.settings))
                topAppBar.setNavigationIcon(android.R.drawable.ic_menu_sort_by_size)
                topAppBar.setNavigationOnClickListener {
                    findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.drawerLayout).openDrawer(
                        android.view.Gravity.LEFT
                    )
                }
            }
        }
        findViewById<Button>(R.id.btnCategoryLayout).setOnClickListener {
            showGroup(
                layoutGroup,
                getString(R.string.settings_category_layout)
            )
        }
        findViewById<Button>(R.id.btnCategoryAppSettings).setOnClickListener {
            showGroup(
                appSettingsGroup,
                getString(R.string.settings_category_app)
            )
        }
        findViewById<Button>(R.id.btnCategoryBackup).setOnClickListener {
            showGroup(
                backupGroup,
                getString(R.string.settings_category_backup)
            )
        }
        findViewById<Button>(R.id.btnCategoryMembers).setOnClickListener {
            showGroup(
                membersGroup,
                getString(R.string.settings_category_members)
            )
        }
        val btnDeleteData = Button(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            id = View.generateViewId()
            text = getString(R.string.action_delete_all, 8)
            setTextColor(Color.RED)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = 16.dpToPx()
                bottomMargin = 24.dpToPx()
            }
        }
        var deleteClicks = 0
        btnDeleteData.setOnClickListener {
            deleteClicks++
            if (deleteClicks >= 8) {
                showDeleteAllDataDialog()
                deleteClicks = 0
                btnDeleteData.text = getString(R.string.action_delete_all, 8)
            } else {
                btnDeleteData.text = getString(R.string.action_delete_all, 8 - deleteClicks)
            }
        }
        findViewById<LinearLayout>(R.id.deleteDataContainer).addView(btnDeleteData)
        setupNavigationDrawer()
        ColorHelper.applySettings(this)
        val tvVersion = findViewById<TextView>(R.id.tvVersion)
        val versionName = BuildConfig.VERSION_DISPLAYED
        tvVersion.text = getString(R.string.version_label, versionName)
        tvVersion.setTextColor(ColorHelper.getTextColor(this))
        val discordUrl = "https://discord.gg/kkUf7zjTYr"
        val btnColor = ColorHelper.getBtnColor(this)
        val discordListener = View.OnClickListener {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(discordUrl)
            )
            startActivity(intent)
        }
        findViewById<TextView>(R.id.tvDiscordLink2).apply {
            setOnClickListener(discordListener)
            setTextColor(btnColor)
        }
        findViewById<Button>(R.id.btnMemberRegistrationHistory).setOnClickListener {
            showMemberRegistrationHistoryDialog()
        }

        val btnSubsystemFronts = findViewById<Button>(R.id.btnToggleSubsystemFronts)
        fun updateSubsystemFrontsButton() {
            val isEnabled = getSharedPreferences("my_app", MODE_PRIVATE)
                .getBoolean("show_subsystem_fronts_frontpage", true)
            btnSubsystemFronts?.text = if (isEnabled) {
                getString(R.string.subsystem_fronts_btn_on)
            } else {
                getString(R.string.subsystem_fronts_btn_off)
            }
        }
        updateSubsystemFrontsButton()
        btnSubsystemFronts?.setOnClickListener {
            val current = getSharedPreferences("my_app", MODE_PRIVATE)
                .getBoolean("show_subsystem_fronts_frontpage", true)
            val updated = !current
            getSharedPreferences("my_app", MODE_PRIVATE).edit().putBoolean("show_subsystem_fronts_frontpage", updated).apply()
            getSharedPreferences("settings_prefs", MODE_PRIVATE).edit().putBoolean("show_subsystem_fronts_frontpage", updated).apply()
            updateSubsystemFrontsButton()
            Toast.makeText(this, if (updated) R.string.subsystem_fronts_enabled_toast else R.string.subsystem_fronts_disabled_toast, Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnManageStatistics)?.setOnClickListener {
            showManageStatisticsDialog()
        }
    }
    private fun showMemberRegistrationHistoryDialog() {
        val people = MemberHelper.loadAllPeople(this)
        val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
        val deletedLog = sharedPref.getString("deleted_members_log", "") ?: ""
        val sdf = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault())

        val historyItems = mutableListOf<String>()

        people.forEach { person ->
            val addedDate = person.addedTimestamp?.let { sdf.format(java.util.Date(it)) } ?: getString(R.string.history_unknown)
            historyItems.add("${person.name} -> " + getString(R.string.history_added, addedDate))

            if (person.isArchived && person.archivedTimestamp != null) {
                val archivedDate = sdf.format(java.util.Date(person.archivedTimestamp!!))
                historyItems.add("${person.name} -> " + getString(R.string.history_archived, archivedDate))
            }
        }

        if (deletedLog.isNotEmpty()) {
            deletedLog.split("\n").filter { it.isNotBlank() }.forEach {
                historyItems.add(it)
            }
        }

        val content = if (historyItems.isEmpty()) {
            getString(R.string.no_activities_found)
        } else {
            historyItems.sorted().joinToString("\n")
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.registration_history_title)
            .setMessage(content)
            .setPositiveButton(R.string.close, null)
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    override fun onBackPressed() {
        val mainMenu = findViewById<LinearLayout>(R.id.settingsMainMenu)
        if (mainMenu.visibility == View.GONE) {
            val layoutGroup = findViewById<LinearLayout>(R.id.layoutSettingsGroup)
            val appSettingsGroup = findViewById<LinearLayout>(R.id.appSettingsGroup)
            val backupGroup = findViewById<LinearLayout>(R.id.backupSettingsGroup)
            val membersGroup = findViewById<LinearLayout>(R.id.memberSettingsGroup)
            val topAppBar =
                findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.topAppBar)
            val topAppBarTitle = topAppBar.getChildAt(0) as? TextView
            mainMenu.visibility = View.VISIBLE
            layoutGroup.visibility = View.GONE
            appSettingsGroup.visibility = View.GONE
            backupGroup.visibility = View.GONE
            membersGroup.visibility = View.GONE
            topAppBarTitle?.text = getString(R.string.settings)
            topAppBar.setNavigationIcon(android.R.drawable.ic_menu_sort_by_size)
            topAppBar.setNavigationOnClickListener {
                findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.drawerLayout).openDrawer(
                    android.view.Gravity.LEFT
                )
            }
        } else {
            super.onBackPressed()
        }
    }

    private fun captureInitialState() {
        initialBg = bgHex
        initialBtn = btnHex
        initialBtnText = btnTextHex
        initialFront = frontHex
        initialText = textHex
        initialMoods = moodColors.toList()
        initialStartPage = selectedStartPage
        initialLang = selectedLangCode
    }

    private fun updatePreviews() {
        findViewById<View>(R.id.mood1Preview).setBackgroundColor(Color.parseColor(moodColors[0]))
        findViewById<View>(R.id.mood2Preview).setBackgroundColor(Color.parseColor(moodColors[1]))
        findViewById<View>(R.id.mood3Preview).setBackgroundColor(Color.parseColor(moodColors[2]))
        findViewById<View>(R.id.mood4Preview).setBackgroundColor(Color.parseColor(moodColors[3]))
        findViewById<View>(R.id.mood5Preview).setBackgroundColor(Color.parseColor(moodColors[4]))
    }

    private fun showColorDialog(
        title: String,
        currentHex: String,
        defaultHex: String,
        onColorChosen: (String) -> Unit
    ) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, 0)
        }
        val dialogPreview = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (40 * resources.displayMetrics.density).toInt()
            ).apply {
                bottomMargin = (16 * resources.displayMetrics.density).toInt()
            }
            try {
                setBackgroundColor(Color.parseColor(currentHex))
            } catch (_: Exception) {
                setBackgroundColor(Color.GRAY)
            }
        }
        container.addView(dialogPreview)
        val input = EditText(this).apply {
            setText(currentHex)
            hint = "#RRGGBB"
            isSingleLine = true
        }
        container.addView(input)
        val hsv = FloatArray(3)
        try {
            Color.colorToHSV(Color.parseColor(currentHex), hsv)
        } catch (_: Exception) {
        }
        val hueSeek = SeekBar(this).apply { max = 360; progress = hsv[0].toInt() }
        val satSeek = SeekBar(this).apply { max = 100; progress = (hsv[1] * 100).toInt() }
        val valSeek = SeekBar(this).apply { max = 100; progress = (hsv[2] * 100).toInt() }
        container.addView(TextView(this).apply {
            text = "Hue"; setPadding(
            0,
            8.dpToPx(),
            0,
            0
        ); setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        })
        container.addView(hueSeek)
        container.addView(TextView(this).apply {
            text = "Saturation"; setPadding(
            0,
            8.dpToPx(),
            0,
            0
        ); setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        })
        container.addView(satSeek)
        container.addView(TextView(this).apply {
            text = "Brightness"; setPadding(
            0,
            8.dpToPx(),
            0,
            0
        ); setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        })
        container.addView(valSeek)
        val btnReset = Button(this).apply {
            text = getString(R.string.action_reset)
            setOnClickListener {
                input.setText(defaultHex)
            }
        }
        container.addView(btnReset)
        val watcher = object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val hex = s.toString().trim()
                if (hex.matches(Regex("^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{8})$"))) {
                    try {
                        val color = Color.parseColor(hex)
                        dialogPreview.setBackgroundColor(color)
                        Color.colorToHSV(color, hsv)
                        hueSeek.progress = hsv[0].toInt()
                        satSeek.progress = (hsv[1] * 100).toInt()
                        valSeek.progress = (hsv[2] * 100).toInt()
                    } catch (_: Exception) {
                    }
                }
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        input.addTextChangedListener(watcher)
        val seekListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) {
                    hsv[0] = hueSeek.progress.toFloat()
                    hsv[1] = satSeek.progress / 100f
                    hsv[2] = valSeek.progress / 100f
                    val color = Color.HSVToColor(hsv)
                    dialogPreview.setBackgroundColor(color)
                    val hex = String.format("#%06X", (0xFFFFFF and color))
                    input.removeTextChangedListener(watcher)
                    input.setText(hex)
                    input.addTextChangedListener(watcher)
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        }
        hueSeek.setOnSeekBarChangeListener(seekListener)
        satSeek.setOnSeekBarChangeListener(seekListener)
        valSeek.setOnSeekBarChangeListener(seekListener)
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ -> onColorChosen(input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

    private fun showLanguageDialog() {
        val options =
            arrayOf(getString(R.string.language_english), getString(R.string.language_dutch))
        val codes = arrayOf("en", "nl")
        val currentIdx = codes.indexOf(selectedLangCode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.language)
            .setSingleChoiceItems(options, currentIdx) { d, i ->
                selectedLangCode = codes[i]
                d.dismiss()
            }
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showThemePriorityDialog() {
        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val currentPriority = sharedPref.getString("theme_priority", "newest") ?: "newest"
        val options = arrayOf(
            getString(R.string.theme_priority_newest),
            getString(R.string.theme_priority_oldest)
        )
        val codes = arrayOf("newest", "oldest")
        val currentIdx = codes.indexOf(currentPriority).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.theme_priority_title)
            .setSingleChoiceItems(options, currentIdx) { d, i ->
                sharedPref.edit { putString("theme_priority", codes[i]) }
                Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
                d.dismiss()
                ColorHelper.applySettings(this)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showStartPageDialog() {
        val sp = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val options = mutableListOf<String>()
        val codes = mutableListOf<String>()
        val pluralMaster = sp.getBoolean("module_fronting_enabled", true)
        val frontSub = sp.getBoolean("sub_front_page", true) && pluralMaster
        val relationsSub = sp.getBoolean("sub_relations_enabled", true) && pluralMaster
        val sysmediaSub = sp.getBoolean("module_sysmedia_enabled", true) && pluralMaster
        val moodMaster = sp.getBoolean("module_mood_enabled", true)
        val healthSub = sp.getBoolean("sub_health_enabled", true)
        val moodLogSub = sp.getBoolean("sub_mood_log_enabled", true) && moodMaster
        val moodInsightsSub = sp.getBoolean("sub_mood_insights", true) && moodMaster
        val notesEnabled = sp.getBoolean("module_notes_enabled", true)
        val todoEnabled = sp.getBoolean("module_todo_enabled", true)
        val calendarEnabled = sp.getBoolean("module_calendar_enabled", true)
        val subsystemSub = sp.getBoolean("sub_subsystems_enabled", true) && pluralMaster

        if (frontSub) {
            options.add(getString(R.string.front_page))
            codes.add("members")
            options.add(getString(R.string.statistics))
            codes.add("stats")
        }
        if (relationsSub) {
            options.add(getString(R.string.module_relations))
            codes.add("relations")
        }
        if (healthSub) {
            options.add(getString(R.string.health_title))
            codes.add("health")
        }
        if (moodLogSub) {
            options.add(getString(R.string.mood_tracker))
            codes.add("mood")
        }
        if (moodInsightsSub) {
            options.add(getString(R.string.mood_insights))
            codes.add("mood_insights")
        }
        if (notesEnabled) {
            options.add(getString(R.string.diary))
            codes.add("diary")
        }
        if (todoEnabled) {
            options.add(getString(R.string.todo))
            codes.add("todo")
        }
        if (calendarEnabled) {
            options.add(getString(R.string.calendar))
            codes.add("calendar")
        }
        if (sysmediaSub) {
            options.add(getString(R.string.sysmedia))
            codes.add("sysmedia")
        }
        if (subsystemSub) {
            options.add(getString(R.string.subsystem_page))
            codes.add("subsystem")
        }
        val currentIdx = codes.indexOf(selectedStartPage).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_start_page)
            .setSingleChoiceItems(options.toTypedArray(), currentIdx) { d, i ->
                selectedStartPage = codes[i]
                d.dismiss()
            }
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showManagePagesDialog() {
        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val hierarchy = listOf(
            ModuleGroup(
                "module_fronting_enabled", getString(R.string.module_fronting), listOf(
                    ModuleSub("sub_front_page", getString(R.string.front_page)),
                    ModuleSub("sub_statistics", getString(R.string.statistics)),
                    ModuleSub("sub_subsystems_enabled", getString(R.string.subsystem_page)),
                    ModuleSub("sub_who_am_i", getString(R.string.who_am_i)),
                    ModuleSub("sub_relations_enabled", getString(R.string.module_relations)),
                    ModuleSub("module_sysmedia_enabled", getString(R.string.sysmedia))
                )
            ),
            ModuleGroup("module_notes_enabled", getString(R.string.module_notes)),
            ModuleGroup("module_todo_enabled", getString(R.string.module_todo)),
            ModuleGroup("module_calendar_enabled", getString(R.string.module_calendar)),
            ModuleGroup("sub_health_enabled", getString(R.string.health_title)),
            ModuleGroup(
                "module_mood_enabled", getString(R.string.module_mood), listOf(
                    ModuleSub("sub_mood_log_enabled", getString(R.string.mood_tracker)),
                    ModuleSub("sub_mood_stats_enabled", getString(R.string.mood_stats)),
                    ModuleSub("sub_mood_insights", getString(R.string.mood_insights))
                )
            )
        )
        val scrollView = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p)
        }
        scrollView.addView(container)
        val allChecks = mutableMapOf<String, CheckBox>()
        hierarchy.forEach { group ->
            val groupCheck = CheckBox(this).apply {
                text = group.label
                isChecked = sharedPref.getBoolean(group.key, true)
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8.dpToPx() }
            }
            container.addView(groupCheck)
            allChecks[group.key] = groupCheck
            if (group.subs.isNotEmpty()) {
                val subContainer = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding((32 * resources.displayMetrics.density).toInt(), 0, 0, 0)
                    visibility = if (groupCheck.isChecked) View.VISIBLE else View.GONE
                }
                container.addView(subContainer)
                group.subs.forEach { sub ->
                    val subCheck = CheckBox(this).apply {
                        text = sub.label
                        isChecked = sharedPref.getBoolean(sub.key, true)
                        setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
                    }
                    subContainer.addView(subCheck)
                    allChecks[sub.key] = subCheck
                }
                groupCheck.setOnCheckedChangeListener { _, isChecked ->
                    subContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
                }
            }
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.action_manage_pages)
            .setView(scrollView)
            .setPositiveButton(R.string.save) { _, _ ->
                sharedPref.edit {
                    allChecks.forEach { (key, cb) ->
                        putBoolean(key, cb.isChecked)
                    }
                }
                recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private data class ModuleGroup(
        val key: String,
        val label: String,
        val subs: List<ModuleSub> = emptyList()
    )

    private data class ModuleSub(val key: String, val label: String)

    private fun showNotificationSettingsDialog() {
        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val frontEnabled = sharedPref.getBoolean("front_notif_enabled", true)
        val todoEnabled = sharedPref.getBoolean("todo_notif_enabled", true)
        val sysmailEnabled = sharedPref.getBoolean("sysmail_notif_enabled", true)
        val sysmediaNotisEnabled = sharedPref.getBoolean("sysmedia_notif_enabled", true)
        val sysmediaDmsEnabled = sharedPref.getBoolean("sysmedia_dm_notif_enabled", true)
        val moodEnabled = sharedPref.getBoolean("mood_notif_enabled", false)
        val timesJson = sharedPref.getString("mood_notif_times", "[]") ?: "[]"
        val moodTimes: MutableList<String> = try {
            Gson().fromJson(timesJson, object : TypeToken<MutableList<String>>() {}.type)
                ?: mutableListOf()
        } catch (_: Exception) {
            mutableListOf()
        }
        val scrollView = androidx.core.widget.NestedScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p)
        }
        scrollView.addView(layout)
        val swFront = SwitchCompat(this).apply {
            text = getString(R.string.notification_front_toggle)
            isChecked = frontEnabled
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }
        layout.addView(swFront)
        val swTodo = SwitchCompat(this).apply {
            text = getString(R.string.notification_todo_toggle)
            isChecked = todoEnabled
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }
        layout.addView(swTodo)
        val swSysmediaNotis = SwitchCompat(this).apply {
            text = getString(R.string.notification_sysmedia_notif_toggle)
            isChecked = sysmediaNotisEnabled
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }
        layout.addView(swSysmediaNotis)

        val swSysmediaDms = SwitchCompat(this).apply {
            text = getString(R.string.notification_sysmedia_dm_toggle)
            isChecked = sysmediaDmsEnabled
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }
        layout.addView(swSysmediaDms)

        val swSysmail = SwitchCompat(this).apply {
            text = getString(R.string.notification_sysmail_toggle)
            isChecked = sysmailEnabled
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }
        layout.addView(swSysmail)

        val swMood = SwitchCompat(this).apply {
            text = getString(R.string.notification_mood_toggle)
            isChecked = moodEnabled
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        layout.addView(swMood)

        val timesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (moodEnabled) View.VISIBLE else View.GONE
        }
        layout.addView(timesContainer)

        fun refreshTimes() {
            timesContainer.removeAllViews()
            val label = TextView(this).apply {
                text = getString(R.string.notification_times_label)
                setPadding(0, 16, 0, 8)
                alpha = 0.7f
            }
            timesContainer.addView(label)
            moodTimes.sorted().forEach { time ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(0, 4, 0, 4)
                }
                val tv = TextView(this).apply {
                    text = time
                    textSize = 18f
                    layoutParams =
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
                }
                row.addView(tv)
                val btnRemove =
                    Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                        text = getString(R.string.action_remove_notification)
                        setTextColor(Color.RED)
                        setOnClickListener {
                            moodTimes.remove(time)
                            refreshTimes()
                        }
                    }
                row.addView(btnRemove)
                timesContainer.addView(row)
            }
            val btnAdd = Button(this).apply {
                text = getString(R.string.action_add_notification)
                setOnClickListener {
                    val cal = Calendar.getInstance()
                    android.app.TimePickerDialog(this@SettingsActivity, { _, h, m ->
                        val newTime = String.format("%02d:%02d", h, m)
                        if (!moodTimes.contains(newTime)) {
                            moodTimes.add(newTime)
                            refreshTimes()
                        }
                    }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
                }
            }
            timesContainer.addView(btnAdd)
        }
        refreshTimes()
        swMood.setOnCheckedChangeListener { _, isChecked ->
            timesContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.settings_section_notifications)
            .setView(scrollView)
            .setPositiveButton(R.string.save) { _, _ ->
                sharedPref.edit {
                    putBoolean("front_notif_enabled", swFront.isChecked)
                    putBoolean("todo_notif_enabled", swTodo.isChecked)
                    putBoolean("sysmail_notif_enabled", swSysmail.isChecked)
                    putBoolean("sysmedia_notif_enabled", swSysmediaNotis.isChecked)
                    putBoolean("sysmedia_dm_notif_enabled", swSysmediaDms.isChecked)
                    putBoolean("mood_notif_enabled", swMood.isChecked)
                    putString("mood_notif_times", Gson().toJson(moodTimes))
                }
                NotificationReceiver.cancelAllMoodAlarms(this)
                if (swMood.isChecked) NotificationReceiver.rescheduleAlarms(this)
                Toast.makeText(this, getString(R.string.settings_saved), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

private fun performExport(uri: Uri) {
    contentResolver.openOutputStream(uri)?.use {
        BackupHelper.createBackupZip(this, it, pendingInterliSelections)
    }
    pendingInterliSelections = null
    Toast.makeText(this, getString(R.string.backup_saved), Toast.LENGTH_SHORT).show()
}


private var pendingPdfSelections: BooleanArray? = null
    private var pendingPdfStart: Long? = null
    private var pendingPdfEnd: Long? = null

    private fun showPdfExportDialog() {
        val items = arrayOf(
            getString(R.string.export_front_data),
            getString(R.string.export_mood_data),
            getString(R.string.export_notes_data),
            getString(R.string.export_todo_data),
            getString(R.string.module_relations),
            getString(R.string.calendar),
            getString(R.string.subsystem_page)
        )
        val selected = booleanArrayOf(true, true, true, true, true, true, true)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 16.dpToPx(), 24.dpToPx(), 8.dpToPx())
        }
        val tvPeriodLabel = TextView(this).apply {
            text = getString(R.string.stats_period)
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
            setPadding(0, 0, 0, 8.dpToPx())
        }
        container.addView(tvPeriodLabel)
        val spinner = Spinner(this)
        val periods = arrayOf(
            getString(R.string.period_all_time),
            getString(R.string.period_custom)
        )
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, periods)
        container.addView(spinner)
        val dateContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 8.dpToPx(), 0, 0)
        }
        container.addView(dateContainer)
        var tempStart: Long? = null
        var tempEnd: Long? = null
        val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val btnStart = Button(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = getString(R.string.start_date)
            setOnClickListener {
                val cal = Calendar.getInstance()
                android.app.DatePickerDialog(this@SettingsActivity, { _, y, m, d ->
                    cal.set(y, m, d, 0, 0, 0)
                    tempStart = cal.timeInMillis
                    text = "${getString(R.string.start_date)}: ${sdf.format(cal.time)}"
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
                    .show()
            }
        }
        dateContainer.addView(btnStart)
        val btnEnd = Button(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = getString(R.string.end_date)
            setOnClickListener {
                val cal = Calendar.getInstance()
                android.app.DatePickerDialog(this@SettingsActivity, { _, y, m, d ->
                    cal.set(y, m, d, 23, 59, 59)
                    tempEnd = cal.timeInMillis
                    text = "${getString(R.string.end_date)}: ${sdf.format(cal.time)}"
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
                    .show()
            }
        }
        dateContainer.addView(btnEnd)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                dateContainer.visibility = if (position == 1) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.export_pdf_title)
            .setMultiChoiceItems(items, selected) { _, which, isChecked ->
                selected[which] = isChecked
            }
            .setView(container)
            .setPositiveButton(R.string.action_export) { _, _ ->
                pendingPdfSelections = selected
                if (spinner.selectedItemPosition == 1) {
                    pendingPdfStart = tempStart
                    pendingPdfEnd = tempEnd
                } else {
                    pendingPdfStart = null
                    pendingPdfEnd = null
                }
                pdfLauncher.launch("plural_export.pdf")
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

    private fun performPdfExport(uri: Uri) {
        val selections = pendingPdfSelections ?: booleanArrayOf(true, true, true, true, true)
        PdfExportHelper.exportFullDataToPdf(this, uri, selections, pendingPdfStart, pendingPdfEnd)
        pendingPdfSelections = null
        pendingPdfStart = null
        pendingPdfEnd = null
    }

    private fun showImportModeDialog(uri: Uri) {
        val options = arrayOf(
            getString(R.string.backup_import_replace),
            getString(R.string.backup_import_merge)
        )

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.backup_import_mode_title)
            .setItems(options) { _, which ->
                val mode = if (which == 0) {
                    BackupHelper.ImportMode.REPLACE
                } else {
                    BackupHelper.ImportMode.MERGE
                }
                performImport(uri, mode)
            }
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }


    private fun performImport(uri: Uri, mode: BackupHelper.ImportMode) {
        contentResolver.openInputStream(uri)?.use { stream ->
            BackupHelper.restoreBackup(this, stream, mode)
            Toast.makeText(this, getString(R.string.backup_imported), Toast.LENGTH_LONG).show()
            recreate()
        }
    }

    private fun showImportDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_3rd_party_import, null)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.action_3rd_party_import)
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .create()
        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val etPkToken = view.findViewById<EditText>(R.id.etPkToken)
        etPkToken.setText(sharedPref.getString("pk_token", ""))

        // 1. PluralKit API Token Sync
        view.findViewById<Button>(R.id.btnImportPk).setOnClickListener {
            val token = etPkToken.text.toString()
            sharedPref.edit().putString("pk_token", token).apply()
            importFromPluralKit(token)
            dialog.dismiss()
        }

        // 2. Universal plural ZIP / JSON: SP, PluralSpace, Plural Star, Hivemind, PK JSON)
        view.findViewById<Button>(R.id.btnImport3rdPartyFile).setOnClickListener {
            thirdPartyFileLauncher.launch("*/*")
            dialog.dismiss()
        }

        // 3. Daylio CSV import
        view.findViewById<Button>(R.id.btnImportDaylio).setOnClickListener {
            daylioLauncher.launch("*/*")
            dialog.dismiss()
        }

        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
        etPkToken.setTextColor(ColorHelper.getTextColor(this))
    }

    private fun autoDetectAndImport(uri: Uri) {
        Thread {
            try {
                var isZip = false
                var hasDataJsonInZip = false
                var isPluralSpaceZip = false

                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        java.util.zip.ZipInputStream(input).use { zis ->
                            var entry = zis.nextEntry

                            while (entry != null) {
                                isZip = true
                                val fileName = entry.name
                                    .substringAfterLast('/')
                                    .substringAfterLast('\\')

                                if (fileName.equals("data.json", ignoreCase = true) && !entry.isDirectory) {
                                    hasDataJsonInZip = true

                                    val jsonText = zis.readBytes().toString(Charsets.UTF_8)
                                    val root = try {
                                        Gson().fromJson(
                                            jsonText,
                                            object : TypeToken<Map<String, Any>>() {}.type
                                        ) as? Map<String, Any>
                                    } catch (_: Exception) {
                                        null
                                    }

                                    isPluralSpaceZip =
                                        root?.containsKey("members") == true &&
                                                root.containsKey("fronts") &&
                                                root.containsKey("member_relationships")

                                    break
                                }

                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    }
                } catch (_: Exception) {
                    isZip = false
                }

                if (isZip) {
                    if (hasDataJsonInZip) {
                        if (isPluralSpaceZip) {
                            importFromPluralSpace(uri)
                        } else {
                            importFromPluralStar(uri)
                        }
                    } else {
                        importSpAvatars(uri)
                    }
                    return@Thread
                }

                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (text.isNullOrBlank()) {
                    runOnUiThread { Toast.makeText(this, getString(R.string.import_empty_file), Toast.LENGTH_SHORT).show() }
                    return@Thread
                }

                var parsedJson: Any? = null
                try {
                    parsedJson = Gson().fromJson(text, object : TypeToken<Any>() {}.type)
                } catch (_: Exception) {
                    parsedJson = null
                }

                if (parsedJson is Map<*, *>) {
                    @Suppress("UNCHECKED_CAST")
                    val root = parsedJson as Map<String, Any>

                    if (root.containsKey("tid_alters") || root.containsKey("tid_tracker") || root.containsKey("tid_fronting")) {
                        runOnUiThread { processPsImport(root) }
                        return@Thread
                    }

                    val appName = root["app"] as? String

                    if (
                        appName.equals("BerryTree", ignoreCase = true) &&
                        root.containsKey("members") &&
                        root.containsKey("front_entries")
                    ) {
                        importFromBerryTreeJson(uri)
                        return@Thread
                    }

                    if (
                        root.containsKey("alters") ||
                        root.containsKey("subsystems") ||
                        root.containsKey("front_entries") ||
                        root.containsKey("journal_entries")
                    ) {
                        runOnUiThread { processHivemindImport(root) }
                        return@Thread
                    }

                    if (root.containsKey("switches")) {
                        importFromPkJson(uri)
                        return@Thread
                    }

                    val membersList = root["members"] as? List<Map<String, Any>>
                    if (membersList != null && membersList.isNotEmpty()) {
                        val firstMember = membersList[0]
                        if (firstMember.containsKey("avatar_url") || firstMember.containsKey("proxy_tags") || firstMember.containsKey("keep_proxy")) {
                            importFromPkJson(uri)
                        } else {
                            importFromSpJson(uri)
                        }
                        return@Thread
                    }

                    if (root.containsKey("frontHistory")) {
                        importFromSpJson(uri)
                        return@Thread
                    }

                    importFromSpJson(uri)
                    return@Thread
                } else if (parsedJson is List<*>) {
                    @Suppress("UNCHECKED_CAST")
                    val list = parsedJson as List<Map<String, Any>>
                    if (list.isNotEmpty()) {
                        val firstMember = list[0]
                        if (firstMember.containsKey("avatar_url") || firstMember.containsKey("proxy_tags")) {
                            processPkMembers(list)
                        } else {
                            processSpMembers(list)
                        }
                    } else {
                        runOnUiThread { Toast.makeText(this, getString(R.string.import_empty_file), Toast.LENGTH_SHORT).show() }
                    }
                    return@Thread
                }

                if (text.contains(",") || text.contains(";")) {
                    importFromDaylio(uri)
                    return@Thread
                }

                runOnUiThread { Toast.makeText(this, getString(R.string.import_unknown_format), Toast.LENGTH_SHORT).show() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, getString(R.string.import_error, e.message ?: ""), Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun importFromBerryTreeJson(uri: Uri) {
        Thread {
            try {
                val result = BerryTreeImporter(this).import(uri)

                runOnUiThread {
                    Toast.makeText(
                        this,
                        "BerryTree import: ${result.members} members, " +
                                "${result.fronts} front entries, ${result.notes} notes, " +
                                "${result.fields} field values, ${result.groups} folders, " +
                                "${result.relationships} relationships",
                        Toast.LENGTH_LONG
                    ).show()
                    recreate()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "BerryTree import failed: ${e.message ?: "Unknown error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun findMemberMatching(people: List<Person>, id: String?, name: String?): Person? {
        if (!id.isNullOrEmpty()) {
            val byManualId = people.find { it.manualId == id }
            if (byManualId != null) return byManualId
            val byId = people.find { it.id == id }
            if (byId != null) return byId
        }
        if (!name.isNullOrEmpty()) {
            val byName = people.find { it.name.equals(name, ignoreCase = true) }
            if (byName != null) return byName
        }
        return null
    }

    private fun processFrontHistory(historyData: List<Map<String, Any>>, people: List<Person>) {
        val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
        val sessionsJson = sharedPref.getString("sessions_list", "[]") ?: "[]"
        val sessions: MutableList<FrontSession> =
            Gson().fromJson(sessionsJson, object : TypeToken<MutableList<FrontSession>>() {}.type)
                ?: mutableListOf()
        var count = 0

        historyData.forEach { entry ->
            val start = (entry["startTime"] as? Number)?.toLong() ?: (entry["start"] as? Number)?.toLong() ?: (entry["timestamp"] as? Number)?.toLong() ?: 0L
            if (start > 0) {
                val memberId = entry["member"] as? String ?: entry["memberId"] as? String ?: entry["alterId"] as? String
                val memberName = entry["memberName"] as? String
                val endTime = (entry["endTime"] as? Number)?.toLong() ?: (entry["end"] as? Number)?.toLong()
                val note = entry["note"] as? String

                val person = findMemberMatching(people, memberId, memberName)
                if (person != null) {
                    if (sessions.none { it.startTime == start && it.personId == person.id }) {
                        sessions.add(FrontSession(person.name, start, if (endTime != null && endTime > 0) endTime else null, person.id, note))
                        count++
                    }
                }
            }
        }
        if (count > 0) {
            sharedPref.edit().putString("sessions_list", Gson().toJson(sessions)).apply()
        }
    }

    private fun importFromSimplyPlural(tokenInput: String) {
        val token = tokenInput.trim()
        if (token.isBlank()) {
            Toast.makeText(this, getString(R.string.error_enter_token), Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            try {
                val meUrl = URL("https://api.apparyllis.com/v1/me")
                val meConn = meUrl.openConnection() as HttpURLConnection
                meConn.requestMethod = "GET"
                meConn.setRequestProperty("Authorization", token)
                if (meConn.responseCode == 200) {
                    val meJson = meConn.inputStream.bufferedReader().use { it.readText() }
                    val meData = Gson().fromJson<Map<String, Any>>(meJson, object : TypeToken<Map<String, Any>>() {}.type)
                    val userId = meData["id"] as? String
                    if (userId != null) {
                        val url = URL("https://api.apparyllis.com/v1/members/$userId")
                        val conn = url.openConnection() as HttpURLConnection
                        conn.setRequestProperty("Authorization", token)
                        if (conn.responseCode == 200) {
                            val json = conn.inputStream.bufferedReader().use { it.readText() }
                            val spMembers: List<Map<String, Any>> = Gson().fromJson(json, object : TypeToken<List<Map<String, Any>>>() {}.type)

                            val people = loadPeopleList()
                            spMembers.forEach { spm ->
                                val id = spm["_id"] as? String ?: spm["id"] as? String ?: ""
                                val content = spm["content"] as? Map<*, *>
                                val name = content?.get("name") as? String ?: spm["name"] as? String ?: "SP Member"
                                if (id.isNotEmpty() && people.none { it.manualId == id }) {
                                    people.add(Person(name = name, manualId = id))
                                }
                            }
                            MemberHelper.savePeople(this, people)

                            val hUrl = URL("https://api.apparyllis.com/v1/fronthistory/$userId")
                            val hConn = hUrl.openConnection() as HttpURLConnection
                            hConn.setRequestProperty("Authorization", token)
                            if (hConn.responseCode == 200) {
                                val hJson = hConn.inputStream.bufferedReader().use { it.readText() }
                                val historyData: List<Map<String, Any>> = Gson().fromJson(hJson, object : TypeToken<List<Map<String, Any>>>() {}.type)
                                runOnUiThread {
                                    processFrontHistory(historyData, people)
                                    Toast.makeText(this, getString(R.string.import_members_history_success), Toast.LENGTH_SHORT).show()
                                    recreate()
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun importFromPluralKit(token: String) {
        if (token.isBlank()) {
            Toast.makeText(this, getString(R.string.error_enter_token), Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            try {
                val url = URL("https://api.pluralkit.me/v2/systems/@me/members")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("Authorization", token)
                if (conn.responseCode == 200) {
                    val json = conn.inputStream.bufferedReader().use { it.readText() }
                    val pkMembers = Gson().fromJson<List<Map<String, Any>>>(json, object : TypeToken<List<Map<String, Any>>>() {}.type)

                    val people = loadPeopleList()
                    pkMembers.forEach { pkm ->
                        val pkId = pkm["id"] as? String ?: ""
                        val name = pkm["name"] as? String ?: "PK Member"
                        if (pkId.isNotEmpty() && people.none { it.manualId == pkId }) {
                            val desc = pkm["description"] as? String ?: ""
                            val avatar = pkm["avatar_url"] as? String
                            val colorHex = pkm["color"] as? String
                            var profileColor = -6934396
                            if (!colorHex.isNullOrBlank()) {
                                try {
                                    val formattedHex = if (colorHex.startsWith("#")) colorHex else "#$colorHex"
                                    profileColor = android.graphics.Color.parseColor(formattedHex)
                                } catch (_: Exception) {}
                            }
                            val initialHandle = name.replace(" ", "_").lowercase().replace(Regex("[^a-z0-9_]"), "")
                            people.add(Person(name = name, manualId = pkId, profileInfo = desc, profilePictureUri = avatar, profileColor = profileColor, sysmediaProfile = SysmediaProfile(handle = initialHandle)))
                        }
                    }
                    MemberHelper.savePeople(this@SettingsActivity, people)

                    val swUrl = URL("https://api.pluralkit.me/v2/systems/@me/switches")
                    val swConn = swUrl.openConnection() as HttpURLConnection
                    swConn.setRequestProperty("Authorization", token)
                    if (swConn.responseCode == 200) {
                        val swJson = swConn.inputStream.bufferedReader().use { it.readText() }
                        val switches = Gson().fromJson<List<Map<String, Any>>>(swJson, object : TypeToken<List<Map<String, Any>>>() {}.type)

                        val historyEntries = mutableListOf<Map<String, Any>>()
                        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                        val sortedSwitches = switches.sortedBy { it["timestamp"] as? String }

                        for (i in sortedSwitches.indices) {
                            val current = sortedSwitches[i]
                            val next = if (i + 1 < sortedSwitches.size) sortedSwitches[i + 1] else null
                            val startStr = current["timestamp"] as? String ?: continue
                            val startTime = try { sdf.parse(startStr.substringBefore('.').substringBefore('Z'))?.time ?: 0L } catch (_: Exception) { 0L }
                            if (startTime == 0L) continue

                            val endTime = next?.get("timestamp")?.let { ts ->
                                try { sdf.parse((ts as String).substringBefore('.').substringBefore('Z'))?.time } catch (_: Exception) { null }
                            }

                            (current["members"] as? List<String>)?.forEach { mid ->
                                historyEntries.add(mapOf("startTime" to startTime, "endTime" to (endTime ?: 0L), "memberId" to mid))
                            }
                        }

                        runOnUiThread {
                            processFrontHistory(historyEntries, people)
                            Toast.makeText(this, getString(R.string.import_members_history_success), Toast.LENGTH_SHORT).show()
                            recreate()
                        }
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun importFromSpJson(uri: Uri) {
        Thread {
            try {
                val json = contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    ?: throw IllegalStateException("Could not read the selected file")

                val root = Gson().fromJson(
                    json,
                    object : TypeToken<Map<String, Any>>() {}.type
                ) as Map<String, Any>

                runOnUiThread {
                    try {
                        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
                        val settingsPrefs = getSharedPreferences("settings_prefs", MODE_PRIVATE)
                        val gson = Gson()
                        val people = loadPeopleList()

                        fun map(value: Any?): Map<String, Any?> =
                            value as? Map<String, Any?> ?: emptyMap()

                        fun list(value: Any?): List<Map<String, Any?>> =
                            (value as? List<*>)?.mapNotNull { it as? Map<String, Any?> }
                                ?: emptyList()

                        fun string(value: Any?): String? =
                            value as? String

                        fun long(value: Any?): Long? =
                            (value as? Number)?.toLong()

                        fun color(value: Any?, fallback: Int): Int =
                            try {
                                val raw = value as? String
                                if (raw.isNullOrBlank()) fallback
                                else android.graphics.Color.parseColor(
                                    if (raw.startsWith("#")) raw else "#$raw"
                                )
                            } catch (_: Exception) {
                                fallback
                            }

                        val personBySourceId = mutableMapOf<String, Person>()
                        val spMembers = list(root["members"])

                        spMembers.forEach { source ->
                            val sourceId = string(source["_id"]) ?: string(source["id"]) ?: return@forEach
                            val existing = people.firstOrNull { it.manualId == sourceId }
                            val name = string(source["name"]) ?: "SP Member"
                            val person = existing ?: Person(name = name, manualId = sourceId).also {
                                people.add(it)
                            }

                            person.name = name
                            person.manualId = sourceId
                            person.profileInfo = string(source["desc"]).orEmpty()
                            person.profileColor = color(source["color"], person.profileColor)

                            val pronouns = string(source["pronouns"]).orEmpty()
                            if (pronouns.isNotBlank()) {
                                person.profileInfo =
                                    if (person.profileInfo.isBlank()) pronouns
                                    else "$pronouns\n${person.profileInfo}"
                            }

                            person.isArchived = source["archived"] as? Boolean ?: person.isArchived
                            personBySourceId[sourceId] = person
                        }

                        val existingFields: MutableList<CustomField> =
                            gson.fromJson(
                                settingsPrefs.getString("custom_fields", "[]"),
                                object : TypeToken<MutableList<CustomField>>() {}.type
                            ) ?: mutableListOf()

                        val sourceFieldById = mutableMapOf<String, CustomField>()
                        list(root["customFields"]).forEach { source ->
                            val sourceId = string(source["_id"]) ?: return@forEach
                            val sourceName = string(source["name"]) ?: return@forEach

                            val field = existingFields.firstOrNull {
                                it.id == sourceId || it.name.equals(sourceName, ignoreCase = true)
                            } ?: CustomField(
                                id = sourceId,
                                name = sourceName,
                                template = ""
                            ).also { existingFields.add(it) }

                            sourceFieldById[sourceId] = field
                        }

                        spMembers.forEach { source ->
                            val sourceId = string(source["_id"]) ?: string(source["id"]) ?: return@forEach
                            val person = personBySourceId[sourceId] ?: return@forEach
                            val info = map(source["info"])

                            info.forEach { (fieldId, rawValue) ->
                                val value = rawValue?.toString()?.trim().orEmpty()
                                if (value.isNotEmpty()) {
                                    val field = sourceFieldById[fieldId]
                                    val targetKey = field?.getUniqueId() ?: fieldId
                                    person.safeCustomFields[targetKey] = value
                                }
                            }
                        }

                        val groups: MutableList<Group> =
                            gson.fromJson(
                                prefs.getString("groups_list", "[]"),
                                object : TypeToken<MutableList<Group>>() {}.type
                            ) ?: mutableListOf()

                        list(root["groups"]).forEach { source ->
                            val sourceGroupId = string(source["_id"]) ?: return@forEach
                            val sourceName = string(source["name"]) ?: "SP Group"
                            val group = groups.firstOrNull {
                                it.name.equals(sourceName, ignoreCase = true)
                            } ?: Group(name = sourceName).also { groups.add(it) }

                            val memberIds = source["members"] as? List<*> ?: emptyList<Any>()
                            memberIds.forEach { rawMemberId ->
                                val sourceMemberId = rawMemberId as? String ?: return@forEach
                                val person = personBySourceId[sourceMemberId] ?: return@forEach
                                if (!person.safeGroupIds.contains(group.id)) {
                                    person.safeGroupIds.add(group.id)
                                }
                            }
                        }

                        MemberHelper.savePeople(this, people)
                        prefs.edit().putString("groups_list", gson.toJson(groups)).apply()
                        settingsPrefs.edit()
                            .putString("custom_fields", gson.toJson(existingFields))
                            .apply()

                        val existingSessions: MutableList<FrontSession> =
                            gson.fromJson(
                                prefs.getString("sessions_list", "[]"),
                                object : TypeToken<MutableList<FrontSession>>() {}.type
                            ) ?: mutableListOf()

                        var importedSessions = 0
                        list(root["frontHistory"]).forEach { source ->
                            val sourceMemberId = string(source["member"]) ?: return@forEach
                            val person = personBySourceId[sourceMemberId] ?: return@forEach
                            val start = long(source["startTime"]) ?: return@forEach
                            if (start <= 0L) return@forEach

                            val end = long(source["endTime"])
                                ?.takeIf { it > 0L }

                            if (existingSessions.none {
                                    it.startTime == start && it.personId == person.id
                                }) {
                                existingSessions.add(
                                    FrontSession(
                                        personName = person.name,
                                        startTime = start,
                                        endTime = end,
                                        personId = person.id
                                    )
                                )
                                importedSessions++
                            }
                        }

                        people.forEach { it.isFront = false }

                        val sharedFront = list(root["sharedFront"]).firstOrNull()
                        val currentFronterNames =
                            sharedFront?.get("fronters") as? List<*>
                                ?: emptyList<Any>()

                        currentFronterNames.forEach { rawName ->
                            val name = rawName as? String ?: return@forEach
                            people.firstOrNull {
                                it.name.equals(name, ignoreCase = true)
                            }?.isFront = true
                        }

                        existingSessions
                            .filter { it.endTime == null }
                            .forEach { session ->
                                people.firstOrNull { it.id == session.personId }?.isFront = true
                            }

                        MemberHelper.savePeople(this, people)
                        prefs.edit()
                            .putString("sessions_list", gson.toJson(existingSessions))
                            .apply()

                        val posts: MutableList<SysmediaPost> =
                            gson.fromJson(
                                prefs.getString("sysmedia_posts", "[]"),
                                object : TypeToken<MutableList<SysmediaPost>>() {}.type
                            ) ?: mutableListOf()

                        var importedPolls = 0
                        list(root["polls"]).forEach { source ->
                            val sourceId = string(source["_id"]) ?: return@forEach
                            if (posts.any { it.content.startsWith("[SP poll $sourceId]") }) {
                                return@forEach
                            }

                            val title = string(source["name"]) ?: "Simply Plural poll"
                            val description = string(source["desc"]).orEmpty()
                            val voteList = source["votes"] as? List<*> ?: emptyList<Any>()
                            val yesCount = voteList.count {
                                map(it)["vote"].toString().equals("yes", ignoreCase = true)
                            }
                            val noCount = voteList.count {
                                map(it)["vote"].toString().equals("no", ignoreCase = true)
                            }

                            posts.add(
                                SysmediaPost(
                                    senderId = people.firstOrNull { it.isFront }?.id
                                        ?: people.firstOrNull()?.id
                                        ?: "import",
                                    content = "[SP poll $sourceId] $title" +
                                            if (description.isBlank()) "" else "\n\n$description",
                                    timestamp = long(source["lastOperationTime"])
                                        ?: System.currentTimeMillis(),
                                    poll = SysmediaPoll(
                                        options = mutableListOf("Yes", "No"),
                                        votes = mutableMapOf(
                                            "0" to yesCount,
                                            "1" to noCount
                                        )
                                    )
                                )
                            )
                            importedPolls++
                        }

                        prefs.edit().putString("sysmedia_posts", gson.toJson(posts)).apply()

                        Toast.makeText(
                            this,
                            "Simply Plural import: ${people.size} members, " +
                                    "$importedSessions front sessions, $importedPolls polls",
                            Toast.LENGTH_LONG
                        ).show()
                        recreate()
                    } catch (e: Exception) {
                        Toast.makeText(
                            this,
                            "Simply Plural import failed: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Simply Plural import failed: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun importFromPsJson(uri: Uri) {
        Thread {
            try {
                val json =
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: return@Thread
                val root = Gson().fromJson<Map<String, Any>>(
                    json,
                    object : TypeToken<Map<String, Any>>() {}.type
                )
                runOnUiThread {
                    processPsImport(root)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "PluralSpace Error: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.start()
    }

    private fun processPsImport(root: Map<String, Any>) {
        val people = loadPeopleList()
        val psAlters = root["tid_alters"] as? List<Map<String, Any>> ?: emptyList()
        val psTracker = root["tid_tracker"] as? List<Map<String, Any>> ?: emptyList()
        val psFronting = root["tid_fronting"] as? List<Map<String, Any>> ?: emptyList()
        var altersCount = 0
        var moodCount = 0
        var sessionsCount = 0
        psAlters.forEach { alter ->
            val psId = alter["id"] as? String ?: ""
            val name = alter["name"] as? String ?: "Unknown"
            if (psId.isNotEmpty() && people.none { it.manualId == psId }) {
                val pronouns = alter["pronouns"] as? String ?: ""
                val desc = alter["description"] as? String ?: ""
                val colorHex = alter["color"] as? String
                val avatarBase64 = alter["avatarImg"] as? String
                var profileColor = -6934396
                if (!colorHex.isNullOrBlank()) {
                    try {
                        profileColor = android.graphics.Color.parseColor(colorHex)
                    } catch (_: Exception) {
                    }
                }
                val person = Person(
                    name = name,
                    manualId = psId,
                    profileInfo = if (pronouns.isNotEmpty()) "Pronouns: $pronouns\n$desc" else desc,
                    profileColor = profileColor,
                    sysmediaProfile = SysmediaProfile(
                        handle = name.replace(" ", "_").lowercase().replace(Regex("[^a-z0-9_]"), "")
                    )
                )
                if (avatarBase64?.startsWith("data:image") == true) {
                    try {
                        val base64Data = avatarBase64.substringAfter("base64,")
                        val imageBytes =
                            android.util.Base64.decode(base64Data, android.util.Base64.DEFAULT)
                        val file =
                            File(filesDir, "profile_${person.id}_${System.currentTimeMillis()}.jpg")
                        file.writeBytes(imageBytes)
                        person.profilePictureUri = Uri.fromFile(file).toString()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                people.add(person)
                altersCount++
            }
        }
        MemberHelper.savePeople(this, people)
        val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
        val entriesJson = sharedPref.getString("mood_entries", "[]") ?: "[]"
        val entries: MutableList<MoodActivity.MoodEntry> = Gson().fromJson(
            entriesJson,
            object : TypeToken<MutableList<MoodActivity.MoodEntry>>() {}.type
        ) ?: mutableListOf()
        psTracker.forEach { log ->
            val ts = (log["ts"] as? Number)?.toLong() ?: 0L
            if (ts > 0 && entries.none { it.timestamp == ts }) {
                val psMood = (log["mood"] as? String)?.lowercase() ?: ""
                val psAlterId = log["alterId"] as? String
                val note = log["note"] as? String ?: ""
                val (label, emoji, color) = when (psMood) {
                    "increíble", "muy bien" -> Triple("Rad", "🤩", Color.parseColor(moodColors[0]))
                    "bien" -> Triple("Good", "😊", Color.parseColor(moodColors[1]))
                    "neutro", "normal" -> Triple("Meh", "😐", Color.parseColor(moodColors[2]))
                    "mal" -> Triple("Bad", "😟", Color.parseColor(moodColors[3]))
                    "muy mal", "horrible" -> Triple("Awful", "😢", Color.parseColor(moodColors[4]))
                    else -> Triple("Meh", "😐", Color.parseColor(moodColors[2]))
                }
                val targetMemberId = people.find { it.manualId == psAlterId }?.id
                entries.add(
                    MoodActivity.MoodEntry(
                        timestamp = ts,
                        moodEmoji = emoji,
                        moodRotation = (if (label == "Rad") 2f else if (label == "Good") 1f else 0f) * 15f,
                        moodLabel = label.lowercase(),
                        moodColor = color,
                        note = note,
                        memberIds = if (targetMemberId != null) listOf(targetMemberId) else emptyList()
                    )
                )
                moodCount++
            }
        }
        sharedPref.edit().putString("mood_entries", Gson().toJson(entries)).apply()
        val sessionsJson = sharedPref.getString("sessions_list", "[]") ?: "[]"
        val sessions: MutableList<FrontSession> =
            Gson().fromJson(sessionsJson, object : TypeToken<MutableList<FrontSession>>() {}.type)
                ?: mutableListOf()
        psFronting.forEach { f ->
            val start = (f["start"] as? Number)?.toLong() ?: 0L
            if (start > 0 && sessions.none { it.startTime == start }) {
                val psAlterId = f["alterId"] as? String
                val end = (f["end"] as? Number)?.toLong()
                val note = f["note"] as? String
                val person = people.find { it.manualId == psAlterId }
                if (person != null) {
                    sessions.add(
                        FrontSession(
                            personName = person.name,
                            startTime = start,
                            endTime = end,
                            personId = person.id,
                            note = note
                        )
                    )
                    sessionsCount++
                }
            }
        }
        sharedPref.edit().putString("sessions_list", Gson().toJson(sessions)).apply()
        Toast.makeText(
            this,
            "Imported $altersCount alters, $moodCount mood logs and $sessionsCount sessions",
            Toast.LENGTH_LONG
        ).show()
        recreate()
    }

    private fun importFromHivemindJson(uri: Uri) {
        Thread {
            try {
                val json =
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: return@Thread
                val root = Gson().fromJson<Map<String, Any>>(
                    json,
                    object : TypeToken<Map<String, Any>>() {}.type
                )
                runOnUiThread {
                    processHivemindImport(root)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Hivemind Error: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.start()
    }

    private fun processHivemindImport(root: Map<String, Any>) {
        val people = loadPeopleList()
        val hmAlters = root["alters"] as? List<Map<String, Any>> ?: emptyList()
        val hmSubsystems = root["subsystems"] as? List<Map<String, Any>> ?: emptyList()
        val hmFronting = root["front_entries"] as? List<Map<String, Any>> ?: emptyList()
        val hmJournal = root["journal_entries"] as? List<Map<String, Any>> ?: emptyList()
        var altersCount = 0
        var groupsCount = 0
        var sessionsCount = 0
        var journalCount = 0
        hmAlters.forEach { alter ->
            val hmId = (alter["alter_id"] as? Number)?.toInt()?.toString() ?: ""
            val name = alter["name"] as? String ?: "Unknown"
            if (hmId.isNotEmpty() && people.none { it.manualId == hmId }) {
                val profile = alter["profile"] as? String ?: ""
                val colorHex = alter["color"] as? String
                val avatarData = alter["avatar_data"] as? String
                var profileColor = -6934396
                if (!colorHex.isNullOrBlank()) {
                    try {
                        profileColor = android.graphics.Color.parseColor(colorHex)
                    } catch (_: Exception) {
                    }
                }
                val person = Person(
                    name = name,
                    manualId = hmId,
                    profileInfo = profile,
                    profileColor = profileColor,
                    sysmediaProfile = SysmediaProfile(
                        handle = name.replace(" ", "_").lowercase().replace(Regex("[^a-z0-9_]"), "")
                    )
                )
                if (!avatarData.isNullOrBlank()) {
                    try {
                        val imageBytes =
                            android.util.Base64.decode(avatarData, android.util.Base64.DEFAULT)
                        val file =
                            File(filesDir, "profile_${person.id}_${System.currentTimeMillis()}.jpg")
                        file.writeBytes(imageBytes)
                        person.profilePictureUri = Uri.fromFile(file).toString()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                people.add(person)
                altersCount++
            }
        }
        MemberHelper.savePeople(this, people)
        val groups = loadGroupsList().toMutableList()
        hmSubsystems.forEach { sub ->
            val subName = sub["name"] as? String ?: "Unknown Subsystem"
            if (groups.none { it.name == subName }) {
                groups.add(Group(name = subName))
                groupsCount++
            }
        }
        val spApp = getSharedPreferences("my_app", MODE_PRIVATE)
        spApp.edit().putString("groups_list", Gson().toJson(groups)).apply()
        val sessionsJson = spApp.getString("sessions_list", "[]") ?: "[]"
        val sessions: MutableList<FrontSession> =
            Gson().fromJson(sessionsJson, object : TypeToken<MutableList<FrontSession>>() {}.type)
                ?: mutableListOf()
        hmFronting.forEach { f ->
            val start = (f["start_time"] as? Number)?.toLong() ?: 0L
            if (start > 0 && sessions.none { it.startTime == start }) {
                val hmAlterId = (f["alter_id"] as? Number)?.toInt()?.toString()
                val end = (f["end_time"] as? Number)?.toLong()
                val person = people.find { it.manualId == hmAlterId }
                if (person != null) {
                    sessions.add(
                        FrontSession(
                            personName = person.name,
                            startTime = start,
                            endTime = if (end != null && end > 0) end else null,
                            personId = person.id
                        )
                    )
                    sessionsCount++
                }
            }
        }
        spApp.edit().putString("sessions_list", Gson().toJson(sessions)).apply()
        val notesJson = spApp.getString("diary_notes", "[]") ?: "[]"
        val notes: MutableList<DiaryNote> =
            Gson().fromJson(notesJson, object : TypeToken<MutableList<DiaryNote>>() {}.type)
                ?: mutableListOf()
        hmJournal.forEach { j ->
            val ts = (j["timestamp"] as? Number)?.toLong() ?: 0L
            if (ts > 0 && notes.none { it.timestamp == ts }) {
                val title = j["title"] as? String ?: "Unnamed Entry"
                val content = j["content"] as? String ?: ""
                val hmAlterId = (j["alter_id"] as? Number)?.toInt()?.toString()
                val targetMemberId = people.find { it.manualId == hmAlterId }?.id
                notes.add(
                    DiaryNote(
                        title = title,
                        content = content,
                        timestamp = ts,
                        linkedMemberIds = if (targetMemberId != null) mutableListOf(targetMemberId) else mutableListOf()
                    )
                )
                journalCount++
            }
        }
        spApp.edit().putString("diary_notes", Gson().toJson(notes)).apply()
        Toast.makeText(
            this,
            "Imported $altersCount alters, $groupsCount groups, $sessionsCount front sessions and $journalCount journal entries",
            Toast.LENGTH_LONG
        ).show()
        recreate()
    }

    private fun processSpMembers(spMembers: List<Map<String, Any>>) {
        runOnUiThread {
            val people = loadPeopleList()
            var count = 0
            spMembers.forEach { spm ->
                val id =
                    spm["_id"] as? String ?: spm["id"] as? String ?: spm["uid"] as? String ?: ""
                val content = spm["content"] as? Map<*, *>
                val name = content?.get("name") as? String ?: spm["name"] as? String ?: "SP Member"
                val desc = content?.get("desc") as? String ?: spm["description"] as? String ?: ""
                val avatar = content?.get("avatarUrl") as? String
                    ?: spm["avatarUrl"] as? String
                    ?: spm["avatar_url"] as? String
                val colorHex = content?.get("color") as? String ?: spm["color"] as? String
                var profileColor = -6934396
                if (!colorHex.isNullOrBlank()) {
                    try {
                        val formattedHex = if (colorHex.startsWith("#")) colorHex else "#$colorHex"
                        profileColor = android.graphics.Color.parseColor(formattedHex)
                    } catch (_: Exception) {
                    }
                }
                if (id.isNotEmpty() && people.none { it.manualId == id }) {
                    val initialHandle =
                        name.replace(" ", "_").lowercase().replace(Regex("[^a-z0-9_]"), "")
                    people.add(
                        Person(
                            name = name,
                            manualId = id,
                            profileInfo = desc,
                            profilePictureUri = avatar,
                            profileColor = profileColor,
                            sysmediaProfile = SysmediaProfile(handle = initialHandle)
                        )
                    )
                    count++
                }
            }
            MemberHelper.savePeople(this, people)
            Toast.makeText(this, "Imported $count members from Simply Plural", Toast.LENGTH_SHORT)
                .show()
        }
    }

    private fun importFromPkJson(uri: Uri) {
        Thread {
            try {
                val json = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return@Thread
                val root = Gson().fromJson<Map<String, Any>>(json, object : TypeToken<Map<String, Any>>() {}.type)

                @Suppress("UNCHECKED_CAST")
                val membersList = root["members"] as? List<Map<String, Any>>
                val switchesList = root["switches"] as? List<Map<String, Any>>

                if (membersList != null) {
                    val people = loadPeopleList()
                    var mCount = 0
                    membersList.forEach { pkm ->
                        val id = pkm["id"] as? String ?: ""
                        val name = pkm["name"] as? String ?: "PK Member"
                        val desc = pkm["description"] as? String ?: ""
                        val avatar = pkm["avatar_url"] as? String
                        val colorHex = pkm["color"] as? String
                        var profileColor = -6934396
                        if (!colorHex.isNullOrBlank()) {
                            try {
                                val formattedHex = if (colorHex.startsWith("#")) colorHex else "#$colorHex"
                                profileColor = android.graphics.Color.parseColor(formattedHex)
                            } catch (_: Exception) {}
                        }
                        if (id.isNotEmpty() && people.none { it.manualId == id }) {
                            val initialHandle = name.replace(" ", "_").lowercase().replace(Regex("[^a-z0-9_]"), "")
                            people.add(Person(name = name, manualId = id, profileInfo = desc, profilePictureUri = avatar, profileColor = profileColor, sysmediaProfile = SysmediaProfile(handle = initialHandle)))
                            mCount++
                        }
                    }
                    MemberHelper.savePeople(this, people)

                    if (switchesList != null) {
                        processPkSwitches(switchesList, people)
                    }

                    runOnUiThread {
                        val msg = if (switchesList != null) {
                            getString(R.string.import_completed_members_history, mCount)
                        } else {
                            "Imported $mCount members from PluralKit JSON"
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        recreate()
                    }
                } else {
                    try {
                        val directList = Gson().fromJson<List<Map<String, Any>>>(json, object : TypeToken<List<Map<String, Any>>>() {}.type)
                        processPkMembers(directList)
                    } catch (_: Exception) {
                        runOnUiThread {
                            Toast.makeText(this, "No members found in PluralKit JSON", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "PK JSON Error: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun processPkMembers(pkMembers: List<Map<String, Any>>) {
        runOnUiThread {
            val people = loadPeopleList()
            var count = 0
            pkMembers.forEach { pkm ->
                val id = pkm["id"] as? String ?: ""
                val name = pkm["name"] as? String ?: "PK Member"
                val desc = pkm["description"] as? String ?: ""
                val avatar = pkm["avatar_url"] as? String
                val colorHex = pkm["color"] as? String
                var profileColor = -6934396
                if (!colorHex.isNullOrBlank()) {
                    try {
                        val formattedHex = if (colorHex.startsWith("#")) colorHex else "#$colorHex"
                        profileColor = android.graphics.Color.parseColor(formattedHex)
                    } catch (_: Exception) {}
                }
                if (id.isNotEmpty() && people.none { it.manualId == id }) {
                    val initialHandle = name.replace(" ", "_").lowercase().replace(Regex("[^a-z0-9_]"), "")
                    people.add(Person(name = name, manualId = id, profileInfo = desc, profilePictureUri = avatar, profileColor = profileColor, sysmediaProfile = SysmediaProfile(handle = initialHandle)))
                    count++
                }
            }
            MemberHelper.savePeople(this, people)
            Toast.makeText(this, "Imported $count members from PluralKit JSON", Toast.LENGTH_SHORT).show()
        }
    }

    private fun processPkSwitches(switches: List<Map<String, Any>>, people: List<Person>) {
        val historyEntries = mutableListOf<Map<String, Any>>()
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val sortedSwitches = switches.sortedBy { it["timestamp"] as? String }

        for (i in sortedSwitches.indices) {
            val current = sortedSwitches[i]
            val next = if (i + 1 < sortedSwitches.size) sortedSwitches[i + 1] else null

            val startStr = current["timestamp"] as? String ?: continue
            val startTime = try {
                sdf.parse(startStr.substringBefore('.').substringBefore('Z'))?.time ?: 0L
            } catch (_: Exception) { 0L }

            if (startTime == 0L) continue

            val endStr = next?.get("timestamp") as? String
            val endTime = if (endStr != null) {
                try {
                    sdf.parse(endStr.substringBefore('.').substringBefore('Z'))?.time
                } catch (_: Exception) { null }
            } else null

            val memberIds = current["members"] as? List<String> ?: emptyList()
            memberIds.forEach { mid ->
                val entry = mutableMapOf<String, Any>()
                entry["startTime"] = startTime
                if (endTime != null && endTime > 0) entry["endTime"] = endTime
                entry["memberId"] = mid
                historyEntries.add(entry)
            }
        }

        runOnUiThread {
            processFrontHistory(historyEntries, people)
        }
    }

    private fun importFromPluralSpace(uri: Uri) {
        Thread {
            try {
                val result = PluralSpaceImporter(this).import(uri)

                runOnUiThread {
                    Toast.makeText(
                        this,
                        getString(R.string.import_plural_space_success, result.total),
                        Toast.LENGTH_LONG
                    ).show()
                    recreate()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        getString(R.string.import_plural_space_error, e.message ?: "Unknown error"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun importFromPluralStar(uri: Uri) {
        Thread {
            try {
                val people = loadPeopleList()
                val avatarDir = filesDir
                var membersCount = 0
                var historyCount = 0
                var foundDataJson = false
                contentResolver.openInputStream(uri)?.use { input ->
                    java.util.zip.ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        var jsonData: String? = null
                        val tempAvatars = mutableMapOf<String, ByteArray>()
                        while (entry != null) {
                            val entryName = entry.name
                            val fileName =
                                entryName.substringAfterLast('/').substringAfterLast('\\')
                            if (fileName.equals(
                                    "data.json",
                                    ignoreCase = true
                                ) && !entry.isDirectory
                            ) {
                                foundDataJson = true
                                jsonData = zis.readBytes().toString(Charsets.UTF_8)
                            } else if (entryName.contains(
                                    "media/",
                                    ignoreCase = true
                                ) && !entry.isDirectory
                            ) {
                                tempAvatars[fileName] = zis.readBytes()
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                        if (jsonData != null) {
                            val root = try {
                                Gson().fromJson<Map<String, Any>>(
                                    jsonData,
                                    object : TypeToken<Map<String, Any>>() {}.type
                                )
                            } catch (e: Exception) {
                                null
                            }
                            if (root != null) {
                                val membersList =
                                    root["members"] as? List<Map<String, Any>> ?: emptyList()
                                val historyList =
                                    root["frontHistory"] as? List<Map<String, Any>> ?: emptyList()
                                membersList.forEach { m ->
                                    val id = m["id"] as? String ?: ""
                                    val name = m["name"] as? String ?: "Unknown"
                                    val pronouns = m["pronouns"] as? String ?: ""
                                    val role = m["role"] as? String ?: ""
                                    val desc = m["description"] as? String ?: ""
                                    val colorHex = m["color"] as? String
                                    val archived = m["archived"] as? Boolean ?: false
                                    val avatarPath = m["avatar_media_path"] as? String
                                    if (id.isNotEmpty() && people.none { it.manualId == id }) {
                                        var profileColor = -6934396
                                        if (!colorHex.isNullOrBlank()) {
                                            try {
                                                profileColor = Color.parseColor(colorHex)
                                            } catch (_: Exception) {
                                            }
                                        }
                                        val bio = StringBuilder()
                                        if (pronouns.isNotEmpty()) bio.append("Pronouns: $pronouns\n")
                                        if (role.isNotEmpty()) bio.append("Role: $role\n")
                                        bio.append(desc)
                                        val person = Person(
                                            name = name,
                                            manualId = id,
                                            profileInfo = bio.toString().trim(),
                                            profileColor = profileColor,
                                            isArchived = archived,
                                            sysmediaProfile = SysmediaProfile(
                                                handle = name.replace(
                                                    " ",
                                                    "_"
                                                ).lowercase().replace(Regex("[^a-z0-9_]"), "")
                                            )
                                        )
                                        val avatarFileName = avatarPath?.substringAfterLast('/')
                                            ?.substringAfterLast('\\')
                                        if (avatarFileName != null && tempAvatars.containsKey(
                                                avatarFileName
                                            )
                                        ) {
                                            val localFile = File(
                                                avatarDir,
                                                "profile_${person.id}_${System.currentTimeMillis()}.png"
                                            )
                                            localFile.writeBytes(tempAvatars[avatarFileName]!!)
                                            person.profilePictureUri =
                                                Uri.fromFile(localFile).toString()
                                        }
                                        people.add(person)
                                        membersCount++
                                    }
                                }
                                MemberHelper.savePeople(this@SettingsActivity, people)
                                val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
                                val sessionsJson =
                                    sharedPref.getString("sessions_list", "[]") ?: "[]"
                                val sessions: MutableList<FrontSession> = Gson().fromJson(
                                    sessionsJson,
                                    object : TypeToken<MutableList<FrontSession>>() {}.type
                                ) ?: mutableListOf()
                                historyList.forEach { h ->
                                    val memberIds = h["memberIds"] as? List<String> ?: emptyList()
                                    val start = (h["startTime"] as? Number)?.toLong() ?: 0L
                                    val end = (h["endTime"] as? Number)?.toLong()
                                    val note = h["note"] as? String
                                    val changeType = h["changeType"] as? String
                                    if (changeType != null && changeType != "front") return@forEach
                                    if (start > 0 && sessions.none { it.startTime == start }) {
                                        memberIds.forEach { mid ->
                                            val person = people.find { it.manualId == mid }
                                            if (person != null) {
                                                sessions.add(
                                                    FrontSession(
                                                        personName = person.name,
                                                        startTime = start,
                                                        endTime = if (end != null && end > 0) end else null,
                                                        personId = person.id,
                                                        note = note
                                                    )
                                                )
                                                historyCount++
                                            }
                                        }
                                    }
                                }
                                sharedPref.edit()
                                    .putString("sessions_list", Gson().toJson(sessions)).apply()
                            }
                        }
                    }
                }
                runOnUiThread {
                    if (membersCount > 0 || historyCount > 0) {
                        Toast.makeText(
                            this,
                            getString(
                                R.string.import_plural_star_success,
                                membersCount,
                                historyCount
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                        recreate()
                    } else if (!foundDataJson) {
                        Toast.makeText(
                            this,
                            "Could not find data.json inside the ZIP",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(
                            this,
                            getString(R.string.import_plural_star_no_new_data),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        getString(R.string.plural_star_error, e.message),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.start()
    }

    private fun importFromDaylio(uri: Uri) {
        Thread {
            try {
                val inputStream = contentResolver.openInputStream(uri) ?: return@Thread
                val reader = BufferedReader(InputStreamReader(inputStream))
                val header = reader.readLine()
                val delimiter = if (header?.contains(";") == true) ";" else ","
                val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
                val entriesJson = sharedPref.getString("mood_entries", "[]") ?: "[]"
                val entries: MutableList<MoodActivity.MoodEntry> = Gson().fromJson(entriesJson, object : TypeToken<MutableList<MoodActivity.MoodEntry>>() {}.type) ?: mutableListOf()
                var importedCount = 0
                reader.forEachLine { line ->
                    val parts = line.split(delimiter).map { it.trim().removeSurrounding("\"") }
                    if (parts.size >= 5) {
                        val fullDate = parts[0]
                        val time = parts[3]
                        val moodLabel = parts[4]
                        val note = if (parts.size > 6) parts[6] else ""
                        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                        val timestamp = try { sdf.parse("$fullDate $time")?.time ?: 0L } catch (_: Exception) { 0L }
                        if (timestamp != 0L && entries.none { it.timestamp == timestamp }) {
                            val (score, emoji, color) = when (moodLabel.lowercase()) {
                                "rad" -> Triple(5, "🤩", Color.parseColor(moodColors[0]))
                                "good" -> Triple(4, "😊", Color.parseColor(moodColors[1]))
                                "meh" -> Triple(3, "😐", Color.parseColor(moodColors[2]))
                                "bad" -> Triple(2, "😟", Color.parseColor(moodColors[3]))
                                "awful" -> Triple(1, "😢", Color.parseColor(moodColors[4]))
                                else -> Triple(3, "😐", Color.parseColor(moodColors[2]))
                            }
                            entries.add(MoodActivity.MoodEntry(
                                timestamp = timestamp,
                                moodEmoji = emoji,
                                moodRotation = (score - 3) * 15f,
                                moodLabel = moodLabel,
                                moodColor = color,
                                note = note
                            ))
                            importedCount++
                        }
                    }
                }
                runOnUiThread {
                    sharedPref.edit().putString("mood_entries", Gson().toJson(entries)).apply()
                    Toast.makeText(this, "Imported $importedCount Daylio entries", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Daylio Error: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun importSpAvatars(uri: Uri) {
        Thread {
            try {
                val people = loadPeopleList()
                val avatarDir = filesDir
                var count = 0
                contentResolver.openInputStream(uri)?.use { input ->
                    java.util.zip.ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val fileName = entry.name.substringAfterLast("/")
                                val idInFile = fileName.substringBeforeLast(".")
                                val person = people.find { it.manualId == idInFile }
                                if (person != null) {
                                    val localFile = File(avatarDir, "profile_${person.id}_${System.currentTimeMillis()}.png")
                                    avatarDir.listFiles { f -> f.name.startsWith("profile_${person.id}_") }?.forEach { it.delete() }
                                    FileOutputStream(localFile).use { out -> zis.copyTo(out) }
                                    person.profilePictureUri = Uri.fromFile(localFile).toString()
                                    count++
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
                runOnUiThread {
                    MemberHelper.savePeople(this, people)
                    Toast.makeText(this, "Imported $count avatars from ZIP", Toast.LENGTH_SHORT).show()
                    recreate()
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Avatar ZIP Error: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun showBulkMoveDialog() {
        val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
        val groupsJson = sharedPref.getString("groups_list", "[]") ?: "[]"
        val groups: List<Group> = Gson().fromJson(groupsJson, object : TypeToken<List<Group>>() {}.type)

        val options = mutableListOf<String>()
        options.addAll(groups.map { it.name })
        options.add(getString(R.string.archived_members))

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.label_select_group))
            .setItems(options.toTypedArray()) { _, which ->
                if (which < groups.size) {
                    showMemberSelectionForBulkMove(groups[which])
                } else {
                    showMemberSelectionForBulkArchive()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showMemberSelectionForBulkArchive() {
        val people = loadPeopleList()
        val groups = loadGroupsList()
        val initiallySelectedIds = people.filter { it.isArchived }.map { it.id }
        val filteredPeople = people.filter { !it.isSysmediaOnly }

        DialogHelper.showMemberSelectionDialog(
            this,
            getString(R.string.archived_members),
            filteredPeople,
            groups,
            initiallySelectedIds,
            includeArchived = true
        ) { newList ->
            people.forEach { person ->
                if (newList.contains(person.id)) {
                    person.isArchived = true
                } else if (initiallySelectedIds.contains(person.id)) {
                    person.isArchived = false
                }
            }
            MemberHelper.savePeople(this, people)
            Toast.makeText(this, getString(R.string.settings_saved), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showMemberSelectionForBulkMove(targetGroup: Group) {
        val people = loadPeopleList()
        val groups = loadGroupsList()
        val initiallySelectedIds = people.filter { it.safeGroupIds.contains(targetGroup.id) }.map { it.id }
        val filteredPeople = people.filter { !it.isArchived && !it.isSysmediaOnly }
        DialogHelper.showMemberSelectionDialog(this, getString(R.string.select_groups), filteredPeople, groups, initiallySelectedIds) { newList ->
            filteredPeople.forEach { person ->
                if (newList.contains(person.id)) {
                    if (person.groupIds == null) person.groupIds = mutableListOf()
                    if (!person.groupIds!!.contains(targetGroup.id)) person.groupIds!!.add(targetGroup.id)
                } else {
                    person.groupIds?.remove(targetGroup.id)
                }
            }
            MemberHelper.savePeople(this, people)
            Toast.makeText(this, getString(R.string.settings_saved), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showArchivedMembersDialog() {
        DialogHelper.showArchivedMembersDialog(this) {
        }
    }

    private var restoreClicks = 0
    private fun showRestoreMemberDialog() {
        val people = loadPeopleList()
        val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
        val sessionsJson = sharedPref.getString("sessions_list", "[]") ?: "[]"
        val type = object : TypeToken<List<FrontSession>>() {}.type
        val sessions: List<FrontSession> = try {
            Gson().fromJson(sessionsJson, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        val archivedMembers = people.filter { it.isArchived }
        val currentNames = people.map { it.name.lowercase() }.toSet()
        val currentIds = people.map { it.id }.toSet()
        val historyMembers = sessions.filter {
            it.personName.lowercase() !in currentNames && (it.personId == null || it.personId !in currentIds)
        }.distinctBy { it.personName.lowercase() }
        val items = mutableListOf<Triple<String, String?, Boolean>>()
        archivedMembers.forEach { items.add(Triple(it.name, it.id, true)) }
        historyMembers.forEach { items.add(Triple(it.personName, it.personId, false)) }
        if (items.isEmpty()) {
            Toast.makeText(this, R.string.no_restorable_members, Toast.LENGTH_SHORT).show()
            return
        }
        val names = items.map {
            val prefix = if (it.third) "[Archived] " else "[Deleted] "
            prefix + it.first
        }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.restore_dialog_title)
            .setItems(names) { _, which ->
                val selected = items[which]
                if (selected.third) {
                    val person = people.find { it.id == selected.second }
                    if (person != null) {
                        person.isArchived = false
                        MemberHelper.savePeople(this, people)
                        Toast.makeText(this, getString(R.string.restore_member_success, selected.first), Toast.LENGTH_SHORT).show()
                    }
                } else {
                    MemberHelper.restoreDeletedMember(this, selected.first, selected.second)
                    Toast.makeText(this, getString(R.string.restore_member_success, selected.first), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showBackupManagementDialog() {
        val sp = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val enabled = sp.getBoolean("auto_backup_enabled", false)
        val frequency = sp.getString("auto_backup_frequency", "daily") ?: "daily"
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p)
        }
        val swEnable = SwitchCompat(this).apply {
            text = getString(R.string.enable_auto_backup)
            isChecked = enabled
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 16.dpToPx() }
        }
        layout.addView(swEnable)
        val freqContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (enabled) View.VISIBLE else View.GONE
        }
        layout.addView(freqContainer)
        freqContainer.addView(TextView(this).apply {
            text = getString(R.string.backup_frequency)
            alpha = 0.7f
            setPadding(0, 8.dpToPx(), 0, 4.dpToPx())
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        })

        val rgFreq = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        val rbDaily = RadioButton(this).apply {
            text = getString(R.string.frequency_daily)
            id = View.generateViewId()
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        }

        val rbWeekly = RadioButton(this).apply {
            text = getString(R.string.frequency_weekly)
            id = View.generateViewId()
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        }

        val rbMonthly = RadioButton(this).apply {
            text = getString(R.string.frequency_monthly)
            id = View.generateViewId()
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        }

        rgFreq.addView(rbDaily)
        rgFreq.addView(rbWeekly)
        rgFreq.addView(rbMonthly)

        when (frequency) {
            "weekly" -> rbWeekly.isChecked = true
            "monthly" -> rbMonthly.isChecked = true
            else -> rbDaily.isChecked = true
        }

        freqContainer.addView(rgFreq)

        swEnable.setOnCheckedChangeListener { _, isChecked ->
            freqContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        freqContainer.addView(TextView(this).apply {
            text = getString(R.string.backup_location)
            alpha = 0.7f
            setPadding(0, 16.dpToPx(), 0, 4.dpToPx())
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        })

        val savedTreeUri = sp.getString("auto_backup_tree_uri", null)
        val locationText = if (savedTreeUri.isNullOrBlank()) {
            getString(R.string.auto_backup_default_location)
        } else {
            android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(savedTreeUri))
                .substringAfterLast(':')
                .ifBlank { getString(R.string.auto_backup_selected_location) }
        }

        freqContainer.addView(TextView(this).apply {
            text = locationText
            textSize = 12f
            alpha = 0.7f
            setPadding(8.dpToPx(), 8.dpToPx(), 8.dpToPx(), 8.dpToPx())
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        })

        freqContainer.addView(Button(this).apply {
            text = getString(R.string.choose_auto_backup_folder)
            isAllCaps = false
            setOnClickListener {
                autoBackupFolderLauncher.launch(
                    savedTreeUri?.let { Uri.parse(it) }
                )
            }
        })

        val backupsLabel = TextView(this).apply {
            text = getString(R.string.action_restore_auto)
            setPadding(0, 24.dpToPx(), 0, 8.dpToPx())
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
        }
        layout.addView(backupsLabel)
        val backups = BackupHelper.getAutoBackups(this)
        val treeUriText = sp.getString("auto_backup_tree_uri", null)
        val cloudBackups = BackupHelper.listAutoBackupDocuments(this)

        if (!treeUriText.isNullOrBlank()) {
            if (cloudBackups.isEmpty()) {
                layout.addView(TextView(this).apply {
                    text = getString(R.string.no_backups_found)
                    alpha = 0.5f
                    setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
                })
            } else {
                cloudBackups.forEach { backup ->
                    val button = Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                        text = backup.name
                        isAllCaps = false
                        setTextColor(ColorHelper.getBtnColor(this@SettingsActivity))
                        setOnClickListener {
                            AlertDialog.Builder(this@SettingsActivity)
                                .setTitle(R.string.restore_auto_backup_title)
                                .setMessage(R.string.restore_auto_backup_message)
                                .setPositiveButton(R.string.restore) { _, _ ->
                                    contentResolver.openInputStream(backup.uri)?.use { input ->
                                        BackupHelper.restoreBackup(this@SettingsActivity, input)
                                    }
                                    Toast.makeText(
                                        this@SettingsActivity,
                                        R.string.backup_imported,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    recreate()
                                }
                                .setNegativeButton(R.string.cancel, null)
                                .show()
                                .let { ColorHelper.styleAlertDialog(it, this@SettingsActivity) }
                        }
                    }
                    layout.addView(button)
                }
            }
        } else {
            val localBackups = BackupHelper.getAutoBackups(this)
            if (localBackups.isEmpty()) {
                layout.addView(TextView(this).apply {
                    text = getString(R.string.no_backups_found)
                    alpha = 0.5f
                    setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
                })
            } else {
                localBackups.forEach { file ->
                    val button = Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                        text = file.name
                        isAllCaps = false
                        setTextColor(ColorHelper.getBtnColor(this@SettingsActivity))
                        setOnClickListener {
                            AlertDialog.Builder(this@SettingsActivity)
                                .setTitle(R.string.restore_auto_backup_title)
                                .setMessage(R.string.restore_auto_backup_message)
                                .setPositiveButton(R.string.restore) { _, _ ->
                                    file.inputStream().use { input ->
                                        BackupHelper.restoreBackup(this@SettingsActivity, input)
                                    }
                                    Toast.makeText(
                                        this@SettingsActivity,
                                        R.string.backup_imported,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    recreate()
                                }
                                .setNegativeButton(R.string.cancel, null)
                                .show()
                                .let { ColorHelper.styleAlertDialog(it, this@SettingsActivity) }
                        }
                    }
                    layout.addView(button)
                }
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.auto_backup_settings)
            .setView(layout)
            .setPositiveButton(R.string.save) { _, _ ->
                val newFreq = when {
                    rbWeekly.isChecked -> "weekly"
                    rbMonthly.isChecked -> "monthly"
                    else -> "daily"
                }
                sp.edit {
                    putBoolean("auto_backup_enabled", swEnable.isChecked)
                    putString("auto_backup_frequency", newFreq)
                }
                BackupHelper.updateAutoBackupSchedule(this)
                Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

    private fun loadPeopleList(): MutableList<Person> {
        return MemberHelper.loadAllPeople(this)
    }

    private fun loadGroupsList(): List<Group> {
        val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)
        val json = sharedPref.getString("groups_list", "[]") ?: "[]"
        return Gson().fromJson(json, object : TypeToken<List<Group>>() {}.type)
    }

    private fun showFontSizeDialog() {
        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val currentMult = sharedPref.getFloat("font_size_multiplier", 1.0f)
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p)
        }
        val tvPreview = android.widget.TextView(this).apply {
            text = "Preview Text Size"
            textSize = 16f
            setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
            gravity = android.view.Gravity.CENTER
            setPadding(0, 0, 0, (24 * resources.displayMetrics.density).toInt())
        }
        container.addView(tvPreview)
        val seekBar = android.widget.SeekBar(this).apply {
            max = 100
            progress = ((currentMult - 0.75f) * 100).toInt().coerceIn(0, 100)
        }
        fun updatePreview(progress: Int) {
            val mult = 0.75f + (progress / 100f)
            tvPreview.textSize = 16f * (mult / currentMult)
            tvPreview.text = "Preview: ${(mult * 100).toInt()}%"
        }
        updatePreview(seekBar.progress)
        seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                updatePreview(p)
            }
            override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
        })
        container.addView(seekBar)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Font Size")
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val finalMult = 0.75f + (seekBar.progress / 100f)
                sharedPref.edit(commit = true) { putFloat("font_size_multiplier", finalMult) }
                recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

    private fun showFontFamilyDialog() {
        val preferenceName = "font_family"

        val values = arrayOf(
            "system",
            "atkinson",
            "noto_sans",
            "noto_serif"
        )

        val options = arrayOf(
            getString(R.string.font_family_system),
            getString(R.string.font_family_atkinson),
            getString(R.string.font_family_noto_sans),
            getString(R.string.font_family_noto_serif)
        )

        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)

        val savedValue = when (
            sharedPref.getString(preferenceName, "system")
        ) {
            "sans" -> "noto_sans"
            "serif" -> "noto_serif"
            "system", "atkinson", "noto_sans", "noto_serif" ->
                sharedPref.getString(preferenceName, "system") ?: "system"
            else -> "system"
        }

        val selectedIndex = values.indexOf(savedValue).coerceAtLeast(0)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.font_family_title)
            .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                sharedPref.edit()
                    .putString(preferenceName, values[which])
                    .apply()

                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .also { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()

    private fun showImportMoodHexDialog() {
        val input = EditText(this).apply {
            hint = "#RRGGBB,#RRGGBB,..."
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, 0)
            addView(input)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Import Mood Hex")
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val hexString = input.text.toString().trim()
                val parts = hexString.split(",").map { it.trim() }
                if (parts.size >= 5) {
                    for (i in 0 until 5) {
                        moodColors[i] = parts[i]
                    }
                    updatePreviews()
                    Toast.makeText(this, "Mood colors imported", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Invalid hex string (needs 5 colors)", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showDeleteAllDataDialog() {
        val labels = arrayOf(
            getString(R.string.delete_members),
            getString(R.string.delete_history),
            getString(R.string.delete_mood),
            getString(R.string.delete_notes),
            getString(R.string.delete_todo),
            getString(R.string.module_relations),
            getString(R.string.delete_settings),
            getString(R.string.physical_health_title),
            getString(R.string.delete_subsystems),
            getString(R.string.delete_calendar)
        )

        val checked = BooleanArray(labels.size)
        val requiredConfirmations = 8

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.delete_all_warning_title)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(
                getString(R.string.delete) + " ($requiredConfirmations)",
                null
            )
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)

        var confirmClicks = 0

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
            if (checked.none { it }) {
                Toast.makeText(this, "Select at least one item", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            confirmClicks++

            if (confirmClicks >= requiredConfirmations) {
                performBulkDelete(checked)
                dialog.dismiss()
            } else {
                (button as? Button)?.text =
                    "${getString(R.string.delete)} (${requiredConfirmations - confirmClicks})"
            }
        }
    }

    private fun performBulkDelete(checked: BooleanArray) {
        val spApp = getSharedPreferences("my_app", MODE_PRIVATE)
        val spSettings = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val spHealth = getSharedPreferences("health_prefs", MODE_PRIVATE)

        spApp.edit().apply {
            if (checked[0]) { // Members & Groups
                remove("people_list")
                remove("sysmedia_people_list")
                remove("groups_list")
                remove("identity_groups")
                remove("collapsed_mood_groups")

                val subsystemJson = spApp.getString("subsystem_data", "[]")
                val subsystemType =
                    object : TypeToken<MutableList<com.interli.plural.features.subsystem.SubsystemGroup>>() {}.type

                val subsystemGroups:
                        MutableList<com.interli.plural.features.subsystem.SubsystemGroup> =
                    try {
                        Gson().fromJson(subsystemJson, subsystemType) ?: mutableListOf()
                    } catch (_: Exception) {
                        mutableListOf()
                    }

                subsystemGroups.forEach { group ->
                    group.members.clear()
                }

                putString("subsystem_data", Gson().toJson(subsystemGroups))
            }

            if (checked[1]) { // Fronting history
                remove("sessions_list")
            }

            if (checked[2]) { // Mood
                remove("mood_entries")
                remove("activity_groups")
                remove("collapsed_mood_groups")
                spSettings.edit().remove("saved_mood_themes").apply()
            }

            if (checked[3]) { // Notes
                remove("diary_notes")
                remove("sysmedia_posts")
                remove("sysmedia_notifications")
                remove("sysmedia_dms")
                remove("sysmedia_chat_groups")
            }

            if (checked[4]) { // Todo
                remove("todo_lists")
                remove("todo_bundles")
            }

            if (checked[5]) { // Relationships
                remove("relations_environments")
                remove("relations_data")
            }

            if (checked[8]) { // Subsystems
                remove("subsystem_data")
                remove("subsystem_sessions")
            }

            if (checked[9]) { // Calendar
                val calendarJson = spApp.getString("calendar_events", "[]")
                val calendarType =
                    object : TypeToken<List<com.interli.plural.CalendarEvent>>() {}.type

                val calendarEvents: List<com.interli.plural.CalendarEvent> =
                    try {
                        Gson().fromJson(calendarJson, calendarType) ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }

                calendarEvents.forEach { event ->
                    NotificationReceiver.scheduleCalendarReminder(
                        this@SettingsActivity,
                        event.copy(reminderTime = null)
                    )
                }

                remove("calendar_events")
            }
        }.apply()

        if (checked[6]) { // Settings
            spSettings.edit().clear().apply()
        }

        if (checked[7]) { // Health
            spHealth.edit().clear().apply()
        }

        Toast.makeText(this, "Selected data deleted", Toast.LENGTH_SHORT).show()
        recreate()
    }
    private fun showInterliExportDialog() {
        val items = arrayOf(
            getString(R.string.export_front_data) + " + Subsystems",
            getString(R.string.export_mood_data),
            getString(R.string.export_notes_data),
            getString(R.string.export_todo_data),
            getString(R.string.module_relations),
            getString(R.string.settings),
            getString(R.string.export_images),
            getString(R.string.export_calendar_events),
            getString(R.string.physical_health_title)
        )
        val selected = booleanArrayOf(true, true, true, true, true, true, true, true, true)

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.action_export)
            .setMultiChoiceItems(items, selected) { _, which, isChecked ->
                selected[which] = isChecked
            }
            .setPositiveButton(R.string.action_export) { _, _ ->
                pendingInterliSelections = selected
                exportLauncher.launch("plural_app_backup.zip")
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

    private data class StatToggleItem(val section: String, val title: String, val key: String)

    private fun showManageStatisticsDialog() {
        val sp = getSharedPreferences("settings_prefs", MODE_PRIVATE)

        val statItems = listOf(
            // Front Statistics
            StatToggleItem(getString(R.string.statistics), getString(R.string.stats_total_time), "stat_front_total_time"),
            StatToggleItem(getString(R.string.statistics), getString(R.string.stats_co_fronting), "stat_front_co_fronting"),
            StatToggleItem(getString(R.string.statistics), getString(R.string.timeline_visual_title), "stat_front_mini_timeline"),
            StatToggleItem(getString(R.string.statistics), getString(R.string.stats_most_switches_total), "stat_front_most_switches"),
            StatToggleItem(getString(R.string.statistics), getString(R.string.stats_front_density_perc), "stat_front_density"),
            StatToggleItem(getString(R.string.statistics), getString(R.string.stats_avg_front_activity), "stat_front_avg_duration"),
            StatToggleItem(getString(R.string.statistics), getString(R.string.stats_switch_frequency), "stat_front_switch_freq"),

            // Mood Statistics
            StatToggleItem(getString(R.string.mood_stats), getString(R.string.stats_mood_history), "stat_mood_history"),
            StatToggleItem(getString(R.string.mood_stats), getString(R.string.stats_mood_average), "stat_mood_average"),
            StatToggleItem(getString(R.string.mood_stats), getString(R.string.stats_mood_count), "stat_mood_counts"),
            StatToggleItem(getString(R.string.mood_stats), getString(R.string.stats_top_activities), "stat_mood_activity_influence"),
            StatToggleItem(getString(R.string.mood_stats), getString(R.string.stats_dot_calendar), "stat_mood_dot_calendar"),

            // Mood Member Correlation
            StatToggleItem(getString(R.string.mood_insights), getString(R.string.stats_popular_fronting_activities), "stat_corr_popular_activity"),
            StatToggleItem(getString(R.string.mood_insights), getString(R.string.stats_average_mood_per_member), "stat_corr_avg_mood_per_member"),
            StatToggleItem(getString(R.string.mood_insights), getString(R.string.mood_insights), "stat_corr_matrix")
        )

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val scrollView = ScrollView(this).apply {
            addView(container)
        }

        var currentSection = ""
        val checkBoxes = mutableListOf<Pair<String, CheckBox>>()

        statItems.forEach { item ->
            if (item.section != currentSection) {
                currentSection = item.section
                val header = TextView(this).apply {
                    text = currentSection
                    textSize = 16f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(ColorHelper.getBtnColor(this@SettingsActivity))
                    setPadding(0, 24, 0, 8)
                }
                container.addView(header)
            }

            val cb = CheckBox(this).apply {
                text = item.title
                isChecked = sp.getBoolean(item.key, true)
                setTextColor(ColorHelper.getTextColor(this@SettingsActivity))
            }
            checkBoxes.add(Pair(item.key, cb))
            container.addView(cb)
        }

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.manage_statistics_title))
            .setView(scrollView)
            .setPositiveButton(R.string.save) { _, _ ->
                val editor = sp.edit()
                checkBoxes.forEach { (key, cb) ->
                    editor.putBoolean(key, cb.isChecked)
                }
                editor.apply()
                Toast.makeText(this, R.string.entry_saved, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

}
