package io.github.zepinto.goaviagem

import android.content.Context
import org.json.JSONObject
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** One stop of the tour, or the intro (no position). */
data class Waypoint(
    val id: String,
    val name: String,
    val area: String,
    val lat: Double,
    val lon: Double,
    val radius: Double,
    val approx: Boolean,
    val text: String,
    /** 1-based position in the tour, 0 for the intro. */
    val number: Int,
) {
    val isIntro get() = number == 0
}

data class Tour(val title: String, val intro: Waypoint?, val points: List<Waypoint>) {
    fun byId(id: String?): Waypoint? = if (id == null) null else (listOfNotNull(intro) + points).find { it.id == id }
}

fun loadTour(ctx: Context): Tour {
    val json = JSONObject(ctx.assets.open("waypoints.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
    val intro = json.optJSONObject("intro")?.let {
        Waypoint(it.getString("id"), it.getString("name"), "", Double.NaN, Double.NaN, 0.0, false, it.getString("text"), 0)
    }
    val arr = json.getJSONArray("points")
    val points = (0 until arr.length()).map { i ->
        val p = arr.getJSONObject(i)
        Waypoint(
            p.getString("id"), p.getString("name"), p.optString("area"),
            p.getDouble("lat"), p.getDouble("lon"), p.getDouble("radius"),
            p.optBoolean("approx"), p.getString("text"), i + 1,
        )
    }
    return Tour(json.optString("title"), intro, points)
}

/** Distance in metres (haversine). */
fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371000.0
    val rad = Math.PI / 180
    val dLat = (lat2 - lat1) * rad
    val dLon = (lon2 - lon1) * rad
    val a = sin(dLat / 2) * sin(dLat / 2) + cos(lat1 * rad) * cos(lat2 * rad) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * asin(sqrt(a))
}

/** The closest point not heard yet whose circle contains the position. */
fun pickTrigger(lat: Double, lon: Double, points: List<Waypoint>, played: Set<String>): Waypoint? =
    points.filter { it.id !in played }
        .map { it to distance(lat, lon, it.lat, it.lon) }
        .filter { (w, d) -> d <= w.radius }
        .minByOrNull { it.second }?.first

fun formatDistance(d: Double): String =
    if (d < 1000) "${d.toInt()} m" else String.format(java.util.Locale.ROOT, "%.1f km", d / 1000).replace('.', ',')
