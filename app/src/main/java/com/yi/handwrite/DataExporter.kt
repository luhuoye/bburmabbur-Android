package com.yi.handwrite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object DataExporter {

    fun saveDualFormat(context: Context, canvasView: YiCanvasView, codePoint: Int, userId: String) {
        val dir = File(context.getExternalFilesDir(null), "YiSamples").apply { mkdirs() }
        val hex = String.format("%04X", codePoint)
        val ch = String(Character.toChars(codePoint))
        val safeUid = userId.replace(Regex("[^a-zA-Z0-9_-]"), "").ifEmpty { "android_user" }
        val ts = System.currentTimeMillis()
        val baseName = "${hex}_${ch}_${safeUid}_${ts}"

        val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        c.scale(512f / canvasView.width.coerceAtLeast(1), 512f / canvasView.height.coerceAtLeast(1))
        for (s in canvasView.strokes) {
            canvasView.renderStroke(c, s)
        }
        FileOutputStream(File(dir, "$baseName.png")).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${canvasView.width} ${canvasView.height}" width="512" height="512" data-char="$ch" data-unicode="U+$hex" data-user="$safeUid">""").append("\n")
        canvasView.strokes.forEachIndexed { idx, s ->
            if (s.brushType != "eraser" && s.points.isNotEmpty()) {
                val d = s.points.mapIndexed { i, pt ->
                    "${if (i == 0) "M" else "L"} %.2f %.2f".format(pt.x, pt.y)
                }.joinToString(" ")
                val hexColor = String.format("#%06X", 0xFFFFFF and s.color)
                val pressures = s.points.joinToString(",") { "%.2f".format(it.pressure) }
                sb.append("""  <path id="stroke_$idx" d="$d" fill="none" stroke="$hexColor" stroke-width="${s.baseWidth}" stroke-linecap="round" data-brush="${s.brushType}" data-pressures="$pressures" />""").append("\n")
            }
        }
        sb.append("</svg>")
        File(dir, "$baseName.svg").writeText(sb.toString(), Charsets.UTF_8)
    }

    fun exportZip(context: Context, userId: String): File {
        val sampleDir = File(context.getExternalFilesDir(null), "YiSamples").apply { mkdirs() }
        val files = sampleDir.listFiles { f -> f.extension == "svg" || f.extension == "png" } ?: emptyArray()
        val zipFile = File(context.getExternalFilesDir(null), "LiangshanYi_Android_${userId.ifEmpty { "user" }}.zip")

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            val info = """
                凉山彝文手写数据集众包贡献清单
                贡献者ID: $userId
                采集设备: Android (${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE})
                有效样本数(组): ${files.size / 2}
                请将此 ZIP 文件上传至百度网盘 App，并将分享链接回复至百度贴吧原帖中！
            """.trimIndent()
            zos.putNextEntry(ZipEntry("contributor_info.txt"))
            zos.write(info.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            for (file in files) {
                zos.putNextEntry(ZipEntry("samples/${file.name}"))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        return zipFile
    }
}
