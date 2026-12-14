package me.zincbox.tscs.core.identity

import me.zincbox.tscs.core.identity.DeviceIdentityManager.Companion.DEFAULT_OBSCURITY_ORDER
import me.zincbox.tscs.core.identity.DeviceIdentityManager.Companion.isValidUuid
import me.zincbox.tscs.core.identity.DeviceIdentityManager.Companion.resolveWinner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceIdentityQuorumTest {

    private val uuidA = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    private val uuidB = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
    private val uuidC = "cccccccc-cccc-cccc-cccc-cccccccccccc"
    private val uuidD = "dddddddd-dddd-dddd-dddd-dddddddddddd"
    private val fallback = "ffffffff-ffff-ffff-ffff-ffffffffffff"

    private fun fallbackGen() = fallback

    // Helper: 4-element external slots list (bveCS, Hmmsim, media, Documents).
    private fun ext(
        bveCS: String? = null,
        hmmsim: String? = null,
        media: String? = null,
        docs: String? = null,
    ) = listOf(bveCS, hmmsim, media, docs)

    // ── UUID validation ────────────────────────────────────────────────

    @Test
    fun `valid UUID`() {
        assertTrue(isValidUuid("550e8400-e29b-41d4-a716-446655440000"))
        assertTrue(isValidUuid("AAAAAAAA-AAAA-AAAA-AAAA-AAAAAAAAAAAA"))
    }

    @Test
    fun `invalid UUID`() {
        assertFalse(isValidUuid(""))
        assertFalse(isValidUuid("not-a-uuid"))
        assertFalse(isValidUuid("550e8400-e29b-41d4-a716-44665544000"))  // too short
        assertFalse(isValidUuid("550e8400-e29b-41d4-a716-4466554400000")) // too long
    }

    // ── P1: DataStore confirmed + at least 1 external match ────────────

    @Test
    fun `P1 DataStore plus one external match`() {
        val result = resolveWinner(
            slot0 = uuidA,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidB),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P1 DataStore plus multiple externals match`() {
        val result = resolveWinner(
            slot0 = uuidA,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidA, media = uuidB, docs = uuidB),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P1 case insensitive`() {
        val result = resolveWinner(
            slot0 = uuidA.uppercase(),
            externalSlots = ext(media = uuidA),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    // ── P2: External majority (>= 2 of 4 agree) ───────────────────────

    @Test
    fun `P2 external 2 of 4 agree, DataStore differs`() {
        val result = resolveWinner(
            slot0 = uuidB,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidA, media = uuidC),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P2 external 3 of 4 agree`() {
        val result = resolveWinner(
            slot0 = null,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidA, media = uuidA, docs = uuidB),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P2 external 4 of 4 agree, no DataStore`() {
        val result = resolveWinner(
            slot0 = null,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidA, media = uuidA, docs = uuidA),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    // ── P3: DataStore confirmed alone ──────────────────────────────────

    @Test
    fun `P3 DataStore only, no externals`() {
        val result = resolveWinner(
            slot0 = uuidD,
            externalSlots = ext(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidD, result)
    }

    @Test
    fun `P3 DataStore differs from all external singletons`() {
        val result = resolveWinner(
            slot0 = uuidD,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidB, media = uuidC),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidD, result)
    }

    // ── P4: Single external slot by obscurity ──────────────────────────
    // Obscurity order: media [2] > docs [3] > bveCS [0] > hmmsim [1]

    @Test
    fun `P4 only media slot survives, most obscure wins`() {
        val result = resolveWinner(
            slot0 = null,
            externalSlots = ext(media = uuidC),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidC, result)
    }

    @Test
    fun `P4 docs and hmmsim both present, docs wins by obscurity`() {
        val result = resolveWinner(
            slot0 = null,
            externalSlots = ext(hmmsim = uuidB, docs = uuidA),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P4 bveCS and hmmsim, bveCS wins by obscurity`() {
        val result = resolveWinner(
            slot0 = null,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidB),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P4 only hmmsim slot survives, least obscure`() {
        val result = resolveWinner(
            slot0 = null,
            externalSlots = ext(hmmsim = uuidB),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidB, result)
    }

    // ── P5: Fallback generation ────────────────────────────────────────

    @Test
    fun `P5 all empty falls back to generator`() {
        val result = resolveWinner(
            slot0 = null,
            externalSlots = ext(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(fallback, result)
    }

    // ── Edge cases ─────────────────────────────────────────────────────

    @Test
    fun `invalid UUIDs in all slots are ignored`() {
        val result = resolveWinner(
            slot0 = "not-valid",
            externalSlots = ext(bveCS = "bad", hmmsim = "bad", media = uuidA),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `all invalid everywhere falls to generator`() {
        val result = resolveWinner(
            slot0 = "x",
            externalSlots = ext(bveCS = "y", hmmsim = "z", media = "w"),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(fallback, result)
    }

    @Test
    fun `P1 DataStore beats P2 external majority`() {
        val result = resolveWinner(
            slot0 = uuidB,
            externalSlots = ext(bveCS = uuidA, hmmsim = uuidA, media = uuidA, docs = uuidB),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidB, result)
    }
}
