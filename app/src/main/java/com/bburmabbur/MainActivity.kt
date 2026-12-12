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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MainActivity : AppCompatActivity() {

    companion object {
        const val APP_VERSION = "1.0.2"
        const val MIN_CHARS_FOR_EXPORT = 5
    }

    private val codePoints: List<Int> = (0xA000..0xA48C).toList() // 1165
    private var currentIdx = 0

    private lateinit var titleText: TextView
    private lateinit var folderStatusText: TextView
    private lateinit var canvasView: YiCanvasView
    private lateinit var idInput: EditText
    private lateinit var nameInput: EditText

    private var lastSavedTreeUri: Uri? = null
    private var pendingExportAll: Boolean = false

    // drawings: hex -> list of stroke JSON arrays
    private val drawings = mutableMapOf<String, MutableList<JSONArray>>()
    private val imgIndices = mutableMapOf<String, Int>()

    private val prefs by lazy { getSharedPreferences("bburmabbur_prefs", MODE_PRIVATE) }
    private val progressFile by lazy { File(filesDir, "progress_v102.json") }

    private val pickSaveDirLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri == null) {
            Toast.makeText(this, "已取消选择保存位置", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        lastSavedTreeUri = uri
        prefs.edit().putString("last_tree_uri", uri.toString()).apply()
        folderStatusText.text = "最近保存位置: ${uri.lastPathSegment ?: uri}"

        if (pendingExportAll) {
            pendingExportAll = false
            doExportAllImages(uri)
        } else {
            // single current image export
            exportCurrentImageToTree(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 16)
            setBackgroundColor(Color.parseColor("#F5F5F5"))
        }

        titleText = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.BLACK)
        }
        root.addView(titleText)

        folderStatusText = TextView(this).apply {
            text = "提示: 上下滑换字 · 左右滑换本字不同图 · 至少5字可导出ZIP"
            textSize = 11f
            setTextColor(Color.DKGRAY)
        }
        root.addView(folderStatusText)

        val navRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnPrev = Button(this).apply { text = "上一字"; textSize = 12f }
        val btnSearch = Button(this).apply { text = "搜索"; textSize = 12f }
        val btnNext = Button(this).apply { text = "下一字"; textSize = 12f }
        val btnBrush = Button(this).apply { text = "笔刷:钢笔"; textSize = 12f }
        navRow.addView(btnPrev, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        navRow.addView(btnSearch, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        navRow.addView(btnNext, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        navRow.addView(btnBrush, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
        root.addView(navRow)

        canvasView = YiCanvasView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(canvasView)

        val profileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        idInput = EditText(this).apply {
            hint = "贴吧/社交ID"
            textSize = 13f
            setText(prefs.getString("default_social_id", ""))
        }
        nameInput = EditText(this).apply {
            hint = "贴吧/社交名称"
            textSize = 13f
            setText(prefs.getString("default_social_name", ""))
        }
        val btnSetDefault = Button(this).apply { text = "默认"; textSize = 11f }
        profileRow.addView(idInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        profileRow.addView(nameInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        profileRow.addView(btnSetDefault)
        root.addView(profileRow)

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnUndo = Button(this).apply { text = "撤销"; textSize = 12f }
        val btnClear = Button(this).apply { text = "清空图"; textSize = 12f }
        val btnNewImg = Button(this).apply { text = "＋新图"; textSize = 12f }
        val btnSaveProg = Button(this).apply { text = "存进度"; textSize = 12f }
        actionRow.addView(btnUndo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionRow.addView(btnClear, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionRow.addView(btnNewImg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionRow.addView(btnSaveProg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(actionRow)

        val fileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnExportImgs = Button(this).apply { text = "导出图片"; textSize = 11f }
        val btnOpenFolder = Button(this).apply { text = "打开位置"; textSize = 11f }
        val btnZip = Button(this).apply { text = "ZIP分享"; textSize = 11f }
        val btnRecog = Button(this).apply { text = "识别测试"; textSize = 11f }
        fileRow.addView(btnExportImgs, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fileRow.addView(btnOpenFolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fileRow.addView(btnZip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fileRow.addView(btnRecog, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(fileRow)

        val brushes = listOf(
            "pen" to "钢笔", "brush" to "毛笔", "marker" to "马克笔",
            "ballpoint" to "圆珠笔", "pencil" to "铅笔", "highlighter" to "荧光笔", "eraser" to "橡皮"
        )
        var brushIdx = 0

        // --- listeners ---
        canvasView.swipeListener = object : YiCanvasView.SwipeListener {
            override fun onSwipe(direction: String) {
                when (direction) {
                    "up" -> changeChar(-1)
                    "down" -> changeChar(1)
                    "left" -> changeImage(-1)
                    "right" -> changeImage(1)
                }
            }
        }

        btnPrev.setOnClickListener { changeChar(-1) }
        btnNext.setOnClickListener { changeChar(1) }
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
        btnClear.setOnClickListener {
            canvasView.clearCanvas()
            commitCurrentCanvas()
        }
        btnNewImg.setOnClickListener { addNewImageForChar() }
        btnSaveProg.setOnClickListener {
            saveProgress()
            Toast.makeText(this, "进度已保存", Toast.LENGTH_SHORT).show()
        }

        btnExportImgs.setOnClickListener {
            if (!validateSocialInfo()) return@setOnClickListener
            pendingExportAll = true
            Toast.makeText(this, "请选择导出文件夹", Toast.LENGTH_SHORT).show()
            pickSaveDirLauncher.launch(null)
        }
        btnOpenFolder.setOnClickListener { openSavedLocation() }
        btnZip.setOnClickListener { shareZipToBaiduPan() }
        btnRecog.setOnClickListener { testRecognition() }

        // restore
        prefs.getString("last_tree_uri", null)?.let {
            try {
                lastSavedTreeUri = Uri.parse(it)
                folderStatusText.text = "最近保存位置: ${lastSavedTreeUri?.lastPathSegment ?: it}"
            } catch (_: Exception) {}
        }
        loadProgress()
        updateCharDisplay()
        loadCurrentImage()
        setContentView(root)
    }

    override fun onPause() {
        super.onPause()
        saveProgress()
    }

    // ---------- progress ----------
    private fun currentHex(): String = String.format("%04X", codePoints[currentIdx])

    private fun commitCurrentCanvas() {
        val hex = currentHex()
        val list = drawings.getOrPut(hex) { mutableListOf() }
        val idx = imgIndices.getOrDefault(hex, 0)
        val data = canvasView.strokesToJson()
        while (list.size <= idx) list.add(JSONArray())
        list[idx] = data
    }

    private fun loadCurrentImage() {
        val hex = currentHex()
        val list = drawings[hex]
        val idx = imgIndices.getOrDefault(hex, 0)
        val ch = String(Character.toChars(codePoints[currentIdx]))
        canvasView.setCharacter(ch, keepStrokes = true)
        if (list != null && idx in list.indices) {
            canvasView.loadStrokesFromJson(list[idx])
        } else {
            canvasView.clearCanvas()
            drawings.getOrPut(hex) { mutableListOf(JSONArray()) }
            imgIndices[hex] = 0
        }
    }

    private fun saveProgress() {
        commitCurrentCanvas()
        try {
            val root = JSONObject()
            root.put("version", APP_VERSION)
            root.put("currentIdx", currentIdx)
            val dObj = JSONObject()
            for ((hex, list) in drawings) {
                val arr = JSONArray()
                for (img in list) arr.put(img)
                dObj.put(hex, arr)
            }
            root.put("drawings", dObj)
            val iObj = JSONObject()
            for ((k, v) in imgIndices) iObj.put(k, v)
            root.put("imgIndices", iObj)
            progressFile.writeText(root.toString())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun loadProgress() {
        if (!progressFile.exists()) return
        try {
            val root = JSONObject(progressFile.readText())
            currentIdx = root.optInt("currentIdx", 0).coerceIn(0, codePoints.lastIndex)
            val dObj = root.optJSONObject("drawings") ?: JSONObject()
            drawings.clear()
            val keys = dObj.keys()
            while (keys.hasNext()) {
                val hex = keys.next()
                val arr = dObj.getJSONArray(hex)
                val list = mutableListOf<JSONArray>()
                for (i in 0 until arr.length()) list.add(arr.getJSONArray(i))
                drawings[hex] = list
            }
            val iObj = root.optJSONObject("imgIndices") ?: JSONObject()
            imgIndices.clear()
            val ikeys = iObj.keys()
            while (ikeys.hasNext()) {
                val k = ikeys.next()
                imgIndices[k] = iObj.getInt(k)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun countUniqueChars(): Int =
        drawings.count { (_, list) -> list.any { it.length() > 0 } }

    private fun countTotalImages(): Int =
        drawings.values.sumOf { list -> list.count { it.length() > 0 } }

    // ---------- navigation ----------
    private fun changeChar(delta: Int) {
        commitCurrentCanvas()
        val newIdx = currentIdx + delta
        if (newIdx in codePoints.indices) {
            currentIdx = newIdx
            loadCurrentImage()
            updateCharDisplay()
            saveProgress()
        }
    }

    private fun changeImage(delta: Int) {
        commitCurrentCanvas()
        val hex = currentHex()
        val list = drawings.getOrPut(hex) { mutableListOf(JSONArray()) }
        if (list.isEmpty()) list.add(JSONArray())
        val cur = imgIndices.getOrDefault(hex, 0)
        val newIdx = (cur + delta).coerceIn(0, list.lastIndex)
        imgIndices[hex] = newIdx
        loadCurrentImage()
        updateCharDisplay()
    }

    private fun addNewImageForChar() {
        commitCurrentCanvas()
        val hex = currentHex()
        val list = drawings.getOrPut(hex) { mutableListOf() }
        list.add(JSONArray())
        imgIndices[hex] = list.lastIndex
        canvasView.clearCanvas()
        updateCharDisplay()
    }

    private fun updateCharDisplay() {
        val cp = codePoints[currentIdx]
        val ch = String(Character.toChars(cp))
        val hex = currentHex()
        val list = drawings[hex] ?: emptyList()
        val idx = imgIndices.getOrDefault(hex, 0)
        val nImgs = maxOf(1, list.size)
        val uniq = countUniqueChars()
        val totalImg = countTotalImages()
        titleText.text =
            "v$APP_VERSION (${currentIdx + 1}/1165) $ch [U+$hex] 图${idx + 1}/$nImgs · 已采${uniq}字/${totalImg}图"
    }

    // ---------- search ----------
    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "彝文 / Unicode(A071) / 序号1~1165"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this)
            .setTitle("搜索跳转")
            .setView(input)
            .setPositiveButton("跳转") { _, _ ->
                val q = input.text.toString().trim()
                if (q.isEmpty()) return@setPositiveButton
                val upper = q.uppercase()
                val found = when {
                    q.toIntOrNull() != null -> {
                        val n = q.toInt()
                        if (n in 1..codePoints.size) n - 1 else -1
                    }
                    upper.matches(Regex("[0-9A-F]{4}")) -> {
                        val cp = upper.toInt(16)
                        codePoints.indexOf(cp)
                    }
                    else -> {
                        codePoints.indexOfFirst { String(Character.toChars(it)) == q }
                    }
                }
                if (found >= 0) {
                    commitCurrentCanvas()
                    currentIdx = found
                    loadCurrentImage()
                    updateCharDisplay()
                } else {
                    Toast.makeText(this, "未找到匹配", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- validate / export ----------
    private fun validateSocialInfo(): Boolean {
        val sid = idInput.text.toString().trim()
        val sname = nameInput.text.toString().trim()
        if (sid.isEmpty() && sname.isEmpty()) {
            Toast.makeText(this, "贴吧ID与名称至少填写一个！", Toast.LENGTH_LONG).show()
            return false
        }
        return true
    }

    private fun exportCurrentImageToTree(uri: Uri) {
        commitCurrentCanvas()
        if (!canvasView.hasContent()) {
            Toast.makeText(this, "当前图为空", Toast.LENGTH_SHORT).show()
            return
        }
        val sid = idInput.text.toString().trim()
        val sname = nameInput.text.toString().trim()
        val cp = codePoints[currentIdx]
        val hex = currentHex()
        val idx = imgIndices.getOrDefault(hex, 0)
        val baseName = DataExporter.buildBaseFileName(cp, sid, sname, idx)
        val png = DataExporter.renderPngBytes(canvasView)
        val svg = DataExporter.renderSvgString(canvasView, cp, sid, sname, idx)
        val ok = DataExporter.saveToUserChosenTree(this, uri, baseName, png, svg)
        if (ok) {
            Toast.makeText(this, "已保存 $baseName", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "保存失败", Toast.LENGTH_LONG).show()
        }
    }

    private fun doExportAllImages(uri: Uri) {
        commitCurrentCanvas()
        val sid = idInput.text.toString().trim()
        val sname = nameInput.text.toString().trim()
        var count = 0
        for ((hex, list) in drawings) {
            val cp = hex.toInt(16)
            for ((i, arr) in list.withIndex()) {
                if (arr.length() == 0) continue
                canvasView.loadStrokesFromJson(arr)
                val baseName = DataExporter.buildBaseFileName(cp, sid, sname, i)
                val png = DataExporter.renderPngBytes(canvasView)
                val svg = DataExporter.renderSvgString(canvasView, cp, sid, sname, i)
                if (DataExporter.saveToUserChosenTree(this, uri, baseName, png, svg)) count++
            }
        }
        loadCurrentImage()
        Toast.makeText(this, "已导出 $count 组 PNG+SVG", Toast.LENGTH_LONG).show()
    }

    private fun openSavedLocation() {
        val uri = lastSavedTreeUri
        if (uri == null) {
            // open app internal samples
            val dir = File(getExternalFilesDir(null), "YiSamples")
            if (!dir.exists()) dir.mkdirs()
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(dir.absolutePath), "resource/folder")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "内部目录: ${dir.absolutePath}", Toast.LENGTH_LONG).show()
            }
            return
        }
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "无法打开，请手动到文件管理器查看", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareZipToBaiduPan() {
        if (!validateSocialInfo()) return
        val uniq = countUniqueChars()
        if (uniq < MIN_CHARS_FOR_EXPORT) {
            AlertDialog.Builder(this)
                .setTitle("字数不足")
                .setMessage("当前仅完成 $uniq 个不同彝文字。\n至少需要 $MIN_CHARS_FOR_EXPORT 个字才能导出 ZIP。\n请继续绘画！")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        commitCurrentCanvas()
        // dump all to internal cache first
        val sid = idInput.text.toString().trim()
        val sname = nameInput.text.toString().trim()
        val sampleDir = File(getExternalFilesDir(null), "YiSamples").apply { mkdirs() }
        for ((hex, list) in drawings) {
            val cp = hex.toInt(16)
            for ((i, arr) in list.withIndex()) {
                if (arr.length() == 0) continue
                canvasView.loadStrokesFromJson(arr)
                val baseName = DataExporter.buildBaseFileName(cp, sid, sname, i)
                val png = DataExporter.renderPngBytes(canvasView)
                val svg = DataExporter.renderSvgString(canvasView, cp, sid, sname, i)
                File(sampleDir, "$baseName.png").writeBytes(png)
                File(sampleDir, "$baseName.svg").writeText(svg)
            }
        }
        loadCurrentImage()

        val (zipFile, pairCount) = DataExporter.buildZipFromTreeOrCache(
            this, lastSavedTreeUri, sid, sname, APP_VERSION
        )
        if (pairCount == 0) {
            Toast.makeText(this, "没有可打包的样本", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "com.bburmabbur.fileprovider", zipFile)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "凉山彝文手写数据 v$APP_VERSION")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // try Baidu Netdisk first
            setPackage("com.baidu.netdisk")
        }
        try {
            startActivity(share)
        } catch (_: Exception) {
            share.setPackage(null)
            startActivity(Intent.createChooser(share, "分享 ZIP 到百度网盘或其他应用"))
        }
        Toast.makeText(this, "已打包 $pairCount 组样本", Toast.LENGTH_SHORT).show()
    }

    private fun testRecognition() {
        commitCurrentCanvas()
        val hex = currentHex()
        val list = drawings[hex] ?: emptyList()
        val current = canvasView.strokes
        if (current.isEmpty()) {
            Toast.makeText(this, "请先书写再测试", Toast.LENGTH_SHORT).show()
            return
        }
        val samples = list.mapNotNull { arr ->
            if (arr.length() == 0) null
            else (0 until arr.length()).map { YiStroke.fromJson(arr.getJSONObject(it)) }
        }
        if (samples.isEmpty()) {
            Toast.makeText(this, "本字还没有保存样本，请先积累几张图", Toast.LENGTH_LONG).show()
            return
        }
        val scores = samples.mapIndexed { i, s -> i to DataExporter.strokesSimilarity(current, s) }
            .sortedByDescending { it.second }
        val (bestIdx, bestScore) = scores.first()
        val highCount = scores.count { it.second > 0.75f }
        val msg = buildString {
            append("最高相似度：${"%.1f".format(bestScore * 100)}%（第 ${bestIdx + 1} 张）\n")
            when {
                bestScore < 0.45f -> append("\n⚠️ 相似度偏低，建议多画几张本字样本。")
                highCount >= 3 -> append("\nℹ️ 有 $highCount 张相似度都较高，可适当减少重复。")
                else -> append("\n✓ 匹配正常，可继续积累其他字。")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("手写识别测试")
            .setMessage(msg)
            .setPositiveButton("好的", null)
            .show()
    }
}
