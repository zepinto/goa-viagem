package io.github.zepinto.goaviagem

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class Fix(val lat: Double, val lon: Double, val acc: Float, val simulated: Boolean)

data class UiState(
    val running: Boolean = false,
    val simulate: Boolean = false,
    val fix: Fix? = null,
    val currentId: String? = null,
    val played: Set<String> = emptySet(),
    val status: String = "À espera de localização",
    val gps: String = "GPS: sem sinal",
)

/** Shared by the service (which owns GPS and audio) and the screen. */
object TourState {
    private const val PREFS = "goa-audioguia"
    private const val PLAYED = "played"

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui

    fun update(f: (UiState) -> UiState) = _ui.update(f)

    fun loadPlayed(ctx: Context) {
        val set = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(PLAYED, emptySet()) ?: emptySet()
        update { it.copy(played = set.toSet()) }
    }

    fun setPlayed(ctx: Context, played: Set<String>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(PLAYED, played).apply()
        update { it.copy(played = played) }
    }
}
