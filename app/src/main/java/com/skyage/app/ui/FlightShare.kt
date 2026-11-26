package com.skyage.app.ui

import com.skyage.app.data.FlightView

/**
 * The plain-text summary the share sheet gets: the same facts the detail screen prints, and
 * nothing the feed did not report. A fact the screen omits (a route the user skipped, a live fix
 * that has gone stale) is omitted here too, rather than shared as if it were known.
 */
internal fun flightShareText(view: FlightView): String {
    val route = listOfNotNull(view.origin?.code, view.dest?.code).joinToString(" → ")
    val header = listOfNotNull(
        view.flight.number.takeIf { it.isNotBlank() },
        route.takeIf { it.isNotBlank() },
    ).joinToString("  ")
    val airline = view.flight.airlineName.takeIf { it.isNotBlank() }
    val progress = view.progress?.let { "${(it * 100).toInt()}% flown" }
    val remaining = view.remainingKm?.let { "%,d km to go".format(it.toInt()) }
    val altitude = view.live?.baroAltitudeM?.let { "%,d ft".format((it * 3.28084).toInt()) }
    val speed = view.live?.velocityMs?.let { "%,d km/h".format((it * 3.6).toInt()) }
    return listOfNotNull(
        header.takeIf { it.isNotBlank() },
        airline,
        listOfNotNull(progress, remaining).joinToString(" · ").takeIf { it.isNotBlank() },
        listOfNotNull(altitude, speed).joinToString(" · ").takeIf { it.isNotBlank() },
    ).joinToString("\n")
}
