package fr.lulu.unison.tap

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Prépare les tocs de ce téléphone, avec ses réglages. */
class TapCenter(private val context: Context) {
    private val prefs = context.getSharedPreferences("tap", Context.MODE_PRIVATE)
    private val _tuning = MutableStateFlow(
        TapTuning(prefs.getFloat("shock", TapTuning.SHOCK), prefs.getInt("window", TapTuning.WINDOW_MS), prefs.getInt("reach", TapTuning.REACH)),
    )
    val tuning: StateFlow<TapTuning> = _tuning.asStateFlow()

    fun tune(next: TapTuning) {
        _tuning.value = next
        prefs.edit { putFloat("shock", next.shock); putInt("window", next.windowMs); putInt("reach", next.reach) }
    }

    /** L'horloge des capteurs, qui avance aussi en veille. */
    fun now(): Long = SystemClock.elapsedRealtime()

    fun session(me: TapMe): TapSession =
        TapSession(BluetoothTapRadio(context), shocks(context) { tuning.value.shock }, me, { tuning.value }, ::now)

    fun session(me: TapMe, friend: SimulatedFriend): TapSession = TapSession(friend.radio, friend.shocks, me, now = ::now)
}
