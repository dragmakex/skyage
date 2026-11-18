package com.skyage.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Live aircraft states from the OpenSky Network REST API.
 *
 * Anonymous access works without a key but is credit-limited, so [snapshot] is cached for
 * [CACHE_MS] and the whole world is fetched once per window rather than per flight. Because the
 * API has no callsign filter, the caller looks flights up inside the cached snapshot.
 *
 * shortcut: one global snapshot per [CACHE_MS] instead of a per-flight subscription. Anonymous
 * access is 400 credits/day and one `states/all` costs 4 — a hundred calls a day — so the poll
 * rate follows [pollIntervalMs] and slows down as the budget runs out. Stream from a paid feed
 * before this app needs always-on tracking.
 */
class OpenSkyClient {

    private data class Cache(val at: Long, val states: List<LiveState>)

    @Volatile private var cache: Cache? = null

    /** Credits left today, as reported by the last response; null until the first one. */
    @Volatile private var remaining: Int? = null

    fun pollIntervalMs(): Long = pollIntervalMs(remaining)

    suspend fun snapshot(force: Boolean = false): List<LiveState> = withContext(Dispatchers.IO) {
        val cached = cache
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.at < CACHE_MS) return@withContext cached.states

        val states = fetch()
        cache = Cache(now, states)
        states
    }

    private fun fetch(): List<LiveState> {
        val conn = (URL(STATES_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            // OpenSky asks clients to identify themselves.
            setRequestProperty("User-Agent", "Skyage/0.1 (Android)")
        }
        try {
            conn.getHeaderField("X-Rate-Limit-Remaining")?.toIntOrNull()?.let { remaining = it }
            refusalFor(conn.responseCode)?.let { refusal ->
                refusal.creditsLeft?.let { remaining = it }
                throw refusal
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val states = root.optJSONArray("states") ?: return emptyList()
            val out = ArrayList<LiveState>(states.length())
            for (i in 0 until states.length()) {
                val s = states.optJSONArray(i) ?: continue
                // JSON null -> Kotlin null, so a row that cannot say a field says so instead of
                // handing back 0.0 for a position nobody reported.
                val row = (0 until s.length()).map { j -> if (s.isNull(j)) null else s.opt(j) }
                stateFromRow(row)?.let { out.add(it) }
            }
            return out
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val STATES_URL = "https://opensky-network.org/api/states/all"
        const val CACHE_MS = 60_000L
    }
}

/**
 * A status the live feed refused with, and the credits it leaves in the day's budget.
 */
internal class FeedRefusal(message: String, val creditsLeft: Int?) : IOException(message)

/**
 * What an HTTP status means to the app. A 429 is the day's credit spent: the sheet says so in the
 * feed's own terms and the poll interval drops to its slow heartbeat, because asking again costs
 * another credit for the same refusal. Not every 429 carries the remaining-credits header, so the
 * budget is treated as gone rather than as unknown. Any other non-2xx is the server's fault, not
 * the budget's, so whatever the header reported survives it.
 *
 * Pure, and outside the network call so that a refusal has a test without a server.
 */
internal fun refusalFor(code: Int): FeedRefusal? = when {
    code == 429 -> FeedRefusal("Live feed limit reached. Try again later.", creditsLeft = 0)
    code !in 200..299 -> FeedRefusal("Live feed returned HTTP $code", creditsLeft = null)
    else -> null
}

/**
 * Anonymous access is 400 credits a day and a snapshot costs 4. Spend the budget where it is
 * useful — fresh positions while there is plenty left, a slow heartbeat once it runs low.
 */
internal fun pollIntervalMs(remainingCredits: Int?): Long = when {
    (remainingCredits ?: 400) >= 150 -> 60_000L
    (remainingCredits ?: 400) >= 40 -> 5 * 60_000L
    else -> 15 * 60_000L
}

/**
 * One `states/all` row, or null when the row is too short to describe an aircraft. The feed is a
 * positional array, so the only unusable row is a truncated one; a null or wrongly typed field is
 * a field the feed did not report, and dropping the whole aircraft over it would lose a real fix.
 * Kept off `org.json` so a malformed row has a test that runs on the JVM.
 */
internal fun stateFromRow(row: List<Any?>): LiveState? {
    if (row.size < 11) return null
    return LiveState(
        icao24 = row[0] as? String ?: "",
        callsign = (row[1] as? String ?: "").trim(),
        originCountry = row[2] as? String ?: "",
        lastContact = (row[4] as? Number)?.toLong() ?: 0L,
        lon = (row[5] as? Number)?.toDouble(),
        lat = (row[6] as? Number)?.toDouble(),
        baroAltitudeM = (row[7] as? Number)?.toDouble(),
        onGround = row[8] as? Boolean ?: false,
        velocityMs = (row[9] as? Number)?.toDouble(),
        headingDeg = (row[10] as? Number)?.toDouble(),
        verticalRateMs = (row.getOrNull(11) as? Number)?.toDouble(),
    )
}
