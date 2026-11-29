package com.tvhome.launcher

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Weather {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    // Returns display name + coordinates, or null when the city isn't found.
    fun geocode(city: String): Triple<String, Double, Double>? = try {
        val j = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(city, "UTF-8")))
        val r = j.optJSONArray("results")?.getJSONObject(0)
        if (r == null) null else Triple(r.getString("name"), r.getDouble("latitude"), r.getDouble("longitude"))
    } catch (e: Exception) { null }

    fun current(cfg: Cfg): String? = try {
        val unit = if (cfg.fahrenheit) "fahrenheit" else "celsius"
        val j = JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=${cfg.lat}&longitude=${cfg.lon}" +
            "&current=temperature_2m,weather_code&temperature_unit=$unit"))
        val cur = j.getJSONObject("current")
        val t = Math.round(cur.getDouble("temperature_2m"))
        "$t°${if (cfg.fahrenheit) "F" else "C"} ${describe(cur.getInt("weather_code"))}"
    } catch (e: Exception) { null }

    private fun describe(code: Int) = when (code) {
        0 -> "Clear"; 1, 2 -> "Partly cloudy"; 3 -> "Overcast"
        45, 48 -> "Fog"; in 51..57 -> "Drizzle"; in 61..67 -> "Rain"
        in 71..77 -> "Snow"; in 80..82 -> "Showers"; in 95..99 -> "Thunderstorm"
        else -> ""
    }
}
