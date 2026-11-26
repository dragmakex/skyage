package com.skyage.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Followed flights, persisted as a small JSON array in app storage. */
class FlightStore(context: Context) {

    private val file = File(context.filesDir, "flights.json")
    private val seenFile = File(context.filesDir, "last-seen.dat")
    private val tripsFile = File(context.filesDir, "trips.dat")

    fun load(): List<TrackedFlight> = readOr(file, emptyList()) { decodeFlights(it) }

    fun save(flights: List<TrackedFlight>) {
        runCatching { writeAtomic(file, encodeFlights(flights)) }
    }

    /** Every flight ever followed, with its route: the raw material for the voyage totals. */
    fun loadTrips(): List<Trip> = readOr(tripsFile, emptyList()) { decodeTrips(it) }

    fun saveTrips(trips: List<Trip>) {
        runCatching { writeAtomic(tripsFile, encodeTrips(trips)) }
    }

    /** Where each followed callsign was when we last saw it, so a restart does not forget. */
    fun loadSeen(): Map<String, LiveState> = readOr(seenFile, emptyMap()) { decodeSeen(it) }

    fun saveSeen(seen: Map<String, LiveState>) {
        runCatching { writeAtomic(seenFile, encodeSeen(seen)) }
    }
}

/**
 * Every store read goes through here: a file that is missing, unreadable, or written by another
 * version costs the data in it and never the app. The existence check comes first so a fresh
 * install does not pay an exception on every store, and so the IO read sits inside the guard.
 */
internal fun <T> readOr(file: File, empty: T, decode: (String) -> T): T {
    if (!file.isFile) return empty
    return runCatching { decode(file.readText()) }.getOrDefault(empty)
}

/** The followed list on disk, in the shape [encodeFlights] wrote. */
internal fun decodeFlights(text: String): List<TrackedFlight> {
    val arr = JSONArray(text)
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        TrackedFlight(
            key = o.getString("key"),
            number = o.getString("number"),
            callsign = o.getString("callsign"),
            airlineIata = o.optString("airlineIata"),
            airlineName = o.optString("airlineName"),
            originIata = o.optString("originIata").takeIf { it.isNotBlank() },
            destIata = o.optString("destIata").takeIf { it.isNotBlank() },
            addedAt = o.optLong("addedAt"),
        )
    }
}

internal fun encodeFlights(flights: List<TrackedFlight>): String {
    val arr = JSONArray()
    flights.forEach { f ->
        arr.put(
            JSONObject().apply {
                put("key", f.key)
                put("number", f.number)
                put("callsign", f.callsign)
                put("airlineIata", f.airlineIata)
                put("airlineName", f.airlineName)
                put("originIata", f.originIata ?: "")
                put("destIata", f.destIata ?: "")
                put("addedAt", f.addedAt)
            }
        )
    }
    return arr.toString()
}

/**
 * Writes beside the target and renames over it, because every one of these files is rewritten
 * while the app is alive (each follow, each poll) and a process killed mid-write would otherwise
 * leave a truncated file. The followed list is the one thing the app cannot rebuild, so a crash
 * has to cost at most the last change instead of the whole list.
 *
 * `rename` replaces the target atomically when both names are in the same directory.
 */
internal fun writeAtomic(target: File, text: String) {
    val staged = File(target.parentFile, target.name + ".tmp")
    try {
        staged.writeText(text)
        try {
            Files.move(
                staged.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        // A failed move or a failed write must not leave the staged file behind to be mistaken for
        // the real store on the next read.
        staged.delete()
    }
}

/**
 * Last known fix per callsign, in a `|`-delimited line format rather than JSON: [FlightStore]
 * already writes JSON for the followed flights, but this cache is written on every poll and read
 * at startup, and a plain split keeps it testable off-device.
 */
internal fun encodeSeen(seen: Map<String, LiveState>): String = "# adsb.lol\n" + seen.entries
    .mapNotNull { (key, s) ->
        val lat = s.lat ?: return@mapNotNull null
        val lon = s.lon ?: return@mapNotNull null
        val ground = when (s.onGround) { true -> "1"; false -> "0"; null -> "?" }
        "$key|$lat|$lon|$ground|${s.lastContact}"
    }
    .joinToString("\n")

internal fun decodeSeen(text: String): Map<String, LiveState> {
    // Untagged fixes came from the previous feed and must not acquire the new source's attribution.
    if (text.lineSequence().firstOrNull() != "# adsb.lol") return emptyMap()
    return text.lineSequence().drop(1)
        .mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 5) return@mapNotNull null
            val lat = p[1].toDoubleOrNull() ?: return@mapNotNull null
            val lon = p[2].toDoubleOrNull() ?: return@mapNotNull null
            val contact = p[4].toLongOrNull() ?: return@mapNotNull null
            p[0] to LiveState(
                icao24 = "",
                callsign = p[0],
                originCountry = "",
                lat = lat,
                lon = lon,
                baroAltitudeM = null,
                velocityMs = null,
                headingDeg = null,
                verticalRateMs = null,
                onGround = when (p[3]) { "1" -> true; "0" -> false; else -> null },
                lastContact = contact,
            )
        }
        .toMap()
}
