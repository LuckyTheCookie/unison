package fr.lulu.unison.auto

import android.content.Context
import android.util.Log
import androidx.car.app.connection.CarConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Est-on en voiture ? Vrai si Android Auto est branché, ou si le mode voiture est ouvert sur le téléphone. */
class CarState(private val context: Context, scope: CoroutineScope) {
    private val _connected = MutableStateFlow(false)
    /** Android Auto affiche le téléphone sur l'écran de la voiture. */
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _carMode = MutableStateFlow(false)
    /** Le mode voiture est ouvert sur l'écran du téléphone. */
    val carMode: StateFlow<Boolean> = _carMode.asStateFlow()

    val active: StateFlow<Boolean> = combine(_connected, _carMode) { a, b -> a || b }
        .stateIn(scope, SharingStarted.Eagerly, false)

    fun setCarMode(on: Boolean) { _carMode.value = on }

    /** À appeler depuis le fil principal, une fois. */
    fun start() {
        runCatching {
            CarConnection(context).type.observeForever { _connected.value = it != CarConnection.CONNECTION_TYPE_NOT_CONNECTED }
        }.onFailure { Log.w("UnisonCar", "état de la voiture", it) }
    }
}
