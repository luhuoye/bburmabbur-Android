package com.bburmabbur

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

data class StrokePoint(val x: Float, val y: Float, val pressure: Float)
data class YiStroke(
    val brushType: String,
    val color: Int,
    val baseWidth: Float,
    val points: MutableList<StrokePoint> = mutableListOf()
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("brushType", brushType)
        o.put("color", color)
        o.put("baseWidth", baseWidth.toDouble())
        val arr = JSONArray()
        for (p in points) {
            val pt = JSONArray()
            pt.put(p.x.toDouble())
            pt.put(p.y.toDouble())
            pt.put(p.pressure.toDouble())
            arr.put(pt)
        }
        o.put("points", arr)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): YiStroke {
            val pts = mutableListOf<StrokePoint>()
            val arr = o.optJSONArray("points") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val pt = arr.getJSONArray(i)
                pts.add(StrokePoint(pt.getDouble(0).toFloat(), pt.getDouble(1).toFloat(), pt.getDouble(2).toFloat()))
            }
            return YiStroke(
                o.optString("brushType", "pen"),
                o.optInt("color", Color.parseColor("#111111")),
                o.optDouble("baseWidth", 14.0).toFloat(),
                pts
            )
        }
    }
}

class YiCanvasView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    interface SwipeListener {
        fun onSwipe(direction: String) // "up","down","left","right"
    }

    var swipeListener: SwipeListener? = null

    var targetChar: String = "ꀀ"
    var showGhost: Boolean = true
        set(value) { field = value; invalidate() }
    var ghostAlpha: Int = 55
        set(value) { field = value; invalidate() }
    var brushType: String = "pen"
    var brushColor: Int = Color.parseColor("#111111")
    var baseWidth: Float = 14f

    val strokes = mutableListOf<YiStroke>()
    private val redoStack = mutableListOf<YiStroke>()
    private var currentStroke: YiStroke? = null

    private var downX = 0f
    private var downY = 0f
    private var movedForDraw = false
    private val swipeThreshold = 90f

    private val yiTypeface: Typeface by lazy {
        try {
            Typeface.createFromAsset(context.assets, "fonts/NotoSansYi-Regular.ttf")
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
    }

    private val gridBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D9534F")
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val gridDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6A19E")
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        pathEffect = DashPathEffect(floatArrayOf(16f, 12f), 0f)
    }

    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun setCharacter(char: String, keepStrokes: Boolean = false) {
        targetChar = char
        if (!keepStrokes) clearCanvas()
        invalidate()
    }

    fun clearCanvas() {
        strokes.clear()
        redoStack.clear()
        currentStroke = null
        invalidate()
    }

    fun loadStrokesFromJson(arr: JSONArray) {
        strokes.clear()
        redoStack.clear()
        currentStroke = null
        for (i in 0 until arr.length()) {
            strokes.add(YiStroke.fromJson(arr.getJSONObject(i)))
        }
        invalidate()
    }

    fun strokesToJson(): JSONArray {
        val arr = JSONArray()
        for (s in strokes) arr.put(s.toJson())
        return arr
    }

    fun hasContent(): Boolean = strokes.any { it.points.isNotEmpty() }

    fun undo() {
        if (strokes.isNotEmpty()) {
            redoStack.add(strokes.removeAt(strokes.lastIndex))
            invalidate()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            strokes.add(redoStack.removeAt(redoStack.lastIndex))
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        val toolType = event.getToolType(0)
        val rawPressure = if (toolType == MotionEvent.TOOL_TYPE_STYLUS) {
            max(0.15f, event.pressure)
        } else {
            0.65f
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = x
                downY = y
                movedForDraw = false
                redoStack.clear()
                currentStroke = YiStroke(brushType, brushColor, baseWidth).apply {
                    points.add(StrokePoint(x, y, rawPressure))
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                currentStroke?.let { s ->
                    val last = s.points.last()
                    val dist = hypot(x - last.x, y - last.y)
                    if (dist >= 2.0f) {
                        movedForDraw = true
                        val p = if (toolType == MotionEvent.TOOL_TYPE_STYLUS) rawPressure
                        else max(0.35f, min(0.95f, 1.0f - dist / 60f))
                        s.points.add(StrokePoint(x, y, p))
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                currentStroke?.let { if (it.points.isNotEmpty()) strokes.add(it) }
                currentStroke = null
                invalidate()

                // Swipe detection when almost no drawing
                if (!movedForDraw) {
                    val dx = x - downX
                    val dy = y - downY
                    val dist = hypot(dx, dy)
                    if (dist >= swipeThreshold) {
                        val dir = if (abs(dx) > abs(dy)) {
                            if (dx < 0) "left" else "right"
                        } else {
                            if (dy < 0) "up" else "down"
                        }
                        swipeListener?.onSwipe(dir)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)

        val side = min(width, height) - 32f
        val left = (width - side) / 2f
        val top = (height - side) / 2f
        val rect = RectF(left, top, left + side, top + side)

        canvas.drawRect(rect, gridBorderPaint)
        canvas.drawLine(rect.centerX(), rect.top, rect.centerX(), rect.bottom, gridDashPaint)
        canvas.drawLine(rect.left, rect.centerY(), rect.right, rect.centerY(), gridDashPaint)
        canvas.drawLine(rect.left, rect.top, rect.right, rect.bottom, gridDashPaint)
        canvas.drawLine(rect.right, rect.top, rect.left, rect.bottom, gridDashPaint)

        if (showGhost && targetChar.isNotEmpty()) {
            ghostPaint.typeface = yiTypeface
            ghostPaint.color = Color.argb(ghostAlpha, 80, 80, 80)
            ghostPaint.textSize = side * 0.76f
            val fm = ghostPaint.fontMetrics
            val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(targetChar, rect.centerX(), baseline, ghostPaint)
        }

        val saveCount = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        for (s in strokes) renderStroke(canvas, s)
        currentStroke?.let { renderStroke(canvas, it) }
        canvas.restoreToCount(saveCount)
    }

    fun renderStroke(canvas: Canvas, s: YiStroke) {
        if (s.points.isEmpty()) return
        strokePaint.xfermode = null
        strokePaint.color = s.color
        strokePaint.alpha = 255
        strokePaint.strokeCap = Paint.Cap.ROUND

        when (s.brushType) {
            "eraser" -> strokePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            "highlighter" -> strokePaint.alpha = 85
            "marker" -> { strokePaint.alpha = 180; strokePaint.strokeCap = Paint.Cap.SQUARE }
        }

        for (i in 0 until s.points.size - 1) {
            val p0 = s.points[i]
            val p1 = s.points[i + 1]
            val mp = (p0.pressure + p1.pressure) / 2f
            strokePaint.strokeWidth = when (s.brushType) {
                "brush" -> s.baseWidth * (0.3f + mp * 1.6f)
                "ballpoint" -> max(4f, s.baseWidth * 0.45f)
                "marker" -> s.baseWidth * 1.4f
                else -> s.baseWidth * (0.6f + mp * 0.8f)
            }
            canvas.drawLine(p0.x, p0.y, p1.x, p1.y, strokePaint)

            if (s.brushType == "pencil") {
                val rng = Random((p0.x * 31 + p0.y).toInt())
                repeat(2) {
                    canvas.drawPoint(
                        p0.x + rng.nextFloat() * 8f - 4f,
                        p0.y + rng.nextFloat() * 8f - 4f,
                        strokePaint
                    )
                }
            }
        }
    }
}
