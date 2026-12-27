package com.interli.plural.features.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import com.interli.plural.core.ColorHelper
import com.interli.plural.core.FontHelper
import java.time.LocalDate
import java.util.Calendar

class PeriodYearCalendarView(context: Context) : View(context) {

    private var year = Calendar.getInstance().get(Calendar.YEAR)
    private var periodDays = emptySet<Long>()
    private var symptomDays = emptySet<Long>()
    private var predictedDays = emptySet<Long>()
    private var likelyPredictedDay: Long? = null

    var onDayClicked: ((Long) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val monthLetters =
        listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

    init {
        isClickable = true
    }

    fun setYear(newYear: Int) {
        year = newYear
        invalidate()
    }

    fun setData(
        data: PeriodTrackerData,
        predictedDays: Set<Long> = emptySet(),
        likelyPredictedDay: Long? = null
    ) {
        val yearStart = LocalDate.of(year, 1, 1).toEpochDay()
        val yearEnd = LocalDate.of(year, 12, 31).toEpochDay()
        val recordedPeriodDays = mutableSetOf<Long>()

        data.cycles.forEach { cycle ->
            val endDay = cycle.endDay ?: cycle.startDay
            val start = maxOf(cycle.startDay, yearStart)
            val end = minOf(endDay, yearEnd)

            if (start <= end) {
                for (day in start..end) {
                    recordedPeriodDays.add(day)
                }
            }
        }

        data.periodDayOverrides.forEach { (dayKey, isPeriodDay) ->
            val day = dayKey.toLongOrNull() ?: return@forEach

            if (day in yearStart..yearEnd) {
                if (isPeriodDay) {
                    recordedPeriodDays.add(day)
                } else {
                    recordedPeriodDays.remove(day)
                }
            }
        }

        periodDays = recordedPeriodDays
        this.predictedDays = predictedDays
        this.likelyPredictedDay = likelyPredictedDay

        val allSymptoms = data.symptomsByDay.toMutableMap()
        data.cycles.forEach { cycle ->
            cycle.symptomsByDay.forEach { (day, note) ->
                allSymptoms.putIfAbsent(day, note)
            }
        }

        symptomDays = allSymptoms.keys
            .mapNotNull { it.toLongOrNull() }
            .filter { it in yearStart..yearEnd }
            .toSet()

        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true

        val density = resources.displayMetrics.density
        val columnWidth = width / 12f
        val rowHeight = 24f * density
        val headerHeight = 40f * density

        val month = (event.x / columnWidth).toInt().coerceIn(0, 11)
        val day = ((event.y - headerHeight) / rowHeight).toInt() + 1

        if (day in 1..LocalDate.of(year, month + 1, 1).lengthOfMonth()) {
            onDayClicked?.invoke(
                LocalDate.of(year, month + 1, day).toEpochDay()
            )
        }

        performClick()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        val height = (31 * 24f * density + 60f * density).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val density = resources.displayMetrics.density
        val columnWidth = width / 12f
        val rowHeight = 24f * density
        val headerHeight = 40f * density
        val cellSize = minOf(columnWidth - 2f * density, rowHeight - 2f * density)
        val cornerRadius = 5f * density

        val textColor = ColorHelper.getTextColor(context)
        val buttonColor = ColorHelper.getBtnColor(context)
        val buttonTextColor = ColorHelper.getBtnTextColor(context)

        val preferredTextSize =
            12f * resources.displayMetrics.scaledDensity *
                    FontHelper.currentFontSizeMultiplier(context)

        textPaint.typeface = FontHelper.typeface(context)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = minOf(preferredTextSize, cellSize * 0.68f)

        monthLetters.forEachIndexed { index, month ->
            textPaint.color = textColor
            canvas.drawText(
                month,
                index * columnWidth + columnWidth / 2,
                30f * density,
                textPaint
            )
        }

        for (month in 1..12) {
            val daysInMonth = LocalDate.of(year, month, 1).lengthOfMonth()

            for (day in 1..daysInMonth) {
                val date = LocalDate.of(year, month, day).toEpochDay()
                val x = (month - 1) * columnWidth + columnWidth / 2
                val y = headerHeight + (day - 1) * rowHeight + rowHeight / 2

                val left = x - cellSize / 2
                val top = y - cellSize / 2
                val right = x + cellSize / 2
                val bottom = y + cellSize / 2

                var numberColor = textColor

                when {
                    date in periodDays -> {
                        paint.color = buttonColor
                        paint.alpha = 255
                        paint.style = Paint.Style.FILL
                        canvas.drawRoundRect(
                            left, top, right, bottom,
                            cornerRadius, cornerRadius, paint
                        )
                        numberColor = buttonTextColor
                    }

                    date in predictedDays -> {
                        val firstPredictedDay = predictedDays.minOrNull() ?: date
                        val lastPredictedDay = predictedDays.maxOrNull() ?: date
                        val mostLikelyDay = likelyPredictedDay ?: firstPredictedDay

                        val maximumDistance = maxOf(
                            kotlin.math.abs(mostLikelyDay - firstPredictedDay),
                            kotlin.math.abs(lastPredictedDay - mostLikelyDay)
                        ).coerceAtLeast(1L)

                        val distanceFromMostLikely =
                            kotlin.math.abs(date - mostLikelyDay)

                        val likelihood = 1f -
                                (distanceFromMostLikely.toFloat() / maximumDistance.toFloat())
                                    .coerceIn(0f, 1f)

                        paint.color = buttonColor
                        paint.alpha = (45 + likelihood * 210).toInt()
                        paint.style = Paint.Style.FILL
                        canvas.drawRoundRect(
                            left, top, right, bottom,
                            cornerRadius, cornerRadius, paint
                        )

                        numberColor =
                            if (likelihood > 0.5f) buttonTextColor else textColor
                    }

                    else -> {
                        paint.color = textColor
                        paint.alpha = 70
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = density
                        canvas.drawRoundRect(
                            left, top, right, bottom,
                            cornerRadius, cornerRadius, paint
                        )
                        paint.style = Paint.Style.FILL
                    }
                }

                textPaint.color = numberColor
                textPaint.alpha = 128
                canvas.drawText(
                    day.toString(),
                    x,
                    y - (textPaint.ascent() + textPaint.descent()) / 2f,
                    textPaint
                )
                textPaint.alpha = 255

                if (date in symptomDays) {
                    paint.color =
                        if (date in periodDays) buttonTextColor else buttonColor
                    paint.alpha = 255
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(
                        right - 3f * density,
                        bottom - 3f * density,
                        1.5f * density,
                        paint
                    )
                }
            }
        }
    }
}