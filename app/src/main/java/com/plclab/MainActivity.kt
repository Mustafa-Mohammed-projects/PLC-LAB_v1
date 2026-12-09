package com.plclab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

val ADDR = listOf("I0","I1","I2","I3","I4","M0","M1","Q0","Q1","Q2","Q3","T0","C0","T1","T2")
val LIVE = Color(0xFF2EE6A6)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(darkColorScheme(primary = Color(0xFFFFB020))) { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("plc", 0) }
    val plc = remember { Plc() }
    var program by remember { mutableStateOf(runCatching { load(prefs.getString("p", DEMO)!!) }.getOrElse { load(DEMO) }) }
    var ar by remember { mutableStateOf(prefs.getBoolean("ar", true)) }
    var run by remember { mutableStateOf(false) }
    var factory by remember { mutableStateOf(false) }
    var st by remember { mutableStateOf(prefs.getString("s", "")!!) }
    var version by remember { mutableIntStateOf(0) }
    var level by remember { mutableFloatStateOf(0f) }
    var move by remember { mutableFloatStateOf(0f) }
    var spin by remember { mutableFloatStateOf(0f) }
    fun t(a: String, e: String) = if (ar) a else e
    fun edit(p: List<Rung>) { program = p; plc.reset(); prefs.edit().putString("p", p.joinToString("\n") { it.save() }).apply() }

    LaunchedEffect(run) {
        while (run) {
            if (!factory) {
                plc.bits["I2"] = level > .1f
                plc.bits["I3"] = level > .9f
                plc.bits["I4"] = move in .45f..0.55f
            }
            plc.scan(program, 50)
            runST(plc, st, 50)
            level = (level + (if (plc["Q0"]) .008f else 0f) - (if (plc["Q3"]) .01f else 0f)).coerceIn(0f, 1f)
            if (plc["Q2"]) move = (move + .01f) % 1f
            if (plc["Q1"]) spin = (spin + .3f) % 6.28f
            delay(50)
        }
    }

    val scene: @Composable (Modifier) -> Unit = { m ->
        Canvas(m) {
            val w = size.width; val h = size.height
            val x = w * .12f; val tw = w * .35f; val top = h * .12f; val th = h * .55f
            val metal = Brush.horizontalGradient(listOf(Color(0xFF39424E), Color(0xFFB8C4D0), Color(0xFF39424E)), x, x + tw)
            drawRect(metal, Offset(x, top), Size(tw, th), alpha = .45f)
            val y = top + th * (1 - level)
            drawRect(Brush.horizontalGradient(listOf(Color(0xFF075985), Color(0xFF38BDF8), Color(0xFF075985)), x, x + tw), Offset(x, y), Size(tw, th * level))
            drawOval(Color(0xFF7DD3FC), Offset(x, y - 12f), Size(tw, 24f))
            drawOval(metal, Offset(x, top - 16f), Size(tw, 32f))
            drawOval(metal, Offset(x, top + th - 16f), Size(tw, 32f), alpha = .6f)
            val c = Offset(x + tw / 2, top + th * .8f)
            val d = Offset(tw * .3f * kotlin.math.cos(spin), 10f * kotlin.math.sin(spin))
            drawLine(Color.LightGray, Offset(c.x, top), c, 8f)
            drawLine(Color.White, c - d, c + d, 14f)
            if (plc["Q0"]) drawLine(Color(0xFF38BDF8), Offset(x + 20f, 0f), Offset(x + 20f, y), 12f)
            if (plc["Q3"]) drawLine(Color(0xFF38BDF8), Offset(c.x, top + th), Offset(c.x, h), 12f)
            val bx = w * .55f; val by = h * .72f; val bw = w * .4f
            drawRect(Color(0xFF1F2937), Offset(bx, by), Size(bw, 28f))
            repeat(6) { drawCircle(Color.Gray, 12f, Offset(bx + bw * it / 5, by + 14f)) }
            val px = bx + move * (bw - 50f)
            drawRect(Color(0xFFB7791F), Offset(px, by - 50f), Size(50f, 50f))
            drawRect(Color(0xFFF6C453), Offset(px + 8f, by - 62f), Size(50f, 12f))
            drawCircle(if (plc["I4"]) LIVE else Color.Red, 10f, Offset(bx + bw / 2, by - 90f))
        }
    }

    @Composable
    fun Pick(label: String, live: Boolean, items: List<String>, onPick: (String) -> Unit) {
        var open by remember { mutableStateOf(false) }
        Box {
            OutlinedButton({ open = true }, border = BorderStroke(2.dp, if (live) LIVE else Color.Gray)) { Text(label) }
            DropdownMenu(open, { open = false }) {
                items.forEach { DropdownMenuItem({ Text(it) }, { open = false; onPick(it) }) }
            }
        }
    }

    val ladder: @Composable (Modifier) -> Unit = { m ->
        Column(m.verticalScroll(rememberScrollState())) {
            program.forEachIndexed { i, r ->
                fun put(n: Rung) = edit(program.toMutableList().also { it[i] = n })
                Card(Modifier.fillMaxWidth().padding(4.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Column(Modifier.padding(6.dp).horizontalScroll(rememberScrollState())) {
                            r.br.forEachIndexed { b, list ->
                                fun branch(n: List<String>) = put(r.copy(br = r.br.toMutableList().also { it[b] = n }.filter { it.isNotEmpty() }))
                                Row {
                                    list.forEachIndexed { k, c ->
                                        val a = c.removePrefix("!"); val nc = c.startsWith("!")
                                        Pick((if (nc) "]/[ " else "] [ ") + a, plc[a] != nc, listOf("NO/NC", "✕") + ADDR) { s ->
                                            val n = list.toMutableList()
                                            when (s) {
                                                "✕" -> n.removeAt(k)
                                                "NO/NC" -> n[k] = if (nc) a else "!$a"
                                                else -> n[k] = if (nc) "!$s" else s
                                            }
                                            branch(n)
                                        }
                                    }
                                    TextButton({ branch(list + "I0") }) { Text("+") }
                                }
                            }
                            Row {
                                TextButton({ put(r.copy(br = r.br + listOf(listOf("I0")))) }) { Text(t("+ توازي", "+ Branch")) }
                                Pick("( ${r.type} ${r.out} )", plc[r.out], listOf("OUT","SET","RST","TON","CTU","✕") + ADDR.drop(5)) { s ->
                                    when (s) {
                                        "✕" -> edit(program.filterIndexed { j, _ -> j != i })
                                        in ADDR -> put(r.copy(out = s))
                                        else -> put(r.copy(type = s, out = if (s == "TON") "T0" else if (s == "CTU") "C0" else r.out))
                                    }
                                }
                                if (r.type == "TON" || r.type == "CTU") Pick("PV ${r.sec}", false, listOf("1","3","5","10","30")) { put(r.copy(sec = it.toInt())) }
                            }
                        }
                    }
                }
            }
            Row {
                Button({ edit(program + Rung("OUT", "M1", listOf(listOf("I0")))) }) { Text(t("+ سطر", "+ Rung")) }
                TextButton({ edit(load(DEMO)) }) { Text(t("المثال", "Demo")) }
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding().padding(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button({ run = !run }) { Text(if (run) t("إيقاف", "Stop") else t("تشغيل", "Run")) }
                    OutlinedButton({ factory = !factory; run = false; plc.reset() }) { Text(if (factory) t("المثال المتحرك", "Demo scene") else t("صمّم مصنعك", "Design factory")) }
                    listOf("I0" to t("بدء", "Start"), "I1" to t("قطع", "Halt")).forEach { (a, n) ->
                        FilterChip(plc[a], { plc.bits[a] = !plc[a] }, { Text("$a $n") })
                    }
                    TextButton({ run = false; plc.reset(); level = 0f; move = 0f }) { Text(t("تصفير", "Reset")) }
                    Tools(ar, st,
                        bundle = { program.joinToString("\n") { it.save() } + "\n#F\n" + prefs.getString("f", "") + "\n#S\n" + st },
                        onSt = { st = it; prefs.edit().putString("s", it).apply(); plc.reset() },
                        onLoad = { text ->
                            runCatching {
                                val (ladderText, rest) = text.split("#F")
                                val (layout, code) = rest.split("#S")
                                edit(load(ladderText.trim()))
                                st = code.trim()
                                prefs.edit().putString("f", layout.trim()).putString("s", st).apply()
                                factory = layout.isNotBlank(); run = false; level = 0f; version++
                            }
                        })
                    TextButton({ ar = !ar; prefs.edit().putBoolean("ar", ar).apply() }) { Text(if (ar) "English" else "العربية") }
                }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val view: @Composable (Modifier) -> Unit = { m -> if (factory) key(version) { Factory(plc, prefs, ar, m) } else scene(m) }
                    if (maxWidth > 600.dp) Row { view(Modifier.weight(1f).fillMaxHeight()); ladder(Modifier.weight(1f)) }
                    else Column { view(Modifier.fillMaxWidth().weight(.8f)); ladder(Modifier.weight(1f)) }
                }
            }
        }
    }
}
