package io.github.zepinto.goaviagem

import android.Manifest
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.osmdroid.config.Configuration

object GoaColors {
    const val TEAL = 0xFF1F3A3D.toInt()
    const val OCHRE = 0xFFC98A2B.toInt()
    const val DONE = 0xFF5D8A66.toInt()
    const val LAGOON = 0xFF2E6A86.toInt()
    val Ink = Color(0xFF1D2A2C)
    val Teal = Color(TEAL)
    val Sand = Color(0xFFF6F1E7)
    val Ochre = Color(OCHRE)
    val Line = Color(0xFFE2D9C8)
    val Muted = Color(0xFF6C7A7C)
    val Done = Color(DONE)
    val Playing = Color(0xFFFBE9C9)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().apply {
            load(applicationContext, getSharedPreferences("osmdroid", MODE_PRIVATE))
            userAgentValue = packageName
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(GoaColors.TEAL),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE),
        )
        val tour = (application as GoaApp).tour
        setContent { App(tour) }
    }
}

@Composable
fun App(tour: Tour) {
    val ui by TourState.ui.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(GoaColors.Teal).windowInsetsPadding(WindowInsets.statusBars)) {
        if (ui.running) Main(tour, ui) else Gate(tour)
    }
}

@Composable
fun Gate(tour: Tour) {
    val ctx = LocalContext.current
    val perms = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        TourService.send(ctx, TourService.ACTION_START)
    }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(tour.title.ifEmpty { "Velha Goa e Fontainhas" }, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Audioguia por GPS. Cada história começa sozinha quando chegarem ao sítio.", color = Color.White.copy(alpha = .9f))
        Spacer(Modifier.height(14.dp))
        Text(
            "Podem bloquear o telemóvel e guardá-lo no bolso: o GPS e o áudio continuam. " +
                "Vibra quando chegam a um ponto. Os textos e o áudio estão no telemóvel; o mapa precisa de rede.",
            color = Color.White.copy(alpha = .9f),
        )
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GoaColors.Ochre)
                .clickable { launcher.launch(perms) }.padding(16.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Começar", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun Main(tour: Tour, ui: UiState) {
    val ctx = LocalContext.current
    var detail by remember { mutableStateOf<Any?>(null) }
    val map = remember {
        TourMap(
            ctx, tour,
            onSimTap = { p ->
                TourService.send(ctx, TourService.ACTION_SIM_FIX) {
                    putExtra(TourService.EXTRA_LAT, p.latitude)
                    putExtra(TourService.EXTRA_LON, p.longitude)
                }
            },
            onOpenPoint = { detail = it },
            onOpenPlace = { detail = it },
        )
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) map.view.onResume()
            if (e == Lifecycle.Event.ON_PAUSE) map.view.onPause()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); map.view.onDetach() }
    }
    fun play(w: Waypoint) = TourService.send(ctx, TourService.ACTION_PLAY) { putExtra(TourService.EXTRA_ID, w.id) }

    Column(Modifier.fillMaxSize().background(GoaColors.Sand)) {
        AndroidView(factory = { map.view }, update = { map.update(ui) }, modifier = Modifier.fillMaxWidth().weight(0.42f).clipToBounds())
        // Status
        Row(
            Modifier.fillMaxWidth().background(GoaColors.Teal).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(ui.status, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (ui.simulate) "Modo simulação: toquem no mapa" else ui.gps,
                    color = Color.White.copy(alpha = .8f), fontSize = 13.sp,
                )
            }
            if (ui.currentId != null) {
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp)).background(GoaColors.Ochre)
                        .clickable { TourService.send(ctx, TourService.ACTION_STOP_AUDIO) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) { Text("Parar", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
        }
        // List
        val rows = remember(tour) {
            buildList<Any> {
                tour.intro?.let { add(it) }
                var area: String? = null
                for (w in tour.points) {
                    if (w.area != area) { area = w.area; add("Roteiro do dia · ${w.area}") }
                    add(w)
                }
                var xarea: String? = null
                for (w in tour.extras) {
                    if (w.area != xarea) { xarea = w.area; add("Fora do roteiro · ${w.area}") }
                    add(w)
                }
                if (tour.cultureAudio != null || tour.tips.isNotEmpty()) {
                    add("Choque cultural")
                    tour.cultureAudio?.let { add(it) }
                    if (tour.tips.isNotEmpty()) add(TIPS)
                }
                if (tour.foodAudio != null || tour.places.isNotEmpty()) {
                    add("Onde comer")
                    tour.foodAudio?.let { add(it) }
                    if (tour.dishes.isNotEmpty()) add(DISHES)
                    var farea: String? = null
                    for (f in tour.places) {
                        if (f.area != farea) { farea = f.area; add("Onde comer · ${f.area}") }
                        add(f)
                    }
                }
            }
        }
        LazyColumn(Modifier.weight(0.58f).fillMaxWidth()) {
            items(rows) { r ->
                when (r) {
                    DISHES -> InfoRow("🥘", "Pratos a provar", "${tour.dishes.size} pratos e bebidas goesas") { detail = DISHES }
                    TIPS -> InfoRow("🧭", "Guia rápido", "${tour.tips.size} coisas que vão estranhar, e o que fazer") { detail = TIPS }
                    is String -> Text(
                        r.uppercase(), color = GoaColors.Muted, fontSize = 12.sp, letterSpacing = 1.sp,
                        modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp),
                    )
                    is Waypoint -> PointRow(r, ui, onOpen = { if (!r.isIntro) map.centerOn(r); detail = r }, onPlay = { play(r) })
                    is FoodPlace -> FoodRow(r, ui) { map.centerOn(r.lat, r.lon); detail = r }
                }
            }
        }
        // Tools
        Row(
            Modifier.fillMaxWidth().background(Color.White).windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolButton(if (ui.simulate) "Simulação: sim" else "Simular", Modifier.weight(1f), active = ui.simulate) {
                TourState.update { it.copy(simulate = !it.simulate) }
            }
            ToolButton("Repor ouvidos", Modifier.weight(1f)) { TourState.setPlayed(ctx, emptySet()) }
            ToolButton("Terminar", Modifier.weight(1f)) { TourService.send(ctx, TourService.ACTION_END) }
        }
    }
    detail?.let { d -> DetailDialog(d, ui, tour, onPlay = { play(it) }, onClose = { detail = null }) }
}

const val DISHES = "__dishes__"
const val TIPS = "__tips__"

@Composable
fun AssetImage(path: String, sample: Int, modifier: Modifier, fit: Boolean = false) {
    val ctx = LocalContext.current
    val bmp = remember(path, sample) {
        runCatching {
            ctx.assets.open(path).use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }?.asImageBitmap()
        }.getOrNull()
    }
    if (bmp != null) {
        val m = if (fit) modifier.aspectRatio(bmp.width.toFloat() / bmp.height) else modifier
        Image(bmp, contentDescription = null, modifier = m, contentScale = ContentScale.Crop)
    }
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(28.dp).clip(CircleShape).background(Color.White).padding(2.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun FoodRow(f: FoodPlace, ui: UiState, onOpen: () -> Unit) {
    val sub = listOf(f.kind, f.price).filter { it.isNotBlank() }.joinToString(" · ") +
        if (ui.fix != null && !f.lat.isNaN()) " · " + formatDistance(distance(ui.fix.lat, ui.fix.lon, f.lat, f.lon)) else ""
    InfoRow("🍴", f.name, sub, onOpen)
}

@Composable
fun InfoRow(icon: String, title: String, sub: String, onOpen: () -> Unit) {
    Column(Modifier.clickable(onClick = onOpen)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White).border(1.5.dp, GoaColors.Ochre, CircleShape),
                contentAlignment = Alignment.Center) { Text(icon, fontSize = 14.sp) }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(title, color = GoaColors.Ink, fontWeight = FontWeight.SemiBold)
                if (sub.isNotBlank()) Text(sub, color = GoaColors.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text("›", color = GoaColors.Muted, fontSize = 22.sp)
        }
        HorizontalDivider(color = GoaColors.Line)
    }
}

@Composable
fun DetailDialog(item: Any, ui: UiState, tour: Tour, onPlay: (Waypoint) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.9f).clip(RoundedCornerShape(16.dp)).background(GoaColors.Sand)
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                when (item) {
                    is Waypoint -> {
                        item.photo?.let { AssetImage(it, 1, Modifier.fillMaxWidth(), fit = true) }
                        item.credit?.let {
                            Text("Foto: $it", color = GoaColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        }
                        Column(Modifier.padding(16.dp)) {
                            Text(if (item.isIntro) item.name else "${item.badge}. ${item.name}", color = GoaColors.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            val sub = listOfNotNull(item.kind, item.area.ifBlank { null }).joinToString(" · ") + if (item.approx) " · posição aproximada" else ""
                            if (sub.isNotBlank()) Text(sub, color = GoaColors.Muted, fontSize = 14.sp)
                            Spacer(Modifier.height(12.dp))
                            val playing = ui.currentId == item.id
                            Box(
                                Modifier.clip(RoundedCornerShape(999.dp)).background(GoaColors.Ochre).clickable { onPlay(item) }
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                            ) { Text(if (playing) "■  Parar" else "▶  Ouvir", color = Color.White, fontWeight = FontWeight.SemiBold) }
                            Spacer(Modifier.height(14.dp))
                            Text(item.text, color = GoaColors.Ink, fontSize = 16.sp, lineHeight = 23.sp)
                            Field("Horário e preços", item.hours ?: "")
                            Field("Dicas", item.tips ?: "")
                            if (!item.isIntro) {
                                Spacer(Modifier.height(16.dp))
                                Box(
                                    Modifier.clip(RoundedCornerShape(999.dp)).background(GoaColors.Ochre).clickable {
                                        val q = Uri.encode(item.name + ", Goa")
                                        val uri = Uri.parse("geo:${item.lat},${item.lon}?q=${item.lat},${item.lon}($q)")
                                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                    }.padding(horizontal = 18.dp, vertical = 10.dp),
                                ) { Text("Abrir no mapa / navegar", color = Color.White, fontWeight = FontWeight.SemiBold) }
                            }
                        }
                    }
                    TIPS -> Column(Modifier.padding(16.dp)) {
                        Text("Choque cultural", color = GoaColors.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        for (t in tour.tips) {
                            Text(t.title, color = GoaColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                            Text(t.text, color = GoaColors.Ink, fontSize = 15.sp, lineHeight = 21.sp)
                        }
                    }
                    is FoodPlace -> Column(Modifier.padding(16.dp)) {
                        Text(item.name, color = GoaColors.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(listOf(item.kind, item.price, item.area).filter { it.isNotBlank() }.joinToString(" · "), color = GoaColors.Muted, fontSize = 14.sp)
                        Spacer(Modifier.height(12.dp))
                        if (item.why.isNotBlank()) Text(item.why, color = GoaColors.Ink, fontSize = 16.sp, lineHeight = 23.sp)
                        Field("O que pedir", item.order)
                        Field("Horário", item.hours)
                        Field("Morada", item.address)
                        Spacer(Modifier.height(16.dp))
                        if (!item.lat.isNaN()) Box(
                            Modifier.clip(RoundedCornerShape(999.dp)).background(GoaColors.Ochre).clickable {
                                val q = Uri.encode(item.name + ", " + item.address.ifBlank { item.area + ", Goa" })
                                val uri = Uri.parse("geo:${item.lat},${item.lon}?q=${item.lat},${item.lon}($q)")
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            }.padding(horizontal = 18.dp, vertical = 10.dp),
                        ) { Text("Abrir no mapa / navegar", color = Color.White, fontWeight = FontWeight.SemiBold) }
                    }
                    DISHES -> Column(Modifier.padding(16.dp)) {
                        Text("Pratos a provar", color = GoaColors.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        for (d in tour.dishes) {
                            Text(d.name, color = GoaColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                            Text(d.desc, color = GoaColors.Ink, fontSize = 15.sp, lineHeight = 21.sp)
                            if (d.where.isNotBlank()) Text("Onde: ${d.where}", color = GoaColors.Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            HorizontalDivider(color = GoaColors.Line)
            Box(Modifier.fillMaxWidth().clickable(onClick = onClose).padding(14.dp), contentAlignment = Alignment.Center) {
                Text("Fechar", color = GoaColors.Teal, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun Field(label: String, value: String) {
    if (value.isBlank()) return
    Text(label.uppercase(), color = GoaColors.Muted, fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(top = 14.dp))
    Text(value, color = GoaColors.Ink, fontSize = 15.sp, lineHeight = 21.sp)
}

@Composable
fun PointRow(w: Waypoint, ui: UiState, onOpen: () -> Unit, onPlay: () -> Unit) {
    val playing = ui.currentId == w.id
    val played = w.id in ui.played
    Column(Modifier.background(if (playing) GoaColors.Playing else Color.Transparent)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val badgeColor = when { played -> GoaColors.Done; w.isExtra -> Color(GoaColors.LAGOON); else -> GoaColors.Teal }
            val badgeText = if (played) "✓" else w.badge
            if (w.photo != null) {
                Box(Modifier.size(64.dp, 52.dp).clickable(onClick = onOpen)) {
                    AssetImage(w.photo, 8, Modifier.size(60.dp, 48.dp).clip(RoundedCornerShape(8.dp)).align(Alignment.TopStart))
                    Badge(badgeText, badgeColor, Modifier.align(Alignment.BottomEnd))
                }
            } else {
                Badge(badgeText, badgeColor)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp).clickable(onClick = onOpen)) {
                Text(w.name, color = GoaColors.Ink, fontWeight = FontWeight.SemiBold)
                val sub = when {
                    w.number == 0 -> "Toca ao começar. Boa para ouvir no carro."
                    w.isIntro -> "Só toca à mão. Boa para ouvir no carro."
                    ui.fix != null -> formatDistance(distance(ui.fix.lat, ui.fix.lon, w.lat, w.lon)) + if (w.approx) " · posição aproximada" else ""
                    w.approx -> "posição aproximada"
                    else -> ""
                }
                if (sub.isNotEmpty()) Text(sub, color = GoaColors.Muted, fontSize = 13.sp)
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color.White)
                    .border(1.dp, GoaColors.Teal, CircleShape).clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) { Text(if (playing) "■" else "▶", color = GoaColors.Teal, fontSize = 16.sp) }
        }
        HorizontalDivider(color = GoaColors.Line)
    }
}


@Composable
fun ToolButton(label: String, modifier: Modifier, active: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(8.dp))
            .background(if (active) GoaColors.Playing else GoaColors.Sand)
            .border(1.dp, if (active) GoaColors.Ochre else GoaColors.Line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = GoaColors.Ink, fontSize = 14.sp, maxLines = 1) }
}
