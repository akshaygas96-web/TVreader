package com.example.tvreader

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertParserTest {
    @Test
    fun parsesStandardCryptoPerpAlert() {
        val raw = "BTCUSDT.P · 5m chart : 14:30:00 IST Buyer's 1h AVWAP High ▲ @ 64350.50"
        assertEquals(
            "On 5 minutes chart, at 14:30, BTCUSDT crossed up Buyer's 1 hour Avwap High at 64350.50",
            cleanForSpeech(raw)
        )
    }

    @Test
    fun handlesSingularAndPluralTimeUnits() {
        assertEquals("1 minute", "1m".expandTimeUnits())
        assertEquals("5 minutes", "5m".expandTimeUnits())
        assertEquals("1 hour", "1h".expandTimeUnits())
        assertEquals("4 hours", "4h".expandTimeUnits())
        assertEquals("1 day", "1d".expandTimeUnits())
        assertEquals("2 weeks", "2w".expandTimeUnits())
    }

    @Test
    fun parsesFuturesForexAndExchangeTickers() {
        val futures = "NIFTY1! • 1m chart 09:15 VWAP ▼ @ 24,100.25"
        assertEquals(
            "On 1 minute chart, at 09:15, NIFTY1! crossed down Vwap at 24,100.25",
            cleanForSpeech(futures)
        )

        val forex = "EUR/USD . 4h chart: 08:00:00 UTC EMA (20) ▲ @ 1.0845"
        assertEquals(
            "On 4 hours chart, at 08:00, EUR USD crossed up EMA of 20 at 1.0845",
            cleanForSpeech(forex)
        )

        val nse = "RELIANCE.NS · 1d chart : 15:25 IST RSI (14) ▼ @ 2950"
        assertEquals(
            "On 1 day chart, at 15:25, RELIANCE.NS crossed down RSI of 14 at 2950",
            cleanForSpeech(nse)
        )
    }

    @Test
    fun omitsTimestampWhenIncludeTimeIsFalse() {
        val raw = "BTCUSDT.P · 5m chart : 14:30:00 IST Buyer's 1h AVWAP High ▲ @ 64350.50"
        assertEquals(
            "On 5 minutes chart, BTCUSDT crossed up Buyer's 1 hour Avwap High at 64350.50",
            cleanForSpeech(raw, includeTime = false)
        )
    }

    @Test
    fun handlesFallbackFormatAndBlankInput() {
        assertEquals(
            "SOLUSDT at 12:45 crossed up 15 minutes Avwap band at 142.3",
            cleanForSpeech("SOLUSDT.P • 12:45 IST ▲ 15m AVWAP band @ 142.3")
        )
        assertEquals("", cleanForSpeech("   .   "))
    }
}
