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
    /** 1-based position on the suggested route, 0 for the intro, negative for the talks, > EXTRA_BASE off the route. */
    val number: Int,
    /** Asset path of the photo (fotos/<id>.jpg), if any. */
    val photo: String? = null,
    val credit: String? = null,
    /** Extras only: what kind of place, hours and prices, practical tips. */
    val kind: String? = null,
    val hours: String? = null,
    val tips: String? = null,
) {
    /** Audio-only items (intro, food talk, culture talk): no position, played by hand. */
    val isIntro get() = number <= 0
    /** Places off the suggested route: geofenced like the stops, lettered A, B, C... (number 101, 102...). */
    val isExtra get() = number > EXTRA_BASE
    val badge get() = when {
        number == 0 -> "i"
        number == FOOD_TALK -> "🍴"
        number == CULTURE_TALK -> "🧭"
        isExtra -> ('A' + (number - EXTRA_BASE - 1)).toString()
        else -> number.toString()
    }

    companion object {
        const val FOOD_TALK = -1
        const val CULTURE_TALK = -2
        const val EXTRA_BASE = 100
    }
}

data class FoodPlace(
    val id: String,
    val name: String,
    val area: String,
    val lat: Double,
    val lon: Double,
    val kind: String,
    val order: String,
    val price: String,
    val hours: String,
    val why: String,
    val address: String,
)

data class Dish(val name: String, val desc: String, val where: String)

/** One culture-shock tip: a short title and its explanation. */
data class Tip(val title: String, val text: String)

data class Tour(
    val title: String,
    val intro: Waypoint?,
    val points: List<Waypoint>,
    val foodAudio: Waypoint? = null,
    val dishes: List<Dish> = emptyList(),
    val places: List<FoodPlace> = emptyList(),
    val extras: List<Waypoint> = emptyList(),
    val cultureAudio: Waypoint? = null,
    val tips: List<Tip> = emptyList(),
) {
    /** Everything with a circle on the map: the stops and the extras. */
    val geofenced: List<Waypoint> get() = points + extras

    fun byId(id: String?): Waypoint? =
        if (id == null) null else (listOfNotNull(intro, foodAudio, cultureAudio) + points + extras).find { it.id == id }
}

fun loadTour(ctx: Context): Tour {
    val json = JSONObject(ctx.assets.open("waypoints.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
    fun org.json.JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) getString(k).ifBlank { null } else null
    val intro = json.optJSONObject("intro")?.let {
        Waypoint(it.getString("id"), it.getString("name"), "", Double.NaN, Double.NaN, 0.0, false, it.getString("text"), 0,
            it.str("photo"), it.str("credit"))
    }
    val food = json.optJSONObject("food")
    fun talk(o: JSONObject?, number: Int) = o?.let {
        Waypoint(it.getString("id"), it.getString("name"), "", Double.NaN, Double.NaN, 0.0, false, it.getString("text"), number,
            it.str("photo"), it.str("credit"))
    }
    val foodAudio = talk(food?.optJSONObject("audio"), Waypoint.FOOD_TALK)
    val culture = json.optJSONObject("culture")
    val cultureAudio = talk(culture?.optJSONObject("audio"), Waypoint.CULTURE_TALK)
    val tips = culture?.optJSONArray("tips")?.let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { Tip(it.getString("title"), it.str("text") ?: "") }
    } ?: emptyList()
    val extras = json.optJSONArray("extras")?.let { a ->
        (0 until a.length()).map { i ->
            val p = a.getJSONObject(i)
            Waypoint(
                p.getString("id"), p.getString("name"), p.optString("area"),
                p.getDouble("lat"), p.getDouble("lon"), p.getDouble("radius"),
                p.optBoolean("approx"), p.getString("text"), Waypoint.EXTRA_BASE + i + 1, p.str("photo"), p.str("credit"),
                p.str("kind"), p.str("hours"), p.str("tips"),
            )
        }
    } ?: emptyList()
    val dishes = food?.optJSONArray("dishes")?.let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { Dish(it.getString("name"), it.str("desc") ?: "", it.str("where") ?: "") }
    } ?: emptyList()
    val places = food?.optJSONArray("places")?.let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            FoodPlace(
                it.getString("id"), it.getString("name"), it.str("area") ?: "", it.optDouble("lat"), it.optDouble("lon"),
                it.str("kind") ?: "", it.str("order") ?: "", it.str("price") ?: "", it.str("hours") ?: "",
                it.str("why") ?: "", it.str("address") ?: "",
            )
        }
    } ?: emptyList()
    val arr = json.getJSONArray("points")
    val points = (0 until arr.length()).map { i ->
        val p = arr.getJSONObject(i)
        Waypoint(
            p.getString("id"), p.getString("name"), p.optString("area"),
            p.getDouble("lat"), p.getDouble("lon"), p.getDouble("radius"),
            p.optBoolean("approx"), p.getString("text"), i + 1, p.str("photo"), p.str("credit"),
            p.str("kind"), p.str("hours"), p.str("tips"),
        )
    }
    return Tour(json.optString("title"), intro, points, foodAudio, dishes, places, extras, cultureAudio, tips)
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
