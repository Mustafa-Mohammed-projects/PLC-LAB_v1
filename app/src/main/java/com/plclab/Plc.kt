package com.plclab

import androidx.compose.runtime.mutableStateMapOf

data class Rung(val type: String, val out: String, val br: List<List<String>>, val sec: Int = 3) {
    fun save() = "$type,$out,$sec|" + br.joinToString(";") { it.joinToString(",") }
}

fun load(s: String): List<Rung> = s.lines().filter { it.isNotBlank() }.map { line ->
    val (head, body) = line.split("|")
    val h = head.split(",")
    Rung(h[0], h[1], body.split(";").map { b -> b.split(",").filter { it.isNotEmpty() } }, h[2].toInt())
}

val DEMO = """OUT,M0,3|I0,!I1;M0,!I1
OUT,Q0,3|M0,!I3,!Q3
OUT,Q1,3|M0,I3,!Q3
TON,T0,3|Q1
SET,Q3,3|T0
RST,Q3,3|!I2
OUT,Q2,3|M0
CTU,C0,5|I4"""

class Plc {
    val bits = mutableStateMapOf<String, Boolean>()
    private val time = HashMap<Int, Long>()
    private val count = HashMap<Int, Int>()
    private val last = HashMap<Int, Boolean>()

    operator fun get(a: String) = bits[a] == true

    fun scan(program: List<Rung>, ms: Long) = program.forEachIndexed { i, r ->
        val on = r.br.any { b -> b.all { c -> if (c.startsWith("!")) !this[c.drop(1)] else this[c] } }
        exec(i, r, on, ms)
    }

    fun exec(i: Int, r: Rung, on: Boolean, ms: Long) {
        when (r.type) {
            "OUT" -> bits[r.out] = on
            "SET" -> if (on) bits[r.out] = true
            "RST" -> if (on) bits[r.out] = false
            "TON" -> {
                time[i] = if (on) (time[i] ?: 0L) + ms else 0L
                bits[r.out] = on && time[i]!! >= r.sec * 1000
            }
            "CTU" -> {
                if (on && last[i] != true) count[i] = (count[i] ?: 0) + 1
                last[i] = on
                bits[r.out] = (count[i] ?: 0) >= r.sec
            }
        }
    }

    fun reset() { bits.clear(); time.clear(); count.clear(); last.clear() }
}
