package com.example.tvreader

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertParserTest {
    @Test
    fun stripsAlertOnSymbolHeaderAndParsesAlert() {
        val raw = "Alert on ETHUSD. ETHUSD.P · 5m chart : 14:30:00 IST Buyer's 1h AVWAP High ▲ @ 3200"
        assertEquals(
            "On 5 minutes chart, at 14:30, ETHUSD crossed above, Buyer's 1 hour AV wap High at 3200",
            cleanForSpeech(raw)
        )
    }

    @Test
    fun parsesStandardCryptoPerpAlertWithAvWapAndPauseBeforeBuyers() {
        val raw = "BTCUSDT.P · 5m chart : 14:30:00 IST Buyer's 1h AVWAP High ▲ @ 64350.50"
        assertEquals(
            "On 5 minutes chart, at 14:30, BTCUSDT crossed above, Buyer's 1 hour AV wap High at 64350.50",
            cleanForSpeech(raw)
        )
    }

    @Test
    fun parsesSellersWithPauseAndStandaloneDayWeekUnits() {
        val daily = "NIFTY1! · D chart : 09:15 Seller's D AVWAP Low ▼ @ 24100"
        assertEquals(
            "On Day chart, at 09:15, NIFTY1! crossed below, Seller's Day AV wap Low at 24100",
            cleanForSpeech(daily)
        )

        val weekly = "ETHUSDT.P · W chart : 12:00 W AVWAP ▲ @ 3200"
        assertEquals(
            "On Week chart, at 12:00, ETHUSDT crossed above Week AV wap at 3200",
            cleanForSpeech(weekly)
        )
    }

    @Test
    fun handlesSingularAndPluralTimeUnits() {
        assertEquals("1 minute", "1m".expandTimeUnits())
        assertEquals("5 minutes", "5m".expandTimeUnits())
        assertEquals("1 hour", "1h".expandTimeUnits())
        assertEquals("4 hours", "4h".expandTimeUnits())
        assertEquals("1 day", "1d".expandTimeUnits())
        assertEquals("2 days", "2d".expandTimeUnits())
        assertEquals("1 week", "1w".expandTimeUnits())
        assertEquals("2 weeks", "2w".expandTimeUnits())
        assertEquals("Day", "D".expandTimeUnits())
        assertEquals("Week", "W".expandTimeUnits())
    }

    @Test
    fun parsesFuturesForexAndExchangeTickers() {
        val futures = "NIFTY1! • 1m chart 09:15 VWAP ▼ @ 24,100.25"
        assertEquals(
            "On 1 minute chart, at 09:15, NIFTY1! crossed below Vwap at 24,100.25",
            cleanForSpeech(futures)
        )

        val forex = "EUR/USD . 4h chart: 08:00:00 UTC EMA (20) ▲ @ 1.0845"
        assertEquals(
            "On 4 hours chart, at 08:00, EUR USD crossed above EMA of 20 at 1.0845",
            cleanForSpeech(forex)
        )

        val nse = "RELIANCE.NS · 1d chart : 15:25 IST RSI (14) ▼ @ 2950"
        assertEquals(
            "On 1 day chart, at 15:25, RELIANCE.NS crossed below RSI of 14 at 2950",
            cleanForSpeech(nse)
        )
    }

    @Test
    fun omitsTimestampWhenIncludeTimeIsFalse() {
        val raw = "BTCUSDT.P · 5m chart : 14:30:00 IST Buyer's 1h AVWAP High ▲ @ 64350.50"
        assertEquals(
            "On 5 minutes chart, BTCUSDT crossed above, Buyer's 1 hour AV wap High at 64350.50",
            cleanForSpeech(raw, includeTime = false)
        )
    }

    @Test
    fun handlesFallbackFormatAndBlankInput() {
        assertEquals(
            "SOLUSDT at 12:45 crossed above 15 minutes AV wap band at 142.3",
            cleanForSpeech("SOLUSDT.P • 12:45 IST ▲ 15m AVWAP band @ 142.3")
        )
        assertEquals(
            "Buyer's 1 hour AV wap High crossed above at 24350",
            cleanForSpeech("Buyer's 1h AVWAP High ▲ @ 24350")
        )
        assertEquals("", cleanForSpeech("   .   "))
    }
}
