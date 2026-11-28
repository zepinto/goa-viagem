package io.github.zepinto.goaviagem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

/** The osmdroid map: one circle (the geofence) and one numbered (or lettered, for extras) marker per point, and "me". */
class TourMap(
    private val ctx: Context,
    private val tour: Tour,
    onSimTap: (GeoPoint) -> Unit,
    onOpenPoint: (Waypoint) -> Unit,
    onOpenPlace: (FoodPlace) -> Unit,
) {
    val view = MapView(ctx)
    private val markers = mutableMapOf<String, Marker>()
    private val marked = mutableMapOf<String, Int>()
    private val me = Marker(view)
    private val meRing = Polygon(view)
    private var meShown = false
    private var centered = false
    private val density = ctx.resources.displayMetrics.density

    init {
        view.setTileSource(TileSourceFactory.MAPNIK)
        view.setMultiTouchControls(true)
        view.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        view.isTilesScaledToDpi = true
        view.controller.setZoom(16.0)
        tour.points.firstOrNull()?.let { view.controller.setCenter(GeoPoint(it.lat, it.lon)) }

        view.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                if (!TourState.ui.value.simulate) return false
                onSimTap(p)
                return true
            }
            override fun longPressHelper(p: GeoPoint) = false
        }))
        for (w in tour.geofenced) {
            val c = if (w.isExtra) GoaColors.LAGOON else GoaColors.OCHRE
            view.overlays.add(Polygon(view).apply {
                points = Polygon.pointsAsCircle(GeoPoint(w.lat, w.lon), w.radius)
                fillPaint.color = Color.argb(40, Color.red(c), Color.green(c), Color.blue(c))
                outlinePaint.color = c
                outlinePaint.strokeWidth = 2 * density
                setOnClickListener { _, _, _ -> false }
            })
        }
        for (w in tour.geofenced) {
            val m = Marker(view).apply {
                position = GeoPoint(w.lat, w.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = "${w.badge}. ${w.name}"
                snippet = if (w.approx) "posição aproximada" else null
            }
            m.setOnMarkerClickListener { _, _ -> onOpenPoint(w); true }
            markers[w.id] = m
            view.overlays.add(m)
        }
        for (f in tour.places) {
            if (f.lat.isNaN() || f.lon.isNaN()) continue
            view.overlays.add(Marker(view).apply {
                position = GeoPoint(f.lat, f.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = foodIcon()
                title = f.name
                setOnMarkerClickListener { _, _ -> onOpenPlace(f); true }
            })
        }
        meRing.fillPaint.color = Color.argb(20, 0x2A, 0x7D, 0xE1)
        meRing.outlinePaint.color = Color.argb(120, 0x2A, 0x7D, 0xE1)
        meRing.outlinePaint.strokeWidth = density
        meRing.setOnClickListener { _, _, _ -> false }
        me.icon = dot()
        me.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        me.setInfoWindow(null)
        me.setOnMarkerClickListener { _, _ -> true }
    }

    fun update(ui: UiState) {
        for (w in tour.geofenced) {
            val color = when {
                ui.currentId == w.id -> GoaColors.OCHRE
                w.id in ui.played -> GoaColors.DONE
                w.isExtra -> GoaColors.LAGOON
                else -> GoaColors.TEAL
            }
            if (marked[w.id] != color) {
                markers[w.id]?.icon = numbered(if (w.id in ui.played && ui.currentId != w.id) "✓" else w.badge, color)
                marked[w.id] = color
            }
        }
        val f = ui.fix
        if (f != null) {
            val gp = GeoPoint(f.lat, f.lon)
            me.position = gp
            meRing.points = Polygon.pointsAsCircle(gp, f.acc.toDouble().coerceAtLeast(1.0))
            if (!meShown) {
                view.overlays.add(meRing)
                view.overlays.add(me)
                meShown = true
            }
            val nearTour = tour.points.any { distance(f.lat, f.lon, it.lat, it.lon) < 30_000 }
            if (!centered && !f.simulated && nearTour) {
                view.controller.setZoom(17.0)
                view.controller.setCenter(gp)
                centered = true
            }
        }
        view.invalidate()
    }

    fun centerOn(w: Waypoint) = centerOn(w.lat, w.lon)

    fun centerOn(lat: Double, lon: Double) {
        if (lat.isNaN() || lon.isNaN()) return
        view.controller.animateTo(GeoPoint(lat, lon), 17.0, 600L)
    }

    private fun numbered(label: String, color: Int): BitmapDrawable {
        val s = (30 * density).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        c.drawCircle(s / 2f, s / 2f, s / 2f, p)
        p.color = color
        c.drawCircle(s / 2f, s / 2f, s / 2f - 2.5f * density, p)
        p.color = Color.WHITE
        p.textSize = 13 * density
        p.isFakeBoldText = true
        p.textAlign = Paint.Align.CENTER
        c.drawText(label, s / 2f, s / 2f - (p.descent() + p.ascent()) / 2, p)
        return BitmapDrawable(ctx.resources, b)
    }

    private fun foodIcon(): BitmapDrawable {
        val s = (26 * density).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = GoaColors.OCHRE
        c.drawCircle(s / 2f, s / 2f, s / 2f, p)
        p.color = Color.WHITE
        c.drawCircle(s / 2f, s / 2f, s / 2f - 2f * density, p)
        p.textSize = 14 * density
        p.textAlign = Paint.Align.CENTER
        c.drawText("🍴", s / 2f, s / 2f - (p.descent() + p.ascent()) / 2, p)
        return BitmapDrawable(ctx.resources, b)
    }

    private fun dot(): BitmapDrawable {
        val s = (22 * density).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(90, 0x2A, 0x7D, 0xE1)
        c.drawCircle(s / 2f, s / 2f, s / 2f, p)
        p.color = Color.WHITE
        c.drawCircle(s / 2f, s / 2f, s / 2f - 3 * density, p)
        p.color = Color.rgb(0x2A, 0x7D, 0xE1)
        c.drawCircle(s / 2f, s / 2f, s / 2f - 5.5f * density, p)
        return BitmapDrawable(ctx.resources, b)
    }
}
