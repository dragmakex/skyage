package com.skyage.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.ceil

internal const val MAX_POSITION_AGE_SECONDS = 60L
private const val CACHE_MS = 60_000L
private const val REQUEST_SPACING_MS = 1_000L
private const val EXHAUSTED_RETRY_MS = 15 * 60_000L
private const val CALLSIGNS_PER_BATCH = 50

/** Followed aircraft only. A failed batch never publishes or caches a partial snapshot. */
class AdsbLolClient internal constructor(
    private val clock: () -> Long,
    private val request: suspend (List<String>) -> FeedResponse,
    private val pause: suspend (Long) -> Unit,
) {
    constructor() : this(System::currentTimeMillis, ::fetchAircraft, { delay(it) })

    private data class Cache(val scope: Set<String>, val at: Long, val states: List<LiveState>)

    private val mutex = Mutex()
    @Volatile private var cache: Cache? = null
    @Volatile private var limits = FeedLimits()
    @Volatile private var batchCount = 1
    private var nextRequestAt = 0L

    fun pollIntervalMs(): Long = limits.interval(clock(), batchCount)

    /** Force bypasses the scope cache, never a provider cooldown or an exhausted quota. */
    suspend fun snapshot(callsigns: Collection<String>, force: Boolean = false): List<LiveState> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val aliases = callsignAliases(callsigns)
                if (aliases.isEmpty()) return@withLock emptyList()
                val scope = aliases.mapTo(sortedSetOf(), ::callsignKey)
                val now = clock()
                limits.refusal(now)?.let { throw it }
                val cached = cache
                if (!force && cached != null && cached.scope == scope &&
                    now >= cached.at && now - cached.at < CACHE_MS
                ) return@withLock cached.states

                val batches = aliases.chunked(CALLSIGNS_PER_BATCH)
                batchCount = batches.size
                val states = ArrayList<LiveState>()
                for (batch in batches) {
                    val wait = nextRequestAt - clock()
                    if (wait > 0) pause(wait)
                    currentCoroutineContext().ensureActive()
                    limits.refusal(clock())?.let { throw it }
                    nextRequestAt = clock() + REQUEST_SPACING_MS
                    val response = request(batch)
                    currentCoroutineContext().ensureActive()
                    val receivedAt = clock()
                    limits = limits.observe(response, receivedAt)
                    refusalFor(response.status, limits.remainingAt(receivedAt))?.let { throw it }
                    for (state in decodeSnapshot(response.root, receivedAt)) {
                        if (callsignKey(state.callsign) in scope) states.add(state)
                    }
                }
                cache = Cache(scope, clock(), states)
                states
            }
        }
}

/** Injectable transport result keeps socket and Android JSON machinery outside JVM policy tests. */
internal data class FeedResponse(
    val status: Int,
    val headers: Map<String, String> = emptyMap(),
    val root: Map<String, Any?> = emptyMap(),
)

private fun fetchAircraft(callsigns: List<String>): FeedResponse {
    val url = "https://api.adsb.lol/v2/callsign/${callsigns.joinToString(",")}"
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15_000
        readTimeout = 20_000
        setRequestProperty("Accept", "application/json")
        setRequestProperty("User-Agent", "Skyage/0.1 (Android)")
    }
    try {
        val status = conn.responseCode
        val headers = listOf("X-RateLimit-Remaining", "X-RateLimit-Reset", "Retry-After")
            .mapNotNull { name -> conn.getHeaderField(name)?.let { name to it } }.toMap()
        if (status !in 200..299) return FeedResponse(status, headers)
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val root = try {
            val json = JSONObject(body)
            val aircraft = json.opt("ac")
            mapOf(
                "now" to json.opt("now"),
                "ac" to if (aircraft is JSONArray) {
                    (0 until aircraft.length()).map { index ->
                        val row = aircraft.optJSONObject(index)
                        row?.let { obj ->
                            obj.keys().asSequence().associateWith { key ->
                                obj.opt(key).takeUnless { it == JSONObject.NULL }
                            }
                        }
                    }
                } else aircraft,
            )
        } catch (e: JSONException) {
            throw IOException("Live feed returned malformed JSON.", e)
        }
        return FeedResponse(status, headers, root)
    } finally {
        conn.disconnect()
    }
}

/** All equivalent numeric ICAO callsigns; alphanumeric radio callsigns remain exact. */
internal fun callsignAliases(callsigns: Collection<String>): List<String> {
    val aliases = sortedSetOf<String>()
    for (raw in callsigns) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        require(trimmed.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }) {
            "Invalid callsign. Use ASCII letters and numbers only."
        }
        val key = callsignKey(trimmed.uppercase(Locale.ROOT))
        val digits = key.drop(3)
        if (key.take(3).all { it in 'A'..'Z' } &&
            digits.length in 1..4 && digits.all { it in '0'..'9' }
        ) {
            for (width in digits.length..4) aliases.add(key.take(3) + digits.padStart(width, '0'))
        } else {
            aliases.add(key)
        }
    }
    return aliases.toList()
}

internal class FeedRefusal(message: String, val quotaExhausted: Boolean = false) : IOException(message)

internal fun refusalFor(code: Int, remainingRequests: Int? = null): FeedRefusal? = when {
    code == 429 && remainingRequests == 0 ->
        FeedRefusal("Live feed limit reached. Try again later.", quotaExhausted = true)
    code == 429 -> FeedRefusal("Live feed is rate limited. Try again shortly.")
    code !in 200..299 -> FeedRefusal("Live feed returned HTTP $code")
    else -> null
}

/** A missing header preserves known limits; only an elapsed reset expires the old quota. */
internal data class FeedLimits(
    val remaining: Int? = null,
    val resetAtMs: Long? = null,
    val cooldownUntilMs: Long = 0L,
) {
    fun remainingAt(nowMs: Long): Int? =
        remaining.takeUnless { resetAtMs != null && nowMs >= resetAtMs }

    fun interval(nowMs: Long, requestsPerSnapshot: Int = 1): Long = pollIntervalMs(
        remaining, nowMs, resetAtMs, cooldownUntilMs, requestsPerSnapshot,
    )

    fun refusal(nowMs: Long): FeedRefusal? = when {
        remainingAt(nowMs) == 0 -> refusalFor(429, 0)
        nowMs < cooldownUntilMs -> refusalFor(429, remainingAt(nowMs))
        else -> null
    }

    fun observe(response: FeedResponse, nowMs: Long): FeedLimits {
        val headers = response.headers.mapKeys { it.key.lowercase(Locale.ROOT) }
        val reportedRemaining = headers["x-ratelimit-remaining"]?.trim()?.toIntOrNull()
            ?.takeIf { it >= 0 }
        val reportedReset = headers["x-ratelimit-reset"]?.trim()?.toLongOrNull()
            ?.takeIf { it >= 0 && it <= (Long.MAX_VALUE - nowMs) / 1_000L }
            ?.let { nowMs + it * 1_000L }
        val oldReset = resetAtMs?.takeIf { it > nowMs }
        val nextRemaining = reportedRemaining ?: remainingAt(nowMs)
        var nextReset = reportedReset ?: oldReset
        if (nextRemaining == 0 && nextReset == null) nextReset = nowMs + EXHAUSTED_RETRY_MS
        val retryAt = retryAfterAtMs(headers["retry-after"], nowMs)
        val nextCooldown = maxOf(
            cooldownUntilMs,
            retryAt ?: if (response.status == 429) nowMs + CACHE_MS else 0L,
            if (response.status == 429) nowMs + REQUEST_SPACING_MS else 0L,
        )
        return FeedLimits(nextRemaining, nextReset, nextCooldown)
    }
}

/** X-RateLimit-Reset is a delay in seconds; Retry-After is a delay or an HTTP-date. */
internal fun retryAfterAtMs(value: String?, nowMs: Long): Long? {
    val text = value?.trim() ?: return null
    text.toLongOrNull()?.let { seconds ->
        return if (seconds >= 0 && seconds <= (Long.MAX_VALUE - nowMs) / 1_000L)
            nowMs + seconds * 1_000L else null
    }
    return try {
        ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            .coerceAtLeast(nowMs)
    } catch (_: DateTimeParseException) {
        null
    } catch (_: ArithmeticException) {
        null
    }
}

/** Adaptive cadence is a floor, extended by the provider's cooldown and remaining reset window. */
internal fun pollIntervalMs(
    remainingRequests: Int?,
    nowMs: Long = 0L,
    resetAtMs: Long? = null,
    cooldownUntilMs: Long = 0L,
    requestsPerSnapshot: Int = 1,
): Long {
    val remaining = remainingRequests.takeUnless { resetAtMs != null && nowMs >= resetAtMs }
    val adaptive = when {
        remaining == null || remaining >= 150 -> 60_000L
        remaining >= 40 -> 5 * 60_000L
        else -> EXHAUSTED_RETRY_MS
    }
    val resetWindow = (resetAtMs?.minus(nowMs) ?: 0L).coerceAtLeast(0L)
    val quotaPacing = when {
        remaining == 0 -> if (resetWindow > 0) resetWindow else EXHAUSTED_RETRY_MS
        remaining != null && remaining > 0 ->
            ceil(resetWindow.toDouble() * requestsPerSnapshot / remaining).toLong()
        else -> 0L
    }
    return maxOf(adaptive, quotaPacing, (cooldownUntilMs - nowMs).coerceAtLeast(0L))
}

/** Structural root errors are failures, not an apparently successful empty feed. */
internal fun decodeSnapshot(root: Map<String, Any?>, receivedAtMs: Long): List<LiveState> {
    val nowMs = finiteNumber(root["now"])?.takeIf { it > 0 && it < Long.MAX_VALUE.toDouble() }
        ?: throw IOException("Live feed returned an invalid snapshot time.")
    val aircraft = root["ac"] as? List<*>
        ?: throw IOException("Live feed returned an invalid aircraft list.")
    return aircraft.mapNotNull { row ->
        if (row !is Map<*, *>) return@mapNotNull null
        stateFromAircraft(row, nowMs, receivedAtMs)
    }
}

/** Position age belongs to seen_pos, never seen or an estimated lastPosition. */
internal fun stateFromAircraft(
    row: Map<*, *>,
    responseNowMs: Double,
    receivedAtMs: Long = responseNowMs.toLong(),
): LiveState? {
    val callsign = (row["flight"] as? String)?.trim()?.uppercase(Locale.ROOT)
        ?.takeIf { it.isNotEmpty() && it.all { ch -> ch in 'A'..'Z' || ch in '0'..'9' } }
        ?: return null
    val lat = finiteNumber(row["lat"])?.takeIf { it in -90.0..90.0 }
    val lon = finiteNumber(row["lon"])?.takeIf { it in -180.0..180.0 }
    val positionSeen = finiteNumber(row["seen_pos"])?.takeIf { it >= 0 }
    val positionAtMs = positionSeen?.let { responseNowMs - it * 1_000.0 }
    val positionAge = positionAtMs?.let { (receivedAtMs - it) / 1_000.0 }
    val hasPosition = lat != null && lon != null && positionAge != null &&
        positionAge in 0.0..MAX_POSITION_AGE_SECONDS.toDouble()
    val seen = finiteNumber(row["seen"])?.takeIf { it >= 0 }
    val contactAtMs = if (hasPosition) positionAtMs else seen?.let { responseNowMs - it * 1_000.0 }
    val altitude = finiteNumber(row["alt_baro"])
    return LiveState(
        icao24 = (row["hex"] as? String).orEmpty(),
        callsign = callsign,
        originCountry = "",
        lat = lat.takeIf { hasPosition },
        lon = lon.takeIf { hasPosition },
        baroAltitudeM = altitude?.times(0.3048),
        velocityMs = finiteNumber(row["gs"])?.takeIf { it >= 0 }?.times(1852.0 / 3600.0),
        headingDeg = finiteNumber(row["track"])?.takeIf { it in 0.0..360.0 },
        verticalRateMs = finiteNumber(row["baro_rate"])?.times(0.3048 / 60.0),
        onGround = when {
            row["alt_baro"] == "ground" -> true
            altitude != null -> false
            else -> null
        },
        lastContact = contactAtMs?.takeIf { it >= 0 && it < Long.MAX_VALUE.toDouble() }
            ?.div(1_000.0)?.toLong() ?: 0L,
    )
}

private fun finiteNumber(value: Any?): Double? = (value as? Number)?.toDouble()?.takeIf { it.isFinite() }
