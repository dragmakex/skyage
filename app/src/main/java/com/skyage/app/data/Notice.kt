package com.skyage.app.data

/**
 * Something the app has to say above the list, and whether it is a failure. The two are different
 * states, not two colours: a refused save is prose, a dead feed is a state with its own quiet
 * graphic, so the kind travels with the sentence instead of being guessed at the call site.
 */
data class Notice(val text: String, val isError: Boolean = false)

/**
 * What a failed refresh says. A DNS answer that fails mid-handoff, a timeout and a refused
 * connection are one sentence because they are one thing to the user — the feed was not reached;
 * anything else has to name itself, because guessing "check your connection" for a server that
 * answered badly sends the user to fix something that is not broken.
 */
internal fun feedNotice(e: Exception): Notice = Notice(
    text = when (e) {
        is java.net.UnknownHostException,
        is java.net.SocketTimeoutException,
        is java.net.ConnectException,
        -> "Can't reach the live feed. Check your connection."
        else -> e.message?.takeIf { it.isNotBlank() }
            ?: "Live positions are unavailable right now."
    },
    isError = true,
)
