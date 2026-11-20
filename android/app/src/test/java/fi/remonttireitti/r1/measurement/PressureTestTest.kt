package fi.remonttireitti.r1.measurement

import java.time.Instant
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tiiveys- ja tyhjiöintikokeen arvion testit (sama logiikka kuin verkko-UI). */
class PressureTestTest {

    private val start = Instant.parse("2026-11-20T10:00:00.000Z").toEpochMilli()

    @Test
    fun `legacy baseline is the low channel`() {
        val parsed = PressureTest.parseBaseline(
            buildJsonObject {
                put("pressure", 10.2)
                put("temperature", 21.0)
                put("at", iso(start))
            },
        )
        assertEquals(10.2, parsed?.low?.pressure)
        assertEquals(iso(start), parsed?.low?.at)
        assertNull(parsed?.high)
    }

    @Test
    fun `missing pressure channels default to low only`() {
        assertEquals(PressureTest.Channels(true, false), PressureTest.channelsOf(null))
    }

    @Test
    fun `both channels false falls back to low`() {
        val project = project(channels = buildJsonObject {
            put("low", false)
            put("high", false)
        })
        assertEquals(PressureTest.Channels(true, false), PressureTest.channelsOf(project))
    }

    @Test
    fun `tightness slow drop is pass`() {
        val end = start + 3600_000
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Tightness,
            samples = listOf(
                sample(start, pLow = 10.0, tSuction = 20.0),
                sample(end, pLow = 9.97, tSuction = 20.0),
            ),
            baseline = baseline(lowPressure = 10.0, temperature = 20.0, at = start),
            channels = PressureTest.Channels(low = true, high = false),
            nowMs = end + 60_000,
        )
        assertEquals(PressureTest.Verdict.Pass, result.verdict)
        assertEquals("Tiivis", result.label)
        assertEquals(3600.0, result.durationSeconds)
        assertTrue(-(result.channels[0].correctedChangeBar ?: 0.0) < PressureTest.MAX_DROP_BAR)
        assertTrue(result.summary.contains(PressureTest.toleranceLabel()))
        assertTrue(result.notes.any { it.startsWith("ΔT") })
        assertEquals("−30,0 mbar (lasku)", PressureTest.formatChange(-0.03, "mbar"))
    }

    @Test
    fun `tightness fast drop on high channel is fail`() {
        val end = start + 3600_000
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Tightness,
            samples = listOf(
                sample(start, pLow = 10.0, pHigh = 20.0, tSuction = 20.0),
                sample(end, pLow = 9.97, pHigh = 18.0, tSuction = 20.0),
            ),
            baseline = baseline(lowPressure = 10.0, highPressure = 20.0, at = start),
            channels = PressureTest.Channels(low = true, high = true),
            nowMs = end,
        )
        assertEquals(PressureTest.Verdict.Fail, result.verdict)
        assertEquals("Ei tiivis", result.label)
        assertEquals(PressureTest.Verdict.Fail, result.channels.first { it.channel == "high" }.verdict)
        assertEquals(PressureTest.Verdict.Pass, result.channels.first { it.channel == "low" }.verdict)
    }

    @Test
    fun `tightness shorter than minimum is incomplete`() {
        val end = start + (PressureTest.MIN_DURATION_SECONDS - 10) * 1000L
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Tightness,
            samples = listOf(sample(start, pLow = 10.0, tLiquid = 21.0), sample(end, pLow = 10.0, tLiquid = 21.0)),
            baseline = PressureTest.parseBaseline(
                buildJsonObject {
                    put("pressure", 10.0)
                    put("at", iso(start))
                },
            ),
            channels = PressureTest.Channels(true, false),
            nowMs = end,
        )
        assertEquals(PressureTest.Verdict.Incomplete, result.verdict)
        assertEquals("Ei vielä arvioitavissa", result.label)
    }

    @Test
    fun `tightness temperature rise is compensated`() {
        val end = start + 3600_000
        val startTemp = 20.0
        val endTemp = 30.0
        val startAbs = 10.0 + PressureTest.ATMOSPHERE_BAR
        val endBarG = startAbs * ((endTemp + 273.15) / (startTemp + 273.15)) - PressureTest.ATMOSPHERE_BAR
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Tightness,
            samples = listOf(
                sample(start, pLow = 10.0, tSuction = startTemp),
                sample(end, pLow = endBarG, tSuction = endTemp),
            ),
            baseline = baseline(lowPressure = 10.0, temperature = startTemp, at = start),
            channels = PressureTest.Channels(true, false),
            nowMs = end,
        )
        assertEquals(result.summary, PressureTest.Verdict.Pass, result.verdict)
        assertTrue(result.notes.any { it.contains("ΔT") })
        assertTrue(result.notes.any { it.contains("raaka muutos") && it.contains("lämpötilakorjattu muutos") })
    }

    @Test
    fun `vacuum hold is pass`() {
        val end = start + 180_000
        val samples = (0..18).map { step ->
            val t = start + step * 10_000L
            sample(t, vacuum = if (step < 3) 20.0 else 0.8, tSuction = 22.0)
        }
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Vacuum,
            samples = samples,
            baseline = PressureTest.parseBaseline(
                buildJsonObject {
                    put("at", iso(start))
                    put("pressure", 20.0)
                },
            ),
            channels = PressureTest.Channels(true, false),
            nowMs = end,
        )
        assertEquals(result.summary, PressureTest.Verdict.Pass, result.verdict)
        assertEquals("Pitää", result.label)
    }

    @Test
    fun `vacuum rise after target is leak`() {
        val samples = (0..18).map { step ->
            val mbar = when {
                step < 3 -> 20.0
                step < 10 -> 0.8
                else -> 8.0
            }
            sample(start + step * 10_000L, vacuum = mbar)
        }
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Vacuum,
            samples = samples,
            baseline = PressureTest.parseBaseline(buildJsonObject { put("at", iso(start)) }),
            channels = PressureTest.Channels(true, false),
            nowMs = start + 180_000,
        )
        assertEquals(result.summary, PressureTest.Verdict.Fail, result.verdict)
        assertEquals("Vuoto", result.label)
    }

    @Test
    fun `vacuum high residual is moisture`() {
        val end = start + 180_000
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Vacuum,
            samples = listOf(sample(start, vacuum = 120.0), sample(end, vacuum = 80.0)),
            baseline = PressureTest.parseBaseline(buildJsonObject { put("at", iso(start)) }),
            channels = PressureTest.Channels(true, false),
            nowMs = end,
        )
        assertEquals(PressureTest.Verdict.Moisture, result.verdict)
        assertEquals("Kosteus", result.label)
    }

    @Test
    fun `vacuum without gauge is incomplete`() {
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Vacuum,
            samples = listOf(sample(start, pLow = 3.0, tSuction = 21.0)),
            baseline = PressureTest.parseBaseline(buildJsonObject { put("at", iso(start)) }),
            channels = PressureTest.Channels(true, false),
            nowMs = start + 1000,
        )
        assertEquals(PressureTest.Verdict.Incomplete, result.verdict)
        assertTrue(result.summary.contains("alipainemittari"))
    }

    @Test
    fun `missing baseline asks to start recording`() {
        val result = PressureTest.evaluate(
            kind = PressureTest.Kind.Tightness,
            samples = listOf(sample(start, pLow = 10.0)),
            baseline = null,
            channels = PressureTest.Channels(true, false),
            nowMs = start + 1000,
        )
        assertEquals(PressureTest.Verdict.Incomplete, result.verdict)
        assertTrue(result.summary.contains("Aloita tallennus"))
    }

    @Test
    fun `first readings at recording start become the baseline`() {
        val at = iso(start)
        val built = PressureTest.buildBaseline(
            kind = PressureTest.Kind.Tightness,
            channels = PressureTest.Channels(true, true),
            at = at,
            pLowBarG = 8.5,
            pHighBarG = 16.0,
            vacuumMbar = null,
            temperature = 21.0,
        )
        val parsed = PressureTest.parseBaseline(built)
        assertEquals(8.5, parsed?.low?.pressure)
        assertEquals(16.0, parsed?.high?.pressure)
        assertEquals(at, parsed?.at)
        assertTrue(PressureTest.isComplete(parsed, PressureTest.Kind.Tightness, PressureTest.Channels(true, true)))
    }

    @Test
    fun `later sample only fills a missing channel`() {
        val startAt = iso(start)
        val first = PressureTest.parseBaseline(
            PressureTest.buildBaseline(
                kind = PressureTest.Kind.Tightness,
                channels = PressureTest.Channels(true, true),
                at = startAt,
                pLowBarG = 8.5,
                pHighBarG = null,
                vacuumMbar = null,
                temperature = 21.0,
            ),
        )
        assertFalse(PressureTest.isComplete(first, PressureTest.Kind.Tightness, PressureTest.Channels(true, true)))
        val merged = PressureTest.parseBaseline(
            PressureTest.mergeFirstReadings(
                existing = first,
                kind = PressureTest.Kind.Tightness,
                channels = PressureTest.Channels(true, true),
                at = iso(start + 10_000),
                pLowBarG = 9.9,
                pHighBarG = 16.0,
                vacuumMbar = null,
                temperature = 22.0,
            ),
        )
        assertEquals(8.5, merged?.low?.pressure)
        assertEquals(16.0, merged?.high?.pressure)
        assertEquals(startAt, merged?.at)
        assertTrue(PressureTest.isComplete(merged, PressureTest.Kind.Tightness, PressureTest.Channels(true, true)))
    }

    @Test
    fun `vacuum baseline is the start vacuum`() {
        val at = iso(start)
        val parsed = PressureTest.parseBaseline(
            PressureTest.buildBaseline(
                kind = PressureTest.Kind.Vacuum,
                channels = PressureTest.Channels(true, false),
                at = at,
                pLowBarG = 3.0,
                pHighBarG = 10.0,
                vacuumMbar = 4.2,
                temperature = 19.0,
            ),
        )
        assertEquals(4.2, parsed?.low?.pressure)
        assertNull(parsed?.high)
        assertTrue(PressureTest.isComplete(parsed, PressureTest.Kind.Vacuum, PressureTest.Channels(true, false)))
    }

    private fun iso(ms: Long): String = Instant.ofEpochMilli(ms).toString()

    private fun sample(
        tMillis: Long,
        pLow: Double? = null,
        pHigh: Double? = null,
        vacuum: Double? = null,
        tSuction: Double? = null,
        tLiquid: Double? = null,
    ) = PressureTest.Sample(
        tMillis = tMillis,
        pLowBarG = pLow,
        pHighBarG = pHigh,
        vacuumMbar = vacuum,
        tSuctionC = tSuction,
        tLiquidC = tLiquid,
    )

    private fun baseline(
        lowPressure: Double? = null,
        highPressure: Double? = null,
        temperature: Double? = null,
        at: Long,
    ): PressureTest.Baseline {
        val obj = buildJsonObject {
            put("at", iso(at))
            if (temperature != null) put("temperature", temperature)
            if (lowPressure != null) {
                putJsonObject("low") {
                    put("pressure", lowPressure)
                    if (temperature != null) put("temperature", temperature)
                    put("at", iso(at))
                }
            }
            if (highPressure != null) {
                putJsonObject("high") {
                    put("pressure", highPressure)
                    if (temperature != null) put("temperature", temperature)
                    put("at", iso(at))
                }
            }
        }
        return PressureTest.parseBaseline(obj)!!
    }

    private fun project(channels: kotlinx.serialization.json.JsonObject? = null) =
        fi.remonttireitti.r1.data.R1Project(
            id = "p1",
            name = "koe",
            testPressureChannels = channels,
        )
}
