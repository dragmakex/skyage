package com.skyage.app.data

import com.skyage.app.geo.distanceKm
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * One flight the user has followed, logged so it can be shown and counted later.
 *
 * The date is the flight day the user chose when following it; there is no schedule feed, so the
 * app stores the day rather than guessing it. Either end of the route may be blank when the user
 * followed the flight without picking it; the trip is still a flight in the log, it just cannot
 * contribute a route distance.
 */
data class Trip(
    val date: Long,
    val number: String,
    val airlineIata: String,
    val originIata: String,
    val destIata: String,
)

/** Same flight, same route, same day: following it twice is still one trip. */
internal fun tripKey(trip: Trip, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(trip.date).atZone(zone).toLocalDate()
    return "${trip.number}|${trip.originIata}|${trip.destIata}|$day"
}

internal fun encodeTrips(trips: List<Trip>): String = trips.joinToString("\n") {
    "${it.date}|${it.number}|${it.airlineIata}|${it.originIata}|${it.destIata}"
}

internal fun decodeTrips(text: String): List<Trip> = text.lineSequence().mapNotNull { line ->
    val p = line.split('|')
    if (p.size < 5) return@mapNotNull null
    // Outside this range Instant.ofEpochMilli throws, and the log is read on every Voyage open.
    val date = p[0].toLongOrNull()?.takeIf { it in 946_684_800_000L..4_102_444_800_000L }
        ?: return@mapNotNull null
    // A blank end is a flight the user followed without a route; a wrong-shaped code is not.
    if (p[1].isBlank()) return@mapNotNull null
    if (p[3].isNotBlank() && p[3].length != 3) return@mapNotNull null
    if (p[4].isNotBlank() && p[4].length != 3) return@mapNotNull null
    Trip(date = date, number = p[1], airlineIata = p[2], originIata = p[3], destIata = p[4])
}
    // A repeated line is the same trip: counting it twice would inflate every total.
    .distinctBy { tripKey(it) }
    .toList()

internal fun tripYear(date: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
    Instant.ofEpochMilli(date).atZone(zone).year

internal fun tripMonth(date: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
    Instant.ofEpochMilli(date).atZone(zone).monthValue

/** Years that have trips, newest first — the only years worth offering as a filter. */
internal fun tripYears(trips: List<Trip>, zone: ZoneId = ZoneId.systemDefault()): List<Int> =
    trips.map { tripYear(it.date, zone) }.distinct().sortedDescending()

/**
 * Flights per year, oldest first — the one series the page can chart without inventing anything.
 * Years with no flights are left out rather than drawn as zero-height bars.
 */
internal fun tripsByYear(
    trips: List<Trip>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Pair<Int, Int>> = trips
    .groupingBy { tripYear(it.date, zone) }
    .eachCount()
    .toList()
    .sortedBy { it.first }

/**
 * The first and the last day in the log, or null when nothing is logged. These are the only two
 * dates the log really holds, so they are the only two a document may print.
 */
internal fun tripDays(
    trips: List<Trip>,
    zone: ZoneId = ZoneId.systemDefault(),
): Pair<LocalDate, LocalDate>? {
    if (trips.isEmpty()) return null
    val days = trips.map { Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() }
    return days.min() to days.max()
}

/** Months with trips in the chosen year (or in any year), January first. */
internal fun tripMonths(
    trips: List<Trip>,
    year: Int?,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Int> = trips
    .filter { year == null || tripYear(it.date, zone) == year }
    .map { tripMonth(it.date, zone) }
    .distinct()
    .sorted()

internal fun tripsIn(
    trips: List<Trip>,
    year: Int?,
    month: Int?,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Trip> = trips.filter {
    (year == null || tripYear(it.date, zone) == year) &&
        (month == null || tripMonth(it.date, zone) == month)
}

/** The flight log reads newest first; a same-day pair falls back to the flight number. */
internal fun tripsNewestFirst(trips: List<Trip>): List<Trip> =
    trips.sortedWith(
        compareByDescending<Trip> { it.date }
            .thenBy { it.number }
            .thenBy { it.originIata }
            .thenBy { it.destIata },
    )

/** Local noon on a chosen calendar day, so a date filter cannot straddle midnight. */
internal fun localNoon(epochDay: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    LocalDate.ofEpochDay(epochDay).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

/** The flight day, printed in the reader's own calendar. */
internal fun tripDateLabel(
    date: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
    .format(Instant.ofEpochMilli(date).atZone(zone))

/**
 * The route as one line of log copy: both codes when both are known, the one known code when only
 * one is, and a plain sentence when the user followed the flight without a route.
 */
internal fun tripRouteLabel(trip: Trip): String = when {
    trip.originIata.isNotBlank() && trip.destIata.isNotBlank() ->
        "${trip.originIata} → ${trip.destIata}"
    trip.originIata.isNotBlank() -> trip.originIata
    trip.destIata.isNotBlank() -> trip.destIata
    else -> "Route not set"
}

/** An airport the user has been through, and how many of the selected trips touched it. */
data class AirportVisit(val code: String, val city: String, val country: String, val visits: Int)

data class VoyageStats(
    val flights: Int,
    val airports: Int,
    val countries: Int,
    val airlines: Int,
    val km: Double,
    val visits: List<AirportVisit>,
)

/**
 * Totals for the selected trips. Both ends of a route count as visited: being at the departure
 * airport is being there. Airports the bundled data cannot resolve are counted but not listed,
 * rather than listed with a blank city.
 */
internal fun voyageStats(trips: List<Trip>, airport: (String) -> Airport?): VoyageStats {
    val codes = trips
        .flatMap { listOf(it.originIata, it.destIata) }
        .filter { it.isNotBlank() }
        .distinct()
    val resolved = codes.mapNotNull { code -> airport(code)?.let { code to it } }.toMap()
    val visits = codes
        .mapNotNull { code -> resolved[code]?.let { AirportVisit(code, it.city, it.country, 0) } }
        .let { list ->
            list.map { v -> v.copy(visits = trips.count { it.originIata == v.code || it.destIata == v.code }) }
        }
        .sortedWith(compareByDescending<AirportVisit> { it.visits }.thenBy { it.code })
    val km = trips.sumOf { t ->
        if (t.originIata.isBlank() || t.destIata.isBlank()) return@sumOf 0.0
        val from = airport(t.originIata)
        val to = airport(t.destIata)
        if (from != null && to != null) distanceKm(from.lat, from.lon, to.lat, to.lon) else 0.0
    }
    return VoyageStats(
        flights = trips.size,
        airports = codes.size,
        countries = resolved.values.map { it.country }.distinct().size,
        airlines = trips.map { it.airlineIata }.filter { it.isNotBlank() }.distinct().size,
        km = km,
        visits = visits,
    )
}
