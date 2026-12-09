package com.plclab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*

private val H = 64.dp
private fun wire(on: Boolean) = if (on) LIVE else Color(0xFF9AA8B6)

// kind: NO, NC, WIRE, OUT, SET, RST, TON, CTU
@Composable
private fun Symbol(kind: String, label: String, powerIn: Boolean, powerOut: Boolean, items: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.size(76.dp, H).clickable(enabled = items.isNotEmpty()) { open = true }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val y = size.height / 2; val a = w * .36f; val b = w * .64f; val q = 13.dp.toPx(); val s = 2.dp.toPx()
            val box = kind == "TON" || kind == "CTU"
            if (kind == "WIRE") drawLine(wire(powerIn), Offset(0f, y), Offset(w, y), s)
            else {
                val left = if (box) w * .08f else a
                val right = if (box) w * .92f else b
                drawLine(wire(powerIn), Offset(0f, y), Offset(left, y), s)
                drawLine(wire(powerOut), Offset(right, y), Offset(w, y), s)
                val c = wire(powerOut)
                when {
                    box -> drawRect(c, Offset(left, y - q * 1.6f), Size(right - left, q * 3.2f), style = Stroke(s))
                    kind == "NO" || kind == "NC" -> {
                        drawLine(c, Offset(a, y - q), Offset(a, y + q), s)
                        drawLine(c, Offset(b, y - q), Offset(b, y + q), s)
                        if (kind == "NC") drawLine(c, Offset(a - s * 2, y + q), Offset(b + s * 2, y - q), s)
                    }
                    else -> {
                        drawArc(c, 120f, 120f, false, Offset(a, y - q), Size(q * 2, q * 2), style = Stroke(s))
                        drawArc(c, -60f, 120f, false, Offset(b - q * 2, y - q), Size(q * 2, q * 2), style = Stroke(s))
                    }
                }
            }
        }
        if (kind != "WIRE") Text(label, Modifier.align(Alignment.TopCenter), fontSize = 12.sp)
        if (kind == "SET") Text("S", fontSize = 12.sp)
        if (kind == "RST") Text("R", fontSize = 12.sp)
        if (kind == "TON" || kind == "CTU") Text(kind, fontSize = 13.sp)
        DropdownMenu(open, { open = false }) {
            items.forEach { DropdownMenuItem({ Text(it) }, { open = false; onPick(it) }) }
        }
    }
}

@Composable
fun Ladder(program: List<Rung>, plc: Plc, ar: Boolean, edit: (List<Rung>) -> Unit, modifier: Modifier) {
    fun t(a: String, e: String) = if (ar) a else e
    fun closed(c: String) = plc[c.removePrefix("!")] != c.startsWith("!")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.verticalScroll(rememberScrollState())) {
            program.forEachIndexed { i, r ->
                fun put(n: Rung) = edit(program.toMutableList().also { it[i] = n })
                val n = maxOf(1, r.br.size)
                val len = r.br.maxOfOrNull { it.size } ?: 0
                val result = r.br.any { b -> b.all { closed(it) } }
                Text("Network ${i + 1}", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.primary)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                    Box(Modifier.size(4.dp, H * n).background(Color(0xFFFFB020)))
                    Column {
                        r.br.forEachIndexed { b, list ->
                            Row {
                                var power = true
                                list.forEachIndexed { k, c ->
                                    val before = power
                                    power = power && closed(c)
                                    val a = c.removePrefix("!"); val nc = c.startsWith("!")
                                    Symbol(if (nc) "NC" else "NO", a, before, power, listOf("NO/NC", "+", "✕") + ADDR) { s ->
                                        val x = list.toMutableList()
                                        when (s) {
                                            "NO/NC" -> x[k] = if (nc) a else "!$a"
                                            "+" -> x.add(k + 1, "I0")
                                            "✕" -> x.removeAt(k)
                                            else -> x[k] = if (nc) "!$s" else s
                                        }
                                        put(r.copy(br = r.br.toMutableList().also { it[b] = x }.filter { it.isNotEmpty() }))
                                    }
                                }
                                repeat(len - list.size) { Symbol("WIRE", "", power, power, emptyList()) {} }
                            }
                        }
                    }
                    Canvas(Modifier.size(16.dp, H * n)) {
                        val h = H.toPx()
                        repeat(n) { drawLine(wire(result), Offset(0f, h * it + h / 2), Offset(size.width, h * it + h / 2), 2.dp.toPx()) }
                        drawLine(wire(result), Offset(size.width, h / 2), Offset(size.width, h * (n - 1) + h / 2), 2.dp.toPx())
                    }
                    val timed = r.type == "TON" || r.type == "CTU"
                    val label = if (timed) "${r.out}  PV=${r.sec}" else r.out
                    val menu = listOf("OUT", "SET", "RST", "TON", "CTU", "PV 1", "PV 3", "PV 5", "PV 10", "✕") + ADDR.filter { !it.startsWith("I") }
                    Symbol(r.type, label, result, plc[r.out], menu) { s ->
                        when {
                            s == "✕" -> edit(program.filterIndexed { j, _ -> j != i })
                            s.startsWith("PV") -> put(r.copy(sec = s.drop(3).toInt()))
                            s in ADDR -> put(r.copy(out = s))
                            else -> put(r.copy(type = s, out = if (s == "TON") "T0" else if (s == "CTU") "C0" else r.out))
                        }
                    }
                    Box(Modifier.size(4.dp, H * n).background(Color(0xFF9AA8B6)))
                }
                TextButton({ put(r.copy(br = r.br + listOf(listOf("I0")))) }) { Text(t("+ فرع توازي", "+ Parallel branch")) }
            }
            Button({ edit(program + Rung("OUT", "M1", listOf(listOf("I0")))) }, Modifier.padding(8.dp)) { Text(t("+ سطر جديد", "+ Network")) }
        }
    }
}
