package com.skyage.app.data

/**
 * Something the app has to say above the list, and whether it is a failure. The two are different
 * states, not two colours: a refused save is prose, a dead feed is a state with its own quiet
 * graphic, so the kind travels with the sentence instead of being guessed at the call site.
 */
data class Notice(val text: String, val isError: Boolean = false)

/**
 * Whether the feed was never reached at all. A DNS answer that fails mid-handoff, a timeout, a
 * refused connection and one the platform aborted are one thing to the user and one thing to a
 * retry. A server that answered — a rate limit, a bad gateway — is neither: it will say the same
 * thing again, and asking costs a credit, so the words and the retry both go through this one
 * predicate rather than two lists.
 *
 * Matched by family, not by class: `ConnectException` is a `SocketException` and the platform's
 * reset and abort messages arrive as the same, where listing `ConnectException` alone let
 * "Software caused connection abort" through to the user as if it were the feed's own words.
 */
internal fun isConnectionFailure(e: Exception): Boolean = when (e) {
    is java.net.UnknownHostException,   // no DNS answer
    is java.net.SocketException,        // refused, reset, aborted mid-connect
    is java.io.InterruptedIOException,  // timed out
    -> true
    else -> false
}

/**
 * What a failed refresh says. An unreached feed gets the sentence about the connection, because
 * there is nothing else to check; anything else has to name itself, because guessing "check your
 * connection" for a server that answered badly sends the user to fix something that is not broken.
 */
internal fun feedNotice(e: Exception): Notice = Notice(
    text = when {
        isConnectionFailure(e) -> "Can't reach the live feed. Check your connection."
        else -> e.message?.takeIf { it.isNotBlank() }
            ?: "Live positions are unavailable right now."
    },
    isError = true,
)
