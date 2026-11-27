package io.github.zepinto.goaviagem

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.remember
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
    val map = remember {
        TourMap(ctx, tour) { p ->
            TourService.send(ctx, TourService.ACTION_SIM_FIX) {
                putExtra(TourService.EXTRA_LAT, p.latitude)
                putExtra(TourService.EXTRA_LON, p.longitude)
            }
        }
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
                    if (w.area != area) { area = w.area; add(w.area) }
                    add(w)
                }
            }
        }
        LazyColumn(Modifier.weight(0.58f).fillMaxWidth()) {
            items(rows) { r ->
                when (r) {
                    is String -> Text(
                        r.uppercase(), color = GoaColors.Muted, fontSize = 12.sp, letterSpacing = 1.sp,
                        modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp),
                    )
                    is Waypoint -> PointRow(r, ui, onCenter = { if (!r.isIntro) map.centerOn(r) }, onPlay = { play(r) })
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
}

@Composable
fun PointRow(w: Waypoint, ui: UiState, onCenter: () -> Unit, onPlay: () -> Unit) {
    val playing = ui.currentId == w.id
    val played = w.id in ui.played
    Column(Modifier.background(if (playing) GoaColors.Playing else Color.Transparent)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(if (played) GoaColors.Done else GoaColors.Teal),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (played) "✓" else if (w.isIntro) "i" else w.number.toString(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp).clickable(onClick = onCenter)) {
                Text(w.name, color = GoaColors.Ink, fontWeight = FontWeight.SemiBold)
                val sub = when {
                    w.isIntro -> "Toca ao começar. Boa para ouvir no carro."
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
