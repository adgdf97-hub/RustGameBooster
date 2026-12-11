package com.rustgamebooster

import org.json.JSONException
import org.json.JSONObject

data class MemStats(
    val totalKb: Long, val availableKb: Long, val usedKb: Long, val usedPct: Double,
    val swapTotalKb: Long, val swapFreeKb: Long,
    val minPct: Double?, val maxPct: Double?, val avgPct: Double?,
)

data class ThermalStats(val cpuC: Double?, val gpuC: Double?, val batteryC: Double?, val zonesTotal: Int, val zonesReadable: Int)

data class CpuStats(val coresOnline: Int, val freqMhz: List<Int>, val maxFreqMhz: Int?, val loadPct: Double?)

data class FpsStats(val fps: Double, val frameMs: Double, val worstMs: Double, val jank: Int, val samples: Int)

data class Snapshot(val tsMs: Long, val mem: MemStats?, val thermal: ThermalStats, val cpu: CpuStats, val fps: FpsStats) {
    companion object {
        private fun JSONObject.dbl(k: String): Double? = if (!has(k) || isNull(k)) null else getDouble(k)

        fun parse(json: String?): Snapshot? {
            if (json.isNullOrEmpty()) return null
            return try {
                val o = JSONObject(json)
                if (o.has("error")) return null
                val m = o.getJSONObject("mem")
                val mem = if (!m.optBoolean("ok", false)) null else MemStats(
                    m.getLong("total_kb"), m.getLong("available_kb"), m.getLong("used_kb"), m.getDouble("used_pct"),
                    m.getLong("swap_total_kb"), m.getLong("swap_free_kb"),
                    m.dbl("min_pct"), m.dbl("max_pct"), m.dbl("avg_pct"),
                )
                val t = o.getJSONObject("thermal")
                val c = o.getJSONObject("cpu")
                val freqs = c.getJSONArray("freq_mhz")
                val f = o.getJSONObject("fps")
                Snapshot(
                    o.getLong("ts_ms"), mem,
                    ThermalStats(t.dbl("cpu_c"), t.dbl("gpu_c"), t.dbl("battery_c"), t.getInt("zones_total"), t.getInt("zones_readable")),
                    CpuStats(c.getInt("cores_online"), List(freqs.length()) { freqs.getInt(it) }, if (c.isNull("max_freq_mhz")) null else c.getInt("max_freq_mhz"), c.dbl("load_pct")),
                    FpsStats(f.getDouble("fps"), f.getDouble("frame_ms"), f.getDouble("worst_ms"), f.getInt("jank"), f.getInt("samples")),
                )
            } catch (_: JSONException) {
                null
            }
        }
    }
}
