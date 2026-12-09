package com.plclab

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

// ST subset:  X := expr;   TON(T0, expr, 5);   CTU(C0, expr, 3);
private fun statement(plc: Plc, i: Int, s: String, ms: Long) {
    val q = ArrayDeque(Regex(":=|\\w+|\\S").findAll(s.uppercase()).map { it.value }.toList())
    fun eat(x: String) = require(q.removeFirst() == x)
    fun addr() = q.removeFirst().also { require(it in ADDR) }
    fun or(): Boolean {
        fun not(): Boolean = when (q.first()) {
            "NOT" -> { q.removeFirst(); !not() }
            "(" -> { q.removeFirst(); val v = or(); eat(")"); v }
            "TRUE" -> { q.removeFirst(); true }
            else -> plc[addr()]
        }
        fun and(): Boolean { var v = not(); while (q.firstOrNull() == "AND") { q.removeFirst(); val b = not(); v = v && b }; return v }
        var v = and()
        while (q.firstOrNull() == "OR") { q.removeFirst(); val b = and(); v = v || b }
        return v
    }
    val first = q.first()
    if (first == "TON" || first == "CTU") {
        q.removeFirst(); eat("("); val out = addr(); eat(","); val on = or(); eat(",")
        val sec = q.removeFirst().toInt(); eat(")"); require(q.isEmpty())
        plc.exec(1000 + i, Rung(first, out, emptyList(), sec), on, ms)
    } else {
        val out = addr(); eat(":="); val v = or(); require(q.isEmpty())
        plc.bits[out] = v
    }
}

private fun parts(code: String) = code.split(";").map { it.trim() }.filter { it.isNotEmpty() }

fun runST(plc: Plc, code: String, ms: Long) =
    parts(code).forEachIndexed { i, s -> runCatching { statement(plc, i, s, ms) }; Unit }

private fun firstError(code: String) = parts(code).firstOrNull { runCatching { statement(Plc(), 0, it, 0L) }.isFailure }

private const val STAR = "OUT,M0,3|I0,!I1;M0,!I1\nOUT,Q0,3|M0\nTON,T0,5|M0\nOUT,Q1,3|M0,!T0,!Q2\nOUT,Q2,3|T0,!Q1\n#F\n1,4,I0,20.0,20.0\n2,4,I1,260.0,20.0\n3,0,Q0,20.0,250.0\n4,2,Q1,260.0,250.0\n5,2,Q2,500.0,250.0\n#S\n"
private const val TRAFFIC = "TON,T0,5|!T2\nTON,T1,2|T0\nTON,T2,5|T1\nOUT,Q0,3|!T0\nOUT,Q1,3|T0,!T1\nOUT,Q2,3|T1\n#F\n1,2,Q2,200.0,20.0\n2,2,Q1,200.0,200.0\n3,2,Q0,200.0,380.0\n#S\n"

@Composable
fun Tools(ar: Boolean, st: String, bundle: () -> String, onSt: (String) -> Unit, onLoad: (String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("plc", 0) }
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    fun t(a: String, e: String) = if (ar) a else e
    Box {
        TextButton({ menu = true }) { Text(t("المشاريع", "Projects")) }
        DropdownMenu(menu, { menu = false }) {
            @Composable
            fun item(name: String, action: () -> Unit) = DropdownMenuItem({ Text(name) }, { menu = false; action() })
            item(t("خزان وخلاط", "Tank mixer")) { onLoad("$DEMO\n#F\n#S\n") }
            item(t("ستار-دلتا (Q0 رئيسي، Q1 ستار، Q2 دلتا)", "Star-delta (Q0 main, Q1 star, Q2 delta)")) { onLoad(STAR) }
            item(t("إشارة مرور (أحمر، أصفر، أخضر)", "Traffic light")) { onLoad(TRAFFIC) }
            (1..3).forEach { n ->
                item(t("حفظ في خانة $n", "Save slot $n")) { prefs.edit().putString("slot$n", bundle()).apply() }
                prefs.getString("slot$n", null)?.let { saved -> item(t("فتح خانة $n", "Open slot $n")) { onLoad(saved) } }
            }
            item(t("مشاركة", "Share")) {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, bundle())
                ctx.startActivity(Intent.createChooser(i, "PLC LAB"))
            }
            item(t("استيراد", "Import")) { text = ""; dialog = "import" }
        }
    }
    TextButton({ text = st; dialog = "st" }) { Text("ST") }
    if (dialog.isNotEmpty()) {
        val error = if (dialog == "st") firstError(text) else null
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(if (dialog == "st") "Structured Text" else t("الصق نص المشروع", "Paste project text")) },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, minLines = 6, maxLines = 12, placeholder = { if (dialog == "st") Text("Q0 := I0 AND NOT I1;\nTON(T1, Q0, 5);") })
                    if (error != null) Text(t("خطأ في: ", "Error in: ") + error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton({ if (dialog == "st") onSt(text) else onLoad(text); dialog = "" }, enabled = error == null) { Text(t("تطبيق", "Apply")) }
            }
        )
    }
}
