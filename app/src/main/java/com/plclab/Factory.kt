package com.plclab

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

data class Part(val id: Long, val kind: Int, val addr: String, val x: Float, val y: Float)

private val NAMES = listOf("محرك" to "Motor", "مروحة" to "Fan", "لمبة" to "Lamp", "سير" to "Belt", "حساس/زر" to "Sensor")

@Composable
fun Factory(plc: Plc, prefs: SharedPreferences, ar: Boolean, modifier: Modifier) {
    val parts = remember {
        mutableStateListOf<Part>().apply {
            runCatching {
                prefs.getString("f", "")!!.lines().filter { it.isNotBlank() }.forEach {
                    val v = it.split(",")
                    add(Part(v[0].toLong(), v[1].toInt(), v[2], v[3].toFloat(), v[4].toFloat()))
                }
            }
        }
    }
    fun save() = prefs.edit().putString("f", parts.joinToString("\n") { "${it.id},${it.kind},${it.addr},${it.x},${it.y}" }).apply()
    var phase by remember { mutableFloatStateOf(0f) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(Unit) { while (true) { phase = (phase + 12f) % 360f; delay(40) } }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                NAMES.forEachIndexed { k, n ->
                    TextButton({
                        parts.add(Part(System.currentTimeMillis(), k, if (k == 4) "I0" else "Q0", 20f, 20f))
                        save()
                    }) { Text("+ " + if (ar) n.first else n.second) }
                }
            }
            Box(Modifier.fillMaxSize().background(Color(0xFF111A24)).onSizeChanged { area = it }) {
                Canvas(Modifier.fillMaxSize()) {
                    val used = parts.map { it.addr }.distinct().sorted()
                    val top = size.height - 60.dp.toPx()
                    drawRect(Color(0xFF3B4A5A), Offset(0f, top), Size(size.width, 60.dp.toPx()))
                    val paint = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 14.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER }
                    drawContext.canvas.nativeCanvas.drawText("PLC LAB CPU", size.width / 2, size.height - 8.dp.toPx(), paint)
                    parts.forEach { p ->
                        val k = used.indexOf(p.addr)
                        val end = Offset(size.width * (k + .5f) / used.size, top + 14.dp.toPx())
                        val start = Offset(p.x + 8.dp.toPx(), p.y + 30.dp.toPx())
                        val mid = top - (k + 1) * 7.dp.toPx()
                        val color = if (plc[p.addr]) LIVE else if (p.addr.startsWith("I")) Color(0xFF60A5FA) else Color(0xFFF59E0B)
                        listOf(start, Offset(start.x, mid), Offset(end.x, mid), end).zipWithNext().forEach { (a, b) -> drawLine(color, a, b, 2.dp.toPx()) }
                        drawCircle(color, 6.dp.toPx(), end)
                        drawContext.canvas.nativeCanvas.drawText(p.addr, end.x, end.y + 22.dp.toPx(), paint)
                    }
                }
                parts.forEach { p ->
                    key(p.id) {
                        var open by remember { mutableStateOf(false) }
                        Column(
                            Modifier.offset { IntOffset(p.x.toInt(), p.y.toInt()) }.width(80.dp)
                                .pointerInput(p.id) {
                                    detectDragGestures(onDragEnd = { save() }) { change, d ->
                                        change.consume()
                                        val i = parts.indexOfFirst { it.id == p.id }
                                        if (i >= 0) parts[i] = parts[i].copy(
                                            x = (parts[i].x + d.x).coerceIn(0f, maxOf(0f, area.width - 80.dp.toPx())),
                                            y = (parts[i].y + d.y).coerceIn(0f, maxOf(0f, area.height - 170.dp.toPx())))
                                    }
                                }
                        ) {
                            val on = plc[p.addr]
                            Canvas(Modifier.size(80.dp, 60.dp).clickable { if (p.kind == 4) plc.bits[p.addr] = !plc[p.addr] }) {
                                val c = center
                                val r = size.height * .42f
                                val body = Brush.radialGradient(listOf(Color(0xFFDDE6EE), Color(0xFF47525F)), c, r * 1.5f)
                                val turn = if (on) phase else 0f
                                when (p.kind) {
                                    0 -> { drawRect(body, Offset(c.x - r * 1.4f, c.y - r), Size(r * 2.4f, r * 2))
                                        rotate(turn) { drawCircle(Color.Black, r * .5f); drawLine(LIVE, c, c + Offset(r * .5f, 0f), 6f) } }
                                    1 -> { drawCircle(body, r); rotate(turn) { repeat(3) { n -> rotate(n * 120f) {
                                        drawOval(Color(0xFF1D4ED8), Offset(c.x, c.y - r * .22f), Size(r * .9f, r * .44f)) } } } }
                                    2 -> drawCircle(if (on) when (p.addr) { "Q2" -> Color.Red; "Q0" -> Color.Green; else -> Color.Yellow } else Color(0xFF555555), r)
                                    3 -> { drawRect(Color(0xFF374151), Offset(0f, c.y), Size(size.width, r * .5f))
                                        val x = if (on) phase / 360f * size.width * .75f else 0f
                                        drawRect(Color(0xFFB7791F), Offset(x, c.y - r), Size(r, r)) }
                                    else -> { drawCircle(body, r); drawCircle(if (on) LIVE else Color.Red, r * .55f) }
                                }
                            }
                            Box {
                                TextButton({ open = true }) { Text(p.addr) }
                                DropdownMenu(open, { open = false }) {
                                    (ADDR + "✕").forEach { a ->
                                        DropdownMenuItem({ Text(a) }, {
                                            open = false
                                            val i = parts.indexOfFirst { it.id == p.id }
                                            if (a == "✕") parts.removeAt(i) else parts[i] = parts[i].copy(addr = a)
                                            save()
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
