package com.skyage.app

import com.skyage.app.data.*
import org.junit.Assert.assertEquals
import org.junit.Test

class SignalTest {
    @Test fun `padded numeric callsigns match but operational aliases stay distinct`() {
        assertEquals("SWR7", callsignKey(" swr0007 "))
        assertEquals("SWR07A", callsignKey("SWR07A"))
    }

    @Test fun `feed failure is not a statement about the aircraft`() {
        assertEquals("CHECKING", signalLabel(FeedStatus.CHECKING, null))
        assertEquals("FEED OFFLINE", signalLabel(FeedStatus.UNAVAILABLE, 10))
        assertEquals("NOT MATCHED", signalLabel(FeedStatus.AVAILABLE, null))
        assertEquals("LAST SEEN", signalLabel(FeedStatus.AVAILABLE, 10))
    }
}
