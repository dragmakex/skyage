package com.skyage.app.ui.passport

import java.time.LocalDate

/**
 * The machine-readable zone at the foot of a passport's data page: ICAO 9303 part 5, TD3 layout,
 * two lines of exactly 44 characters in which every field carries its own check digit and the pair
 * is sealed by a composite one.
 *
 * It is print, not interface — the same zone every border officer's reader skips over — so it is
 * built from the log and never read out by TalkBack. The document number is derived rather than
 * invented: the day the log began and how many flights it holds, which is all the log can prove.
 */

private const val LINE = 44
private const val FILL = '<'
private const val ISSUER = "SKY"
private const val SURNAME = "SKYAGE"
private const val GIVEN = "VOYAGE"
private const val PERSONAL = "SKYAGE"

/** `<7,3,1>` over 0–9, A–Z as 10–35, everything else zero — the weighting ICAO 9303 prescribes. */
private val WEIGHTS = intArrayOf(7, 3, 1)

internal fun mrzCheckDigit(value: CharSequence): Int {
    var sum = 0
    value.forEachIndexed { index, c ->
        val digit = when (c) {
            in '0'..'9' -> c - '0'
            in 'A'..'Z' -> c - 'A' + 10
            else -> 0
        }
        sum += digit * WEIGHTS[index % WEIGHTS.size]
    }
    return sum % 10
}

/** A field is filled to its width with `<`; anything longer is cut, as the spec requires. */
private fun field(value: String, width: Int): String =
    value.uppercase().take(width).padEnd(width, FILL)

/** `yymmdd` — the only date form the zone carries, and the reason a page prints no century. */
private fun mrzDate(day: LocalDate): String = buildString {
    append((day.year % 100).toString().padStart(2, '0'))
    append(day.monthValue.toString().padStart(2, '0'))
    append(day.dayOfMonth.toString().padStart(2, '0'))
}

/** One page of the zone, ready to print. */
internal data class Mrz(val first: String, val second: String) {
    val lines: List<String> get() = listOf(first, second)
}

/**
 * The zone for one log. The two dates are the first and the last day in it: a passport prints a
 * birth date and an expiry, this page prints the span the log actually covers, because a date the
 * app did not record would be a claim it cannot back.
 */
internal fun mrz(serial: String, first: LocalDate, last: LocalDate): Mrz {
    val number = field(serial, 9)
    val numberCheck = mrzCheckDigit(number)
    val birth = mrzDate(first)
    val birthCheck = mrzCheckDigit(birth)
    val expiry = mrzDate(last)
    val expiryCheck = mrzCheckDigit(expiry)
    val personal = field(PERSONAL, 14)
    val personalCheck = mrzCheckDigit(personal)
    val composite = mrzCheckDigit(
        number + numberCheck + birth + birthCheck + expiry + expiryCheck + personal + personalCheck,
    )
    return Mrz(
        first = field("P<$ISSUER$SURNAME<<$GIVEN", LINE),
        second = buildString {
            append(number)
            append(numberCheck)
            append(ISSUER)
            append(birth)
            append(birthCheck)
            append(FILL) // sex: the app never asks, so the zone says unspecified
            append(expiry)
            append(expiryCheck)
            append(personal)
            append(personalCheck)
            append(composite)
        },
    )
}

/**
 * What the page prints as its serial: the day the log opened (`yymmdd`) and its flight count
 * (`000`). Two logs that agree on both are the same log for the purpose of a document number.
 */
internal fun serialFor(first: LocalDate, flights: Int): String =
    mrzDate(first) + flights.coerceIn(0, 999).toString().padStart(3, '0')
