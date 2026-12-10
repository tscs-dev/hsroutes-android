package me.zincbox.tscs.core.identity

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

    // ── P1: Modern Slots 1-3 majority (>= 2) ──────────────────────────

    @Test
    fun `P1 modern slots 2 of 3 agree`() {
        val result = resolveWinner(
            slot0 = uuidB,
            modernSlots = listOf(uuidA, uuidA, uuidC),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P1 modern slots 3 of 3 agree`() {
        val result = resolveWinner(
            slot0 = uuidB,
            modernSlots = listOf(uuidA, uuidA, uuidA),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P1 case insensitive`() {
        val result = resolveWinner(
            slot0 = null,
            modernSlots = listOf(uuidA.uppercase(), uuidA, null),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    // ── P2: Slot 0 + Slots 1-3 majority (>= 2) ───────────────────────

    @Test
    fun `P2 slot0 and one modern slot agree`() {
        val result = resolveWinner(
            slot0 = uuidA,
            modernSlots = listOf(uuidA, uuidB, uuidC),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P2 all different modern slots, slot0 matches one`() {
        val result = resolveWinner(
            slot0 = uuidB,
            modernSlots = listOf(uuidA, uuidB, uuidC),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidB, result)
    }

    // ── P3: Legacy votes by frequency ──────────────────────────────────

    @Test
    fun `P3 legacy votes majority`() {
        val result = resolveWinner(
            slot0 = null,
            modernSlots = listOf(null, null, null),
            legacyVotes = listOf(uuidA, uuidB, uuidA, uuidA),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `P3 single legacy vote`() {
        val result = resolveWinner(
            slot0 = null,
            modernSlots = listOf(null, null, null),
            legacyVotes = listOf(uuidC),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidC, result)
    }

    // ── P4: Single surviving modern slot ───────────────────────────────

    @Test
    fun `P4 slot0 is the only survivor`() {
        val result = resolveWinner(
            slot0 = uuidD,
            modernSlots = listOf(null, null, null),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidD, result)
    }

    @Test
    fun `P4 single modern external slot survives`() {
        val result = resolveWinner(
            slot0 = null,
            modernSlots = listOf(null, uuidC, null),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidC, result)
    }

    // ── P5: Fresh generation ───────────────────────────────────────────

    @Test
    fun `P5 all empty falls back to generator`() {
        val result = resolveWinner(
            slot0 = null,
            modernSlots = listOf(null, null, null),
            legacyVotes = emptyList(),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(fallback, result)
    }

    // ── Edge cases ─────────────────────────────────────────────────────

    @Test
    fun `invalid UUIDs in slots are ignored`() {
        val result = resolveWinner(
            slot0 = "not-valid",
            modernSlots = listOf("bad", "bad", null),
            legacyVotes = listOf(uuidA),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(uuidA, result)
    }

    @Test
    fun `all invalid everywhere falls to generator`() {
        val result = resolveWinner(
            slot0 = "x",
            modernSlots = listOf("y", "z", "w"),
            legacyVotes = listOf("also-bad"),
            fallbackGenerator = ::fallbackGen,
        )
        assertEquals(fallback, result)
    }
}
