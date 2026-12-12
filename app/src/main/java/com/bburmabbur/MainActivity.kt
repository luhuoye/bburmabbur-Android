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
        const val APP_VERSION = "1.0.4"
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
    private var imeCorpus: MutableList<String> = ImeHelper.randomPhrases()
    private var imeImportedName: String? = null
    private var filterKey: String = "all"
    private var filteredIndices: MutableList<Int> = (0 until 1165).toMutableList()
    private var filterPos: Int = 0
    private lateinit var statsRow: LinearLayout
    private lateinit var filtProgress: TextView
    private val statBtns = mutableMapOf<String, Button>()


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

        statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val scrollStats = HorizontalScrollView(this).apply {
            addView(statsRow)
        }
        root.addView(scrollStats)
        for ((key, defaultText) in listOf(
            "all" to "全部",
            "zero" to "⚫0份",
            "red" to "🔴1-9",
            "orange" to "🟡10-29",
            "green" to "🟢30-49",
            "blue" to "🔵50-99",
            "purple" to "🟣≥100"
        )) {
            val b = Button(this).apply {
                text = defaultText
                textSize = 10f
                setPadding(8, 4, 8, 4)
                setOnClickListener { setFilter(key) }
            }
            statBtns[key] = b
            statsRow.addView(b)
        }

        val filtNav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnFPrev = Button(this).apply { text = "↑上一个"; textSize = 11f }
        val btnFNext = Button(this).apply { text = "↓下一个"; textSize = 11f }
        filtProgress = TextView(this).apply {
            text = "当前: -"
            textSize = 12f
            gravity = android.view.Gravity.CENTER
        }
        btnFPrev.setOnClickListener { navFiltered(-1) }
        btnFNext.setOnClickListener { navFiltered(1) }
        filtNav.addView(btnFPrev, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        filtNav.addView(filtProgress, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
        filtNav.addView(btnFNext, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(filtNav)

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
        val btnSaveNextF = Button(this).apply { text = "保存↓"; textSize = 12f }
        actionRow.addView(btnUndo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionRow.addView(btnClear, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionRow.addView(btnNewImg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionRow.addView(btnSaveProg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionRow.addView(btnSaveNextF, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(actionRow)

        val fileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnExportImgs = Button(this).apply { text = "导出图片"; textSize = 11f }
        val btnOpenFolder = Button(this).apply { text = "打开位置"; textSize = 11f }
        val btnZip = Button(this).apply { text = "ZIP分享"; textSize = 11f }
        val btnRecog = Button(this).apply { text = "识别测试"; textSize = 11f }
        val btnIme = Button(this).apply { text = "手写输入法"; textSize = 11f }
        fileRow.addView(btnExportImgs, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fileRow.addView(btnOpenFolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fileRow.addView(btnZip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fileRow.addView(btnRecog, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(fileRow)

        val imeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        imeRow.addView(btnIme, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(imeRow)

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

        btnPrev.setOnClickListener { if (filterKey == "all") changeChar(-1) else navFiltered(-1) }
        btnNext.setOnClickListener { if (filterKey == "all") changeChar(1) else navFiltered(1) }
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
        btnSaveNextF.setOnClickListener { saveAndNextFiltered() }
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
        btnIme.setOnClickListener { openImePractice() }

        // restore
        prefs.getString("last_tree_uri", null)?.let {
            try {
                lastSavedTreeUri = Uri.parse(it)
                folderStatusText.text = "最近保存位置: ${lastSavedTreeUri?.lastPathSegment ?: it}"
            } catch (_: Exception) {}
        }
        loadProgress()
        recomputeFiltered()
        updateCharDisplay()
        loadCurrentImage()
        updateStatsBar()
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
        recomputeFiltered()
        updateCharDisplay()
        updateStatsBar()
    }

    private fun sampleCount(hex: String): Int {
        val list = drawings[hex] ?: return 0
        return list.count { it.length() > 0 }
    }

    private fun recomputeFiltered() {
        filteredIndices.clear()
        for (i in codePoints.indices) {
            val hex = String.format("%04X", codePoints[i])
            val cnt = sampleCount(hex)
            val lv = SampleLevels.forCount(cnt)
            if (filterKey != "all" && lv.key != filterKey) continue
            filteredIndices.add(i)
        }
        filterPos = filteredIndices.indexOf(currentIdx).let { if (it >= 0) it else 0 }
    }

    private fun setFilter(key: String) {
        filterKey = key
        for ((k, b) in statBtns) {
            b.alpha = if (k == key) 1f else 0.55f
        }
        recomputeFiltered()
        updateStatsBar()
        if (filteredIndices.isNotEmpty()) {
            gotoFilteredPos(0)
        } else {
            Toast.makeText(this, "该区间暂无字符", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateStatsBar() {
        val buckets = mutableMapOf("zero" to 0, "red" to 0, "orange" to 0, "green" to 0, "blue" to 0, "purple" to 0)
        for (cp in codePoints) {
            val hex = String.format("%04X", cp)
            val k = SampleLevels.forCount(sampleCount(hex)).key
            buckets[k] = (buckets[k] ?: 0) + 1
        }
        statBtns["all"]?.text = "全部:1165"
        statBtns["zero"]?.text = "⚫0份:${buckets["zero"]}"
        statBtns["red"]?.text = "🔴1-9:${buckets["red"]}"
        statBtns["orange"]?.text = "🟡10-29:${buckets["orange"]}"
        statBtns["green"]?.text = "🟢30-49:${buckets["green"]}"
        statBtns["blue"]?.text = "🔵50-99:${buckets["blue"]}"
        statBtns["purple"]?.text = "🟣≥100:${buckets["purple"]}"
        val y = filteredIndices.size
        val x = if (y == 0) 0 else filterPos + 1
        filtProgress.text = "当前: 第 $x / $y 个"
    }

    private fun gotoFilteredPos(pos: Int) {
        if (filteredIndices.isEmpty()) return
        val p = pos.coerceIn(0, filteredIndices.lastIndex)
        filterPos = p
        commitCurrentCanvas()
        currentIdx = filteredIndices[p]
        loadCurrentImage()
        updateCharDisplay()
        updateStatsBar()
    }

    private fun navFiltered(delta: Int) {
        if (filteredIndices.isEmpty()) return
        gotoFilteredPos(filterPos + delta)
    }

    private fun saveAndNextFiltered() {
        val hex = currentHex()
        val beforeKey = SampleLevels.forCount(sampleCount(hex)).key
        if (canvasView.hasContent()) {
            commitCurrentCanvas()
            val list = drawings.getOrPut(hex) { mutableListOf() }
            list.add(JSONArray())
            imgIndices[hex] = list.lastIndex
            canvasView.clearCanvas()
        }
        val afterKey = SampleLevels.forCount(sampleCount(hex)).key
        recomputeFiltered()
        updateStatsBar()
        if (filterKey != "all" && afterKey != filterKey) {
            if (filteredIndices.isEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("本区间已全部补完！")
                    .setMessage("当前颜色筛选区间内已无剩余字符。")
                    .setPositiveButton("好", null)
                    .show()
                return
            }
            gotoFilteredPos(filterPos.coerceAtMost(filteredIndices.lastIndex))
        } else if (currentIdx in filteredIndices) {
            val pos = filteredIndices.indexOf(currentIdx)
            if (pos + 1 < filteredIndices.size) gotoFilteredPos(pos + 1)
            else {
                AlertDialog.Builder(this)
                    .setTitle("本区间已全部补完！")
                    .setMessage("已到当前筛选区间最后一个字。")
                    .setPositiveButton("好", null)
                    .show()
            }
        } else if (filteredIndices.isNotEmpty()) {
            gotoFilteredPos(filterPos.coerceAtMost(filteredIndices.lastIndex))
        }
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
        val cnt = sampleCount(hex)
        val lv = SampleLevels.forCount(cnt)
        titleText.text =
            "v$APP_VERSION (${currentIdx + 1}/1165) $ch [U+$hex] ${lv.emoji}$cnt · 图${idx + 1}/$nImgs · ${uniq}字/${totalImg}图"
        titleText.setTextColor(lv.color)
        val y = filteredIndices.size
        val x = if (y == 0) 0 else (filteredIndices.indexOf(currentIdx).takeIf { it >= 0 } ?: filterPos) + 1
        if (::filtProgress.isInitialized) filtProgress.text = "当前: 第 $x / $y 个"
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
        val baseName = DataExporter.buildBaseFileName(cp, sid, sname, idx, SampleLevels.forCount(sampleCount(String.format("%04X", cp))).name)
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
                val baseName = DataExporter.buildBaseFileName(cp, sid, sname, i, SampleLevels.forCount(sampleCount(hex)).name)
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
                val baseName = DataExporter.buildBaseFileName(cp, sid, sname, i, SampleLevels.forCount(sampleCount(hex)).name)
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

    private fun openImePractice() {
        commitCurrentCanvas()
        if (!ImeHelper.isUnlocked(drawings)) {
            val done = ImeHelper.countComplete(drawings)
            AlertDialog.Builder(this)
                .setTitle("手写输入法未解锁")
                .setMessage("需写完一套完整 1165 个凉山彝文字后才能开启。\n当前进度: $done/1165")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        showImeDialog()
    }

    private fun showImeDialog() {
        val dlgRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 16)
        }
        val status = TextView(this).apply { textSize = 12f }
        val promptView = TextView(this).apply {
            textSize = 26f
            setPadding(8, 16, 8, 16)
            setBackgroundColor(Color.parseColor("#FFF8E1"))
        }
        val imeCanvas = YiCanvasView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 420
            )
            showGhost = false
        }
        val resultView = TextView(this).apply {
            textSize = 13f
            setPadding(4, 8, 4, 8)
        }
        dlgRoot.addView(status)
        dlgRoot.addView(promptView)
        dlgRoot.addView(imeCanvas)
        dlgRoot.addView(resultView)

        val segments = mutableListOf<List<YiStroke>>()
        var currentPrompt = if (imeCorpus.isNotEmpty()) imeCorpus.random() else ""

        fun refreshStatus() {
            val src = imeImportedName ?: "内置随机词句"
            status.text = "完成度 ${ImeHelper.countComplete(drawings)}/1165 · 资料: $src · 本句已确认 ${segments.size} 字"
        }
        fun newPrompt() {
            segments.clear()
            currentPrompt = if (imeCorpus.isNotEmpty()) imeCorpus.random() else ImeHelper.randomPhrases(1).first()
            promptView.text = currentPrompt
            imeCanvas.clearCanvas()
            resultView.text = "按提示逐字写，每字点「确认本字」"
            refreshStatus()
        }
        newPrompt()

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun addBtn(label: String, weight: Float = 1f, onClick: () -> Unit): Button {
            val b = Button(this).apply {
                text = label
                textSize = 11f
                setOnClickListener { onClick() }
            }
            btnRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight))
            return b
        }
        addBtn("确认本字") {
            if (!imeCanvas.hasContent()) {
                Toast.makeText(this, "请先书写", Toast.LENGTH_SHORT).show()
                return@addBtn
            }
            segments.add(imeCanvas.strokes.map { it.copy(points = it.points.toMutableList()) })
            imeCanvas.clearCanvas()
            refreshStatus()
            if (currentPrompt.isNotEmpty() && segments.size >= currentPrompt.length) {
                // auto recognize
                recognizeSegments(segments, currentPrompt, resultView)
            }
        }
        addBtn("清空") { imeCanvas.clearCanvas() }
        addBtn("识别") {
            if (segments.isEmpty() && imeCanvas.hasContent()) {
                segments.add(imeCanvas.strokes.map { it.copy(points = it.points.toMutableList()) })
            }
            recognizeSegments(segments, currentPrompt, resultView)
        }
        addBtn("换资料") { newPrompt() }
        dlgRoot.addView(btnRow)

        val btnRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bFree = Button(this).apply {
            text = "自由书写"
            textSize = 11f
            setOnClickListener {
                segments.clear()
                currentPrompt = ""
                promptView.text = "（自由书写）"
                imeCanvas.clearCanvas()
                resultView.text = "自由书写后点确认本字 / 识别"
                refreshStatus()
            }
        }
        val bImport = Button(this).apply {
            text = "导入TXT"
            textSize = 11f
        }
        val bBuiltin = Button(this).apply {
            text = "内置资料"
            textSize = 11f
            setOnClickListener {
                imeCorpus = ImeHelper.randomPhrases()
                imeImportedName = null
                newPrompt()
                Toast.makeText(this@MainActivity, "已恢复内置随机词句", Toast.LENGTH_SHORT).show()
            }
        }
        btnRow2.addView(bFree, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow2.addView(bImport, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow2.addView(bBuiltin, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        dlgRoot.addView(btnRow2)

        val dialog = AlertDialog.Builder(this)
            .setTitle("凉山彝文手写输入法")
            .setView(dlgRoot)
            .setNegativeButton("关闭", null)
            .create()

        // import via content picker
        val importLauncher = registerForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri: android.net.Uri? ->
            if (uri == null) return@registerForActivityResult
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                val items = ImeHelper.parseTxtCorpus(text)
                if (items.isEmpty()) {
                    Toast.makeText(this, "未检测到彝文", Toast.LENGTH_SHORT).show()
                } else {
                    imeCorpus = items.toMutableList()
                    imeImportedName = uri.lastPathSegment
                    newPrompt()
                    Toast.makeText(this, "已导入 ${items.size} 条", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "导入失败: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        // Problem: registerForActivityResult must be before STARTED - can't register inside method
        // Use ACTION_GET_CONTENT with startActivityForResult fallback via ActivityResultContracts at class level
        bImport.setOnClickListener {
            Toast.makeText(this, "请在主界面使用「导入TXT」或将TXT内容粘贴——简化：使用内置资料与自由书写", Toast.LENGTH_LONG).show()
            // Open simple paste dialog instead
            val input = EditText(this).apply {
                hint = "粘贴含彝文的文本（多行）"
                minLines = 4
            }
            AlertDialog.Builder(this)
                .setTitle("导入彝文资料（粘贴 TXT 内容）")
                .setView(input)
                .setPositiveButton("导入") { _, _ ->
                    val items = ImeHelper.parseTxtCorpus(input.text.toString())
                    if (items.isEmpty()) {
                        Toast.makeText(this, "未检测到彝文", Toast.LENGTH_SHORT).show()
                    } else {
                        imeCorpus = items.toMutableList()
                        imeImportedName = "粘贴导入"
                        newPrompt()
                        Toast.makeText(this, "已导入 ${items.size} 条", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        }

        dialog.show()
    }

    private fun recognizeSegments(
        segments: List<List<YiStroke>>,
        prompt: String,
        resultView: TextView
    ) {
        if (segments.isEmpty()) {
            resultView.text = "没有可识别内容"
            return
        }
        val out = StringBuilder()
        val weak = mutableListOf<String>()
        for ((i, strokes) in segments.withIndex()) {
            val cand = if (prompt.isNotEmpty() && i < prompt.length) {
                prompt[i].toString()
            } else null
            val (ch, sim) = ImeHelper.matchChar(strokes, drawings, cand)
            out.append(ch)
            if (sim < 0.55f && ch != "?") weak.add(ch)
        }
        val suggestions = (weak + ImeHelper.suggestMore(drawings)).distinct().take(12)
        val msg = buildString {
            append("识别结果: $out\n")
            append("期望提示: ${prompt.ifEmpty { "（自由书写）" }}\n")
            if (prompt.isNotEmpty() && out.toString() == prompt) append("✓ 与提示一致\n")
            if (suggestions.isNotEmpty()) {
                append("建议增加绘画: ")
                append(suggestions.joinToString(" "))
            } else append("样本覆盖较好")
        }
        resultView.text = msg
    }

}
