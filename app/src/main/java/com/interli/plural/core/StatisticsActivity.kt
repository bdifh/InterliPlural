package com.interli.plural.core

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.interli.plural.core.BaseActivity
import com.interli.plural.core.ColorHelper
import com.interli.plural.features.member.CoFrontingGraphView
import com.interli.plural.features.member.FrontDensityChartView
import com.interli.plural.features.member.MemberSwitchChartView
import com.interli.plural.features.timeline.TimelineActivity
import com.interli.plural.features.timeline.TimelineChartView
import com.interli.plural.features.timeline.TimelineVisualActivity
import com.interli.plural.FrontSession
import com.interli.plural.Person
import com.interli.plural.R
import java.text.SimpleDateFormat
import java.util.*

class StatisticsActivity : BaseActivity() {
    private var allSessions: List<FrontSession> = emptyList()
    private var filteredSessions: List<FrontSession> = emptyList()
    private var people: List<Person> = emptyList()
    private var customStartDate: Calendar? = null
    private var customEndDate: Calendar? = null
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
    private var currentPeriodStart: Long = 0L
    private var currentPeriodEnd: Long = Long.MAX_VALUE
    private var highlightedDensityMemberId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_statistics)
        applyColors()
        setupNavigationDrawer()
        setupPeriodSpinner()
        setupDatePickers()

        findViewById<Button>(R.id.btnOpenFullVisualTimeline).setOnClickListener {
            val intent = android.content.Intent(this, TimelineVisualActivity::class.java)
            intent.putExtras(this.intent)
            startActivity(intent)
        }
        findViewById<Button>(R.id.btnOpenFrontTimeline).setOnClickListener {
            val intent = android.content.Intent(this, TimelineActivity::class.java)
            intent.putExtras(this.intent)
            startActivity(intent)
        }

        loadData()

        findViewById<ImageButton>(R.id.btnHelpDensity).setOnClickListener {
            val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.help_front_density_title)
                .setMessage(R.string.help_front_density_message)
                .setPositiveButton(R.string.close, null)
                .create()
            dialog.show()
            ColorHelper.styleAlertDialog(dialog, this)
        }
    }

    override fun onResume() {
        super.onResume()
        updateCardVisibilities()
    }

    private fun updateCardVisibilities() {
        val sp = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        findViewById<View>(R.id.cardTotalTime)?.visibility = if (sp.getBoolean("stat_front_total_time", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.cardCoFronting)?.visibility = if (sp.getBoolean("stat_front_co_fronting", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.cardMiniTimeline)?.visibility = if (sp.getBoolean("stat_front_mini_timeline", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.cardMostSwitches)?.visibility = if (sp.getBoolean("stat_front_most_switches", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.cardFrontDensity)?.visibility = if (sp.getBoolean("stat_front_density", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.cardAvgDuration)?.visibility = if (sp.getBoolean("stat_front_avg_duration", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.cardSwitchFreq)?.visibility = if (sp.getBoolean("stat_front_switch_freq", true)) View.VISIBLE else View.GONE
    }

    private fun setupMiniTimelineLast24h() {
        val twentyFourHoursAgo = System.currentTimeMillis() - (24 * 60 * 60 * 1000L)
        val miniSessions = allSessions.filter {
            val end = it.endTime ?: System.currentTimeMillis()
            end >= twentyFourHoursAgo
        }
        val chart = findViewById<TimelineChartView>(R.id.miniTimelineChart)
        chart.setData(miniSessions, people)
    }

    private fun setupPeriodSpinner() {
        val spinner = findViewById<Spinner>(R.id.spinnerStatsPeriod)
        val periods = arrayOf(
            getString(R.string.period_all_time),
            getString(R.string.period_last_30_days),
            getString(R.string.period_current_month),
            getString(R.string.period_last_month),
            getString(R.string.period_last_7_days),
            getString(R.string.period_current_week),
            getString(R.string.period_custom)
        )
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, periods) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                (v as? TextView)?.setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
                return v
            }
            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent)
                val bgColor = ColorHelper.getBgColor(this@StatisticsActivity)
                v.setBackgroundColor(bgColor)
                (v as? TextView)?.setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
                return v
            }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                findViewById<LinearLayout>(R.id.layoutCustomRange).visibility = if (position == 6) View.VISIBLE else View.GONE
                updateFilteredData(position)
                getSharedPreferences("settings_prefs", MODE_PRIVATE).edit().putInt("stats_period_pref", position).apply()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupDatePickers() {
        findViewById<Button>(R.id.btnStartDate).setOnClickListener {
            val cal = customStartDate ?: Calendar.getInstance()
            val dpd = android.app.DatePickerDialog(this, { _, year, month, day ->
                customStartDate = Calendar.getInstance().apply { set(year, month, day, 0, 0, 0) }
                findViewById<Button>(R.id.btnStartDate).text = dateFormat.format(customStartDate!!.time)
                updateFilteredData(6)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
            dpd.show()
            ColorHelper.styleAlertDialog(dpd, this)
        }
        findViewById<Button>(R.id.btnEndDate).setOnClickListener {
            val cal = customEndDate ?: Calendar.getInstance()
            val dpd = android.app.DatePickerDialog(this, { _, year, month, day ->
                customEndDate = Calendar.getInstance().apply { set(year, month, day, 23, 59, 59) }
                findViewById<Button>(R.id.btnEndDate).text = dateFormat.format(customEndDate!!.time)
                updateFilteredData(6)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
            dpd.show()
            ColorHelper.styleAlertDialog(dpd, this)
        }
    }

    private fun updateFilteredData(periodPosition: Int) {
        currentPeriodEnd = Long.MAX_VALUE
        when (periodPosition) {
            0 -> currentPeriodStart = 0
            1 -> {
                val cal = Calendar.getInstance()
                cal.add(Calendar.DAY_OF_YEAR, -30)
                currentPeriodStart = cal.timeInMillis
            }
            2 -> {
                val cal = Calendar.getInstance()
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                currentPeriodStart = cal.timeInMillis
            }
            3 -> {
                val calStart = Calendar.getInstance()
                calStart.add(Calendar.MONTH, -1)
                calStart.set(Calendar.DAY_OF_MONTH, 1)
                calStart.set(Calendar.HOUR_OF_DAY, 0)
                calStart.set(Calendar.MINUTE, 0)
                calStart.set(Calendar.SECOND, 0)
                currentPeriodStart = calStart.timeInMillis
                val calEnd = Calendar.getInstance()
                calEnd.set(Calendar.DAY_OF_MONTH, 1)
                calEnd.set(Calendar.HOUR_OF_DAY, 0)
                calEnd.set(Calendar.MINUTE, 0)
                calEnd.set(Calendar.SECOND, 0)
                calEnd.add(Calendar.MILLISECOND, -1)
                currentPeriodEnd = calEnd.timeInMillis
            }
            4 -> {
                val cal = Calendar.getInstance()
                cal.add(Calendar.DAY_OF_YEAR, -7)
                currentPeriodStart = cal.timeInMillis
            }
            5 -> {
                val cal = Calendar.getInstance()
                cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                currentPeriodStart = cal.timeInMillis
            }
            6 -> {
                currentPeriodStart = customStartDate?.timeInMillis ?: 0L
                currentPeriodEnd = customEndDate?.timeInMillis ?: Long.MAX_VALUE
            }
            else -> currentPeriodStart = 0
        }
        filterAndRender()
    }

    private fun filterAndRender() {
        Thread {
            val filtered = allSessions.filter { session ->
                val start = session.startTime
                val end = session.endTime ?: System.currentTimeMillis()
                end >= currentPeriodStart && start <= currentPeriodEnd
            }
            runOnUiThread {
                filteredSessions = filtered
                renderAll()
            }
        }.start()
    }

    private fun applyColors() {
        ColorHelper.applySettings(this)
        val textColor = ColorHelper.getTextColor(this)
        findViewById<TextView>(R.id.labelStatsPeriod).setTextColor(textColor)
        findViewById<TextView>(R.id.statsAvgTitle).setTextColor(textColor)
        findViewById<ImageButton>(R.id.btnHelpDensity)?.imageTintList = android.content.res.ColorStateList.valueOf(textColor)
        findViewById<TextView>(R.id.statsMiniTimelineTitle).setTextColor(textColor)
        findViewById<TextView>(R.id.statsMostSwitchTitle).setTextColor(textColor)
        findViewById<TextView>(R.id.statsTotalTitle).setTextColor(textColor)
        findViewById<TextView>(R.id.statsCoTitle).setTextColor(textColor)
        findViewById<TextView>(R.id.statsFreqTitle).setTextColor(textColor)
        findViewById<TextView>(R.id.statsDensityTitle).setTextColor(textColor)
        findViewById<TextView>(R.id.statsHourAxis).setTextColor(textColor)
        findViewById<Button>(R.id.btnStartDate).setTextColor(textColor)
        findViewById<Button>(R.id.btnEndDate).setTextColor(textColor)
        findViewById<Spinner>(R.id.spinnerStatsPeriod).let { sp ->
            (sp.selectedView as? TextView)?.setTextColor(textColor)
        }
        findViewById<TimelineChartView>(R.id.miniTimelineChart).updateTextColor()
    }

    private fun loadData() {
        val sharedPref = getSharedPreferences("my_app", MODE_PRIVATE)

        val sessionKey = intent.getStringExtra("session_key") ?: "sessions_list"
        val filterIds = intent.getStringArrayListExtra("filter_member_ids")
        val subsystemGroupId = intent.getStringExtra("subsystem_group_id")

        val sessionsJson = sharedPref.getString(sessionKey, "[]")
        val peopleJson = sharedPref.getString("people_list", "[]")
        val subJson = sharedPref.getString("subsystem_data", "[]") ?: "[]"

        Thread {
            try {
                val gson = Gson()
                val rawPeople: List<Person> = gson.fromJson(peopleJson, object : TypeToken<List<Person>>() {}.type) ?: emptyList()
                val rawSessions: List<FrontSession> = gson.fromJson(sessionsJson, object : TypeToken<List<FrontSession>>() {}.type) ?: emptyList()

                val subGroups: List<com.interli.plural.features.subsystem.SubsystemGroup> = try {
                    gson.fromJson(subJson, object : TypeToken<List<com.interli.plural.features.subsystem.SubsystemGroup>>() {}.type) ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }

                val selectedSubsystemGroup = subGroups.firstOrNull {
                    it.id == subsystemGroupId
                }

                val selectedSubsystemMemberIds =
                    selectedSubsystemGroup?.members
                        ?.map { it.personId ?: it.id }
                        ?.toSet()
                        ?: emptySet()

                val selectedSubsystemColor = selectedSubsystemGroup?.profileColor

                val statsPeople = rawPeople.map { person ->
                    if (person.id in selectedSubsystemMemberIds && selectedSubsystemColor != null) {
                        person.copy(profileColor = selectedSubsystemColor)
                    } else {
                        person
                    }
                }

                val subsystemMemberPeople = selectedSubsystemGroup?.members?.map { member ->
                    Person(
                        id = member.personId ?: member.id,
                        name = member.name,
                        profileColor = selectedSubsystemColor ?: member.profileColor
                    )
                } ?: emptyList()

                val defaultSubsystemColor =
                    android.graphics.Color.parseColor("#8E24AA")

                val subPeople = subGroups.map { group ->
                    Person(
                        id = "subsystem_${group.id}",
                        name = group.name,
                        profileColor = group.profileColor ?: defaultSubsystemColor
                    )
                }

                val combinedPeople =
                    (statsPeople + subsystemMemberPeople + subPeople)
                        .distinctBy { it.id }
                        .toMutableList()

                rawSessions.forEach { s ->
                    val pId = s.personId
                    if (pId != null && pId.startsWith("subsystem_") && combinedPeople.none { it.id == pId }) {
                        val displayName = if (!s.personName.startsWith("subsystem_") && s.personName.isNotBlank()) {
                            s.personName
                        } else {
                            "Subsystem"
                        }
                        combinedPeople.add(
                            Person(
                                id = pId,
                                name = displayName,
                                profileColor = defaultSubsystemColor
                            )
                        )
                    }
                }

                val filteredSessions = if (filterIds != null) {
                    rawSessions.filter { it.personId != null && filterIds.contains(it.personId) }
                } else {
                    val excludedIds = rawPeople.filter { it.excludeFromStats || it.isArchived || it.isSysmediaOnly }.map { it.id }.toSet()
                    rawSessions.filter { it.personId == null || !excludedIds.contains(it.personId) }
                }

                runOnUiThread {
                    people = combinedPeople
                    allSessions = filteredSessions
                    val spinner = findViewById<Spinner>(R.id.spinnerStatsPeriod)
                    val settingsSp = getSharedPreferences("settings_prefs", MODE_PRIVATE)
                    val savedPeriod = settingsSp.getInt("stats_period_pref", 1)
                    spinner.setSelection(savedPeriod)
                    updateFilteredData(savedPeriod)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }


    private fun renderAll() {
        renderTotalHours()
        renderCoFronting()
        renderMiniTimelineSection()
        renderMostSwitchingMembers()
        renderFrontDensityChart()
        renderMemberSwitchChart()
        renderAverageDuration()
        applySelectedFontToScreen()
    }

    private fun renderMiniTimelineSection() {
        setupMiniTimelineLast24h()
    }

    private fun renderMostSwitchingMembers() {
        val container = findViewById<LinearLayout>(R.id.containerMostSwitching)
        container.removeAllViews()
        val counts = filteredSessions
            .filter { it.startTime in currentPeriodStart..currentPeriodEnd }
            .groupingBy { it.personId ?: it.personName }.eachCount()
        val sorted = counts.toList().sortedByDescending { it.second }.take(10)

        if (sorted.isEmpty()) {
            val tv = TextView(this).apply {
                text = getString(R.string.no_activities_found)
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
            }
            container.addView(tv)
            return
        }

        val firstVal = sorted.first().second.toFloat()
        val maxVal = if (firstVal <= 0f) 1f else firstVal

        sorted.forEach { (idOrName, count) ->
            val person = people.find { it.id == idOrName || it.name == idOrName }
            val name = person?.name ?: idOrName
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, 16.dpToPx())
            }
            val label = TextView(this).apply {
                text = "$name: $count switches"
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
                textSize = 14f
            }
            row.addView(label)

            val barContainer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val weight = (count / maxVal).coerceIn(0f, 1f)
                addView(View(this@StatisticsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 8.dpToPx(), weight).apply {
                        topMargin = 4.dpToPx()
                    }
                    setBackgroundColor(person?.profileColor ?: Color.GRAY)
                })
                addView(View(this@StatisticsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f - weight)
                })
            }
            row.addView(barContainer)
            container.addView(row)
        }
    }

    private fun renderTotalHours() {
        val container = findViewById<LinearLayout>(R.id.containerTotalHours)
        container.removeAllViews()
        val durations = mutableMapOf<String, Long>()
        filteredSessions.forEach { s ->
            val start = s.startTime.coerceAtLeast(currentPeriodStart)
            val end = (s.endTime ?: System.currentTimeMillis()).coerceAtMost(currentPeriodEnd)
            val duration = (end - start).coerceAtLeast(0)
            val key = s.personId ?: s.personName
            durations[key] = (durations[key] ?: 0L) + duration
        }
        val sorted = durations.toList().sortedByDescending { it.second }
        if (sorted.isEmpty()) {
            val tv = TextView(this).apply {
                text = getString(R.string.no_activities_found)
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
            }
            container.addView(tv)
            return
        }

        val firstVal = sorted.first().second.toFloat()
        val maxVal = if (firstVal <= 0f) 1f else firstVal

        sorted.forEach { (idOrName, durationMs) ->
            val person = people.find { it.id == idOrName || it.name == idOrName }
            val name = person?.name ?: idOrName
            val hours = (durationMs / (1000 * 60 * 60)).toInt()
            val minutes = ((durationMs / (1000 * 60)) % 60).toInt()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, 16.dpToPx())
            }
            val label = TextView(this).apply {
                text = formatPersonDuration(name, durationMs)
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
                textSize = 14f
            }
            row.addView(label)

            val barContainer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val weight = (durationMs / maxVal).coerceIn(0f, 1f)
                addView(View(this@StatisticsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 8.dpToPx(), weight).apply {
                        topMargin = 4.dpToPx()
                    }
                    setBackgroundColor(person?.profileColor ?: Color.GRAY)
                })
                addView(View(this@StatisticsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f - weight)
                })
            }
            row.addView(barContainer)
            container.addView(row)
        }
    }

    private fun renderCoFronting() {
        val counts = computeCoFrontingCounts(filteredSessions, currentPeriodStart, currentPeriodEnd)
        val graph = findViewById<CoFrontingGraphView>(R.id.coFrontingGraph)
        graph.setData(people, counts)
        val container = findViewById<LinearLayout>(R.id.containerCoFronting)
        container.removeAllViews()
        if (counts.isEmpty()) {
            container.addView(TextView(this).apply {
                text = getString(R.string.stats_no_cofronting_data)
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
            })
        } else {
            counts.toList().sortedByDescending { it.second }.forEach { (pair, count) ->
                val p1 = people.find { it.id == pair.first }?.name ?: pair.first
                val p2 = people.find { it.id == pair.second }?.name ?: pair.second
                val tv = TextView(this).apply {
                    text = getString(R.string.stats_cofronting_pair, p1, p2, count)
                    setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
                    setPadding(0, 0, 0, 4.dpToPx())
                }
                container.addView(tv)
            }
        }
    }

    data class SessionInterval(val name: String, val start: Long, val end: Long)

    private fun computeCoFrontingCounts(sessions: List<FrontSession>, startRange: Long, endRange: Long): Map<Pair<String, String>, Int> {
        val personIntervals = sessions.map { s ->
            val start = s.startTime.coerceAtLeast(startRange)
            val end = (s.endTime ?: System.currentTimeMillis()).coerceAtMost(endRange)
            SessionInterval(s.personId ?: s.personName, start, end)
        }.filter { it.start < it.end }.sortedBy { it.start }

        val coFrontCount = mutableMapOf<Pair<String, String>, Int>()
        val active = mutableListOf<SessionInterval>()

        fun removeEnded(time: Long) {
            active.removeAll { it.end <= time }
        }

        for (session in personIntervals) {
            removeEnded(session.start)
            for (other in active) {
                if (other.name != session.name) {
                    val pair = if (session.name < other.name) session.name to other.name else other.name to session.name
                    coFrontCount[pair] = (coFrontCount[pair] ?: 0) + 1
                }
            }
            active.add(session)
        }
        return coFrontCount
    }

    private fun renderMemberSwitchChart() {
        val chart = findViewById<MemberSwitchChartView>(R.id.memberSwitchChart)
        val periodSwitches = filteredSessions.filter {
            it.startTime in currentPeriodStart..currentPeriodEnd
        }
        chart.setData(periodSwitches, people)
    }

    private fun renderFrontDensityChart() {
        val chart = findViewById<FrontDensityChartView>(R.id.frontDensityChart)

        chart.setDataAsync(
            filteredSessions,
            people,
            currentPeriodStart,
            currentPeriodEnd
        ) { activeMembers ->
            if (isFinishing || isDestroyed) return@setDataAsync

            chart.setHighlight(highlightedDensityMemberId)
            renderFrontDensityLegend(chart, activeMembers)
        }
    }

    private fun renderFrontDensityLegend(
        chart: FrontDensityChartView,
        activeMembers: List<FrontDensityChartView.MemberData>
    ) {
        val legendContainer =
            findViewById<LinearLayout>(R.id.containerDensityLegend)

        legendContainer.removeAllViews()

        activeMembers.forEach { member ->
            val isHighlighted = highlightedDensityMemberId == member.id

            val legendItem = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(8.dpToPx(), 4.dpToPx(), 8.dpToPx(), 4.dpToPx())
                isClickable = true
                isFocusable = true

                val typedValue = android.util.TypedValue()
                theme.resolveAttribute(
                    android.R.attr.selectableItemBackground,
                    typedValue,
                    true
                )
                setBackgroundResource(typedValue.resourceId)

                setOnClickListener {
                    highlightedDensityMemberId =
                        if (highlightedDensityMemberId == member.id) {
                            null
                        } else {
                            member.id
                        }

                    chart.setHighlight(highlightedDensityMemberId)
                    renderFrontDensityLegend(chart, activeMembers)
                }
            }

            val colorDot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    12.dpToPx(),
                    12.dpToPx()
                )
                setBackgroundColor(
                    if (highlightedDensityMemberId != null && !isHighlighted) {
                        Color.LTGRAY
                    } else {
                        member.color
                    }
                )
            }

            val nameText = TextView(this).apply {
                text = member.name
                textSize = 11f
                setPadding(6.dpToPx(), 0, 0, 0)
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))

                if (highlightedDensityMemberId != null && !isHighlighted) {
                    alpha = 0.5f
                } else if (isHighlighted) {
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }
            }

            legendItem.addView(colorDot)
            legendItem.addView(nameText)
            legendContainer.addView(legendItem)
        }
        applySelectedFontToView(legendContainer)
    }
    private fun renderAverageDuration() {
        val container = findViewById<LinearLayout>(R.id.containerAverageDuration) ?: return
        container.removeAllViews()
        val sessionCounts = mutableMapOf<String, Int>()
        val totalDurations = mutableMapOf<String, Long>()
        filteredSessions.forEach { s ->
            val start = s.startTime.coerceAtLeast(currentPeriodStart)
            val end = (s.endTime ?: System.currentTimeMillis()).coerceAtMost(currentPeriodEnd)
            val duration = (end - start).coerceAtLeast(0)
            val key = s.personId ?: s.personName

            totalDurations[key] = (totalDurations[key] ?: 0L) + duration
            sessionCounts[key] = (sessionCounts[key] ?: 0) + 1
        }
        val averages = totalDurations.map { (key, total) ->
            val count = sessionCounts[key] ?: 1
            key to (total / count)
        }.sortedByDescending { it.second }
        if (averages.isEmpty()) {
            val tv = TextView(this).apply {
                text = getString(R.string.no_activities_found)
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
            }
            container.addView(tv)
            return
        }
        val firstVal = averages.first().second.toFloat()
        val maxVal = if (firstVal <= 0f) 1f else firstVal
        averages.forEach { (idOrName, avgMs) ->
            val person = people.find { it.id == idOrName || it.name == idOrName }
            val name = person?.name ?: idOrName
            val hours = (avgMs / (1000 * 60 * 60)).toInt()
            val minutes = ((avgMs / (1000 * 60)) % 60).toInt()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, 16.dpToPx())
            }
            val label = TextView(this).apply {
                text = formatPersonDuration(name, avgMs)
                setTextColor(ColorHelper.getTextColor(this@StatisticsActivity))
                textSize = 14f
            }
            row.addView(label)
            val barContainer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val weight = (avgMs.toFloat() / maxVal).coerceIn(0f, 1f)
                addView(View(this@StatisticsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 8.dpToPx(), weight).apply {
                        topMargin = 4.dpToPx()
                    }
                    setBackgroundColor(person?.profileColor ?: Color.GRAY)
                })
                addView(View(this@StatisticsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f - weight)
                })
            }
            row.addView(barContainer)
            container.addView(row)
        }
    }
    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()

    private fun formatPersonDuration(name: String, durationMs: Long): String {
        val totalMinutes = durationMs / (1000L * 60L)
        val days = (totalMinutes / (24L * 60L)).toInt()
        val hours = ((totalMinutes / 60L) % 24L).toInt()
        val minutes = (totalMinutes % 60L).toInt()

        return if (days > 0) {
            getString(
                R.string.stats_person_duration_with_days,
                name,
                days,
                hours,
                minutes
            )
        } else {
            val totalHours = (totalMinutes / 60L).toInt()
            getString(
                R.string.stats_person_duration,
                name,
                totalHours,
                minutes
            )
        }
    }
}