package com.interli.plural.features.health

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ItemTouchHelper
import android.content.SharedPreferences
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.interli.plural.Person
import com.interli.plural.R
import com.interli.plural.core.BaseActivity
import com.interli.plural.core.ColorHelper
import com.interli.plural.features.member.MemberHelper
import com.interli.plural.features.member.WhoAmIActivity
import com.interli.plural.core.NotificationReceiver
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Calendar
import java.util.Date

class HealthActivity : BaseActivity() {

    private lateinit var container: LinearLayout
    private var systemMembers: List<Person> = emptyList()
    private val selectedMemberIds: MutableList<String> = mutableListOf()
    private val selectedMemberNames: MutableList<String> = mutableListOf()
    private var isMemberSelectionInitialized = false
    private var memberDataDirty = true
    private var memberDataLoaded = false
    private var memberLoadInProgress = false
    private lateinit var memberPreferences: SharedPreferences

    private val memberPreferencesListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (
                key == "people_list" ||
                key == "sysmedia_people_list" ||
                key == "subsystem_data"
            ) {
                memberDataDirty = true
            }
        }

    private val activeMemberIdString: String?
        get() = if (selectedMemberIds.isNotEmpty()) selectedMemberIds.joinToString(",") else null

    private val activeMemberNameString: String?
        get() = if (selectedMemberNames.isNotEmpty()) selectedMemberNames.joinToString(", ") else null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_health)
        memberPreferences = getSharedPreferences("my_app", MODE_PRIVATE)
        memberPreferences.registerOnSharedPreferenceChangeListener(
            memberPreferencesListener
        )
        setupNavigationDrawer()

        container = findViewById(R.id.healthContainer)
        findViewById<MaterialButton>(R.id.btnHealthSettings).let { btn ->
            styleMaterialButton(btn, primary = false)
            btn.setOnClickListener {
                startActivity(Intent(this, HealthSettingsActivity::class.java))
            }
        }
    }

    override fun onResume() {
        super.onResume()

        renderHealthPage()

        if (memberDataDirty) {
            loadActiveMemberAsync()
        }
    }

    override fun onDestroy() {
        if (::memberPreferences.isInitialized) {
            memberPreferences.unregisterOnSharedPreferenceChangeListener(
                memberPreferencesListener
            )
        }
        super.onDestroy()
    }

    private fun loadActiveMemberAsync() {
        if (memberLoadInProgress || !memberDataDirty) return

        memberDataDirty = false
        memberLoadInProgress = true

        lifecycleScope.launch {
            try {
                val loadedMembers = withContext(Dispatchers.IO) {
                    MemberHelper.loadAllPeople(this@HealthActivity)
                        .filter { !it.isArchived }
                }

                systemMembers = loadedMembers

                if (!isMemberSelectionInitialized) {
                    isMemberSelectionInitialized = true

                    val frontingMembers = systemMembers.filter { it.isFront }
                    if (frontingMembers.isNotEmpty()) {
                        selectedMemberIds.clear()
                        selectedMemberIds.addAll(frontingMembers.map { it.id })

                        selectedMemberNames.clear()
                        selectedMemberNames.addAll(frontingMembers.map { it.name })
                    }
                }

                memberDataLoaded = true

                container.findViewWithTag<View>("health_member_header")
                    ?.let { container.removeView(it) }

                renderActiveMemberHeader()
            } finally {
                memberLoadInProgress = false
            }

            if (memberDataDirty) {
                loadActiveMemberAsync()
            }
        }
    }

    private fun createCard(): MaterialCardView {
        val density = resources.displayMetrics.density
        return MaterialCardView(this).apply {
            radius = 16f * density
            cardElevation = 3f * density
            useCompatPadding = true
            setCardBackgroundColor(ColorHelper.getBgColor(this@HealthActivity))
            strokeColor = ColorHelper.getBtnColor(this@HealthActivity) and 0x88FFFFFF.toInt()
            strokeWidth = (1.5f * density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, (24 * density).toInt()) }
        }
    }

    private fun styleMaterialButton(btn: MaterialButton, primary: Boolean = true) {
        val btnBg = ColorHelper.getBtnColor(this)
        val btnText = ColorHelper.getBtnTextColor(this)
        val globalText = ColorHelper.getTextColor(this)
        if (primary) {
            btn.backgroundTintList = ColorStateList.valueOf(btnBg)
            btn.setTextColor(btnText)
            btn.strokeWidth = 0
        } else {
            btn.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            btn.setTextColor(globalText)
            btn.strokeColor = ColorStateList.valueOf(btnBg)
            btn.strokeWidth = (1.5f * resources.displayMetrics.density).toInt()
        }
        btn.cornerRadius = (10 * resources.displayMetrics.density).toInt()
    }

    private fun createStyledButton(textStr: String, primary: Boolean = true): MaterialButton {
        val btn = MaterialButton(this)
        btn.text = textStr
        btn.textSize = 12f
        styleMaterialButton(btn, primary)
        return btn
    }

    private fun getLastLogSubtitle(
        type: String,
        logs: List<HealthLogEntry>,
        extraTypes: List<String> = emptyList()
    ): TextView {
        val allTypes = listOf(type) + extraTypes
        val log = logs.find { allTypes.contains(it.type) }
        val subtitleText = if (log != null) {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(log.timestamp))
            val member = log.memberName ?: getString(R.string.unnamed_field)
            getString(R.string.label_last_logged, timeStr, member)
        } else {
            getString(R.string.label_never_logged)
        }
        return TextView(this).apply {
            text = subtitleText
            textSize = 12f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            alpha = 0.7f
            setPadding(0, 2, 0, 12)
        }
    }

    private fun renderCardLogs(
        cardLayout: LinearLayout,
        todayLogs: List<HealthLogEntry>,
        predicate: (HealthLogEntry) -> Boolean
    ) {
        val filteredLogs = todayLogs.filter(predicate)
        if (filteredLogs.isEmpty()) return

        val density = resources.displayMetrics.density

        val divider = View(this).apply {
            setBackgroundColor(ColorHelper.getBtnColor(this@HealthActivity) and 0x22FFFFFF)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (1 * density).toInt()
            ).apply { setMargins(0, 16, 0, 4) }
        }
        cardLayout.addView(divider)

        val logsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 4, 0, 0)
        }

        val headerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 8, 0, 8)
            isClickable = true
            isFocusable = true
        }

        val tvHeaderTitle = TextView(this).apply {
            text = "${getString(R.string.health_recent_logs)} (${filteredLogs.size})"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            alpha = 0.8f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvArrow = TextView(this).apply {
            text = "▼"
            textSize = 12f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            alpha = 0.7f
        }

        var isExpanded = false
        headerLayout.setOnClickListener {
            isExpanded = !isExpanded
            logsContainer.visibility = if (isExpanded) View.VISIBLE else View.GONE
            tvArrow.text = if (isExpanded) "▲" else "▼"
        }

        headerLayout.addView(tvHeaderTitle)
        headerLayout.addView(tvArrow)
        cardLayout.addView(headerLayout)

        filteredLogs.forEachIndexed { index, log ->
            if (index > 0) {
                val rowDivider = View(this).apply {
                    setBackgroundColor(ColorHelper.getBtnColor(this@HealthActivity) and 0x11FFFFFF)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (1 * density).toInt()
                    ).apply { setMargins(0, 2, 0, 2) }
                }
                logsContainer.addView(rowDivider)
            }

            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 6, 0, 6)
                setOnClickListener {
                    showEditLogEntryDialog(log)
                }
            }

            val memberNameStr = if (!log.memberName.isNullOrEmpty()) log.memberName else getString(R.string.group_general)

            val tvMember = TextView(this).apply {
                text = memberNameStr
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = 0.85f
                layoutParams = LinearLayout.LayoutParams((110 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
            }

            val logVal = log.value ?: ""
            val logTypeName = log.type ?: ""
            val valStr = if (logVal.isNotEmpty()) "$logTypeName ($logVal)" else logTypeName

            val tvValue = TextView(this).apply {
                text = valStr
                textSize = 11f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = 0.9f
                setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(log.timestamp))

            val tvTime = TextView(this).apply {
                text = timeStr
                textSize = 11f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = 0.7f
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams((48 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
            }

            rowLayout.addView(tvMember)
            rowLayout.addView(tvValue)
            rowLayout.addView(tvTime)

            logsContainer.addView(rowLayout)
        }

        cardLayout.addView(logsContainer)
    }

    private fun renderHealthPage() {
        val settings = HealthHelper.loadSettings(this)
        val allLogs = HealthHelper.loadLogs(this)
        val todayMillis = System.currentTimeMillis()
        val tz = java.util.TimeZone.getDefault()
        val todayLogs = allLogs.filter { HealthHelper.isSameDay(it.timestamp, todayMillis, tz) }

        container.removeAllViews()

        renderActiveMemberHeader()

        val cardOrder = settings.getNormalizedCardOrder()

        cardOrder.forEach { cardKey ->
            when (cardKey) {
                "hydration" -> if (settings.showHydration) renderHydrationCard(todayLogs)
                "eaten" -> if (settings.showEatenCheck) renderEatenCard(todayLogs)
                "nutrition" -> if (settings.showNutritionSchedule) renderNutritionCard(todayLogs)
                "energy" -> if (settings.showEnergySlider) renderEnergyCard(todayLogs)
                "rest" -> if (settings.showRest) renderRestCard(allLogs)
                "weight" -> if (settings.showWeight) renderWeightCard(todayLogs)
                "period" -> if (settings.showPeriodTracker) renderPeriodTrackerCard()
                "medication" -> if (settings.showMedication) renderMedicationCard(todayLogs)
                "sensations" -> if (settings.showSensations) renderSensationsCard(todayLogs)
                "counters" -> if (settings.showCustomCounters) renderCustomCountersCards(todayLogs)
                "sliders" -> if (settings.showCustomSliders) renderCustomSlidersCards(todayLogs)
            }
        }
        applySelectedFontToScreen()
    }


    private fun renderActiveMemberHeader() {
        val density = resources.displayMetrics.density

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (24 * density).toInt())
        }

        val textContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val displayNames = if (selectedMemberNames.isNotEmpty()) {
            selectedMemberNames.joinToString(", ")
        } else {
            getString(R.string.group_general)
        }

        val labelStr = getString(R.string.logged_in_as, "").split(":")[0] + ":"

        val tvLabel = TextView(this).apply {
            text = labelStr
            textSize = 12f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            alpha = 0.7f
        }

        val tvActiveNames = TextView(this).apply {
            text = displayNames
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            setPadding(0, 2, 0, 0)
        }

        textContainer.addView(tvLabel)
        textContainer.addView(tvActiveNames)

        val btnSwitch = createStyledButton(
            getString(R.string.select_member),
            primary = false
        ).apply {
            isEnabled = memberDataLoaded
            setOnClickListener { showMemberSelectDialog() }
        }

        layout.addView(textContainer)
        layout.addView(btnSwitch)
        layout.tag = "health_member_header"
        container.addView(layout, 0)
    }

    private fun showMemberSelectDialog() {
        val optionsList = mutableListOf(getString(R.string.no_member_general))
        optionsList.addAll(systemMembers.map { it.name })

        val checkedArray = BooleanArray(optionsList.size)
        val tempSelectedIds = mutableListOf<String>()
        val tempSelectedNames = mutableListOf<String>()

        if (selectedMemberIds.isEmpty()) {
            checkedArray[0] = true
        } else {
            systemMembers.forEachIndexed { index, person ->
                if (selectedMemberIds.contains(person.id)) {
                    checkedArray[index + 1] = true
                    tempSelectedIds.add(person.id)
                    tempSelectedNames.add(person.name)
                }
            }
        }

        var alertDialog: AlertDialog? = null
        var isUpdatingListView = false

        val builder = AlertDialog.Builder(this)
            .setTitle(getString(R.string.select_member))
            .setMultiChoiceItems(optionsList.toTypedArray(), checkedArray) { _, which, isChecked ->
                if (isUpdatingListView) return@setMultiChoiceItems
                isUpdatingListView = true
                try {
                    val listView = alertDialog?.listView
                    if (which == 0) {
                        if (isChecked) {
                            tempSelectedIds.clear()
                            tempSelectedNames.clear()
                            for (i in 1 until checkedArray.size) {
                                checkedArray[i] = false
                                listView?.setItemChecked(i, false)
                            }
                        } else {
                            if (tempSelectedIds.isEmpty()) {
                                checkedArray[0] = true
                                listView?.setItemChecked(0, true)
                            }
                        }
                    } else {
                        val person = systemMembers[which - 1]
                        if (isChecked) {
                            checkedArray[0] = false
                            listView?.setItemChecked(0, false)
                            if (!tempSelectedIds.contains(person.id)) {
                                tempSelectedIds.add(person.id)
                                tempSelectedNames.add(person.name)
                            }
                        } else {
                            tempSelectedIds.remove(person.id)
                            tempSelectedNames.remove(person.name)
                            if (tempSelectedIds.isEmpty()) {
                                checkedArray[0] = true
                                listView?.setItemChecked(0, true)
                            }
                        }
                    }
                } finally {
                    isUpdatingListView = false
                }
            }
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                selectedMemberIds.clear()
                selectedMemberIds.addAll(tempSelectedIds)
                selectedMemberNames.clear()
                selectedMemberNames.addAll(tempSelectedNames)
                renderHealthPage()
            }
            .setNegativeButton(getString(R.string.cancel), null)

        alertDialog = builder.create()
        alertDialog.show()
        ColorHelper.styleAlertDialog(alertDialog, this)
    }

    private fun renderHydrationCard(logs: List<HealthLogEntry>) {
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }
        val titleKey = getString(R.string.hydration_counter_title)
        var count = HealthHelper.getHydrationCount(this)
        val target = HealthHelper.getHydrationTarget(this)

        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = titleKey
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnEditTarget = createStyledButton(getString(R.string.edit), primary = false).apply {
            isAllCaps = false
            textSize = 11f
            setOnClickListener {
                showEditHydrationTargetDialog(target)
            }
        }
        titleLayout.addView(title)
        titleLayout.addView(btnEditTarget)

        val density = resources.displayMetrics.density

        val counterRowLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 8)
        }

        val tvStatus = TextView(this)

        val btnMinus = createStyledButton("-", primary = false).apply {
            isAllCaps = false
            insetTop = 0
            insetBottom = 0
            setPadding(0, 0, 0, 0)
            textSize = 20f
            layoutParams = LinearLayout.LayoutParams(
                (48 * density).toInt(),
                (42 * density).toInt()
            )
            setOnClickListener {
                if (count > 0) {
                    count--
                    HealthHelper.setHydrationCount(this@HealthActivity, count)
                    tvStatus.text = "$count / $target"
                }
            }
        }

        tvStatus.apply {
            text = "$count / $target"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding((20 * density).toInt(), 0, (20 * density).toInt(), 0)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            setOnClickListener {
                showEditHydrationTargetDialog(target)
            }
        }

        val btnPlus = createStyledButton("+", primary = false).apply {
            isAllCaps = false
            insetTop = 0
            insetBottom = 0
            setPadding(0, 0, 0, 0)
            textSize = 20f
            layoutParams = LinearLayout.LayoutParams(
                (48 * density).toInt(),
                (42 * density).toInt()
            )
            setOnClickListener {
                count++
                HealthHelper.setHydrationCount(this@HealthActivity, count)
                tvStatus.text = "$count / $target"
                HealthHelper.addLogEntry(this@HealthActivity, HealthLogEntry(
                    memberId = activeMemberIdString,
                    memberName = activeMemberNameString,
                    type = titleKey,
                    value = "$count / $target"
                ))
                renderHealthPage()
            }
        }

        counterRowLayout.addView(btnMinus)
        counterRowLayout.addView(tvStatus)
        counterRowLayout.addView(btnPlus)

        cardLayout.addView(titleLayout)
        cardLayout.addView(counterRowLayout)

        renderCardLogs(cardLayout, logs) { it.type == titleKey }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showEditHydrationTargetDialog(currentTarget: Int) {
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(currentTarget.toString())
            setSelection(text.length)
        }
        val dialogContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 20)
            addView(et)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.hint_counter_target))
            .setView(dialogContainer)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val newTarget = et.text.toString().toIntOrNull()
                if (newTarget != null && newTarget > 0) {
                    HealthHelper.setHydrationTarget(this, newTarget)
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }
    private fun renderEatenCard(logs: List<HealthLogEntry>) {
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }
        val titleKey = getString(R.string.eaten_check_title)
        val title = TextView(this).apply {
            text = titleKey
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            setPadding(0, 0, 0, 12)
        }
        val headerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        title.setPadding(0, 0, 0, 0)
        headerLayout.addView(
            title,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        val btnManageMeals = createStyledButton(
            getString(R.string.manage_eaten_meals),
            primary = false
        )
        headerLayout.addView(btnManageMeals)
        btnManageMeals.setOnClickListener {
            showManageEatenMealsDialog()
        }
        cardLayout.addView(headerLayout)

        val meals = HealthHelper.loadEatenMealTypes(
            this,
            getDefaultEatenMealTypes()
        )

        val todayMillis = System.currentTimeMillis()
        val allEatenRecords = HealthHelper.loadEatenRecords(this)
        val density = resources.displayMetrics.density

        meals.forEach { meal ->
            val record = HealthHelper.getEatenRecordFromList(allEatenRecords, todayMillis, meal)
            val isChecked = record != null && record.isChecked

            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    setStroke(1, ColorHelper.getBtnColor(this@HealthActivity) and 0x22FFFFFF)
                    cornerRadius = 8f * density
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, (4 * density).toInt(), 0, (4 * density).toInt()) }
            }

            val checkBox = androidx.appcompat.widget.AppCompatCheckBox(this).apply {
                this.isChecked = isChecked
                buttonTintList = ColorStateList.valueOf(ColorHelper.getBtnColor(this@HealthActivity))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, (2 * density).toInt(), 0) }
                setOnClickListener {
                    val newChecked = this.isChecked
                    if (newChecked) {
                        val newRecord = record ?: EatenMealRecord(
                            mealType = meal,
                            timestamp = System.currentTimeMillis(),
                            memberId = activeMemberIdString,
                            memberName = activeMemberNameString,
                            isChecked = true
                        )
                        newRecord.isChecked = true
                        newRecord.timestamp = System.currentTimeMillis()
                        newRecord.memberId = activeMemberIdString
                        newRecord.memberName = activeMemberNameString
                        HealthHelper.saveOrUpdateEatenRecord(this@HealthActivity, newRecord)
                        HealthHelper.setLastEatenTime(this@HealthActivity, newRecord.timestamp, meal)
                        HealthHelper.addLogEntry(this@HealthActivity, HealthLogEntry(
                            memberId = activeMemberIdString,
                            memberName = activeMemberNameString,
                            type = titleKey,
                            value = meal
                        ))
                    } else {
                        record?.let {
                            it.isChecked = false
                            HealthHelper.saveOrUpdateEatenRecord(this@HealthActivity, it)
                        }
                    }
                    renderHealthPage()
                }
            }

            val tvMealName = TextView(this).apply {
                text = meal
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                layoutParams = LinearLayout.LayoutParams(
                    (75 * density).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, (4 * density).toInt(), 0) }
            }

            val foodText = if (record != null && record.eatenItems.isNotEmpty()) {
                record.eatenItems.joinToString(", ")
            } else {
                "+"
            }

            val btnFood = createStyledButton(foodText, primary = false).apply {
                textSize = 11f
                isAllCaps = false
                setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
                alpha = if (isChecked) 1.0f else 0.6f
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply { setMargins((4 * density).toInt(), 0, (4 * density).toInt(), 0) }
                setOnClickListener {
                    showFoodItemsDialog(meal, record, todayMillis) {
                        renderHealthPage()
                    }
                }
            }

            val timeStr = if (isChecked && record != null) {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(record.timestamp))
            } else {
                "-"
            }

            val tvTime = TextView(this).apply {
                text = timeStr
                textSize = 11f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = if (isChecked) 1.0f else 0.5f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    (55 * density).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val mName = if (isChecked && record != null) {
                record.memberName ?: activeMemberNameString ?: "-"
            } else {
                "-"
            }

            val tvMember = TextView(this).apply {
                text = mName
                textSize = 11f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = if (isChecked) 1.0f else 0.5f
                gravity = Gravity.END
                ellipsize = android.text.TextUtils.TruncateAt.END
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(
                    (50 * density).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val longClickListener = View.OnLongClickListener {
                showEditEatenMealDialog(meal, record, todayMillis) {
                    renderHealthPage()
                }
                true
            }

            tvTime.setOnLongClickListener(longClickListener)
            tvMember.setOnLongClickListener(longClickListener)
            rowLayout.setOnLongClickListener(longClickListener)

            rowLayout.addView(checkBox)
            rowLayout.addView(tvMealName)
            rowLayout.addView(btnFood)
            rowLayout.addView(tvTime)
            rowLayout.addView(tvMember)

            cardLayout.addView(rowLayout)
        }

        val btnTimeline = createStyledButton(getString(R.string.btn_eaten_timeline), primary = false).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, (16 * density).toInt(), 0, 0) }
            setOnClickListener {
                startActivity(Intent(this@HealthActivity, EatenTimelineActivity::class.java))
            }
        }

        cardLayout.addView(btnTimeline)

        renderCardLogs(cardLayout, logs) { it.type == titleKey }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showManageEatenMealsDialog() {
        val meals = HealthHelper.loadEatenMealTypes(
            this,
            getDefaultEatenMealTypes()
        )
        val deleteCountdowns = mutableMapOf<String, Int>()

        val maxListHeight = (resources.displayMetrics.heightPixels * 0.55f).toInt()

        val recyclerView = RecyclerView(this).apply {
            layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this@HealthActivity)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxListHeight
            )
        }

        val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            var onDragStart: ((RecyclerView.ViewHolder) -> Unit)? = null

            override fun getItemCount(): Int = meals.size

            override fun onCreateViewHolder(
                parent: ViewGroup,
                viewType: Int
            ): RecyclerView.ViewHolder {
                val density = parent.context.resources.displayMetrics.density

                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(
                        (16 * density).toInt(),
                        (12 * density).toInt(),
                        (16 * density).toInt(),
                        (12 * density).toInt()
                    )
                    layoutParams = RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT,
                        RecyclerView.LayoutParams.WRAP_CONTENT
                    )
                }

                val dragIcon = ImageView(parent.context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        (24 * density).toInt(),
                        (24 * density).toInt()
                    ).apply {
                        marginEnd = (12 * density).toInt()
                    }
                    setImageResource(android.R.drawable.ic_menu_sort_by_size)
                    setColorFilter(ColorHelper.getTextColor(this@HealthActivity))
                }

                val mealName = TextView(parent.context).apply {
                    textSize = 18f
                    setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }

                val btnDelete = createStyledButton("✕", primary = false).apply {
                    isAllCaps = false
                    insetTop = 0
                    insetBottom = 0
                    setPadding(0, 0, 0, 0)
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(
                        (36 * density).toInt(),
                        (36 * density).toInt()
                    )
                }

                row.addView(dragIcon)
                row.addView(mealName)
                row.addView(btnDelete)

                return object : RecyclerView.ViewHolder(row) {}
            }

            override fun onBindViewHolder(
                holder: RecyclerView.ViewHolder,
                position: Int
            ) {
                val row = holder.itemView as LinearLayout
                val dragIcon = row.getChildAt(0) as ImageView
                val mealName = row.getChildAt(1) as TextView
                val btnDelete = row.getChildAt(2) as MaterialButton

                val currentMeal = meals[position]
                mealName.text = currentMeal
                mealName.setOnLongClickListener {
                    val input = EditText(this@HealthActivity).apply {
                        setSingleLine()
                        setText(currentMeal)
                        setSelection(text.length)
                    }

                    val renameDialog = AlertDialog.Builder(this@HealthActivity)
                        .setTitle(
                            getString(R.string.dialog_edit_eaten_meal, currentMeal)
                        )
                        .setView(input)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.save) { _, _ ->
                            val newName = input.text.toString().trim()
                            val currentPosition = holder.bindingAdapterPosition

                            if (
                                newName.isNotEmpty() &&
                                currentPosition != RecyclerView.NO_POSITION &&
                                meals.withIndex().none { (index, name) ->
                                    index != currentPosition &&
                                            name.equals(newName, ignoreCase = true)
                                }
                            ) {
                                meals[currentPosition] = newName
                                deleteCountdowns.remove(currentMeal)
                                notifyItemChanged(currentPosition)
                            }
                        }
                        .create()

                    renameDialog.show()
                    ColorHelper.styleAlertDialog(renameDialog, this@HealthActivity)
                    true
                }
                btnDelete.text = deleteCountdowns[currentMeal]?.toString() ?: "✕"

                dragIcon.setOnTouchListener { _, event ->
                    if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                        onDragStart?.invoke(holder)
                    }
                    true
                }

                btnDelete.setOnClickListener {
                    val currentPosition = holder.bindingAdapterPosition

                    if (currentPosition != RecyclerView.NO_POSITION) {
                        val mealToDelete = meals[currentPosition]
                        val remaining = (deleteCountdowns[mealToDelete] ?: 8) - 1

                        if (remaining == 0) {
                            meals.removeAt(currentPosition)
                            deleteCountdowns.remove(mealToDelete)
                            notifyItemRemoved(currentPosition)
                        } else {
                            deleteCountdowns[mealToDelete] = remaining
                            btnDelete.text = remaining.toString()
                        }
                    }
                }
            }
        }

        recyclerView.adapter = adapter

        val itemTouchHelper = ItemTouchHelper(
            object : ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP or ItemTouchHelper.DOWN,
                0
            ) {
                override fun isLongPressDragEnabled(): Boolean = false
                override fun onMove(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                    target: RecyclerView.ViewHolder
                ): Boolean {
                    val fromPosition = viewHolder.bindingAdapterPosition
                    val toPosition = target.bindingAdapterPosition

                    if (
                        fromPosition == RecyclerView.NO_POSITION ||
                        toPosition == RecyclerView.NO_POSITION
                    ) {
                        return false
                    }

                    val movedMeal = meals.removeAt(fromPosition)
                    meals.add(toPosition, movedMeal)
                    adapter.notifyItemMoved(fromPosition, toPosition)

                    return true
                }

                override fun onSwiped( //don't delete, app breaks.
                    viewHolder: RecyclerView.ViewHolder,
                    direction: Int
                ) {
                }
            }
        )

        itemTouchHelper.attachToRecyclerView(recyclerView)

        adapter.onDragStart = { holder ->
            if (holder.bindingAdapterPosition != RecyclerView.NO_POSITION) {
                itemTouchHelper.startDrag(holder)
            }
        }

        val density = resources.displayMetrics.density

        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                (24 * density).toInt(),
                (8 * density).toInt(),
                (16 * density).toInt(),
                (8 * density).toInt()
            )
        }

        val title = TextView(this).apply {
            text = getString(R.string.manage_eaten_meals)
            textSize = 20f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val btnAdd = createStyledButton(
            getString(R.string.btn_add),
            primary = false
        )

        titleLayout.addView(title)
        titleLayout.addView(btnAdd)

        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(titleLayout)
            .setView(recyclerView)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                HealthHelper.saveEatenMealTypes(this@HealthActivity, meals)
                renderHealthPage()
            }
            .create()

        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)

        btnAdd.setOnClickListener {
            val input = EditText(this).apply {
                hint = getString(R.string.hint_eaten_meal_name)
                setSingleLine()
            }

            val addDialog = AlertDialog.Builder(this)
                .setTitle(R.string.dialog_add_eaten_meal)
                .setView(input)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save) { _, _ ->
                    val mealName = input.text.toString().trim()

                    if (
                        mealName.isNotEmpty() &&
                        meals.none { it.equals(mealName, ignoreCase = true) }
                    ) {
                        meals.add(mealName)
                        adapter.notifyDataSetChanged()
                    }
                }
                .create()

            addDialog.show()
            ColorHelper.styleAlertDialog(addDialog, this)
        }
    }

    private fun getDefaultEatenMealTypes(): List<String> {
        return listOf(
            getString(R.string.meal_breakfast),
            getString(R.string.meal_lunch),
            getString(R.string.meal_dinner)
        )
    }

    private fun showEditEatenMealDialog(
        mealName: String,
        record: EatenMealRecord?,
        defaultDateMillis: Long,
        onSaved: () -> Unit
    ) {
        val existingRecord = record ?: EatenMealRecord(
            mealType = mealName,
            timestamp = defaultDateMillis,
            memberId = activeMemberIdString,
            memberName = activeMemberNameString,
            isChecked = true
        )

        val selectedMealMemberIds = mutableListOf<String>()
        val selectedMealMemberNames = mutableListOf<String>()

        if (!existingRecord.memberId.isNullOrEmpty()) {
            selectedMealMemberIds.addAll(existingRecord.memberId!!.split(","))
        }
        if (!existingRecord.memberName.isNullOrEmpty()) {
            selectedMealMemberNames.addAll(existingRecord.memberName!!.split(", "))
        }

        var selectedTimestamp = existingRecord.timestamp

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
        }

        val tvMember = TextView(this).apply {
            val displayName = if (selectedMealMemberNames.isNotEmpty()) selectedMealMemberNames.joinToString(", ") else getString(R.string.group_general)
            text = getString(R.string.logged_in_as, displayName)
            textSize = 14f
            setPadding(0, 8, 0, 12)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val btnSelectMember = createStyledButton(getString(R.string.select_member), primary = false).apply {
            setOnClickListener {
                val optionsList = mutableListOf(getString(R.string.no_member_general))
                optionsList.addAll(systemMembers.map { it.name })

                val checkedArray = BooleanArray(optionsList.size)
                if (selectedMealMemberIds.isEmpty()) {
                    checkedArray[0] = true
                } else {
                    systemMembers.forEachIndexed { index, person ->
                        if (selectedMealMemberIds.contains(person.id)) {
                            checkedArray[index + 1] = true
                        }
                    }
                }

                val tempMealIds = mutableListOf<String>().apply { addAll(selectedMealMemberIds) }
                val tempMealNames = mutableListOf<String>().apply { addAll(selectedMealMemberNames) }

                var alertDialog: AlertDialog? = null
                var isUpdatingListView = false

                val builder = AlertDialog.Builder(this@HealthActivity)
                    .setTitle(getString(R.string.select_member))
                    .setMultiChoiceItems(optionsList.toTypedArray(), checkedArray) { _, which, isChecked ->
                        if (isUpdatingListView) return@setMultiChoiceItems
                        isUpdatingListView = true
                        try {
                            val listView = alertDialog?.listView
                            if (which == 0) {
                                if (isChecked) {
                                    tempMealIds.clear()
                                    tempMealNames.clear()
                                    for (i in 1 until checkedArray.size) {
                                        checkedArray[i] = false
                                        listView?.setItemChecked(i, false)
                                    }
                                } else {
                                    if (tempMealIds.isEmpty()) {
                                        checkedArray[0] = true
                                        listView?.setItemChecked(0, true)
                                    }
                                }
                            } else {
                                val person = systemMembers[which - 1]
                                if (isChecked) {
                                    checkedArray[0] = false
                                    listView?.setItemChecked(0, false)
                                    if (!tempMealIds.contains(person.id)) {
                                        tempMealIds.add(person.id)
                                        tempMealNames.add(person.name)
                                    }
                                } else {
                                    tempMealIds.remove(person.id)
                                    tempMealNames.remove(person.name)
                                    if (tempMealIds.isEmpty()) {
                                        checkedArray[0] = true
                                        listView?.setItemChecked(0, true)
                                    }
                                }
                            }
                        } finally {
                            isUpdatingListView = false
                        }
                    }
                    .setPositiveButton(getString(R.string.save)) { _, _ ->
                        selectedMealMemberIds.clear()
                        selectedMealMemberIds.addAll(tempMealIds)
                        selectedMealMemberNames.clear()
                        selectedMealMemberNames.addAll(tempMealNames)

                        val displayName = if (selectedMealMemberNames.isNotEmpty()) selectedMealMemberNames.joinToString(", ") else getString(R.string.group_general)
                        tvMember.text = getString(R.string.logged_in_as, displayName)
                    }
                    .setNegativeButton(getString(R.string.cancel), null)

                alertDialog = builder.create()
                alertDialog.show()
                ColorHelper.styleAlertDialog(alertDialog, this@HealthActivity)
            }
        }

        val dateFormat = DateFormat.getDateFormat(this)
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

        val tvDateTime = TextView(this).apply {
            text = "${dateFormat.format(Date(selectedTimestamp))} ${timeFormat.format(Date(selectedTimestamp))}"
            textSize = 14f
            setPadding(0, 16, 0, 12)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val btnSelectDateTime = createStyledButton(getString(R.string.label_select_date_time), primary = false).apply {
            setOnClickListener {
                val cal = Calendar.getInstance().apply { timeInMillis = selectedTimestamp }
                android.app.DatePickerDialog(
                    this@HealthActivity,
                    { _, year, month, dayOfMonth ->
                        cal.set(Calendar.YEAR, year)
                        cal.set(Calendar.MONTH, month)
                        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                        android.app.TimePickerDialog(
                            this@HealthActivity,
                            { _, hourOfDay, minute ->
                                cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                cal.set(Calendar.MINUTE, minute)
                                selectedTimestamp = cal.timeInMillis
                                tvDateTime.text = "${dateFormat.format(Date(selectedTimestamp))} ${timeFormat.format(Date(selectedTimestamp))}"
                            },
                            cal.get(Calendar.HOUR_OF_DAY),
                            cal.get(Calendar.MINUTE),
                            true
                        ).show()
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH)
                ).show()
            }
        }

        layout.addView(tvMember)
        layout.addView(btnSelectMember)
        layout.addView(tvDateTime)
        layout.addView(btnSelectDateTime)

        val builder = AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_edit_eaten_meal, mealName))
            .setView(layout)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                existingRecord.memberId = if (selectedMealMemberIds.isNotEmpty()) selectedMealMemberIds.joinToString(",") else null
                existingRecord.memberName = if (selectedMealMemberNames.isNotEmpty()) selectedMealMemberNames.joinToString(", ") else null
                existingRecord.timestamp = selectedTimestamp
                existingRecord.isChecked = true
                HealthHelper.saveOrUpdateEatenRecord(this, existingRecord)
                HealthHelper.setLastEatenTime(this, selectedTimestamp, mealName)
                onSaved()
            }
            .setNegativeButton(getString(R.string.cancel), null)

        if (record != null) {
            builder.setNeutralButton(getString(R.string.delete)) { _, _ ->
                HealthHelper.deleteEatenRecord(this, record.id)
                onSaved()
            }
        }

        builder.show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun renderNutritionCard(logs: List<HealthLogEntry>) {
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }
        val titleKey = getString(R.string.nutrition_schedule_title)
        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = titleKey
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnAdd = createStyledButton(getString(R.string.btn_add), primary = false).apply {
            setOnClickListener { showAddNutritionDialog() }
        }
        titleLayout.addView(title)
        titleLayout.addView(btnAdd)
        cardLayout.addView(titleLayout)
        cardLayout.addView(getLastLogSubtitle(titleKey, logs))

        val entries = HealthHelper.loadNutritionEntries(this)
        val density = resources.displayMetrics.density

        entries.forEach { entry ->
            val entryLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
            }

            val tvDay = TextView(this).apply {
                text = entry.dayOfWeek.ifEmpty { "-" }
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                layoutParams = LinearLayout.LayoutParams((85 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }

            val tvMealType = TextView(this).apply {
                text = entry.mealType.ifEmpty { "-" }
                textSize = 12f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = 0.85f
                layoutParams = LinearLayout.LayoutParams((80 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }

            val tvDesc = TextView(this).apply {
                text = entry.description.ifEmpty { "-" }
                textSize = 12f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                setPadding((4 * density).toInt(), 0, (8 * density).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val longClickListener = View.OnLongClickListener {
                showEditNutritionDialog(entry)
                true
            }
            entryLayout.setOnLongClickListener(longClickListener)
            tvDay.setOnLongClickListener(longClickListener)
            tvMealType.setOnLongClickListener(longClickListener)
            tvDesc.setOnLongClickListener(longClickListener)

            var deleteCountdown = 8
            val btnDel = createStyledButton("✕", primary = false).apply {
                isAllCaps = false
                insetTop = 0
                insetBottom = 0
                setPadding(0, 0, 0, 0)
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    (36 * density).toInt(),
                    (36 * density).toInt()
                )
                setOnClickListener {
                    deleteCountdown--
                    if (deleteCountdown <= 0) {
                        entries.remove(entry)
                        HealthHelper.saveNutritionEntries(this@HealthActivity, entries)
                        renderHealthPage()
                    } else {
                        text = "$deleteCountdown"
                    }
                }
            }

            entryLayout.addView(tvDay)
            entryLayout.addView(tvMealType)
            entryLayout.addView(tvDesc)
            entryLayout.addView(btnDel)
            cardLayout.addView(entryLayout)
        }

        renderCardLogs(cardLayout, logs) { it.type == titleKey }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showEditNutritionDialog(entryToEdit: NutritionScheduleEntry) {
        showNutritionDialog(entryToEdit)
    }

    private fun showNutritionDialog(existingEntry: NutritionScheduleEntry? = null) {
        val textColor = ColorHelper.getTextColor(this)
        val btnColor = ColorHelper.getBtnColor(this)
        val density = resources.displayMetrics.density

        var alertDialog: AlertDialog? = null

        val scrollView = ScrollView(this)
        val containerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }
        scrollView.addView(containerLayout)

        if (existingEntry != null) {
            val entries = HealthHelper.loadNutritionEntries(this)
            val index = entries.indexOfFirst { it.id == existingEntry.id }
            if (index != -1) {
                val moveRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, (12 * density).toInt())
                }

                val btnMoveUp = createStyledButton("⬆ " + getString(R.string.action_move_up), primary = false).apply {
                    isEnabled = index > 0
                    alpha = if (isEnabled) 1.0f else 0.4f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(0, 0, (4 * density).toInt(), 0)
                    }
                    setOnClickListener {
                        if (index > 0) {
                            val temp = entries[index]
                            entries[index] = entries[index - 1]
                            entries[index - 1] = temp
                            HealthHelper.saveNutritionEntries(this@HealthActivity, entries)
                            alertDialog?.dismiss()
                            renderHealthPage()
                        }
                    }
                }

                val btnMoveDown = createStyledButton("⬇ " + getString(R.string.action_move_down), primary = false).apply {
                    isEnabled = index < entries.size - 1
                    alpha = if (isEnabled) 1.0f else 0.4f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins((4 * density).toInt(), 0, 0, 0)
                    }
                    setOnClickListener {
                        if (index < entries.size - 1) {
                            val temp = entries[index]
                            entries[index] = entries[index + 1]
                            entries[index + 1] = temp
                            HealthHelper.saveNutritionEntries(this@HealthActivity, entries)
                            alertDialog?.dismiss()
                            renderHealthPage()
                        }
                    }
                }

                moveRow.addView(btnMoveUp)
                moveRow.addView(btnMoveDown)
                containerLayout.addView(moveRow)

                containerLayout.addView(View(this).apply {
                    setBackgroundColor(btnColor and 0x33FFFFFF)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * density).toInt()).apply { setMargins(0, 0, 0, 16) }
                })
            }
        }

        val tvDayHeader = TextView(this).apply {
            text = getString(R.string.hint_nutrition_day)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, 0, 0, (6 * density).toInt())
        }
        containerLayout.addView(tvDayHeader)

        val daysOfWeek = listOf(
            getString(R.string.monday),
            getString(R.string.tuesday),
            getString(R.string.wednesday),
            getString(R.string.thursday),
            getString(R.string.friday),
            getString(R.string.saturday),
            getString(R.string.sunday)
        )
        val selectedDays = mutableSetOf<String>()
        var specificDateString: String? = null

        val existingDayParts = existingEntry?.dayOfWeek?.split(",")?.map { it.trim() } ?: emptyList()
        if (existingEntry != null && existingEntry.dayOfWeek.contains("/")) {
            specificDateString = existingEntry.dayOfWeek
        } else {
            selectedDays.addAll(existingDayParts.filter { daysOfWeek.contains(it) })
        }

        val daysLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, (8 * density).toInt())
        }

        val daysRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val daysRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val btnDatePicker = createStyledButton(
            if (!specificDateString.isNullOrEmpty()) "📅 $specificDateString" else "📅 ${getString(R.string.select_date)}",
            primary = false
        )

        daysOfWeek.forEachIndexed { index, dayName ->
            val cb = CheckBox(this).apply {
                text = dayName.take(3)
                setTextColor(textColor)
                isChecked = selectedDays.contains(dayName)
                setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) {
                        selectedDays.add(dayName)
                        specificDateString = null
                        btnDatePicker.text = "📅 ${getString(R.string.select_date)}"
                    } else {
                        selectedDays.remove(dayName)
                    }
                }
            }
            if (index < 4) daysRow1.addView(cb) else daysRow2.addView(cb)
        }

        btnDatePicker.setOnClickListener {
            val cal = Calendar.getInstance()
            val dpd = android.app.DatePickerDialog(this, { _, year, month, dayOfMonth ->
                val selectedCal = Calendar.getInstance().apply { set(year, month, dayOfMonth) }
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                specificDateString = sdf.format(selectedCal.time)
                btnDatePicker.text = "📅 $specificDateString"
                selectedDays.clear()
                for (row in listOf(daysRow1, daysRow2)) {
                    for (i in 0 until row.childCount) {
                        (row.getChildAt(i) as? CheckBox)?.isChecked = false
                    }
                }
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
            dpd.show()
            ColorHelper.styleAlertDialog(dpd, this)
        }

        daysLayout.addView(daysRow1)
        daysLayout.addView(daysRow2)
        daysLayout.addView(btnDatePicker)
        containerLayout.addView(daysLayout)

        containerLayout.addView(View(this).apply {
            setBackgroundColor(btnColor and 0x33FFFFFF)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * density).toInt()).apply { setMargins(0, 8, 0, 16) }
        })

        val tvTypeHeader = TextView(this).apply {
            text = getString(R.string.hint_nutrition_type)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, 0, 0, (6 * density).toInt())
        }
        containerLayout.addView(tvTypeHeader)

        val mealTypes = HealthHelper.loadEatenMealTypes(
            this,
            getDefaultEatenMealTypes()
        )
        val selectedTypes = mutableSetOf<String>()
        val existingTypeParts = existingEntry?.mealType?.split(",")?.map { it.trim() } ?: emptyList()
        selectedTypes.addAll(existingTypeParts.filter { mealTypes.contains(it) })

        val typeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, (8 * density).toInt())
        }

        mealTypes.forEach { typeName ->
            val cb = CheckBox(this).apply {
                text = typeName
                setTextColor(textColor)
                isChecked = selectedTypes.contains(typeName)
                setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) selectedTypes.add(typeName) else selectedTypes.remove(typeName)
                }
            }
            typeRow.addView(cb)
        }
        val typeScrollView = HorizontalScrollView(this).apply {
            addView(typeRow)
            isFillViewport = true
        }
        containerLayout.addView(typeScrollView)

        containerLayout.addView(View(this).apply {
            setBackgroundColor(btnColor and 0x33FFFFFF)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * density).toInt()).apply { setMargins(0, 8, 0, 16) }
        })

        val tvDescHeader = TextView(this).apply {
            text = getString(R.string.hint_nutrition_description)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, 0, 0, (6 * density).toInt())
        }
        containerLayout.addView(tvDescHeader)

        val selectedFoodItems = mutableSetOf<String>()
        val foodItemsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun populateFoodItems() {
            foodItemsContainer.removeAllViews()
            val list = HealthHelper.loadSavedFoodItems(this)
            list.forEach { food ->
                val isChecked = existingEntry?.description?.contains(food, ignoreCase = true) == true
                if (isChecked) selectedFoodItems.add(food)
                val cb = CheckBox(this).apply {
                    text = food
                    setTextColor(textColor)
                    this.isChecked = selectedFoodItems.contains(food)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedFoodItems.add(food) else selectedFoodItems.remove(food)
                    }
                }
                foodItemsContainer.addView(cb)
            }
        }
        populateFoodItems()

        val btnAddFood = createStyledButton(getString(R.string.btn_add_food_item), primary = false).apply {
            setOnClickListener {
                showAddFoodItemDialog {
                    populateFoodItems()
                }
            }
        }

        val initialCustomDesc = existingEntry?.description?.let { desc ->
            var cleaned = desc
            selectedFoodItems.forEach { food ->
                cleaned = cleaned.replace(food, "", ignoreCase = true)
            }
            cleaned.replace("(", "").replace(")", "").trim().trim(',', ' ')
        } ?: ""

        val etCustomDesc = EditText(this).apply {
            hint = getString(R.string.hint_nutrition_description)
            setText(if (existingEntry != null && selectedFoodItems.isEmpty()) existingEntry.description else initialCustomDesc)
            setTextColor(textColor)
            setHintTextColor(textColor and 0x88FFFFFF.toInt())
        }

        containerLayout.addView(foodItemsContainer)
        containerLayout.addView(btnAddFood)
        containerLayout.addView(etCustomDesc)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existingEntry == null) getString(R.string.dialog_add_nutrition) else getString(R.string.dialog_add_nutrition))
            .setView(scrollView)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val finalDay = if (!specificDateString.isNullOrEmpty()) {
                    specificDateString!!
                } else {
                    selectedDays.joinToString(", ")
                }
                val finalType = selectedTypes.joinToString(", ")

                val foodListStr = selectedFoodItems.joinToString(", ")
                val customNoteStr = etCustomDesc.text.toString().trim()

                val finalDesc = buildString {
                    if (foodListStr.isNotEmpty()) append(foodListStr)
                    if (customNoteStr.isNotEmpty()) {
                        if (isNotEmpty()) append(" (").append(customNoteStr).append(")")
                        else append(customNoteStr)
                    }
                }

                val entries = HealthHelper.loadNutritionEntries(this)
                if (existingEntry != null) {
                    val idx = entries.indexOfFirst { it.id == existingEntry.id }
                    if (idx != -1) {
                        entries[idx].dayOfWeek = finalDay
                        entries[idx].mealType = finalType
                        entries[idx].description = finalDesc
                    } else {
                        entries.add(NutritionScheduleEntry(
                            id = existingEntry.id,
                            dayOfWeek = finalDay,
                            mealType = finalType,
                            description = finalDesc
                        ))
                    }
                } else {
                    if (finalDay.isNotEmpty() || finalType.isNotEmpty() || finalDesc.isNotEmpty()) {
                        entries.add(NutritionScheduleEntry(
                            dayOfWeek = finalDay,
                            mealType = finalType,
                            description = finalDesc
                        ))
                    }
                }

                HealthHelper.saveNutritionEntries(this, entries)
                HealthHelper.addLogEntry(this, HealthLogEntry(
                    memberId = activeMemberIdString,
                    memberName = activeMemberNameString,
                    type = getString(R.string.nutrition_schedule_title),
                    value = "$finalDay - $finalType: $finalDesc"
                ))
                renderHealthPage()
            }
            .setNegativeButton(getString(R.string.cancel), null)

        if (existingEntry != null) {
            builder.setNeutralButton(getString(R.string.delete)) { _, _ ->
                val entries = HealthHelper.loadNutritionEntries(this)
                entries.removeAll { it.id == existingEntry.id }
                HealthHelper.saveNutritionEntries(this, entries)
                renderHealthPage()
            }
        }

        alertDialog = builder.create()
        alertDialog.show()
        ColorHelper.styleAlertDialog(alertDialog, this)
    }

    private fun showAddNutritionDialog() {
        val textColor = ColorHelper.getTextColor(this)
        val btnColor = ColorHelper.getBtnColor(this)
        val density = resources.displayMetrics.density

        val scrollView = ScrollView(this)
        val containerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }
        scrollView.addView(containerLayout)
        
        val tvDayHeader = TextView(this).apply {
            text = getString(R.string.hint_nutrition_day)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, 0, 0, (6 * density).toInt())
        }
        containerLayout.addView(tvDayHeader)

        val daysOfWeek = listOf(
            getString(R.string.monday),
            getString(R.string.tuesday),
            getString(R.string.wednesday),
            getString(R.string.thursday),
            getString(R.string.friday),
            getString(R.string.saturday),
            getString(R.string.sunday)
        )
        val selectedDays = mutableSetOf<String>()
        var specificDateString: String? = null

        val daysLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, (8 * density).toInt())
        }

        val daysRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val daysRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val btnDatePicker = createStyledButton("📅 ${getString(R.string.select_date)}", primary = false)

        daysOfWeek.forEachIndexed { index, dayName ->
            val cb = CheckBox(this).apply {
                text = dayName.take(3)
                setTextColor(textColor)
                setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) {
                        selectedDays.add(dayName)
                        specificDateString = null
                        btnDatePicker.text = "📅 ${getString(R.string.select_date)}"
                    } else {
                        selectedDays.remove(dayName)
                    }
                }
            }
            if (index < 4) daysRow1.addView(cb) else daysRow2.addView(cb)
        }

        btnDatePicker.setOnClickListener {
            val cal = java.util.Calendar.getInstance()
            val dpd = android.app.DatePickerDialog(this, { _, year, month, dayOfMonth ->
                val selectedCal = java.util.Calendar.getInstance().apply { set(year, month, dayOfMonth) }
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                specificDateString = sdf.format(selectedCal.time)
                btnDatePicker.text = "📅 $specificDateString"
                selectedDays.clear()
                for (row in listOf(daysRow1, daysRow2)) {
                    for (i in 0 until row.childCount) {
                        (row.getChildAt(i) as? CheckBox)?.isChecked = false
                    }
                }
            }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH))
            dpd.show()
            ColorHelper.styleAlertDialog(dpd, this)
        }

        daysLayout.addView(daysRow1)
        daysLayout.addView(daysRow2)
        daysLayout.addView(btnDatePicker)
        containerLayout.addView(daysLayout)

        containerLayout.addView(View(this).apply {
            setBackgroundColor(btnColor and 0x33FFFFFF)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * density).toInt()).apply { setMargins(0, 8, 0, 16) }
        })

        val tvTypeHeader = TextView(this).apply {
            text = getString(R.string.hint_nutrition_type)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, 0, 0, (6 * density).toInt())
        }
        containerLayout.addView(tvTypeHeader)

        val mealTypes = HealthHelper.loadEatenMealTypes(
            this,
            getDefaultEatenMealTypes()
        )
        val selectedTypes = mutableSetOf<String>()

        val typeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, (8 * density).toInt())
        }

        mealTypes.forEach { typeName ->
            val cb = CheckBox(this).apply {
                text = typeName
                setTextColor(textColor)
                setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) selectedTypes.add(typeName) else selectedTypes.remove(typeName)
                }
            }
            typeRow.addView(cb)
        }
        val typeScrollView = HorizontalScrollView(this).apply {
            addView(typeRow)
            isFillViewport = true
        }
        containerLayout.addView(typeScrollView)

        containerLayout.addView(View(this).apply {
            setBackgroundColor(btnColor and 0x33FFFFFF)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * density).toInt()).apply { setMargins(0, 8, 0, 16) }
        })

        val tvDescHeader = TextView(this).apply {
            text = getString(R.string.hint_nutrition_description)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, 0, 0, (6 * density).toInt())
        }
        containerLayout.addView(tvDescHeader)

        val selectedFoodItems = mutableSetOf<String>()
        val foodItemsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun populateFoodItems() {
            foodItemsContainer.removeAllViews()
            val list = HealthHelper.loadSavedFoodItems(this)
            list.forEach { food ->
                val cb = CheckBox(this).apply {
                    text = food
                    setTextColor(textColor)
                    isChecked = selectedFoodItems.contains(food)
                    setOnCheckedChangeListener { _, isChecked ->
                        if (isChecked) selectedFoodItems.add(food) else selectedFoodItems.remove(food)
                    }
                }
                foodItemsContainer.addView(cb)
            }
        }
        populateFoodItems()

        val btnAddFood = createStyledButton(getString(R.string.btn_add_food_item), primary = false).apply {
            setOnClickListener {
                showAddFoodItemDialog {
                    populateFoodItems()
                }
            }
        }

        val etCustomDesc = EditText(this).apply {
            hint = getString(R.string.hint_nutrition_description)
            setTextColor(textColor)
            setHintTextColor(textColor and 0x88FFFFFF.toInt())
        }

        containerLayout.addView(foodItemsContainer)
        containerLayout.addView(btnAddFood)
        containerLayout.addView(etCustomDesc)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_add_nutrition))
            .setView(scrollView)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val finalDay = if (!specificDateString.isNullOrEmpty()) {
                    specificDateString!!
                } else {
                    selectedDays.joinToString(", ")
                }
                val finalType = selectedTypes.joinToString(", ")

                val foodListStr = selectedFoodItems.joinToString(", ")
                val customNoteStr = etCustomDesc.text.toString().trim()

                val finalDesc = buildString {
                    if (foodListStr.isNotEmpty()) append(foodListStr)
                    if (customNoteStr.isNotEmpty()) {
                        if (isNotEmpty()) append(" (").append(customNoteStr).append(")")
                        else append(customNoteStr)
                    }
                }

                if (finalDay.isNotEmpty() || finalType.isNotEmpty() || finalDesc.isNotEmpty()) {
                    val entries = HealthHelper.loadNutritionEntries(this)
                    entries.add(NutritionScheduleEntry(
                        dayOfWeek = finalDay,
                        mealType = finalType,
                        description = finalDesc
                    ))
                    HealthHelper.saveNutritionEntries(this, entries)
                    HealthHelper.addLogEntry(this, HealthLogEntry(
                        memberId = activeMemberIdString,
                        memberName = activeMemberNameString,
                        type = getString(R.string.nutrition_schedule_title),
                        value = "$finalDay - $finalType: $finalDesc"
                    ))
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun renderEnergyCard(logs: List<HealthLogEntry>) {
        val ratingSettings = HealthHelper.loadEnergyRatingSettings(this)
        val useThumbs = ratingSettings.useThumbs
        val minValue = ratingSettings.minValue
        val maxValue = ratingSettings.maxValue

        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }

        val titleKey = getString(R.string.energy_level_title)
        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = titleKey
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val editRatingLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        val btnEditRating = createStyledButton(
            getString(R.string.edit_energy_rating),
            primary = false
        ).apply {
            setOnClickListener {
                showEnergyRatingSettingsDialog()
            }
        }

        val tvRange = TextView(this).apply {
            text = if (useThumbs) "1–5" else "$minValue–$maxValue"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        editRatingLayout.addView(btnEditRating)
        editRatingLayout.addView(tvRange)
        titleLayout.addView(title)
        titleLayout.addView(editRatingLayout)

        val subtitle = getLastLogSubtitle(titleKey, logs)

        var energyValue = if (useThumbs) {
            3
        } else {
            minValue + (maxValue - minValue) / 2
        }

        val tvValue = TextView(this).apply {
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 4)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val thumbIndicator = TextView(this).apply {
            text = "👍"
            textSize = 36f
            gravity = Gravity.CENTER
        }

        val tvDescription = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val seekBar = SeekBar(this).apply {
            max = if (useThumbs) {
                4
            } else {
                (maxValue - minValue).coerceAtLeast(0)
            }
            progress = if (useThumbs) {
                energyValue - 1
            } else {
                (energyValue - minValue).coerceAtLeast(0)
            }
            val sliderColor = ColorHelper.getBtnColor(this@HealthActivity)
            progressTintList = ColorStateList.valueOf(sliderColor)
            thumbTintList = ColorStateList.valueOf(sliderColor)
            progressBackgroundTintList =
                ColorStateList.valueOf(sliderColor and 0x66FFFFFF)
        }

        val thumbRotations = listOf(180f, 135f, 90f, 45f, 0f)

        fun updateEnergyDisplay() {
            if (useThumbs) {
                thumbIndicator.visibility = View.VISIBLE
                thumbIndicator.rotation = thumbRotations[energyValue - 1]
                tvValue.visibility = View.GONE

                val description =
                    ratingSettings.labels["thumbs_$energyValue"].orEmpty()
                tvDescription.text = description
                tvDescription.visibility =
                    if (description.isBlank()) View.GONE else View.VISIBLE
            } else {
                thumbIndicator.visibility = View.GONE
                tvValue.visibility = View.VISIBLE
                tvValue.text = energyValue.toString()

                val description =
                    ratingSettings.labels[energyValue.toString()].orEmpty()
                tvDescription.text = description
                tvDescription.visibility =
                    if (description.isBlank()) View.GONE else View.VISIBLE
            }
        }

        seekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    energyValue = if (useThumbs) {
                        progress + 1
                    } else {
                        minValue + progress
                    }
                    updateEnergyDisplay()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
        )

        updateEnergyDisplay()

        val btnLog = createStyledButton(
            getString(R.string.btn_log_entry),
            primary = true
        ).apply {
            setOnClickListener {
                val descriptionKey = if (useThumbs) {
                    "thumbs_$energyValue"
                } else {
                    energyValue.toString()
                }
                val description =
                    ratingSettings.labels[descriptionKey].orEmpty()

                val baseValue = if (useThumbs) {
                    "👍 $energyValue / 5"
                } else {
                    "$energyValue ($minValue–$maxValue)"
                }

                val logValue = if (description.isBlank()) {
                    baseValue
                } else {
                    "$baseValue — $description"
                }

                val entry = HealthLogEntry(
                    memberId = activeMemberIdString,
                    memberName = activeMemberNameString,
                    type = "energy_level",
                    value = logValue
                )

                HealthHelper.addLogEntry(this@HealthActivity, entry)
                HealthHelper.addEnergyHistoryEntry(this@HealthActivity, entry)
                renderHealthPage()
            }
        }

        cardLayout.addView(titleLayout)
        cardLayout.addView(subtitle)

        if (useThumbs) {
            cardLayout.addView(thumbIndicator)
        } else {
            cardLayout.addView(tvValue)
        }

        cardLayout.addView(seekBar)
        cardLayout.addView(tvDescription)
        cardLayout.addView(btnLog)

        val btnHistory = createStyledButton(
            getString(R.string.btn_energy_history),
            primary = false
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, (12 * resources.displayMetrics.density).toInt(), 0, 0)
            }

            setOnClickListener {
                startActivity(
                    Intent(this@HealthActivity, EnergyTimelineActivity::class.java)
                )
            }
        }

        cardLayout.addView(btnHistory)

        renderCardLogs(cardLayout, logs) {
            it.type == titleKey || it.type == "energy_level"
        }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showEnergyRatingSettingsDialog() {
        val settings = HealthHelper.loadEnergyRatingSettings(this)

        showEnergyRatingSettingsDialog(settings) {
            HealthHelper.saveEnergyRatingSettings(this, settings)
            renderHealthPage()
        }
    }

    private fun showEnergyRatingSettingsDialog(
        settings: EnergyRatingSettings,
        slider: CustomSlider? = null,
        sensation: PhysicalSensation? = null,
        onSaved: () -> Unit
    ) {
        val density = resources.displayMetrics.density
        val labels = settings.labels.toMutableMap()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (24 * density).toInt(),
                (8 * density).toInt(),
                (24 * density).toInt(),
                (8 * density).toInt()
            )
        }

        val currentName = slider?.name ?: sensation?.name

        val sliderNameInput = currentName?.let { name ->
            EditText(this).apply {
                hint = if (sensation != null) {
                    getString(R.string.hint_sensation_name)
                } else {
                    getString(R.string.hint_slider_name)
                }
                setSingleLine()
                setText(name)
            }
        }

        if (sliderNameInput != null) {
            content.addView(sliderNameInput)
        }

        val modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }

        val numbersOption = RadioButton(this).apply {
            id = View.generateViewId()
            text = getString(R.string.energy_rating_mode_numbers)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            isChecked = !settings.useThumbs
        }

        val thumbsOption = RadioButton(this).apply {
            id = View.generateViewId()
            text = getString(R.string.energy_rating_mode_thumbs)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            isChecked = settings.useThumbs
        }

        modeGroup.addView(numbersOption)
        modeGroup.addView(thumbsOption)
        content.addView(modeGroup)

        val numberSettings = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (8 * density).toInt(), 0, 0)
        }

        val rangeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val minValueInput = EditText(this).apply {
            hint = getString(R.string.energy_rating_min_value)
            inputType =
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            setSingleLine()
            setText(settings.minValue.toString())
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = (8 * density).toInt()
            }
        }

        val maxValueInput = EditText(this).apply {
            hint = getString(R.string.energy_rating_max_value)
            inputType =
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            setSingleLine()
            setText(settings.maxValue.toString())
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        rangeRow.addView(minValueInput)
        rangeRow.addView(maxValueInput)
        numberSettings.addView(rangeRow)

        val labelsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        var displayedMin = settings.minValue
        var displayedMax = settings.maxValue

        fun saveVisibleDescriptions() {
            for (index in 0 until labelsContainer.childCount) {
                val row = labelsContainer.getChildAt(index) as? LinearLayout
                    ?: continue
                val labelKey = row.tag?.toString() ?: continue
                val descriptionInput = row.getChildAt(1) as? EditText
                    ?: continue
                val description = descriptionInput.text.toString().trim()

                if (description.isEmpty()) {
                    labels.remove(labelKey)
                } else {
                    labels[labelKey] = description
                }
            }
        }

        fun buildValueRows(
            minValue: Int,
            maxValue: Int,
            keyPrefix: String
        ) {
            saveVisibleDescriptions()
            labelsContainer.removeAllViews()

            for (value in minValue..maxValue) {
                val labelKey = "$keyPrefix$value"

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    tag = labelKey
                    setPadding(0, (2 * density).toInt(), 0, (2 * density).toInt())
                }

                val valueText = TextView(this).apply {
                    if (keyPrefix == "thumbs_") {
                        text = "👍"
                        textSize = 22f
                        rotation = listOf(180f, 135f, 90f, 45f, 0f)[value - 1]
                    } else {
                        text = value.toString()
                        textSize = 14f
                    }

                    gravity = Gravity.CENTER
                    setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                    layoutParams = LinearLayout.LayoutParams(
                        (48 * density).toInt(),
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                val descriptionInput = EditText(this).apply {
                    hint = getString(R.string.energy_rating_description_hint)
                    inputType =
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    minLines = 1
                    maxLines = 2
                    val themeTextColor = ColorHelper.getTextColor(this@HealthActivity)

                    setTextColor(themeTextColor)
                    setHintTextColor(themeTextColor and 0x88FFFFFF.toInt())
                    backgroundTintList = ColorStateList.valueOf(
                        ColorHelper.getBtnColor(this@HealthActivity)
                    )
                    setText(labels[labelKey].orEmpty())
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }

                row.addView(valueText)
                row.addView(descriptionInput)
                labelsContainer.addView(row)
            }

            displayedMin = minValue
            displayedMax = maxValue
        }

        val btnUpdateValues = createStyledButton(
            getString(R.string.energy_rating_update_values),
            primary = false
        ).apply {
            setOnClickListener {
                val minValue = minValueInput.text.toString().toIntOrNull()
                val maxValue = maxValueInput.text.toString().toIntOrNull()

                if (minValue == null || maxValue == null || minValue >= maxValue) {
                    maxValueInput.error =
                        getString(R.string.energy_rating_range_error)
                    return@setOnClickListener
                }

                buildValueRows(minValue, maxValue, "")
            }
        }

        numberSettings.addView(btnUpdateValues)
        content.addView(numberSettings)
        content.addView(labelsContainer)

        fun updateRowsForSelectedMode() {
            saveVisibleDescriptions()

            if (thumbsOption.isChecked) {
                numberSettings.visibility = View.GONE
                buildValueRows(1, 5, "thumbs_")
            } else {
                numberSettings.visibility = View.VISIBLE

                val minValue =
                    minValueInput.text.toString().toIntOrNull() ?: settings.minValue
                val maxValue =
                    maxValueInput.text.toString().toIntOrNull() ?: settings.maxValue

                if (minValue < maxValue) {
                    buildValueRows(minValue, maxValue, "")
                } else {
                    labelsContainer.removeAllViews()
                }
            }
        }

        modeGroup.setOnCheckedChangeListener { _, _ ->
            updateRowsForSelectedMode()
        }
        updateRowsForSelectedMode()

        val dialogScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }

        val dialogBuilder = AlertDialog.Builder(this)
            .setTitle(R.string.energy_rating_dialog_title)
            .setView(dialogScroll)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)

        if (slider != null || sensation != null) {
            dialogBuilder.setNeutralButton(R.string.delete, null)
        }

        val dialog = dialogBuilder.create()

        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)

        if (slider != null || sensation != null) {
            val deleteButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            var deleteCountdown = 8

            deleteButton.setOnClickListener {
                deleteCountdown--

                if (deleteCountdown == 0) {
                    if (slider != null) {
                        val customSliders = HealthHelper.loadCustomSliders(this)
                        customSliders.removeAll { it.id == slider.id }
                        HealthHelper.saveCustomSliders(this, customSliders)
                    } else if (sensation != null) {
                        val sensations = HealthHelper.loadSensations(this)
                        sensations.removeAll { it.id == sensation.id }
                        HealthHelper.saveSensations(this, sensations)
                    }

                    dialog.dismiss()
                    renderHealthPage()
                } else {
                    deleteButton.text = deleteCountdown.toString()
                }
            }
        }

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val newSliderName = sliderNameInput?.text?.toString()?.trim()

            if ((slider != null || sensation != null) && newSliderName.isNullOrBlank()) {
                sliderNameInput?.error = getString(
                    if (sensation != null) R.string.hint_sensation_name
                    else R.string.hint_slider_name
                )
                return@setOnClickListener
            }
            if (thumbsOption.isChecked) {
                saveVisibleDescriptions()
                settings.useThumbs = true
            } else {
                val minValue = minValueInput.text.toString().toIntOrNull()
                val maxValue = maxValueInput.text.toString().toIntOrNull()

                if (minValue == null || maxValue == null || minValue >= maxValue) {
                    maxValueInput.error =
                        getString(R.string.energy_rating_range_error)
                    return@setOnClickListener
                }

                if (minValue != displayedMin || maxValue != displayedMax) {
                    buildValueRows(minValue, maxValue, "")
                    Toast.makeText(
                        this,
                        R.string.energy_rating_values_updated_first,
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }

                saveVisibleDescriptions()
                settings.useThumbs = false
                settings.minValue = minValue
                settings.maxValue = maxValue
            }

            settings.labels.clear()
            settings.labels.putAll(labels)
            if (slider != null) {
                slider.name = newSliderName!!
            }
            if (sensation != null) {
                sensation.name = newSliderName!!
            }

            dialog.dismiss()
            onSaved()
        }
    }

    private fun showCustomSliderRatingDialog(
        slider: CustomSlider,
        sliders: MutableList<CustomSlider>
    ) {
        val settings = slider.ratingSettings ?: EnergyRatingSettings()

        showEnergyRatingSettingsDialog(settings, slider) {
            slider.ratingSettings = settings

            val minimum = if (settings.useThumbs) 1 else settings.minValue
            val maximum = if (settings.useThumbs) 5 else settings.maxValue
            slider.value = slider.value.coerceIn(minimum, maximum)

            HealthHelper.saveCustomSliders(this, sliders)
            renderHealthPage()
        }
    }

    private fun isRestLog(log: HealthLogEntry): Boolean {
        return log.type == getString(R.string.rest_title) ||
                log.type == "Pause / Rest" ||
                log.type == "Pauze / Rust"
    }

    private fun renderRestCard(logs: List<HealthLogEntry>) {
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }

        val restLogs = logs.filter { isRestLog(it) }
            .sortedByDescending { it.timestamp }

        val title = TextView(this).apply {
            text = getString(R.string.rest_title)
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val latestLog = restLogs.firstOrNull()
        val subtitleText = if (latestLog != null) {
            val time = SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(Date(latestLog.timestamp))
            val member = latestLog.memberName
                ?: getString(R.string.unnamed_field)
            getString(R.string.label_last_logged, time, member)
        } else {
            getString(R.string.label_never_logged)
        }

        val subtitle = TextView(this).apply {
            text = subtitleText
            textSize = 12f
            alpha = 0.7f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            setPadding(0, 2, 0, 12)
        }

        val startTs = HealthHelper.getRestStartTime(this)

        val timerLabel = TextView(this).apply {
            text = getString(R.string.rest_timer_elapsed)
            textSize = 13f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            visibility = if (startTs > 0L) View.VISIBLE else View.GONE
        }

        val timer = Chronometer(this).apply {
            textSize = 20f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            visibility = if (startTs > 0L) View.VISIBLE else View.GONE

            if (startTs > 0L) {
                val elapsedBeforeDisplay =
                    System.currentTimeMillis() - startTs
                base = android.os.SystemClock.elapsedRealtime() -
                        elapsedBeforeDisplay.coerceAtLeast(0L)
                start()
            }
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val btnToggle = createStyledButton(
            if (startTs > 0L) {
                getString(R.string.btn_stop_rest)
            } else {
                getString(R.string.btn_start_rest)
            },
            primary = true
        ).apply {
            setOnClickListener {
                val now = System.currentTimeMillis()

                if (startTs > 0L) {
                    val durationMinutes = (
                            (now - startTs + 59_999L) / 60_000L
                            ).toInt().coerceAtLeast(1)

                    HealthHelper.setRestStartTime(this@HealthActivity, 0L)

                    HealthHelper.saveOrUpdateLogEntry(
                        this@HealthActivity,
                        HealthLogEntry(
                            memberId = activeMemberIdString,
                            memberName = activeMemberNameString,
                            type = getString(R.string.rest_title),
                            timestamp = now,
                            startTimestamp = startTs,
                            value = "$durationMinutes min"
                        )
                    )
                } else {
                    HealthHelper.setRestStartTime(this@HealthActivity, now)
                    NotificationReceiver.cancelRestReminder(this@HealthActivity)
                }

                renderHealthPage()
            }
        }

        val btnCustomLog = createStyledButton(
            getString(R.string.rest_log_custom),
            primary = false
        ).apply {
            setOnClickListener {
                showCustomRestLogDialog()
            }
        }

        val btnSchedule = createStyledButton(
            getString(R.string.rest_schedule),
            primary = false
        ).apply {
            setOnClickListener {
                showRestScheduleDialog()
            }
        }

        val scheduledTime = HealthHelper.getRestReminderTime(this)
        if (scheduledTime > System.currentTimeMillis()) {
            val formattedTime = SimpleDateFormat(
                "dd MMM yyyy HH:mm",
                Locale.getDefault()
            ).format(Date(scheduledTime))

            cardLayout.addView(TextView(this).apply {
                text = getString(R.string.rest_scheduled_for, formattedTime)
                textSize = 12f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                setPadding(0, 8, 0, 4)
            })

            cardLayout.addView(createStyledButton(
                getString(R.string.rest_cancel_schedule),
                primary = false
            ).apply {
                setOnClickListener {
                    NotificationReceiver.cancelRestReminder(this@HealthActivity)
                    renderHealthPage()
                }
            })
        }

        val btnHistory = createStyledButton(
            getString(R.string.rest_history),
            primary = false
        ).apply {
            setOnClickListener {
                startActivity(
                    android.content.Intent(
                        this@HealthActivity,
                        RestHistoryActivity::class.java
                    )
                )
            }
        }

        cardLayout.addView(title)
        cardLayout.addView(subtitle)
        cardLayout.addView(timerLabel)
        cardLayout.addView(timer)
        cardLayout.addView(btnToggle)
        cardLayout.addView(btnCustomLog)
        cardLayout.addView(btnSchedule)
        cardLayout.addView(btnHistory)

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showRestHistoryDialog(restLogs: List<HealthLogEntry>) {
        if (restLogs.isEmpty()) {
            Toast.makeText(
                this,
                R.string.rest_no_history,
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val dateFormat = SimpleDateFormat(
            "dd-MM-yyyy HH:mm",
            Locale.getDefault()
        )

        val labels = restLogs.map { log ->
            val date = dateFormat.format(Date(log.timestamp))
            val value = log.value.orEmpty()
            val member = log.memberName?.takeIf { it.isNotBlank() }

            buildString {
                append(date)
                if (value.isNotBlank()) append(" · ").append(value)
                if (member != null) append(" · ").append(member)
            }
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(R.string.rest_history)
            .setItems(labels) { _, which ->
                showEditLogEntryDialog(restLogs[which])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showCustomRestLogDialog() {
        RestLogEditorDialog.show(
            context = this,
            memberId = activeMemberIdString,
            memberName = activeMemberNameString
        ) {
            renderHealthPage()
        }
    }

    private fun showRestScheduleDialog() {
        val initialTime = System.currentTimeMillis() + 60 * 60 * 1000L

        showRestDateTimePicker(initialTime) { selectedTime ->
            if (selectedTime <= System.currentTimeMillis()) {
                Toast.makeText(
                    this,
                    R.string.rest_schedule_must_be_future,
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                NotificationReceiver.scheduleRestReminder(this, selectedTime)
                renderHealthPage()
            }
        }
    }

    private fun showRestDateTimePicker(
        initialTimestamp: Long,
        onSelected: (Long) -> Unit
    ) {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = initialTimestamp
        }

        android.app.DatePickerDialog(
            this,
            { _, year, month, day ->
                calendar.set(Calendar.YEAR, year)
                calendar.set(Calendar.MONTH, month)
                calendar.set(Calendar.DAY_OF_MONTH, day)

                android.app.TimePickerDialog(
                    this,
                    { _, hour, minute ->
                        calendar.set(Calendar.HOUR_OF_DAY, hour)
                        calendar.set(Calendar.MINUTE, minute)
                        calendar.set(Calendar.SECOND, 0)
                        calendar.set(Calendar.MILLISECOND, 0)
                        onSelected(calendar.timeInMillis)
                    },
                    calendar.get(Calendar.HOUR_OF_DAY),
                    calendar.get(Calendar.MINUTE),
                    DateFormat.is24HourFormat(this)
                ).show()
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun renderPeriodTrackerCard() {
        val data = HealthHelper.loadPeriodTrackerData(this)
        val today = java.time.LocalDate.now().toEpochDay()
        val forecast = calculatePeriodForecast(data.cycles)

        val card = createCard()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }

        content.addView(TextView(this).apply {
            text = getString(R.string.period_tracker_title)
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val addPeriodButton = createStyledButton(
            getString(R.string.period_tracker_add_period),
            primary = true
        ).apply {
            setOnClickListener {
                showPeriodEditor()
            }
        }

        val historyButton = createStyledButton(
            getString(R.string.period_tracker_saved_periods),
            primary = false
        ).apply {
            setOnClickListener {
                showPeriodHistoryDialog()
            }
        }

        val buttonGap = dpToPx(8)

        actions.addView(
            addPeriodButton,
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(0, 0, buttonGap / 2, 0)
            }
        )

        actions.addView(
            historyButton,
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(buttonGap / 2, 0, 0, 0)
            }
        )

        content.addView(actions)

        content.addView(TextView(this).apply {
            text = getString(R.string.period_tracker_calendar)
            textSize = 16f
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            setPadding(0, 20, 0, 8)
        })

        var displayedYear = java.time.LocalDate.now().year

        val predictedDays = forecast?.let {
            (it.earliest.toEpochDay()..it.latest.toEpochDay()).toSet()
        } ?: emptySet()

        val likelyPredictedDay = forecast?.likely?.toEpochDay()

        val yearCalendar = PeriodYearCalendarView(this).apply {
            setYear(displayedYear)
            setData(data, predictedDays, likelyPredictedDay)
            onDayClicked = { selectedDay ->
                showPeriodDayDialog(selectedDay)
            }
        }

        val yearLabel = TextView(this).apply {
            text = displayedYear.toString()
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val yearNavigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val previousYearButton = createStyledButton("‹", primary = false)
        val nextYearButton = createStyledButton("›", primary = false)

        yearNavigation.addView(previousYearButton)
        yearNavigation.addView(yearLabel)
        yearNavigation.addView(nextYearButton)
        content.addView(yearNavigation)

        previousYearButton.setOnClickListener {
            displayedYear--
            yearLabel.text = displayedYear.toString()
            yearCalendar.setYear(displayedYear)
            yearCalendar.setData(
                HealthHelper.loadPeriodTrackerData(this),
                predictedDays,
                likelyPredictedDay
            )
        }

        nextYearButton.setOnClickListener {
            displayedYear++
            yearLabel.text = displayedYear.toString()
            yearCalendar.setYear(displayedYear)
            yearCalendar.setData(
                HealthHelper.loadPeriodTrackerData(this),
                predictedDays,
                likelyPredictedDay
            )
        }

        content.addView(
            yearCalendar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        card.addView(content)
        container.addView(card)
    }

    private data class PeriodForecast(
        val earliest: java.time.LocalDate,
        val likely: java.time.LocalDate,
        val latest: java.time.LocalDate
    )

    private fun calculatePeriodForecast(
        cycles: List<PeriodCycle>
    ): PeriodForecast? {
        val starts = cycles
            .map { it.startDay }
            .distinct()
            .sorted()

        val intervals = starts
            .zipWithNext { first, next -> (next - first).toInt() }
            .filter { it in 15..60 }

        if (intervals.isEmpty()) return null

        fun median(values: List<Double>): Double {
            val sorted = values.sorted()
            val middle = sorted.size / 2

            return if (sorted.size % 2 == 0) {
                (sorted[middle - 1] + sorted[middle]) / 2.0
            } else {
                sorted[middle]
            }
        }

        val usableIntervals = if (intervals.size >= 3) {
            val intervalValues = intervals.map { it.toDouble() }
            val middleInterval = median(intervalValues)

            val deviations = intervalValues.map {
                kotlin.math.abs(it - middleInterval)
            }
            val medianDeviation = median(deviations)

            val outlierLimit = maxOf(5.0, medianDeviation * 3.0)

            intervals.filter {
                kotlin.math.abs(it - middleInterval) <= outlierLimit
            }.ifEmpty {
                intervals
            }
        } else {
            intervals
        }

        val averageInterval =
            (usableIntervals.average() + 0.5)
                .toInt()
                .coerceIn(15, 60)

        val lastStart = java.time.LocalDate.ofEpochDay(starts.last())
        val windowDays = 3

        return PeriodForecast(
            earliest = lastStart.plusDays(
                (averageInterval - windowDays).coerceAtLeast(15).toLong()
            ),
            likely = lastStart.plusDays(averageInterval.toLong()),
            latest = lastStart.plusDays(
                (averageInterval + windowDays).coerceAtMost(60).toLong()
            )
        )
    }

    private fun showPeriodDatePicker(
        initialDay: Long,
        onSelected: (Long) -> Unit
    ) {
        val date = java.time.LocalDate.ofEpochDay(initialDay)

        android.app.DatePickerDialog(
            this,
            { _, year, month, day ->
                onSelected(
                    java.time.LocalDate.of(year, month + 1, day).toEpochDay()
                )
            },
            date.year,
            date.monthValue - 1,
            date.dayOfMonth
        ).show()
    }

    private fun formatPeriodDay(day: Long): String {
        val formatter =
            java.time.format.DateTimeFormatter
                .ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                .withLocale(Locale.getDefault())

        return java.time.LocalDate.ofEpochDay(day).format(formatter)
    }

    private fun showPeriodEditor(existingCycle: PeriodCycle? = null) {
        val originalData = HealthHelper.loadPeriodTrackerData(this)

        var selectedStartDay =
            existingCycle?.startDay ?: java.time.LocalDate.now().toEpochDay()

        var selectedEndDay = existingCycle?.endDay
        val symptomInputs = linkedMapOf<Long, EditText>()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), dpToPx(8), dpToPx(20), dpToPx(8))
        }

        val startButton = createStyledButton("", primary = false)
        val endButton = createStyledButton("", primary = false)
        val clearEndButton = createStyledButton(
            getString(R.string.period_tracker_clear_end_date),
            primary = false
        )

        val symptomsTitle = TextView(this).apply {
            text = getString(R.string.period_tracker_symptoms_title)
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            setPadding(0, dpToPx(12), 0, dpToPx(4))
        }

        val symptomsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val deletePeriodButton = createStyledButton(
            getString(R.string.period_tracker_delete_period),
            primary = false
        ).apply {
            visibility = if (existingCycle == null) View.GONE else View.VISIBLE
        }

        fun formatButtonLabels() {
            startButton.text = getString(
                R.string.period_tracker_start_date_format,
                formatPeriodDay(selectedStartDay)
            )

            endButton.text = selectedEndDay?.let {
                getString(
                    R.string.period_tracker_end_date_format,
                    formatPeriodDay(it)
                )
            } ?: getString(R.string.period_tracker_no_end_date)
        }

        fun savedSymptomsFor(day: Long): String {
            val key = day.toString()

            return existingCycle?.symptomsByDay?.get(key)
                ?: originalData.symptomsByDay[key]
                ?: originalData.cycles
                    .firstNotNullOfOrNull { it.symptomsByDay[key] }
                ?: ""
        }

        fun rebuildDailySymptomFields() {
            val currentText = symptomInputs.mapValues { (_, input) ->
                input.text.toString()
            }

            symptomInputs.clear()
            symptomsContainer.removeAllViews()

            val lastDay = selectedEndDay ?: selectedStartDay
            if (lastDay < selectedStartDay) return

            var day = selectedStartDay

            while (day <= lastDay) {
                val dayRow = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dpToPx(4), 0, dpToPx(4))
                }

                val dateLabel = TextView(this).apply {
                    text = formatPeriodDay(day)
                    setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                    textSize = 14f
                }

                val symptomInput = EditText(this).apply {
                    hint = getString(R.string.period_tracker_symptoms_hint)
                    minLines = 1
                    setText(currentText[day] ?: savedSymptomsFor(day))
                    backgroundTintList = ColorStateList.valueOf(
                        ColorHelper.getTextColor(this@HealthActivity)
                    )
                    com.interli.plural.core.FontHelper.applyTo(this)
                }

                symptomInputs[day] = symptomInput
                dayRow.addView(dateLabel)
                dayRow.addView(symptomInput)
                symptomsContainer.addView(dayRow)
                com.interli.plural.core.FontHelper.applyTo(dayRow)

                day++
            }
        }

        formatButtonLabels()

        startButton.setOnClickListener {
            showPeriodDatePicker(selectedStartDay) { pickedDay ->
                selectedStartDay = pickedDay
                formatButtonLabels()
                rebuildDailySymptomFields()
            }
        }

        endButton.setOnClickListener {
            showPeriodDatePicker(selectedEndDay ?: selectedStartDay) { pickedDay ->
                selectedEndDay = pickedDay
                formatButtonLabels()
                rebuildDailySymptomFields()
            }
        }

        clearEndButton.setOnClickListener {
            selectedEndDay = null
            formatButtonLabels()
            rebuildDailySymptomFields()
        }

        layout.addView(startButton)
        layout.addView(endButton)
        layout.addView(clearEndButton)
        layout.addView(symptomsTitle)
        layout.addView(symptomsContainer)
        layout.addView(deletePeriodButton)

        rebuildDailySymptomFields()
        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(
                layout,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(
                if (existingCycle == null) {
                    R.string.period_tracker_add_period
                } else {
                    R.string.period_tracker_edit_period
                }
            )
            .setView(scrollView)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()

        dialog.show()
        stylePeriodDialog(dialog)

        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener {
                if (selectedEndDay != null && selectedEndDay!! < selectedStartDay) {
                    Toast.makeText(
                        this,
                        R.string.period_tracker_invalid_range,
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                val updated = HealthHelper.loadPeriodTrackerData(this)

                val duplicateStart = updated.cycles.any { cycle ->
                    cycle.startDay == selectedStartDay &&
                            cycle.id != existingCycle?.id
                }

                if (duplicateStart) {
                    Toast.makeText(
                        this,
                        R.string.period_tracker_duplicate_start,
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                val cycle = existingCycle?.let { oldCycle ->
                    updated.cycles.firstOrNull { it.id == oldCycle.id }
                } ?: PeriodCycle(startDay = selectedStartDay).also {
                    updated.cycles.add(it)
                }

                cycle.startDay = selectedStartDay
                cycle.endDay = selectedEndDay
                cycle.symptomsByDay.clear()

                symptomInputs.forEach { (day, input) ->
                    val key = day.toString()
                    val symptoms = input.text.toString().trim()

                    if (symptoms.isBlank()) {
                        updated.symptomsByDay.remove(key)
                    } else {
                        cycle.symptomsByDay[key] = symptoms
                        updated.symptomsByDay.remove(key)
                    }
                }

                updated.cycles.sortBy { it.startDay }
                HealthHelper.savePeriodTrackerData(this, updated)
                dialog.dismiss()
                renderHealthPage()
            }

        if (existingCycle != null) {
            deletePeriodButton.setOnClickListener {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(R.string.period_tracker_delete_period)
                    .setMessage(R.string.period_tracker_delete_confirm)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        val updated = HealthHelper.loadPeriodTrackerData(this)
                        updated.cycles.removeAll { it.id == existingCycle.id }
                        HealthHelper.savePeriodTrackerData(this, updated)
                        dialog.dismiss()
                        renderHealthPage()
                    }
                    .show()
                    .also { stylePeriodDialog(it) }
            }
        }
    }

    private fun stylePeriodDialog(
        dialog: androidx.appcompat.app.AlertDialog
    ) {
        ColorHelper.styleAlertDialog(dialog, this)
        dialog.window?.decorView?.let {
            com.interli.plural.core.FontHelper.applyTo(it)
        }
    }

    private fun showPeriodHistoryDialog() {
        val cycles = HealthHelper.loadPeriodTrackerData(this)
            .cycles
            .sortedByDescending { it.startDay }

        if (cycles.isEmpty()) {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.period_tracker_saved_periods)
                .setMessage(R.string.period_tracker_no_saved_periods)
                .setPositiveButton(R.string.close, null)
                .show()
                .also { stylePeriodDialog(it) }
            return
        }

        val labels = cycles.map { cycle ->
            val endDate = cycle.endDay?.let { formatPeriodDay(it) }
                ?: getString(R.string.period_tracker_no_end_date)

            getString(
                R.string.period_tracker_period_range,
                formatPeriodDay(cycle.startDay),
                endDate
            )
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.period_tracker_saved_periods)
            .setItems(labels.toTypedArray()) { _, index ->
                showPeriodEditor(cycles[index])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .also { stylePeriodDialog(it) }
    }

    private fun showPeriodDayDialog(day: Long) {
        val dayKey = day.toString()
        val data = HealthHelper.loadPeriodTrackerData(this)

        val belongsToCycle = data.cycles.any { cycle ->
            day >= cycle.startDay &&
                    day <= (cycle.endDay ?: cycle.startDay)
        }

        val isPeriodDay =
            data.periodDayOverrides[dayKey] ?: belongsToCycle

        val existingSymptoms =
            data.symptomsByDay[dayKey]
                ?: data.cycles
                    .firstNotNullOfOrNull { it.symptomsByDay[dayKey] }
                ?: ""

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), dpToPx(8), dpToPx(20), 0)
        }

        val periodCheckBox = CheckBox(this).apply {
            text = getString(R.string.period_tracker_day_is_period)
            isChecked = isPeriodDay
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            buttonTintList = ColorStateList.valueOf(
                ColorHelper.getBtnColor(this@HealthActivity)
            )
        }

        val symptomsInput = EditText(this).apply {
            hint = getString(R.string.period_tracker_symptoms_hint)
            minLines = 3
            setText(existingSymptoms)
            backgroundTintList = ColorStateList.valueOf(
                ColorHelper.getTextColor(this@HealthActivity)
            )
            com.interli.plural.core.FontHelper.applyTo(this)
        }

        layout.addView(periodCheckBox)
        layout.addView(symptomsInput)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(
                getString(
                    R.string.period_tracker_day_actions_title,
                    formatPeriodDay(day)
                )
            )
            .setView(layout)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val updated = HealthHelper.loadPeriodTrackerData(this)

                if (periodCheckBox.isChecked == belongsToCycle) {
                    updated.periodDayOverrides.remove(dayKey)
                } else {
                    updated.periodDayOverrides[dayKey] = periodCheckBox.isChecked
                }

                val symptoms = symptomsInput.text.toString().trim()
                if (symptoms.isBlank()) {
                    updated.symptomsByDay.remove(dayKey)
                    updated.cycles.forEach { it.symptomsByDay.remove(dayKey) }
                } else {
                    updated.symptomsByDay[dayKey] = symptoms
                    updated.cycles.forEach { it.symptomsByDay.remove(dayKey) }
                }

                HealthHelper.savePeriodTrackerData(this, updated)
                renderHealthPage()
            }
            .show()
            .also { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun dpToPx(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun renderWeightCard(logs: List<HealthLogEntry>) {
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }
        val titleKey = getString(R.string.weight_tracker_title)
        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = titleKey
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnLog = createStyledButton(getString(R.string.btn_add), primary = false).apply {
            setOnClickListener { showLogWeightDialog() }
        }
        titleLayout.addView(title)
        titleLayout.addView(btnLog)
        cardLayout.addView(titleLayout)
        cardLayout.addView(getLastLogSubtitle(titleKey, logs))

        renderCardLogs(cardLayout, logs) { it.type == titleKey }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showLogWeightDialog() {
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = getString(R.string.hint_weight_kg)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_log_weight))
            .setView(et)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val valStr = et.text.toString().trim()
                if (valStr.isNotEmpty()) {
                    HealthHelper.addLogEntry(this, HealthLogEntry(
                        memberId = activeMemberIdString,
                        memberName = activeMemberNameString,
                        type = getString(R.string.weight_tracker_title),
                        value = "$valStr kg"
                    ))
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun renderMedicationCard(logs: List<HealthLogEntry>) {
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }
        val titleKey = getString(R.string.medication_title)
        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 8)
        }
        val title = TextView(this).apply {
            text = titleKey
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnAdd = createStyledButton(getString(R.string.btn_add), primary = false).apply {
            setOnClickListener { showAddMedicationDialog() }
        }
        titleLayout.addView(title)
        titleLayout.addView(btnAdd)
        cardLayout.addView(titleLayout)
        cardLayout.addView(getLastLogSubtitle(titleKey, logs))

        val medications = HealthHelper.loadMedications(this)
        val todayMillis = System.currentTimeMillis()
        val tz = java.util.TimeZone.getDefault()
        val density = resources.displayMetrics.density

        medications.forEach { med ->
            val isTakenToday =
                med.isTakenToday && med.lastTakenTimestamp != null && HealthHelper.isSameDay(
                    med.lastTakenTimestamp!!,
                    todayMillis,
                    tz
                )
            if (med.isTakenToday != isTakenToday) {
                med.isTakenToday = isTakenToday
                HealthHelper.saveMedications(this, medications)
            }

            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    (8 * density).toInt(),
                    (6 * density).toInt(),
                    (8 * density).toInt(),
                    (6 * density).toInt()
                )
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    setStroke(1, ColorHelper.getBtnColor(this@HealthActivity) and 0x22FFFFFF)
                    cornerRadius = 8f * density
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, (4 * density).toInt(), 0, (4 * density).toInt()) }
            }

            val checkBox = androidx.appcompat.widget.AppCompatCheckBox(this).apply {
                isChecked = isTakenToday
                buttonTintList =
                    ColorStateList.valueOf(ColorHelper.getBtnColor(this@HealthActivity))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, (2 * density).toInt(), 0) }
                setOnClickListener {
                    val newChecked = this.isChecked
                    med.isTakenToday = newChecked
                    if (newChecked) {
                        med.lastTakenTimestamp = System.currentTimeMillis()
                        HealthHelper.addLogEntry(
                            this@HealthActivity, HealthLogEntry(
                                memberId = activeMemberIdString,
                                memberName = activeMemberNameString,
                                type = titleKey,
                                value = "${med.name ?: ""}${if (!med.dosage.isNullOrEmpty()) " (${med.dosage})" else ""}"
                            )
                        )
                    }
                    HealthHelper.saveMedications(this@HealthActivity, medications)
                    renderHealthPage()
                }
            }

            val timeDisplayStr = if (isTakenToday && med.lastTakenTimestamp != null) {
                SimpleDateFormat(
                    "HH:mm",
                    Locale.getDefault()
                ).format(Date(med.lastTakenTimestamp!!))
            } else if (!med.scheduledTime.isNullOrEmpty()) {
                med.scheduledTime!!
            } else {
                "-"
            }

            val tvTime = TextView(this).apply {
                text = timeDisplayStr
                textSize = 11f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = if (isTakenToday) 1.0f else 0.7f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    (52 * density).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, (6 * density).toInt(), 0) }
                setOnClickListener {
                    if (isTakenToday) {
                        showLogMedicationCustomTimeDialog(med)
                    } else {
                        showAddMedicationDialog(existingMed = med)
                    }
                }
            }

            val tvName = TextView(this).apply {
                text = med.name ?: ""
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = if (isTakenToday) 0.6f else 1.0f
                layoutParams = LinearLayout.LayoutParams(
                    (105 * density).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, (6 * density).toInt(), 0) }
                setOnClickListener { showAddMedicationDialog(existingMed = med) }
            }

            val tvDosage = TextView(this).apply {
                text = if (!med.dosage.isNullOrEmpty()) med.dosage else "-"
                textSize = 12f
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                alpha = if (isTakenToday) 0.5f else 0.85f
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setOnClickListener { showAddMedicationDialog(existingMed = med) }
            }

            var deleteCountdown = 8
            val btnDel = createStyledButton("✕", primary = false).apply {
                isAllCaps = false
                insetTop = 0
                insetBottom = 0
                setPadding(0, 0, 0, 0)
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    (32 * density).toInt(),
                    (32 * density).toInt()
                )
                setOnClickListener {
                    deleteCountdown--
                    if (deleteCountdown <= 0) {
                        medications.remove(med)
                        HealthHelper.saveMedications(this@HealthActivity, medications)
                        renderHealthPage()
                    } else {
                        text = "$deleteCountdown"
                    }
                }
            }

            val longClickListener = View.OnLongClickListener {
                showAddMedicationDialog(existingMed = med)
                true
            }

            rowLayout.setOnLongClickListener(longClickListener)
            tvName.setOnLongClickListener(longClickListener)
            tvDosage.setOnLongClickListener(longClickListener)
            tvTime.setOnLongClickListener(longClickListener)

            rowLayout.addView(checkBox)
            rowLayout.addView(tvTime)
            rowLayout.addView(tvName)
            rowLayout.addView(tvDosage)
            rowLayout.addView(btnDel)


            cardLayout.addView(rowLayout)
        }

        val btnHistory = createStyledButton(
            getString(R.string.btn_medication_history),
            primary = false
        ).apply {
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, (16 * density).toInt(), 0, 0)
            }
            setOnClickListener {
                startActivity(Intent(this@HealthActivity, MedicationHistoryActivity::class.java))
            }
        }

        cardLayout.addView(btnHistory)

        renderCardLogs(cardLayout, logs) { it.type == titleKey }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showAddMedicationDialog(existingMed: MedicationItem? = null) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 16)
        }
        val etName = EditText(this).apply {
            hint = getString(R.string.hint_medication_name)
            setText(existingMed?.name ?: "")
        }
        val etDosage = EditText(this).apply {
            hint = getString(R.string.hint_medication_dosage)
            setText(existingMed?.dosage ?: "")
        }

        var selectedTimeStr = existingMed?.scheduledTime ?: ""
        val btnSelectTime = createStyledButton(
            if (selectedTimeStr.isNotEmpty()) "⏰ $selectedTimeStr" else "⏰ ${getString(R.string.label_select_date_time)}",
            primary = false
        ).apply {
            setOnClickListener {
                val initHour = if (selectedTimeStr.contains(":")) selectedTimeStr.split(":")[0].toIntOrNull() ?: 8 else 8
                val initMin = if (selectedTimeStr.contains(":")) selectedTimeStr.split(":")[1].toIntOrNull() ?: 0 else 0
                android.app.TimePickerDialog(
                    this@HealthActivity,
                    { _, hourOfDay, minute ->
                        selectedTimeStr = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minute)
                        text = "⏰ $selectedTimeStr"
                    },
                    initHour,
                    initMin,
                    true
                ).show()
            }
        }

        layout.addView(etName)
        layout.addView(etDosage)
        layout.addView(btnSelectTime)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existingMed == null) getString(R.string.dialog_add_medication) else getString(R.string.dialog_add_medication))
            .setView(layout)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val name = etName.text.toString().trim()
                val dosage = etDosage.text.toString().trim()
                if (name.isNotEmpty()) {
                    val list = HealthHelper.loadMedications(this)
                    if (existingMed != null) {
                        val idx = list.indexOfFirst { it.id == existingMed.id }
                        if (idx >= 0) {
                            list[idx].name = name
                            list[idx].dosage = dosage
                            list[idx].scheduledTime = selectedTimeStr
                        }
                    } else {
                        list.add(MedicationItem(name = name, dosage = dosage, scheduledTime = selectedTimeStr))
                    }
                    HealthHelper.saveMedications(this, list)
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)

        val dialog = builder.create()
        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)
    }

    private fun showLogMedicationCustomTimeDialog(med: MedicationItem) {
        var logTimestamp = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val dateTimeFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 16)
        }
        val tvInfo = TextView(this).apply {
            text = "${med.name}${if (med.dosage.isNotEmpty()) " (${med.dosage})" else ""}"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }
        val btnSelectDateTime = createStyledButton(dateTimeFormat.format(Date(logTimestamp)), primary = false).apply {
            setOnClickListener {
                android.app.DatePickerDialog(
                    this@HealthActivity,
                    { _, year, month, dayOfMonth ->
                        cal.set(Calendar.YEAR, year)
                        cal.set(Calendar.MONTH, month)
                        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                        android.app.TimePickerDialog(
                            this@HealthActivity,
                            { _, hourOfDay, minute ->
                                cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                cal.set(Calendar.MINUTE, minute)
                                logTimestamp = cal.timeInMillis
                                text = dateTimeFormat.format(Date(logTimestamp))
                            },
                            cal.get(Calendar.HOUR_OF_DAY),
                            cal.get(Calendar.MINUTE),
                            true
                        ).show()
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH)
                ).show()
            }
        }
        layout.addView(tvInfo)
        layout.addView(btnSelectDateTime)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.btn_take_medication))
            .setView(layout)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                med.isTakenToday = true
                med.lastTakenTimestamp = logTimestamp
                val medications = HealthHelper.loadMedications(this)
                val idx = medications.indexOfFirst { it.id == med.id }
                if (idx >= 0) medications[idx] = med
                HealthHelper.saveMedications(this, medications)

                val titleKey = getString(R.string.medication_title)
                HealthHelper.addLogEntry(this, HealthLogEntry(
                    timestamp = logTimestamp,
                    memberId = activeMemberIdString,
                    memberName = activeMemberNameString,
                    type = titleKey,
                    value = "${med.name}${if (med.dosage.isNotEmpty()) " (${med.dosage})" else ""}"
                ))
                renderHealthPage()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showEditLogEntryDialog(log: HealthLogEntry) {
        var selectedTimestamp = log.timestamp
        val selectedLogMemberIds = mutableListOf<String>()
        val selectedLogMemberNames = mutableListOf<String>()

        if (!log.memberId.isNullOrEmpty()) {
            selectedLogMemberIds.addAll(log.memberId!!.split(","))
        }
        if (!log.memberName.isNullOrEmpty()) {
            selectedLogMemberNames.addAll(log.memberName!!.split(", "))
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
        }

        val tvMember = TextView(this).apply {
            val displayName = if (selectedLogMemberNames.isNotEmpty()) selectedLogMemberNames.joinToString(", ") else getString(R.string.group_general)
            text = getString(R.string.logged_in_as, displayName)
            textSize = 14f
            setPadding(0, 8, 0, 12)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val btnSelectMember = createStyledButton(getString(R.string.select_member), primary = false).apply {
            setOnClickListener {
                val optionsList = mutableListOf(getString(R.string.no_member_general))
                optionsList.addAll(systemMembers.map { it.name })

                val checkedArray = BooleanArray(optionsList.size)
                if (selectedLogMemberIds.isEmpty()) {
                    checkedArray[0] = true
                } else {
                    systemMembers.forEachIndexed { index, person ->
                        if (selectedLogMemberIds.contains(person.id)) {
                            checkedArray[index + 1] = true
                        }
                    }
                }

                val tempIds = mutableListOf<String>().apply { addAll(selectedLogMemberIds) }
                val tempNames = mutableListOf<String>().apply { addAll(selectedLogMemberNames) }

                var alertDialog: AlertDialog? = null
                var isUpdatingListView = false

                val builder = AlertDialog.Builder(this@HealthActivity)
                    .setTitle(getString(R.string.select_member))
                    .setMultiChoiceItems(optionsList.toTypedArray(), checkedArray) { _, which, isChecked ->
                        if (isUpdatingListView) return@setMultiChoiceItems
                        isUpdatingListView = true
                        try {
                            val listView = alertDialog?.listView
                            if (which == 0) {
                                if (isChecked) {
                                    tempIds.clear()
                                    tempNames.clear()
                                    for (i in 1 until checkedArray.size) {
                                        checkedArray[i] = false
                                        listView?.setItemChecked(i, false)
                                    }
                                } else {
                                    if (tempIds.isEmpty()) {
                                        checkedArray[0] = true
                                        listView?.setItemChecked(0, true)
                                    }
                                }
                            } else {
                                val person = systemMembers[which - 1]
                                if (isChecked) {
                                    checkedArray[0] = false
                                    listView?.setItemChecked(0, false)
                                    if (!tempIds.contains(person.id)) {
                                        tempIds.add(person.id)
                                        tempNames.add(person.name)
                                    }
                                } else {
                                    tempIds.remove(person.id)
                                    tempNames.remove(person.name)
                                    if (tempIds.isEmpty()) {
                                        checkedArray[0] = true
                                        listView?.setItemChecked(0, true)
                                    }
                                }
                            }
                        } finally {
                            isUpdatingListView = false
                        }
                    }
                    .setPositiveButton(getString(R.string.save)) { _, _ ->
                        selectedLogMemberIds.clear()
                        selectedLogMemberIds.addAll(tempIds)
                        selectedLogMemberNames.clear()
                        selectedLogMemberNames.addAll(tempNames)

                        val displayName = if (selectedLogMemberNames.isNotEmpty()) selectedLogMemberNames.joinToString(", ") else getString(R.string.group_general)
                        tvMember.text = getString(R.string.logged_in_as, displayName)
                    }
                    .setNegativeButton(getString(R.string.cancel), null)

                alertDialog = builder.create()
                alertDialog.show()
                ColorHelper.styleAlertDialog(alertDialog, this@HealthActivity)
            }
        }

        val dateTimeFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

        val tvDateTime = TextView(this).apply {
            text = dateTimeFormat.format(Date(selectedTimestamp))
            textSize = 14f
            setPadding(0, 16, 0, 12)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val btnSelectDateTime = createStyledButton(getString(R.string.label_select_date_time), primary = false).apply {
            setOnClickListener {
                val cal = Calendar.getInstance().apply { timeInMillis = selectedTimestamp }
                android.app.DatePickerDialog(
                    this@HealthActivity,
                    { _, year, month, dayOfMonth ->
                        cal.set(Calendar.YEAR, year)
                        cal.set(Calendar.MONTH, month)
                        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                        android.app.TimePickerDialog(
                            this@HealthActivity,
                            { _, hourOfDay, minute ->
                                cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                cal.set(Calendar.MINUTE, minute)
                                selectedTimestamp = cal.timeInMillis
                                tvDateTime.text = dateTimeFormat.format(Date(selectedTimestamp))
                            },
                            cal.get(Calendar.HOUR_OF_DAY),
                            cal.get(Calendar.MINUTE),
                            true
                        ).show()
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH)
                ).show()
            }
        }

        val etValue = EditText(this).apply {
            setText(log.value)
            hint = "Details / Value"
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            setHintTextColor(ColorHelper.getTextColor(this@HealthActivity) and 0x88FFFFFF.toInt())
        }

        layout.addView(tvMember)
        layout.addView(btnSelectMember)
        layout.addView(tvDateTime)
        layout.addView(btnSelectDateTime)
        layout.addView(etValue)

        AlertDialog.Builder(this)
            .setTitle(log.type)
            .setView(layout)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                log.memberId = if (selectedLogMemberIds.isNotEmpty()) selectedLogMemberIds.joinToString(",") else null
                log.memberName = if (selectedLogMemberNames.isNotEmpty()) selectedLogMemberNames.joinToString(", ") else null
                log.timestamp = selectedTimestamp
                log.value = etValue.text.toString().trim()
                HealthHelper.saveOrUpdateLogEntry(this, log)
                renderHealthPage()
            }
            .setNeutralButton(getString(R.string.delete)) { _, _ ->
                HealthHelper.deleteLogEntry(this, log.id)
                renderHealthPage()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun renderSensationsCard(logs: List<HealthLogEntry>) {
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }

        val titleKey = getString(R.string.sensations_title)
        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = titleKey
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val btnAdd = createStyledButton(
            getString(R.string.btn_add),
            primary = false
        ).apply {
            setOnClickListener { showAddSensationDialog() }
        }

        titleLayout.addView(title)
        titleLayout.addView(btnAdd)
        cardLayout.addView(titleLayout)

        val sensations = HealthHelper.loadSensations(this)
        val sensationNames = sensations.map { it.name }
        cardLayout.addView(getLastLogSubtitle(titleKey, logs, sensationNames))

        val density = resources.displayMetrics.density

        sensations.forEachIndexed { index, sensation ->
            val settings = sensation.ratingSettings
                ?: EnergyRatingSettings(minValue = 0, maxValue = 10).also {
                    sensation.ratingSettings = it
                    HealthHelper.saveSensations(this, sensations)
                }

            val useThumbs = settings.useThumbs
            val minValue = if (useThumbs) 1 else settings.minValue
            val maxValue = if (useThumbs) 5 else settings.maxValue

            sensation.intensity = sensation.intensity.coerceIn(minValue, maxValue)
            var value = sensation.intensity

            val itemLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
            }

            val headerLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val name = TextView(this).apply {
                text = sensation.name
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val btnEdit = createStyledButton(
                getString(R.string.edit),
                primary = false
            ).apply {
                setOnClickListener {
                    showPhysicalSensationRatingDialog(sensation)
                }
            }

            headerLayout.addView(name)
            headerLayout.addView(btnEdit)

            val tvValue = TextView(this).apply {
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            }

            val thumbIndicator = TextView(this).apply {
                text = "👍"
                textSize = 36f
                gravity = Gravity.CENTER
            }

            val tvDescription = TextView(this).apply {
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, (8 * density).toInt())
                setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            }

            val seekBar = SeekBar(this).apply {
                max = (maxValue - minValue).coerceAtLeast(0)
                progress = (value - minValue).coerceIn(0, max)

                val sliderColor = ColorHelper.getBtnColor(this@HealthActivity)
                progressTintList = ColorStateList.valueOf(sliderColor)
                thumbTintList = ColorStateList.valueOf(sliderColor)
                progressBackgroundTintList =
                    ColorStateList.valueOf(sliderColor and 0x66FFFFFF)
            }

            val thumbRotations = listOf(180f, 135f, 90f, 45f, 0f)

            fun updateDisplay() {
                if (useThumbs) {
                    thumbIndicator.visibility = View.VISIBLE
                    thumbIndicator.rotation = thumbRotations[value - 1]
                    tvValue.visibility = View.GONE

                    tvDescription.text =
                        settings.labels["thumbs_$value"].orEmpty()
                } else {
                    thumbIndicator.visibility = View.GONE
                    tvValue.visibility = View.VISIBLE
                    tvValue.text = value.toString()

                    tvDescription.text =
                        settings.labels[value.toString()].orEmpty()
                }

                tvDescription.visibility =
                    if (tvDescription.text.isNullOrBlank()) View.GONE else View.VISIBLE
            }

            seekBar.setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        value = minValue + progress
                        updateDisplay()
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        sensation.intensity = value
                        HealthHelper.saveSensations(this@HealthActivity, sensations)
                    }
                }
            )

            updateDisplay()

            val btnLog = createStyledButton(
                getString(R.string.btn_log_entry),
                primary = true
            ).apply {
                setOnClickListener {
                    val descriptionKey = if (useThumbs) {
                        "thumbs_$value"
                    } else {
                        value.toString()
                    }
                    val description = settings.labels[descriptionKey].orEmpty()

                    val baseValue = if (useThumbs) {
                        "👍 $value / 5"
                    } else {
                        "$value ($minValue–$maxValue)"
                    }

                    val logValue = if (description.isBlank()) {
                        baseValue
                    } else {
                        "$baseValue — $description"
                    }

                    HealthHelper.addLogEntry(
                        this@HealthActivity,
                        HealthLogEntry(
                            memberId = activeMemberIdString,
                            memberName = activeMemberNameString,
                            type = sensation.name,
                            value = logValue
                        )
                    )
                    renderHealthPage()
                }
            }

            itemLayout.addView(headerLayout)
            itemLayout.addView(tvValue)
            itemLayout.addView(thumbIndicator)
            itemLayout.addView(seekBar)
            itemLayout.addView(tvDescription)
            itemLayout.addView(btnLog)
            cardLayout.addView(itemLayout)

            if (index < sensations.lastIndex) {
                val divider = View(this).apply {
                    setBackgroundColor(
                        ColorHelper.getBtnColor(this@HealthActivity) and 0x33FFFFFF
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (1 * density).toInt().coerceAtLeast(1)
                    ).apply {
                        topMargin = (4 * density).toInt()
                        bottomMargin = (4 * density).toInt()
                    }
                }
                cardLayout.addView(divider)
            }
        }

        renderCardLogs(cardLayout, logs) {
            it.type == titleKey || sensationNames.contains(it.type)
        }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showPhysicalSensationRatingDialog(sensation: PhysicalSensation) {
        val settings = sensation.ratingSettings
            ?: EnergyRatingSettings(minValue = 0, maxValue = 10)

        showEnergyRatingSettingsDialog(
            settings = settings,
            sensation = sensation
        ) {
            val sensations = HealthHelper.loadSensations(this)
            val savedSensation = sensations.firstOrNull { it.id == sensation.id }

            if (savedSensation != null) {
                savedSensation.name = sensation.name
                savedSensation.ratingSettings = settings

                val minimum = if (settings.useThumbs) 1 else settings.minValue
                val maximum = if (settings.useThumbs) 5 else settings.maxValue
                savedSensation.intensity =
                    savedSensation.intensity.coerceIn(minimum, maximum)

                HealthHelper.saveSensations(this, sensations)
            }

            renderHealthPage()
        }
    }

    private fun showAddSensationDialog() {
        val et = EditText(this).apply { hint = getString(R.string.hint_sensation_name) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_add_sensation))
            .setView(et)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val name = et.text.toString().trim()
                if (name.isNotEmpty()) {
                    val list = HealthHelper.loadSensations(this)
                    list.add(PhysicalSensation(name = name))
                    HealthHelper.saveSensations(this, list)
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun renderCustomCountersCards(logs: List<HealthLogEntry>) {
        val counters = HealthHelper.loadCustomCounters(this)

        counters.forEach { counter ->
            renderCustomCounterCard(counter, counters, logs)
        }

        val density = resources.displayMetrics.density
    }

    private fun renderCustomCounterCard(
        counter: CustomCounter,
        allCounters: MutableList<CustomCounter>,
        logs: List<HealthLogEntry>
    ) {
        val density = resources.displayMetrics.density
        val card = createCard()

        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }

        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = counter.name
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val btnEdit = createStyledButton(
            getString(R.string.edit),
            primary = false
        ).apply {
            setOnClickListener {
                showEditCustomCounterDialog(counter, allCounters)
            }
        }

        titleLayout.addView(title)
        titleLayout.addView(btnEdit)

        var count = counter.count

        val counterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, (16 * density).toInt(), 0, (8 * density).toInt())
        }

        val tvStatus = TextView(this).apply {
            text = "$count / ${counter.target}"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding((20 * density).toInt(), 0, (20 * density).toInt(), 0)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val btnMinus = createStyledButton("-", primary = false).apply {
            isAllCaps = false
            insetTop = 0
            insetBottom = 0
            setPadding(0, 0, 0, 0)
            textSize = 20f
            layoutParams = LinearLayout.LayoutParams(
                (48 * density).toInt(),
                (42 * density).toInt()
            )

            setOnClickListener {
                if (count > 0) {
                    count--
                    counter.count = count
                    HealthHelper.saveCustomCounters(this@HealthActivity, allCounters)
                    tvStatus.text = "$count / ${counter.target}"
                }
            }
        }

        val btnPlus = createStyledButton("+", primary = false).apply {
            isAllCaps = false
            insetTop = 0
            insetBottom = 0
            setPadding(0, 0, 0, 0)
            textSize = 20f
            layoutParams = LinearLayout.LayoutParams(
                (48 * density).toInt(),
                (42 * density).toInt()
            )

            setOnClickListener {
                count++
                counter.count = count
                HealthHelper.saveCustomCounters(this@HealthActivity, allCounters)

                HealthHelper.addLogEntry(
                    this@HealthActivity,
                    HealthLogEntry(
                        memberId = activeMemberIdString,
                        memberName = activeMemberNameString,
                        type = counter.name,
                        value = count.toString()
                    )
                )

                renderHealthPage()
            }
        }

        counterRow.addView(btnMinus)
        counterRow.addView(tvStatus)
        counterRow.addView(btnPlus)

        cardLayout.addView(titleLayout)
        cardLayout.addView(counterRow)

        renderCardLogs(cardLayout, logs) {
            it.type == counter.name
        }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showEditCustomCounterDialog(
        counter: CustomCounter,
        allCounters: MutableList<CustomCounter>
    ) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 16)
        }

        val etName = EditText(this).apply {
            hint = getString(R.string.hint_counter_name)
            setText(counter.name)
        }

        val etCount = EditText(this).apply {
            hint = getString(R.string.hint_counter_current_count)
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(counter.count.toString())
        }

        val etTarget = EditText(this).apply {
            hint = getString(R.string.hint_counter_target)
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(counter.target.toString())
        }

        layout.addView(etName)
        layout.addView(etCount)
        layout.addView(etTarget)

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.edit))
            .setView(layout)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val newName = etName.text.toString().trim()
                if (newName.isNotEmpty()) {
                    counter.name = newName
                    counter.count = etCount.text.toString()
                        .toIntOrNull() ?: counter.count
                    counter.target = etTarget.text.toString()
                        .toIntOrNull() ?: counter.target

                    HealthHelper.saveCustomCounters(this, allCounters)
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .setNeutralButton(R.string.delete, null)
            .create()

        dialog.show()
        ColorHelper.styleAlertDialog(dialog, this)

        val deleteButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
        var deleteCountdown = 8

        deleteButton.setOnClickListener {
            deleteCountdown--

            if (deleteCountdown == 0) {
                allCounters.remove(counter)
                HealthHelper.saveCustomCounters(this, allCounters)
                dialog.dismiss()
                renderHealthPage()
            } else {
                deleteButton.text = deleteCountdown.toString()
            }
        }
    }

    private fun showAddCustomCounterDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 16)
        }
        val etName = EditText(this).apply { hint = getString(R.string.hint_counter_name) }
        val etTarget = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.hint_counter_target)
        }
        layout.addView(etName)
        layout.addView(etTarget)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_add_counter))
            .setView(layout)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val name = etName.text.toString().trim()
                val target = etTarget.text.toString().toIntOrNull() ?: 8
                if (name.isNotEmpty()) {
                    val list = HealthHelper.loadCustomCounters(this)
                    list.add(CustomCounter(name = name, target = target))
                    HealthHelper.saveCustomCounters(this, list)
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun renderCustomSlidersCards(logs: List<HealthLogEntry>) {
        val sliders = HealthHelper.loadCustomSliders(this)

        sliders.forEach { slider ->
            renderCustomSliderCard(slider, sliders, logs)
        }
    }

    private fun renderCustomSliderCard(
        slider: CustomSlider,
        sliders: MutableList<CustomSlider>,
        logs: List<HealthLogEntry>
    ) {
        val settings = slider.ratingSettings ?: EnergyRatingSettings().also {
            slider.ratingSettings = it
            HealthHelper.saveCustomSliders(this, sliders)
        }

        val useThumbs = settings.useThumbs
        val minValue = settings.minValue
        val maxValue = settings.maxValue
        val minimum = if (useThumbs) 1 else minValue
        val maximum = if (useThumbs) 5 else maxValue

        slider.value = slider.value.coerceIn(minimum, maximum)

        val logType = "custom_slider_${slider.id}"
        val card = createCard()
        val cardLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }

        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = slider.name
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val editRatingLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        val btnEdit = createStyledButton(
            getString(R.string.edit),
            primary = false
        ).apply {
            setOnClickListener {
                showCustomSliderRatingDialog(slider, sliders)
            }
        }

        val tvRange = TextView(this).apply {
            text = if (useThumbs) "1–5" else "$minValue–$maxValue"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        editRatingLayout.addView(btnEdit)
        editRatingLayout.addView(tvRange)
        titleLayout.addView(title)
        titleLayout.addView(editRatingLayout)

        cardLayout.addView(titleLayout)
        cardLayout.addView(
            getLastLogSubtitle(logType, logs, listOf(slider.name))
        )

        var sliderValue = slider.value

        val tvValue = TextView(this).apply {
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 4)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val thumbIndicator = TextView(this).apply {
            text = "👍"
            textSize = 36f
            gravity = Gravity.CENTER
        }

        val tvDescription = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
            setTextColor(ColorHelper.getTextColor(this@HealthActivity))
        }

        val seekBar = SeekBar(this).apply {
            max = if (useThumbs) 4 else (maxValue - minValue).coerceAtLeast(0)
            progress = if (useThumbs) {
                sliderValue - 1
            } else {
                sliderValue - minValue
            }
            val sliderColor = ColorHelper.getBtnColor(this@HealthActivity)
            progressTintList = ColorStateList.valueOf(sliderColor)
            thumbTintList = ColorStateList.valueOf(sliderColor)
            progressBackgroundTintList =
                ColorStateList.valueOf(sliderColor and 0x66FFFFFF)
        }

        val thumbRotations = listOf(180f, 135f, 90f, 45f, 0f)

        fun updateSliderDisplay() {
            if (useThumbs) {
                thumbIndicator.visibility = View.VISIBLE
                thumbIndicator.rotation = thumbRotations[sliderValue - 1]
                tvValue.visibility = View.GONE

                val description =
                    settings.labels["thumbs_$sliderValue"].orEmpty()
                tvDescription.text = description
                tvDescription.visibility =
                    if (description.isBlank()) View.GONE else View.VISIBLE
            } else {
                thumbIndicator.visibility = View.GONE
                tvValue.visibility = View.VISIBLE
                tvValue.text = sliderValue.toString()

                val description =
                    settings.labels[sliderValue.toString()].orEmpty()
                tvDescription.text = description
                tvDescription.visibility =
                    if (description.isBlank()) View.GONE else View.VISIBLE
            }
        }

        seekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    sliderValue = if (useThumbs) {
                        progress + 1
                    } else {
                        minValue + progress
                    }
                    updateSliderDisplay()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    slider.value = sliderValue
                    HealthHelper.saveCustomSliders(this@HealthActivity, sliders)
                }
            }
        )

        updateSliderDisplay()

        val btnLog = createStyledButton(
            getString(R.string.btn_log_entry),
            primary = true
        ).apply {
            setOnClickListener {
                val descriptionKey = if (useThumbs) {
                    "thumbs_$sliderValue"
                } else {
                    sliderValue.toString()
                }
                val description = settings.labels[descriptionKey].orEmpty()

                val baseValue = if (useThumbs) {
                    "👍 $sliderValue / 5"
                } else {
                    "$sliderValue ($minValue–$maxValue)"
                }

                val logValue = if (description.isBlank()) {
                    baseValue
                } else {
                    "$baseValue — $description"
                }

                HealthHelper.addLogEntry(
                    this@HealthActivity,
                    HealthLogEntry(
                        memberId = activeMemberIdString,
                        memberName = activeMemberNameString,
                        type = logType,
                        value = logValue
                    )
                )
                renderHealthPage()
            }
        }

        cardLayout.addView(tvValue)
        cardLayout.addView(thumbIndicator)
        cardLayout.addView(seekBar)
        cardLayout.addView(tvDescription)
        cardLayout.addView(btnLog)

        renderCardLogs(cardLayout, logs) {
            it.type == logType || it.type == slider.name
        }

        card.addView(cardLayout)
        container.addView(card)
    }

    private fun showAddCustomSliderDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 16)
        }
        val etName = EditText(this).apply { hint = getString(R.string.hint_slider_name) }
        val etMin = EditText(this).apply { hint = getString(R.string.hint_min_label) }
        val etMax = EditText(this).apply { hint = getString(R.string.hint_max_label) }
        layout.addView(etName)
        layout.addView(etMin)
        layout.addView(etMax)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_add_slider))
            .setView(layout)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val name = etName.text.toString().trim()
                val minL = etMin.text.toString().trim()
                val maxL = etMax.text.toString().trim()
                if (name.isNotEmpty()) {
                    val list = HealthHelper.loadCustomSliders(this)
                    val sliderSettings = EnergyRatingSettings()

                    if (minL.isNotBlank()) {
                        sliderSettings.labels["1"] = minL
                    }
                    if (maxL.isNotBlank()) {
                        sliderSettings.labels["10"] = maxL
                    }

                    list.add(
                        CustomSlider(
                            name = name,
                            minLabel = minL,
                            maxLabel = maxL,
                            value = 5,
                            ratingSettings = sliderSettings
                        )
                    )
                    HealthHelper.saveCustomSliders(this, list)
                    renderHealthPage()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }

    private fun showFoodItemsDialog(
        mealName: String,
        record: EatenMealRecord?,
        defaultDateMillis: Long,
        onSaved: () -> Unit
    ) {
        val existingRecord = record ?: EatenMealRecord(
            mealType = mealName,
            timestamp = defaultDateMillis,
            memberId = activeMemberIdString,
            memberName = activeMemberNameString,
            isChecked = true
        )

        val savedFoodList = HealthHelper.loadSavedFoodItems(this)
        val selectedItems = existingRecord.eatenItems.toMutableSet()

        var listChanged = false
        selectedItems.forEach { item ->
            if (!savedFoodList.contains(item)) {
                savedFoodList.add(item)
                listChanged = true
            }
        }
        if (listChanged) {
            HealthHelper.saveSavedFoodItems(this, savedFoodList)
        }

        fun openDialog() {
            val checkedArray = BooleanArray(savedFoodList.size) { i ->
                selectedItems.contains(savedFoodList[i])
            }

            val builder = AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_title_eaten_items, mealName))

            if (savedFoodList.isNotEmpty()) {
                builder.setMultiChoiceItems(savedFoodList.toTypedArray(), checkedArray) { _, which: Int, isChecked: Boolean ->
                    val item = savedFoodList[which]
                    if (isChecked) selectedItems.add(item) else selectedItems.remove(item)
                }
            }

            builder.setPositiveButton(getString(R.string.save)) { _, _ ->
                existingRecord.eatenItems = selectedItems.toList()
                existingRecord.isChecked = true
                HealthHelper.saveOrUpdateEatenRecord(this, existingRecord)
                onSaved()
            }
                .setNeutralButton(getString(R.string.btn_add_food_item)) { _, _ ->
                    showAddFoodItemDialog { openDialog() }
                }
                .setNegativeButton(getString(R.string.cancel)) { _, _ ->
                    existingRecord.eatenItems = selectedItems.toList()
                    HealthHelper.saveOrUpdateEatenRecord(this, existingRecord)
                    onSaved()
                }

            val dialog = builder.create()
            dialog.show()
            ColorHelper.styleAlertDialog(dialog, this)
            dialog.listView?.apply {
                layoutParams = layoutParams.apply {
                    height = (resources.displayMetrics.heightPixels * 0.45f).toInt()
                }
                isVerticalScrollBarEnabled = true
                requestLayout()
            }

            if (savedFoodList.isNotEmpty()) {
                dialog.listView?.setOnItemLongClickListener { _, _, position, _ ->
                    val itemToRemove = savedFoodList[position]
                    AlertDialog.Builder(this)
                        .setTitle(itemToRemove)
                        .setMessage(getString(R.string.delete) + "?")
                        .setPositiveButton(getString(R.string.delete)) { _, _ ->
                            savedFoodList.removeAt(position)
                            selectedItems.remove(itemToRemove)
                            HealthHelper.saveSavedFoodItems(this, savedFoodList)
                            existingRecord.eatenItems = selectedItems.toList()
                            HealthHelper.saveOrUpdateEatenRecord(this, existingRecord)

                            dialog.dismiss()
                            openDialog()
                        }
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show().let { ColorHelper.styleAlertDialog(it, this) }
                    true
                }
            }
        }

        openDialog()
    }

    private fun showAddFoodItemDialog(onAdded: () -> Unit) {
        val et = EditText(this).apply { hint = getString(R.string.hint_food_item_name) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_title_add_food_item))
            .setView(et)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val newItem = et.text.toString().trim()
                if (newItem.isNotEmpty()) {
                    val list = HealthHelper.loadSavedFoodItems(this)
                    if (!list.contains(newItem)) {
                        list.add(newItem)
                        HealthHelper.saveSavedFoodItems(this, list)
                    }
                }
                onAdded()
            }
            .setNegativeButton(getString(R.string.cancel)) { _, _ -> onAdded() }
            .show().let { ColorHelper.styleAlertDialog(it, this) }
    }
}