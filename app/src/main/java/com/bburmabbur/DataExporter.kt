package com.bburmabbur

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object DataExporter {

    private fun sanitize(text: String): String {
        return text.trim().replace(Regex("""[\\/:*?"<>|\s]+"""), "_").trim('_')
    }

    fun buildTag(socialId: String, socialName: String): String {
        val sid = sanitize(socialId)
        val sname = sanitize(socialName)
        return when {
            sid.isNotEmpty() && sname.isNotEmpty() -> "${sid}_${sname}"
            sid.isNotEmpty() -> sid
            sname.isNotEmpty() -> sname
            else -> "contributor"
        }
    }

    fun buildBaseFileName(codePoint: Int, socialId: String, socialName: String): String {
        val hex = String.format("%04X", codePoint)
        val ch = String(Character.toChars(codePoint))
        val tag = buildTag(socialId, socialName)
        val ts = System.currentTimeMillis()
        return "${hex}_${ch}_${tag}_${ts}"
    }

    fun renderPngBytes(canvasView: YiCanvasView): ByteArray {
        val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        c.scale(512f / canvasView.width.coerceAtLeast(1), 512f / canvasView.height.coerceAtLeast(1))
        for (s in canvasView.strokes) {
            canvasView.renderStroke(c, s)
        }
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        return bos.toByteArray()
    }

    fun renderSvgString(canvasView: YiCanvasView, codePoint: Int, socialId: String, socialName: String): String {
        val hex = String.format("%04X", codePoint)
        val ch = String(Character.toChars(codePoint))
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ${canvasView.width} ${canvasView.height}\" " +
                "width=\"512\" height=\"512\" data-char=\"$ch\" data-unicode=\"U+$hex\" " +
                "data-id=\"${socialId.trim()}\" data-name=\"${socialName.trim()}\">\n"
        )
        canvasView.strokes.forEachIndexed { idx, s ->
            if (s.brushType != "eraser" && s.points.isNotEmpty()) {
                val d = s.points.mapIndexed { i, pt ->
                    "${if (i == 0) "M" else "L"} %.2f %.2f".format(pt.x, pt.y)
                }.joinToString(" ")
                val hexColor = String.format("#%06X", 0xFFFFFF and s.color)
                val pressures = s.points.joinToString(",") { "%.2f".format(it.pressure) }
                sb.append(
                    "  <path id=\"stroke_$idx\" d=\"$d\" fill=\"none\" stroke=\"$hexColor\" " +
                        "stroke-width=\"${s.baseWidth}\" stroke-linecap=\"round\" " +
                        "data-brush=\"${s.brushType}\" data-pressures=\"$pressures\" />\n"
                )
            }
        }
        sb.append("</svg>")
        return sb.toString()
    }

    fun saveToUserChosenTree(
        context: Context,
        treeUri: Uri,
        baseName: String,
        pngBytes: ByteArray,
        svgContent: String
    ): Boolean {
        val pickedDir = DocumentFile.fromTreeUri(context, treeUri) ?: return false

        val pngDoc = pickedDir.createFile("image/png", "$baseName.png") ?: return false
        context.contentResolver.openOutputStream(pngDoc.uri)?.use { it.write(pngBytes) } ?: return false

        val svgDoc = pickedDir.createFile("image/svg+xml", "$baseName.svg") ?: return false
        context.contentResolver.openOutputStream(svgDoc.uri)?.use { it.write(svgContent.toByteArray(Charsets.UTF_8)) }
            ?: return false

        val internalDir = File(context.getExternalFilesDir(null), "YiSamples").apply { mkdirs() }
        File(internalDir, "$baseName.png").writeBytes(pngBytes)
        File(internalDir, "$baseName.svg").writeText(svgContent, Charsets.UTF_8)
        return true
    }

    fun buildZipFromTreeOrCache(
        context: Context,
        treeUri: Uri?,
        socialId: String,
        socialName: String
    ): Pair<File, Int> {
        val tag = buildTag(socialId, socialName)
        val zipFile = File(context.cacheDir, "LiangshanYi_v1.0.1_${tag}.zip")
        var pairCount = 0

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            var addedFiles = 0
            if (treeUri != null) {
                val docDir = DocumentFile.fromTreeUri(context, treeUri)
                val children = docDir?.listFiles()?.filter {
                    val n = it.name ?: ""
                    n.endsWith(".png", true) || n.endsWith(".svg", true)
                } ?: emptyList()

                for (doc in children) {
                    val fname = doc.name ?: continue
                    context.contentResolver.openInputStream(doc.uri)?.use { ins ->
                        zos.putNextEntry(ZipEntry("samples/$fname"))
                        ins.copyTo(zos)
                        zos.closeEntry()
                        addedFiles++
                    }
                }
            }

            if (addedFiles == 0) {
                val sampleDir = File(context.getExternalFilesDir(null), "YiSamples").apply { mkdirs() }
                val files = sampleDir.listFiles { f -> f.extension == "svg" || f.extension == "png" } ?: emptyArray()
                for (f in files) {
                    zos.putNextEntry(ZipEntry("samples/${f.name}"))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                    addedFiles++
                }
            }

            pairCount = addedFiles / 2
            val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val info = """
                凉山彝文手写数据集众包贡献清单 (Android v1.0.1)
                社交平台ID: ${socialId.trim().ifEmpty { "未填写" }}
                社交平台名称/昵称: ${socialName.trim().ifEmpty { "未填写" }}
                采集设备: Android (${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE})
                导出时间: $nowStr
                有效样本数(组): $pairCount
                请将此 ZIP 压缩包上传至百度网盘 App，并将分享链接回复至百度贴吧原帖中！
            """.trimIndent()
            zos.putNextEntry(ZipEntry("contributor_info.txt"))
            zos.write(info.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return zipFile to pairCount
    }
}
