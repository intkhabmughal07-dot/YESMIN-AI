package com.yesmin.ai.device

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.*

object Weather {
    private fun get(u: String): String {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000
        return c.inputStream.bufferedReader().use { it.readText() }
    }
    private fun desc(code: Int) = when (code) {
        0 -> "clear sky"; 1, 2 -> "mostly clear"; 3 -> "overcast"; 45, 48 -> "foggy"
        in 51..57 -> "drizzle"; in 61..67 -> "rain"; in 71..77 -> "snow"; in 80..82 -> "rain showers"
        in 95..99 -> "thunderstorm"; else -> "mixed conditions"
    }
    /** Open-Meteo: free, no API key. */
    suspend fun report(city: String): String = withContext(Dispatchers.IO) {
        try {
            val g = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + Uri.encode(city)))
            val r = g.optJSONArray("results")?.optJSONObject(0) ?: return@withContext "I couldn't find a place called $city."
            val w = JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=${r.getDouble("latitude")}&longitude=${r.getDouble("longitude")}" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1"))
            val c = w.getJSONObject("current"); val d = w.getJSONObject("daily")
            "Weather in ${r.getString("name")}, ${r.optString("country")}: ${c.getDouble("temperature_2m").roundToInt()}°C " +
                "(feels ${c.getDouble("apparent_temperature").roundToInt()}°C), ${desc(c.getInt("weather_code"))}. " +
                "Humidity ${c.getInt("relative_humidity_2m")}%, wind ${c.getDouble("wind_speed_10m").roundToInt()} km/h. " +
                "Today ${d.getJSONArray("temperature_2m_min").getDouble(0).roundToInt()}–${d.getJSONArray("temperature_2m_max").getDouble(0).roundToInt()}°C, " +
                "rain chance ${d.getJSONArray("precipitation_probability_max").optInt(0)}%."
        } catch (e: Exception) { "I couldn't fetch the weather right now (${e.message})." }
    }
}

object Calc {
    fun fmt(v: Double): String = if (v == floor(v) && abs(v) < 1e15) v.toLong().toString() else "%.8f".format(v).trimEnd('0').trimEnd('.')
    fun eval(src: String): Double? = try {
        val p = P(src.lowercase().replace("×", "*").replace("÷", "/"))
        val v = p.expr(); p.skip(); if (p.i < p.s.length || v.isNaN()) null else v
    } catch (e: Exception) { null }

    private class P(val s: String) {
        var i = 0
        fun skip() { while (i < s.length && s[i] == ' ') i++ }
        fun eat(c: Char): Boolean { skip(); if (i < s.length && s[i] == c) { i++; return true }; return false }
        fun expr(): Double { var v = term(); while (true) { v = if (eat('+')) v + term() else if (eat('-')) v - term() else return v } }
        fun term(): Double { var v = pow(); while (true) { v = if (eat('*')) v * pow() else if (eat('/')) v / pow() else if (eat('%')) v % pow() else return v } }
        fun pow(): Double { val b = unary(); return if (eat('^')) b.pow(pow()) else b }
        fun unary(): Double = if (eat('-')) -unary() else if (eat('+')) unary() else atom()
        fun atom(): Double {
            skip()
            if (eat('(')) { val v = expr(); if (!eat(')')) throw Exception(); return v }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (i > st) return s.substring(st, i).toDouble()
            while (i < s.length && s[i].isLetter()) i++
            val n = s.substring(st, i)
            if (n == "pi") return PI
            if (n == "e") return E
            if (n.isEmpty() || !eat('(')) throw Exception()
            val a = expr(); if (!eat(')')) throw Exception()
            return when (n) {
                "sqrt" -> sqrt(a); "sin" -> sin(Math.toRadians(a)); "cos" -> cos(Math.toRadians(a)); "tan" -> tan(Math.toRadians(a))
                "log" -> log10(a); "ln" -> ln(a); "abs" -> abs(a); else -> throw Exception()
            }
        }
    }
}
