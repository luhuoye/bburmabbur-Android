package com.yi.handwrite

import android.graphics.Color
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val codePoints: List<Int> = (0xA000..0xA48C).toList() // 1165 个凉山彝文
    private var currentIdx = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.parseColor("#F5F5F5"))
        }

        val titleText = TextView(this).apply {
            text = "凉山彝文手写采集 (1165字) · ꀀ [U+A000]"
            textSize = 18f
            setTextColor(Color.BLACK)
        }
        root.addView(titleText)

        val navRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnPrev = Button(this).apply { text = "上一字" }
        val btnNext = Button(this).apply { text = "下一字" }
        val btnBrush = Button(this).apply { text = "笔刷: 钢笔" }
        navRow.addView(btnPrev)
        navRow.addView(btnNext)
        navRow.addView(btnBrush)
        root.addView(navRow)

        val canvasView = YiCanvasView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(canvasView)

        val uidInput = EditText(this).apply {
            hint = "输入您的百度贴吧ID或昵称"
        }
        root.addView(uidInput)

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnClear = Button(this).apply { text = "清空" }
        val btnSave = Button(this).apply { text = "保存SVG+PNG" }
        val btnZip = Button(this).apply { text = "导出ZIP" }
        actionRow.addView(btnClear)
        actionRow.addView(btnSave)
        actionRow.addView(btnZip)
        root.addView(actionRow)

        val brushes = listOf("pen" to "钢笔", "brush" to "毛笔", "marker" to "马克笔", "ballpoint" to "圆珠笔", "pencil" to "铅笔", "highlighter" to "荧光笔", "eraser" to "橡皮")
        var brushIdx = 0

        fun updateChar() {
            val cp = codePoints[currentIdx]
            val ch = String(Character.toChars(cp))
            titleText.text = "凉山彝文手写采集 (${currentIdx + 1}/1165) · $ch [U+${String.format("%04X", cp)}]"
            canvasView.targetChar = ch
        }

        btnPrev.setOnClickListener {
            if (currentIdx > 0) { currentIdx--; updateChar() }
        }
        btnNext.setOnClickListener {
            if (currentIdx < codePoints.lastIndex) { currentIdx++; updateChar() }
        }
        btnBrush.setOnClickListener {
            brushIdx = (brushIdx + 1) % brushes.size
            canvasView.brushType = brushes[brushIdx].first
            btnBrush.text = "笔刷: ${brushes[brushIdx].second}"
        }
        btnClear.setOnClickListener { canvasView.clearCanvas() }
        btnSave.setOnClickListener {
            if (canvasView.strokes.isEmpty()) {
                Toast.makeText(this, "请先在田字格内书写", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            DataExporter.saveDualFormat(this, canvasView, codePoints[currentIdx], uidInput.text.toString())
            Toast.makeText(this, "已保存 SVG + PNG", Toast.LENGTH_SHORT).show()
            if (currentIdx < codePoints.lastIndex) { currentIdx++; updateChar() }
        }
        btnZip.setOnClickListener {
            val zip = DataExporter.exportZip(this, uidInput.text.toString())
            Toast.makeText(this, "ZIP已生成: ${zip.absolutePath}，请上传百度网盘回帖", Toast.LENGTH_LONG).show()
        }

        setContentView(root)
    }
}
