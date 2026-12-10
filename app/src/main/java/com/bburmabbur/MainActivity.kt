package com.bburmabbur

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputType
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : AppCompatActivity() {

    private val codePoints: List<Int> = (0xA000..0xA48C).toList() // 1165 个凉山规范彝文
    private var currentIdx = 0

    private lateinit var titleText: TextView
    private lateinit var folderStatusText: TextView
    private lateinit var canvasView: YiCanvasView
    private lateinit var idInput: EditText
    private lateinit var nameInput: EditText

    private var lastSavedTreeUri: Uri? = null
    private var pendingAdvanceNext: Boolean = false

    private val prefs by lazy { getSharedPreferences("bburmabbur_prefs", MODE_PRIVATE) }

    private val pickSaveDirLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri == null) {
            Toast.makeText(this, "已取消选择保存位置，文件未保存", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
        }

        val sid = idInput.text.toString().trim()
        val sname = nameInput.text.toString().trim()
        val cp = codePoints[currentIdx]
        val baseName = DataExporter.buildBaseFileName(cp, sid, sname)
        val pngBytes = DataExporter.renderPngBytes(canvasView)
        val svgContent = DataExporter.renderSvgString(canvasView, cp, sid, sname)

        val ok = DataExporter.saveToUserChosenTree(this, uri, baseName, pngBytes, svgContent)
        if (ok) {
            lastSavedTreeUri = uri
            folderStatusText.text = "最近保存位置: ${uri.lastPathSegment ?: uri}"
            Toast.makeText(this, "已保存 $baseName (.svg + .png)", Toast.LENGTH_SHORT).show()
            if (pendingAdvanceNext) {
                if (currentIdx < codePoints.lastIndex) {
                    currentIdx++
                }
                updateCharDisplay()
            } else {
                canvasView.clearCanvas()
                updateCharDisplay()
            }
        } else {
            Toast.makeText(this, "保存失败，请重新选择可写文件夹", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.parseColor("#F5F5F5"))
        }

        titleText = TextView(this).apply {
            textSize = 17f
            setTextColor(Color.BLACK)
        }
        root.addView(titleText)

        folderStatusText = TextView(this).apply {
            text = "保存位置: 每次保存时由您亲自选择文件夹"
            textSize = 12f
            setTextColor(Color.DKGRAY)
        }
        root.addView(folderStatusText)

        val navRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnPrev = Button(this).apply { text = "上一字" }
        val btnSearch = Button(this).apply { text = "搜索" }
        val btnNext = Button(this).apply { text = "下一字" }
        val btnBrush = Button(this).apply { text = "笔刷:钢笔" }
        navRow.addView(btnPrev, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        navRow.addView(btnSearch, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        navRow.addView(btnNext, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        navRow.addView(btnBrush, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f))
        root.addView(navRow)

        canvasView = YiCanvasView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(canvasView)

        val profileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        idInput = EditText(this).apply {
            hint = "贴吧/社交ID"
            textSize = 14f
            setText(prefs.getString("default_social_id", ""))
        }
        nameInput = EditText(this).apply {
            hint = "贴吧/社交名称"
            textSize = 14f
            setText(prefs.getString("default_social_name", ""))
        }
        val btnSetDefault = Button(this).apply {
            text = "设为默认"
            textSize = 12f
        }
        profileRow.addView(idInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        profileRow.addView(nameInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        profileRow.addView(btnSetDefault)
        root.addView(profileRow)

        val saveRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnUndo = Button(this).apply { text = "撤销" }
        val btnClear = Button(this).apply { text = "清空" }
        val btnSaveMore = Button(this).apply { text = "保存(同字再写)" }
        val btnSaveNext = Button(this).apply { text = "保存并下一字" }
        saveRow.addView(btnUndo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f))
        saveRow.addView(btnClear, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f))
        saveRow.addView(btnSaveMore, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f))
        saveRow.addView(btnSaveNext, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f))
        root.addView(saveRow)

        val fileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnOpenFolder = Button(this).apply { text = "打开文件所在" }
        val btnShareBaidu = Button(this).apply { text = "打包ZIP并分享到百度网盘" }
        fileRow.addView(btnOpenFolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fileRow.addView(btnShareBaidu, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
        root.addView(fileRow)

        val brushes = listOf(
            "pen" to "钢笔",
            "brush" to "毛笔",
            "marker" to "马克笔",
            "ballpoint" to "圆珠笔",
            "pencil" to "铅笔",
            "highlighter" to "荧光笔",
            "eraser" to "橡皮"
        )
        var brushIdx = 0

        btnPrev.setOnClickListener {
            if (currentIdx > 0) {
                currentIdx--
                updateCharDisplay()
            }
        }
        btnNext.setOnClickListener {
            if (currentIdx < codePoints.lastIndex) {
                currentIdx++
                updateCharDisplay()
            }
        }
        btnSearch.setOnClickListener { showSearchDialog() }

        btnBrush.setOnClickListener {
            brushIdx = (brushIdx + 1) % brushes.size
            canvasView.brushType = brushes[brushIdx].first
            btnBrush.text = "笔刷:${brushes[brushIdx].second}"
        }

        btnSetDefault.setOnClickListener {
            val sid = idInput.text.toString().trim()
            val sname = nameInput.text.toString().trim()
            if (sid.isEmpty() && sname.isEmpty()) {
                Toast.makeText(this, "贴吧/社交媒体ID与名称至少填写一个！", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.edit()
                .putString("default_social_id", sid)
                .putString("default_social_name", sname)
                .apply()
            Toast.makeText(this, "已设为默认ID/名称", Toast.LENGTH_SHORT).show()
        }

        btnUndo.setOnClickListener { canvasView.undo() }
        btnClear.setOnClickListener { canvasView.clearCanvas() }

        btnSaveMore.setOnClickListener { triggerSaveWithFolderPicker(advanceNext = false) }
        btnSaveNext.setOnClickListener { triggerSaveWithFolderPicker(advanceNext = true) }

        btnOpenFolder.setOnClickListener { openSavedLocation() }
        btnShareBaidu.setOnClickListener { shareZipToBaiduPan() }

        updateCharDisplay()
        setContentView(root)
    }

    private fun countSavedForCurrentChar(): Int {
        val hex = String.format("%04X", codePoints[currentIdx])
        val dir = File(getExternalFilesDir(null), "YiSamples")
        if (!dir.exists()) return 0
        return dir.listFiles { f -> f.name.startsWith("${hex}_") && f.extension == "png" }?.size ?: 0
    }

    private fun updateCharDisplay() {
        val cp = codePoints[currentIdx]
        val ch = String(Character.toChars(cp))
        val savedCount = countSavedForCurrentChar()
        titleText.text = "凉山彝文采集 v1.0.1 (${currentIdx + 1}/1165) · $ch [U+${String.format("%04X", cp)}] · 本字已存${savedCount}张"
        canvasView.targetChar = ch
    }

    private fun validateSocialInfo(): Boolean {
        val sid = idInput.text.toString().trim()
        val sname = nameInput.text.toString().trim()
        if (sid.isEmpty() && sname.isEmpty()) {
            Toast.makeText(this, "贴吧ID与名称（或其他社交媒体ID或名称）至少填写一个！", Toast.LENGTH_LONG).show()
            return false
        }
        return true
    }

    private fun triggerSaveWithFolderPicker(advanceNext: Boolean) {
        if (canvasView.strokes.isEmpty()) {
            Toast.makeText(this, "请先在田字格内书写彝文字", Toast.LENGTH_SHORT).show()
            return
        }
        if (!validateSocialInfo()) return

        pendingAdvanceNext = advanceNext
        Toast.makeText(this, "请选择本次文件保存文件夹", Toast.LENGTH_SHORT).show()
        pickSaveDirLauncher.launch(lastSavedTreeUri)
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "输入彝文字(如 ꁱ)、Unicode(如 A071) 或序号(1~1165)"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this)
            .setTitle("搜索凉山彝文 (共1165字)")
            .setView(input)
            .setPositiveButton("跳转") { _, _ ->
                val kw = input.text.toString().trim().uppercase()
                if (kw.isEmpty()) return@setPositiveButton

                val num = kw.toIntOrNull()
                if (num != null && num in 1..codePoints.size) {
                    currentIdx = num - 1
                    updateCharDisplay()
                    return@setPositiveButton
                }

                val cleanHex = kw.removePrefix("U+")
                val foundIdx = codePoints.indexOfFirst { cp ->
                    val ch = String(Character.toChars(cp))
                    val hex = String.format("%04X", cp)
                    ch == kw || hex.contains(cleanHex)
                }
                if (foundIdx >= 0) {
                    currentIdx = foundIdx
                    updateCharDisplay()
                } else {
                    Toast.makeText(this, "未找到匹配的凉山彝文", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun openSavedLocation() {
        val uri = lastSavedTreeUri
        if (uri != null) {
            try {
                val docId = DocumentsContract.getTreeDocumentId(uri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(uri, docId)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        try {
            val fallback = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            startActivity(fallback)
        } catch (e: Exception) {
            val localDir = File(getExternalFilesDir(null), "YiSamples")
            Toast.makeText(this, "文件目录: ${localDir.absolutePath}", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareZipToBaiduPan() {
        if (!validateSocialInfo()) return
        val sid = idInput.text.toString().trim()
        val sname = nameInput.text.toString().trim()

        val (zipFile, count) = DataExporter.buildZipFromTreeOrCache(this, lastSavedTreeUri, sid, sname)
        if (count == 0) {
            Toast.makeText(this, "暂无已保存的手写样本，请先书写并保存后再打包分享", Toast.LENGTH_LONG).show()
            return
        }

        val contentUri = FileProvider.getUriForFile(this, "com.bburmabbur.fileprovider", zipFile)
        val baseShareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, zipFile.name)
            putExtra(Intent.EXTRA_TEXT, "凉山彝文手写数据集 (${count}组 SVG+PNG)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val baiduIntent = Intent(baseShareIntent).apply {
            setPackage("com.baidu.netdisk")
        }
        val canOpenBaiduDirectly = baiduIntent.resolveActivity(packageManager) != null

        if (canOpenBaiduDirectly) {
            startActivity(baiduIntent)
        } else {
            val chooser = Intent.createChooser(baseShareIntent, "分享 ZIP 压缩包到百度网盘")
            startActivity(chooser)
        }
    }
}
