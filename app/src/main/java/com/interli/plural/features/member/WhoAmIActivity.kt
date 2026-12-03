package com.interli.plural.features.member

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.google.android.material.card.MaterialCardView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.interli.plural.core.BaseActivity
import com.interli.plural.core.ColorHelper
import com.interli.plural.features.member.MemberHelper
import com.interli.plural.features.mood.MoodActivity
import com.interli.plural.Group
import com.interli.plural.IdentityGroup
import com.interli.plural.Person
import com.interli.plural.R
import coil.load
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.interli.plural.CustomField
import com.interli.plural.core.MediaEmbedHelper
import io.noties.markwon.Markwon
import com.interli.plural.core.MarkdownHighlight
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.image.coil.CoilImagesPlugin
import io.noties.markwon.linkify.LinkifyPlugin
import io.noties.markwon.ext.tables.TablePlugin

class WhoAmIActivity : BaseActivity() {
    private val sessionAnswers =
        mutableMapOf<String, String>() // activityName -> "LIKE"/"NEUTRAL"/"DISLIKE"
    private val nowAnswers = mutableSetOf<String>()
    private val answerKeyToItemName = mutableMapOf<String, String>()

    private fun itemAnswerKey(
        groupId: String,
        itemIndex: Int,
        isMoodGroup: Boolean
    ): String {
        val type = if (isMoodGroup) "mood" else "identity"
        return "$type:$groupId:$itemIndex"
    }
    private lateinit var people: List<Person>
    private lateinit var moodEntries: List<MoodActivity.MoodEntry>
    private val gson = Gson()
    private lateinit var rankingContainer: LinearLayout
    private lateinit var cardsContainer: LinearLayout
    private lateinit var etActivitySearch: EditText
    private var dataSourceMode = "BOTH" // "MOOD", "IDENTITY", "BOTH"
    private val handler = Handler(Looper.getMainLooper())
    private var rankingRunnable: Runnable? = null
    private var cachedPersonActivityStats: Map<String, Map<String, Pair<Float, Int>>>? = null
    private var cachedMaxActivityCounts: Map<String, Int>? = null
    private var hasSkippedInitialResume = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_who_am_i)
        setupNavigationDrawer()
        people = MemberHelper.loadAllPeople(this)
            .filter { !it.isArchived && !it.isSysmediaOnly }
        moodEntries = loadMoodEntries()
        rankingContainer = findViewById(R.id.rankingContainer)
        cardsContainer = findViewById(R.id.cardsContainer)
        etActivitySearch = findViewById(R.id.etActivitySearch)
        val sharedPref = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        dataSourceMode = sharedPref.getString("who_am_i_data_source", "BOTH") ?: "BOTH"
        findViewById<Button>(R.id.btnAddItem).setOnClickListener { showAddItemDialog() }
        findViewById<Button>(R.id.btnManageGroups).setOnClickListener { showManageGroupsDialog() }
        findViewById<Button>(R.id.btnDataSource).setOnClickListener { showDataSourceDialog() }
        findViewById<View>(R.id.btnHelp).setOnClickListener { showHelpDialog() }
        etActivitySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderAll(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {}
        })
        renderAll()
        triggerRankingUpdate(immediate = true)
    }

    override fun onResume() {
        super.onResume()

        if (!hasSkippedInitialResume) {
            hasSkippedInitialResume = true
            return
        }

        people = MemberHelper.loadAllPeople(this)
            .filter { !it.isArchived && !it.isSysmediaOnly }
        moodEntries = loadMoodEntries()

        cachedPersonActivityStats = null
        cachedMaxActivityCounts = null

        renderAll(etActivitySearch.text.toString())
        triggerRankingUpdate(immediate = true)
    }


    private fun triggerRankingUpdate(immediate: Boolean = false) {
        rankingRunnable?.let { handler.removeCallbacks(it) }
        rankingRunnable = Runnable { updateRanking() }
        if (immediate) handler.post(rankingRunnable!!)
        else handler.postDelayed(rankingRunnable!!, 300)
    }

    private fun loadMoodEntries(): List<MoodActivity.MoodEntry> {
        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
        val json = prefs.getString("mood_entries", "[]") ?: "[]"
        val type = object : TypeToken<List<MoodActivity.MoodEntry>>() {}.type
        return try {
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadMoodActivityGroups(): List<MoodActivity.ActivityGroup> {
        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
        val json = prefs.getString("activity_groups", "[]") ?: "[]"
        val type = object : TypeToken<List<MoodActivity.ActivityGroup>>() {}.type
        return try {
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadIdentityGroups(): List<IdentityGroup> {
        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
        val json = prefs.getString("identity_groups", "[]") ?: "[]"
        val type = object : TypeToken<List<IdentityGroup>>() {}.type
        return try {
            val list: List<IdentityGroup> = gson.fromJson(json, type) ?: emptyList()
            list.sortedBy { it.manualOrder }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveIdentityGroups(groups: List<IdentityGroup>) {
        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
        prefs.edit().putString("identity_groups", gson.toJson(groups)).apply()
    }

    private fun persistMoodActivityGroups(list: List<MoodActivity.ActivityGroup>) {
        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
        prefs.edit().putString("activity_groups", gson.toJson(list)).apply()
    }

    private fun loadCollapsedMoodGroups(): Set<String> {
        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
        return prefs.getStringSet("collapsed_mood_groups", emptySet()) ?: emptySet()
    }

    private fun saveCollapsedMoodGroups(ids: Set<String>) {
        val prefs = getSharedPreferences("my_app", MODE_PRIVATE)
        prefs.edit().putStringSet("collapsed_mood_groups", ids).apply()
    }

    private fun renderAll(query: String = "") {
        cardsContainer.removeAllViews()
        answerKeyToItemName.clear()

        loadIdentityGroups().forEach { group ->
            group.itemNames.forEachIndexed { index, name ->
                answerKeyToItemName[itemAnswerKey(group.id, index, false)] = name
            }
        }

        loadMoodActivityGroups().forEach { group ->
            group.activityNames.forEachIndexed { index, name ->
                answerKeyToItemName[itemAnswerKey(group.id, index, true)] = name
            }
        }
        if (dataSourceMode == "IDENTITY" || dataSourceMode == "BOTH") {
            val identityGroups = loadIdentityGroups()
            identityGroups.forEach { group ->
                renderGroupCard(
                    group.id,
                    group.name,
                    group.itemNames,
                    query,
                    isMoodGroup = false,
                    isExpanded = group.isExpanded
                )
            }
        }
        if (dataSourceMode == "BOTH") {
            val divider = View(this).apply {
                setBackgroundColor(ColorHelper.getBtnColor(this@WhoAmIActivity))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    2.dpToPx()
                ).apply {
                    setMargins(0, 20.dpToPx(), 0, 30.dpToPx())
                }
            }

            cardsContainer.addView(divider)
        }
        if (dataSourceMode == "MOOD" || dataSourceMode == "BOTH") {
            val moodGroups = loadMoodActivityGroups()
            val collapsedMoodGroups = loadCollapsedMoodGroups()
            moodGroups.forEach { group ->
                val isExpanded = !collapsedMoodGroups.contains(group.id)
                renderGroupCard(
                    group.id,
                    group.name,
                    group.activityNames,
                    query,
                    isMoodGroup = true,
                    isExpanded = isExpanded
                )
            }
        }
    }

    private fun renderGroupCard(
        groupId: String,
        groupName: String,
        items: List<String>,
        query: String,
        isMoodGroup: Boolean,
        isExpanded: Boolean
    ) {
        val filteredItems = items.withIndex()
            .filter { query.isEmpty() || it.value.contains(query, ignoreCase = true) }
        if (filteredItems.isEmpty() && query.isNotEmpty()) return
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.dialog_help_who_am_i, null)
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, (16 * resources.displayMetrics.density).toInt())
            }
            radius = 12f * resources.displayMetrics.density
            setCardBackgroundColor(ColorHelper.getBgColor(this@WhoAmIActivity))
            strokeWidth = 2
            strokeColor =
                (ColorHelper.getTextColor(this@WhoAmIActivity) and 0x33FFFFFF) or 0x33000000
            cardElevation = 0f
        }
        val contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12.dpToPx(), 12.dpToPx(), 12.dpToPx(), 12.dpToPx())
        }
        val headerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 8.dpToPx())
            isClickable = true
            isFocusable = true
            val outValue = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
        }
        val tvArrow = TextView(this).apply {
            text = if (isExpanded) "▼" else "▶"
            textSize = 14f
            setPadding(0, 0, 8.dpToPx(), 0)
            setTextColor(ColorHelper.getTextColor(this@WhoAmIActivity))
        }
        headerLayout.addView(tvArrow)
        val titleTv = TextView(this).apply {
            text = groupName
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setTypeface(null, Typeface.BOLD)
            alpha = 0.7f
            setTextColor(ColorHelper.getTextColor(this@WhoAmIActivity))
        }
        headerLayout.addView(titleTv)
        headerLayout.setOnClickListener {
            if (isMoodGroup) {
                val collapsed = loadCollapsedMoodGroups().toMutableSet()
                if (collapsed.contains(groupId)) collapsed.remove(groupId)
                else collapsed.add(groupId)
                saveCollapsedMoodGroups(collapsed)
                renderAll(etActivitySearch.text.toString())
            } else {
                val groups = loadIdentityGroups()
                groups.find { it.id == groupId }?.let {
                    it.isExpanded = !it.isExpanded
                    saveIdentityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                }
            }
        }
        headerLayout.setOnLongClickListener {
            if (isMoodGroup) {
                loadMoodActivityGroups().find { it.id == groupId }?.let {
                    showEditMoodGroupDialog(it)
                }
            } else {
                loadIdentityGroups().find { it.id == groupId }?.let {
                    showEditGroupDialog(it)
                }
            }
            true
        }
        contentLayout.addView(headerLayout)
        if (isExpanded || query.isNotEmpty()) {
            filteredItems.forEach { indexedItem ->
                val itemIndex = indexedItem.index
                val itemName = indexedItem.value
                val answerKey = itemAnswerKey(groupId, itemIndex, isMoodGroup)
                val row = inflater.inflate(R.layout.item_preference_row, contentLayout, false)
                val tvItemName = row.findViewById<TextView>(R.id.tvItemName)
                tvItemName.apply {
                    text = itemName
                    setTextColor(ColorHelper.getTextColor(this@WhoAmIActivity))
                }
                val btnLike = row.findViewById<View>(R.id.btnLike)
                val btnNeutral = row.findViewById<View>(R.id.btnNeutral)
                val btnDislike = row.findViewById<View>(R.id.btnDislike)
                val btnNow = row.findViewById<View>(R.id.btnNow)
                btnNow.visibility = if (isMoodGroup) View.VISIBLE else View.GONE
                updateSelectionUi(
                    btnLike,
                    btnNeutral,
                    btnDislike,
                    btnNow,
                    sessionAnswers[answerKey],
                    nowAnswers.contains(answerKey)
                )
                btnLike.setOnClickListener {
                    toggleAnswer(answerKey, "LIKE")
                    updateSelectionUi(
                        btnLike,
                        btnNeutral,
                        btnDislike,
                        btnNow,
                        sessionAnswers[answerKey],
                        nowAnswers.contains(answerKey)
                    )
                    triggerRankingUpdate()
                }
                btnNeutral.setOnClickListener {
                    toggleAnswer(answerKey, "NEUTRAL")
                    updateSelectionUi(
                        btnLike,
                        btnNeutral,
                        btnDislike,
                        btnNow,
                        sessionAnswers[answerKey],
                        nowAnswers.contains(answerKey)
                    )
                    triggerRankingUpdate()
                }
                btnDislike.setOnClickListener {
                    toggleAnswer(answerKey, "DISLIKE")
                    updateSelectionUi(
                        btnLike,
                        btnNeutral,
                        btnDislike,
                        btnNow,
                        sessionAnswers[answerKey],
                        nowAnswers.contains(answerKey)
                    )
                    triggerRankingUpdate()
                }
                btnNow.setOnClickListener {
                    if (nowAnswers.contains(answerKey)) nowAnswers.remove(answerKey)
                    else nowAnswers.add(answerKey)
                    updateSelectionUi(
                        btnLike,
                        btnNeutral,
                        btnDislike,
                        btnNow,
                        sessionAnswers[answerKey],
                        nowAnswers.contains(answerKey)
                    )
                    triggerRankingUpdate()
                }
                if (!isMoodGroup) {
                    val longClickListener = View.OnLongClickListener {
                        val options = arrayOf(
                            getString(R.string.edit),
                            "↑ " + getString(R.string.action_move_up),
                            "↓ " + getString(R.string.action_move_down),
                            getString(R.string.delete)
                        )
                        androidx.appcompat.app.AlertDialog.Builder(this@WhoAmIActivity)
                            .setTitle(itemName)
                            .setItems(options) { _, which ->
                                when (which) {
                                    0 -> showEditItemDialog(groupId, itemName)
                                    1 -> moveItem(groupId, itemName, -1)
                                    2 -> moveItem(groupId, itemName, 1)
                                    3 -> showEditItemDialog(groupId, itemName)
                                }
                            }
                            .show()
                            .let { ColorHelper.styleSupportAlertDialog(it, this@WhoAmIActivity) }
                        true
                    }
                    row.setOnLongClickListener(longClickListener)
                    tvItemName.setOnLongClickListener(longClickListener)
                }
                if (row.parent != null) (row.parent as ViewGroup).removeView(row)
                contentLayout.addView(row)
            }
        }
        if (contentLayout.parent != null) (contentLayout.parent as ViewGroup).removeView(
            contentLayout
        )
        card.addView(contentLayout)
        if (card.parent != null) (card.parent as ViewGroup).removeView(card)
        cardsContainer.addView(card)
    }

    private fun toggleAnswer(name: String, type: String) {
        if (sessionAnswers[name] == type) {
            sessionAnswers.remove(name)
        } else {
            sessionAnswers[name] = type
        }
    }

    private fun updateSelectionUi(
        like: View,
        neutral: View,
        dislike: View,
        now: View,
        selection: String?,
        isNow: Boolean
    ) {
        like.alpha = if (selection == "LIKE") 1.0f else 0.3f
        neutral.alpha = if (selection == "NEUTRAL") 1.0f else 0.3f
        dislike.alpha = if (selection == "DISLIKE") 1.0f else 0.3f
        now.alpha = if (isNow) 1.0f else 0.15f
        now.findViewById<TextView>(R.id.tvNow)
            ?.setTextColor(if (isNow) Color.GREEN else ColorHelper.getTextColor(this))
        listOf(like, neutral, dislike).forEach {
            it.scaleX = if (selection != null && it == when (selection) {
                    "LIKE" -> like; "NEUTRAL" -> neutral; else -> dislike
                }
            ) 1.2f else 1.0f
            it.scaleY = it.scaleX
        }
    }

    private fun updateRanking() {
        if (rankingContainer.childCount == 0) return
        val titleView = rankingContainer.getChildAt(0)
        rankingContainer.removeAllViews()
        rankingContainer.addView(titleView)
        if (sessionAnswers.isEmpty() && nowAnswers.isEmpty()) {
            val tv = TextView(this).apply {
                text = getString(R.string.no_data_for_matching)
                alpha = 0.5f
                setTextColor(ColorHelper.getTextColor(this@WhoAmIActivity))
            }
            rankingContainer.addView(tv)
            return
        }
        if (cachedPersonActivityStats == null || cachedMaxActivityCounts == null) {
            val personActivityStats = mutableMapOf<String, MutableMap<String, Pair<Float, Int>>>()
            val maxActivityCounts = mutableMapOf<String, Int>()
            moodEntries.forEach { entry ->
                val mIds = entry.memberIds ?: return@forEach
                val acts = entry.activities ?: return@forEach
                val moodWeight = when (entry.moodLabel) {
                    "mood_rad" -> 1.0f
                    "mood_good" -> 0.8f
                    "mood_meh" -> 0.5f
                    "mood_bad" -> 0.2f
                    "mood_awful" -> 0.0f
                    else -> 0.5f
                }
                mIds.forEach { mId ->
                    val mStats = personActivityStats.getOrPut(mId) { mutableMapOf() }
                    acts.forEach { act ->
                        val (sum, count) = mStats[act] ?: (0f to 0)
                        val newCount = count + 1
                        mStats[act] = (sum + moodWeight) to newCount
                        if (newCount > (maxActivityCounts[act] ?: 0)) {
                            maxActivityCounts[act] = newCount
                        }
                    }
                }
            }
            cachedPersonActivityStats = personActivityStats
            cachedMaxActivityCounts = maxActivityCounts
        }
        val memberScores = people.map { person ->
            val score = calculateScore(
                person,
                cachedPersonActivityStats!![person.id] ?: emptyMap(),
                cachedMaxActivityCounts!!
            )
            person to score
        }.filter { it.second != null }
            .sortedByDescending { it.second }
        val themeTextColor = ColorHelper.getTextColor(this)
        val density = resources.displayMetrics.density

        memberScores.forEach { (person, score) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
                isClickable = true
                isFocusable = true
                val outValue = android.util.TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                setOnClickListener { showPersonProfilePopup(person) }
            }
            val nameTv = TextView(this).apply {
                text = person.name
                layoutParams =
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setTextColor(themeTextColor)
                setTypeface(null, Typeface.BOLD)
            }
            val scoreTv = TextView(this).apply {
                text = getString(R.string.match_percentage, (score!! * 100).toInt())
                setTextColor(themeTextColor)
            }
            row.addView(nameTv)
            row.addView(scoreTv)
            rankingContainer.addView(row)
        }

        val withoutData = people.filter { p -> memberScores.none { it.first.id == p.id } }
        if (withoutData.isNotEmpty()) {
            val divider = View(this).apply {
                layoutParams =
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                        setMargins(0, 16, 0, 8)
                    }
                setBackgroundColor(Color.LTGRAY)
            }
            rankingContainer.addView(divider)
            val noDataTitle = TextView(this).apply {
                text = getString(R.string.label_no_data)
                alpha = 0.6f
                textSize = 12f
                setPadding(0, 0, 0, 4)
                setTextColor(themeTextColor)
            }
            rankingContainer.addView(noDataTitle)

            val noDataTv = TextView(this).apply {
                textSize = 12f
                setTextColor(themeTextColor)
                alpha = 0.8f
                setPadding(0, 0, 0, (8 * density).toInt())
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
                highlightColor = Color.TRANSPARENT
            }
            val builder = android.text.SpannableStringBuilder()
            withoutData.forEachIndexed { index, person ->
                val start = builder.length
                builder.append(person.name)
                val end = builder.length

                val clickableSpan = object : android.text.style.ClickableSpan() {
                    override fun onClick(widget: View) {
                        showPersonProfilePopup(person)
                    }

                    override fun updateDrawState(ds: android.text.TextPaint) {
                        super.updateDrawState(ds)
                        ds.isUnderlineText = false
                        ds.color = themeTextColor
                    }
                }
                builder.setSpan(
                    clickableSpan,
                    start,
                    end,
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )

                if (index < withoutData.size - 1) {
                    builder.append(", ")
                }
            }
            noDataTv.text = builder
            rankingContainer.addView(noDataTv)
        }
    }

    private fun showPersonProfilePopup(person: Person) {
        val themeTextColor = ColorHelper.getTextColor(this)
        val density = resources.displayMetrics.density

        val markwon = Markwon.builder(this)
            .usePlugin(TablePlugin.create(this))
            .usePlugin(CoilImagesPlugin.create(this))
            .usePlugin(LinkifyPlugin.create())
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(MarkdownHighlight.create(this))
            .build()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * density).toInt(), (16 * density).toInt(), (20 * density).toInt(), (16 * density).toInt())
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }

        val cardSize = (90 * density).toInt()
        val imageCard = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(cardSize, cardSize).apply {
                bottomMargin = (12 * density).toInt()
            }
            radius = (cardSize / 2).toFloat()
            strokeWidth = (2 * density).toInt()
            strokeColor = (themeTextColor and 0x33FFFFFF) or 0x33000000.toInt()
            setCardBackgroundColor(ColorHelper.getBgColor(this@WhoAmIActivity))
            cardElevation = 0f
        }

        val imageView = ImageView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }

        val avatarUri = person.profilePictureUri
        if (!avatarUri.isNullOrBlank()) {
            imageView.load(avatarUri) {
                crossfade(true)
                error(android.R.drawable.ic_menu_gallery)
            }
        } else {
            imageView.setImageResource(android.R.drawable.ic_menu_gallery)
        }
        imageCard.addView(imageView)
        container.addView(imageCard)

        val nameTv = TextView(this).apply {
            text = person.name
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(themeTextColor)
            gravity = android.view.Gravity.CENTER
            setPadding(0, 0, 0, (12 * density).toInt())
        }
        container.addView(nameTv)

        fun addFieldView(labelTitle: String, textContent: String) {
            val labelTv = TextView(this).apply {
                text = labelTitle
                textSize = 12f
                setTextColor(themeTextColor)
                alpha = 0.6f
                setPadding(0, (6 * density).toInt(), 0, (2 * density).toInt())
            }
            container.addView(labelTv)

            val valTv = TextView(this).apply {
                textSize = 14f
                setTextColor(themeTextColor)
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
                setPadding(0, 0, 0, (8 * density).toInt())
            }
            val processedText = textContent.replace("\n", "  \n")
            markwon.setMarkdown(valTv, processedText)
            container.addView(valTv)
        }

        if (person.profileInfo.isNotBlank()) {
            addFieldView("Info", person.profileInfo)
        }

        val sharedPrefSettings = getSharedPreferences("settings_prefs", MODE_PRIVATE)
        val fieldsJson = sharedPrefSettings.getString("custom_fields", "[]") ?: "[]"
        val customFieldsSettings: List<CustomField> = try {
            gson.fromJson(fieldsJson, object : TypeToken<List<CustomField>>() {}.type) ?: emptyList()
        } catch (_: Exception) {
            try {
                val names: List<String> = gson.fromJson(fieldsJson, object : TypeToken<List<String>>() {}.type) ?: emptyList()
                names.map { CustomField(name = it, template = "") }
            } catch (_: Exception) { emptyList() }
        }

        var needsSettingsSave = false
        customFieldsSettings.forEach {
            if (it.id == null) {
                it.getUniqueId()
                needsSettingsSave = true
            }
        }
        if (needsSettingsSave) {
            sharedPrefSettings.edit().putString("custom_fields", gson.toJson(customFieldsSettings)).apply()
        }

        val shownKeys = mutableSetOf<String>()

        customFieldsSettings.forEach { field ->
            val fieldId = field.id ?: ""
            val uniqueId = field.getUniqueId()
            val fieldName = field.name

            if (fieldId.isNotEmpty()) shownKeys.add(fieldId)
            if (uniqueId.isNotEmpty()) shownKeys.add(uniqueId)
            if (fieldName.isNotEmpty()) shownKeys.add(fieldName)

            val isExplicitlyHidden = (fieldId.isNotEmpty() && person.safeHiddenFields.contains(fieldId)) ||
                    (uniqueId.isNotEmpty() && person.safeHiddenFields.contains(uniqueId)) ||
                    (fieldName.isNotEmpty() && person.safeHiddenFields.contains(fieldName))
            if (isExplicitlyHidden) return@forEach

            val keyInMap = person.safeCustomFields.keys.find { k ->
                (fieldId.isNotEmpty() && k == fieldId) ||
                        (uniqueId.isNotEmpty() && k == uniqueId) ||
                        (fieldName.isNotEmpty() && k == fieldName)
            }

            if (keyInMap != null) shownKeys.add(keyInMap)

            val savedValue = if (keyInMap != null) person.safeCustomFields[keyInMap] else null
            val displayValue = if (savedValue == null || savedValue.trim() == field.template.trim()) {
                field.template
            } else {
                savedValue
            }

            if (displayValue.isNotBlank()) {
                val labelName = if (fieldName.isEmpty()) getString(R.string.unnamed_field) else fieldName
                addFieldView(labelName, displayValue)
            }
        }

        val uuidPattern = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        person.safeCustomFields.forEach { (key, value) ->
            if (!shownKeys.contains(key) && !person.safeHiddenFields.contains(key) && value.isNotBlank()) {
                if (!uuidPattern.matches(key)) {
                    addFieldView(key, value)
                }
            }
        }

        val scrollView = ScrollView(this).apply {
            addView(container)
        }

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(scrollView)
            .setPositiveButton(R.string.done, null)
            .create()

        dialog.show()
        ColorHelper.styleSupportAlertDialog(dialog, this)
    }

    private fun calculateScore(
        person: Person,
        personMoodStats: Map<String, Pair<Float, Int>>,
        maxActivityCounts: Map<String, Int>
    ): Float? {
        val personManualPrefs =
            if (dataSourceMode == "IDENTITY" || dataSourceMode == "BOTH") {
                person.safePreferences
            } else {
                emptyList()
            }

        val selectedActivityNames = (sessionAnswers.keys + nowAnswers)
            .mapNotNull { answerKeyToItemName[it] }
            .toSet()

        val relevantHistoricalActivities =
            if (dataSourceMode == "MOOD" || dataSourceMode == "BOTH") {
                selectedActivityNames.mapNotNull { activityName ->
                    val stats = personMoodStats[activityName]
                        ?: return@mapNotNull null

                    val averageScore = stats.first / stats.second.toFloat()
                    val preference = when {
                        averageScore >= 0.7f -> "LIKE"
                        averageScore <= 0.3f -> "DISLIKE"
                        else -> "NEUTRAL"
                    }

                    activityName to preference
                }.toMap()
            } else {
                emptyMap()
            }

        val hasAnyRelevantInfo = selectedActivityNames.any { activityName ->
            personManualPrefs.any { it.activityName == activityName } ||
                    personMoodStats.containsKey(activityName)
        }

        if (!hasAnyRelevantInfo) return null

        var totalPossible = 0f
        var currentScore = 0f

        sessionAnswers.forEach { (answerKey, userPreference) ->
            val activityName = answerKeyToItemName[answerKey]
                ?: return@forEach

            val manualPreference = personManualPrefs
                .find { it.activityName == activityName }
                ?.preferenceType

            val historicalPreference = relevantHistoricalActivities[activityName]
            val effectivePreference = manualPreference ?: historicalPreference

            totalPossible += 1f

            if (effectivePreference == userPreference) {
                currentScore += 1f
            } else if (userPreference == "NEUTRAL") {
                currentScore += 0.5f
            } else if (effectivePreference == "NEUTRAL" || effectivePreference == null) {
                currentScore += 0.2f
            } else {
                currentScore -= 0.5f
            }
        }

        nowAnswers.forEach { answerKey ->
            val activityName = answerKeyToItemName[answerKey]
                ?: return@forEach

            totalPossible += 2f

            val personCount = personMoodStats[activityName]?.second ?: 0
            if (personCount > 0) {
                val maxCount = maxActivityCounts[activityName] ?: 1
                if (maxCount > 0) {
                    val frequencyBoost = personCount.toFloat() / maxCount.toFloat()
                    currentScore += frequencyBoost * 2f
                }
            } else {
                currentScore -= 0.5f
            }
        }

        val userMentioned = selectedActivityNames
        val extraTraitsCount = personManualPrefs.count {
            it.activityName !in userMentioned &&
                    it.preferenceType != "NEUTRAL"
        }

        if (extraTraitsCount > 0) {
            totalPossible += extraTraitsCount * 0.1f
        }

        return (currentScore / totalPossible).coerceIn(0f, 1f)
    }

    private fun showHelpDialog() {
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.dialog_help_who_am_i, null)
        val textColor = ColorHelper.getTextColor(this)

        view.findViewById<TextView>(R.id.tvHelpLikeIcon).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpLikeText).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpNeutralIcon).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpNeutralText).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpDislikeIcon).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpDislikeText).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpNowIcon).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpNowText).setTextColor(textColor)
        view.findViewById<TextView>(R.id.tvHelpNote).setTextColor(textColor)

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.help_who_am_i_title)
            .setView(view)
            .setPositiveButton(R.string.done, null)
            .create()

        dialog.show()
        ColorHelper.styleSupportAlertDialog(dialog, this)
    }

    private fun showDataSourceDialog() {
        val options = arrayOf(
            getString(R.string.source_mood_only),
            getString(R.string.source_identity_only),
            getString(R.string.source_both)
        )
        val values = arrayOf("MOOD", "IDENTITY", "BOTH")
        val currentIndex = values.indexOf(dataSourceMode)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.action_data_source)
            .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                dataSourceMode = values[which]
                getSharedPreferences("settings_prefs", MODE_PRIVATE).edit().putString("who_am_i_data_source", dataSourceMode).apply()
                dialog.dismiss()
                renderAll(etActivitySearch.text.toString())
                updateRanking()
            }
            .show()
            .let { ColorHelper.styleSupportAlertDialog(it, this) }
    }
    private fun showAddItemDialog() {
        val input = EditText(this).apply { hint = getString(R.string.hint_item_name) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 8.dpToPx(), 24.dpToPx(), 8.dpToPx())
            addView(input)
        }
        val groups = loadIdentityGroups()
        if (groups.isEmpty()) {
            Toast.makeText(this, getString(R.string.create_groups_first), Toast.LENGTH_SHORT).show()
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.dialog_new_item)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val groupOptions = groups.map { it.name }.toTypedArray()
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle(R.string.label_select_group)
                        .setItems(groupOptions) { _, which ->
                            val selectedGroup = groups[which]
                            selectedGroup.itemNames.add(name)
                            saveIdentityGroups(groups)
                            renderAll(etActivitySearch.text.toString())
                        }
                        .show()
                        .let { ColorHelper.styleSupportAlertDialog(it, this) }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleSupportAlertDialog(it, this) }
    }
    private fun showManageGroupsDialog() {
        val options = arrayOf(
            getString(R.string.action_new_group),
            getString(R.string.action_reorder),
            getString(R.string.edit_groups)
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.action_manage_groups)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showCreateGroupDialog()
                    1 -> showReorderGroupsDialog()
                    2 -> {
                        val groups = loadIdentityGroups()
                        val names = groups.map { it.name }.toTypedArray()
                        androidx.appcompat.app.AlertDialog.Builder(this)
                            .setTitle(R.string.edit_groups)
                            .setItems(names) { _, idx -> showEditGroupDialog(groups[idx]) }
                            .show()
                            .let { ColorHelper.styleSupportAlertDialog(it, this) }
                    }
                }
            }
            .show()
            .let { ColorHelper.styleSupportAlertDialog(it, this) }
    }
    private fun showReorderGroupsDialog() {
        val groups = loadIdentityGroups()
        val names = groups.map { it.name }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.action_reorder)
            .setItems(names) { _, which ->
                val group = groups[which]
                val subOptions = arrayOf(getString(R.string.action_move_up), getString(R.string.action_move_down), getString(R.string.edit), getString(R.string.delete))
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(group.name)
                    .setItems(subOptions) { _, subWhich ->
                        when(subWhich) {
                            0 -> { // Up
                                val idx = groups.indexOf(group)
                                if (idx > 0) {
                                    val temp = groups[idx-1].manualOrder
                                    groups[idx-1].manualOrder = groups[idx].manualOrder
                                    groups[idx].manualOrder = temp
                                    saveIdentityGroups(groups)
                                    renderAll(etActivitySearch.text.toString())
                                }
                            }
                            1 -> { // Down
                                val idx = groups.indexOf(group)
                                if (idx < groups.size - 1) {
                                    val temp = groups[idx+1].manualOrder
                                    groups[idx+1].manualOrder = groups[idx].manualOrder
                                    groups[idx].manualOrder = temp
                                    saveIdentityGroups(groups)
                                    renderAll(etActivitySearch.text.toString())
                                }
                            }
                            2 -> showEditGroupDialog(group)
                            3 -> {
                                val newList = groups.toMutableList()
                                newList.remove(group)
                                saveIdentityGroups(newList)
                                renderAll(etActivitySearch.text.toString())
                            }
                        }
                    }
                    .show()
                    .let { ColorHelper.styleSupportAlertDialog(it, this) }
            }
            .show()
            .let { ColorHelper.styleSupportAlertDialog(it, this) }
    }
    private fun showReorderItemsDialog(group: IdentityGroup) {
        // Not used, handled in render
    }
    private fun showCreateGroupDialog() {
        val input = EditText(this).apply { hint = getString(R.string.hint_group_name) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 8.dpToPx(), 24.dpToPx(), 8.dpToPx())
            addView(input)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.action_new_group)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val groups = loadIdentityGroups().toMutableList()
                    val newGroup = IdentityGroup(name = name, manualOrder = groups.size)
                    groups.add(newGroup)
                    saveIdentityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleSupportAlertDialog(it, this) }
    }
    private fun showEditGroupDialog(group: IdentityGroup) {
        val input = EditText(this).apply { 
            hint = getString(R.string.hint_group_name)
            setText(group.name)
            setTextColor(ColorHelper.getTextColor(this@WhoAmIActivity))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 8.dpToPx(), 24.dpToPx(), 8.dpToPx())
            addView(input)
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.dialog_edit_group_title)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val groups = loadIdentityGroups()
                    groups.find { it.id == group.id }?.name = name
                    saveIdentityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                }
            }
            .setNeutralButton(R.string.delete, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            val btnDelete = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL)
            var deleteClicks = 0
            btnDelete.setOnClickListener {
                deleteClicks++
                if (deleteClicks >= 8) {
                    val groups = loadIdentityGroups().toMutableList()
                    groups.removeAll { it.id == group.id }
                    saveIdentityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                    dialog.dismiss()
                } else {
                    btnDelete.text = getString(R.string.delete_group_8x, 8 - deleteClicks)
                }
            }
        }
        dialog.show()
        ColorHelper.styleSupportAlertDialog(dialog, this)
    }
    private fun showEditMoodGroupDialog(group: MoodActivity.ActivityGroup) {
        val input = EditText(this).apply { 
            hint = getString(R.string.hint_group_name)
            setText(group.name)
            setTextColor(ColorHelper.getTextColor(this@WhoAmIActivity))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 8.dpToPx(), 24.dpToPx(), 8.dpToPx())
            addView(input)
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_edit_group_title))
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    val groups = loadMoodActivityGroups()
                    groups.find { it.id == group.id }?.name = newName
                    persistMoodActivityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                }
            }
            .setNeutralButton(getString(R.string.delete), null)
            .setNegativeButton(getString(R.string.cancel), null)
            .create()
        dialog.setOnShowListener {
            val btnDelete = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL)
            var deleteClicks = 0
            btnDelete.setOnClickListener {
                deleteClicks++
                if (deleteClicks >= 8) {
                    val groups = loadMoodActivityGroups().toMutableList()
                    val groupToDelete = groups.find { it.id == group.id }
                    if (groupToDelete != null) {
                        val activitiesToMove = groupToDelete.activityNames.toList()
                        groups.remove(groupToDelete)
                        if (activitiesToMove.isNotEmpty()) {
                            val generalName = getString(R.string.group_general)
                            var fallbackGroup = groups.find { it.name.equals(generalName, ignoreCase = true) }
                            if (fallbackGroup == null && groups.isNotEmpty()) {
                                fallbackGroup = groups[0]
                            }
                            if (fallbackGroup == null) {
                                fallbackGroup = MoodActivity.ActivityGroup(name = generalName)
                                groups.add(fallbackGroup)
                            }
                            activitiesToMove.forEach { act ->
                                if (!fallbackGroup.activityNames.contains(act)) {
                                    fallbackGroup.activityNames.add(act)
                                }
                            }
                        }
                    }
                    persistMoodActivityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                    dialog.dismiss()
                } else {
                    btnDelete.text = getString(R.string.delete_group_8x, 8 - deleteClicks)
                }
            }
        }
        dialog.show()
        ColorHelper.styleSupportAlertDialog(dialog, this)
    }
    private fun showEditItemDialog(groupId: String, oldName: String) {
        val groups = loadIdentityGroups()
        val input = EditText(this).apply {
            hint = getString(R.string.hint_item_name)
            setText(oldName)
        }

        var selectedGroupIndex =
            groups.indexOfFirst { it.id == groupId }.coerceAtLeast(0)

        val groupLabel = TextView(this).apply {
            text = getString(R.string.label_select_group)
            setTextColor(ColorHelper.getTextColor(this@WhoAmIActivity))
            setPadding(0, 16.dpToPx(), 0, 4.dpToPx())
        }

        val groupButton = Button(this)
        groupButton.text = groups.getOrNull(selectedGroupIndex)?.name.orEmpty()

        groupButton.setOnClickListener {
            val groupNames = groups.map { it.name }.toTypedArray()

            androidx.appcompat.app.AlertDialog.Builder(this@WhoAmIActivity)
                .setTitle(R.string.label_select_group)
                .setSingleChoiceItems(groupNames, selectedGroupIndex) { choiceDialog, which ->
                    selectedGroupIndex = which
                    groupButton.text = groupNames[which]
                    choiceDialog.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
                .let {
                    ColorHelper.styleSupportAlertDialog(it, this@WhoAmIActivity)
                }
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 8.dpToPx(), 24.dpToPx(), 8.dpToPx())
            addView(input)
            addView(groupLabel)
            addView(groupButton)
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.dialog_edit_item)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val newName = input.text.toString().trim()
                val sourceGroup = groups.find { it.id == groupId }
                val destinationGroup =
                    groups.getOrNull(selectedGroupIndex)
                val itemIndex = sourceGroup?.itemNames?.indexOf(oldName) ?: -1

                if (
                    newName.isNotEmpty() &&
                    sourceGroup != null &&
                    destinationGroup != null &&
                    itemIndex != -1
                ) {
                    if (sourceGroup.id == destinationGroup.id) {
                        sourceGroup.itemNames[itemIndex] = newName
                    } else {
                        sourceGroup.itemNames.removeAt(itemIndex)
                        destinationGroup.itemNames.add(newName)
                    }

                    saveIdentityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                }
            }
            .setNeutralButton(R.string.delete) { _, _ ->
                groups.find { it.id == groupId }?.itemNames?.remove(oldName)
                saveIdentityGroups(groups)
                renderAll(etActivitySearch.text.toString())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .let { ColorHelper.styleSupportAlertDialog(it, this) }
    }
    private fun moveItem(groupId: String, itemName: String, direction: Int) {
        val groups = loadIdentityGroups()
        groups.find { it.id == groupId }?.let { group ->
            val idx = group.itemNames.indexOf(itemName)
            if (idx != -1) {
                val newIdx = idx + direction
                if (newIdx in 0 until group.itemNames.size) {
                    java.util.Collections.swap(group.itemNames, idx, newIdx)
                    saveIdentityGroups(groups)
                    renderAll(etActivitySearch.text.toString())
                }
            }
        }
    }
    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()
}
