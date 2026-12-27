package fr.lulu.unison.net

import android.content.Context
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Nearby est une bibliothèque de Google : la version FOSS ne l'a pas, et ses écrans ne la proposent pas. */
private val MISSING get() = tr(R.string.nearby_isnt_available_in_the_foss)

fun nearbyPeople(context: Context): Flow<List<NearbyPerson>> = emptyFlow()

fun nearbyHost(context: Context, hostName: String, sessionId: String, inCar: Boolean): HostTransport = error(MISSING)

fun nearbyClient(context: Context): ClientTransport = error(MISSING)
