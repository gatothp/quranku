package com.quranku.app.viewmodel

import com.quranku.app.domain.model.BoundaryHint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Unit tests for [ReaderViewModel.computeNavigation] — the pure swipe-navigation logic.
 *
 * These tests run fully on the JVM and verify the following requirements:
 * - Requirement 2.1: Right-to-left swipe → next page (currentPage + 1)
 * - Requirement 2.2: Left-to-right swipe → previous page (currentPage - 1)
 * - Requirement 2.3: Next swipe at page 604 → stays on 604, emits LAST_PAGE
 * - Requirement 2.4: Previous swipe at page 1 → stays on 1, emits FIRST_PAGE
 *
 * Swipe threshold filtering (Requirement 2.5) is exercised in [ReaderViewModelThresholdTest].
 */
class ReaderViewModelSwipeTest {

    private fun nav(page: Int, direction: SwipeDirection) =
        ReaderViewModel.computeNavigation(page, direction)

    // ── NEXT (right-to-left swipe) ─────────────────────────────────────────────

    @Test
    fun `NEXT from page 1 advances to page 2`() {
        val (page, hint) = nav(1, SwipeDirection.NEXT)
        assertEquals(2, page)
        assertNull(hint)
    }

    @Test
    fun `NEXT from page 100 advances to page 101`() {
        val (page, hint) = nav(100, SwipeDirection.NEXT)
        assertEquals(101, page)
        assertNull(hint)
    }

    @Test
    fun `NEXT from page 603 advances to page 604`() {
        val (page, hint) = nav(603, SwipeDirection.NEXT)
        assertEquals(604, page)
        assertNull(hint)
    }

    @Test
    fun `NEXT from page 604 stays at 604 and emits LAST_PAGE boundary hint`() {
        val (page, hint) = nav(604, SwipeDirection.NEXT)
        assertEquals(604, page)
        assertEquals(BoundaryHint.LAST_PAGE, hint)
    }

    @Test
    fun `NEXT result page is always at most MAX_PAGE`() {
        for (p in 1..604) {
            val (page, _) = nav(p, SwipeDirection.NEXT)
            assert(page <= ReaderViewModel.MAX_PAGE) {
                "NEXT from page $p produced $page > MAX_PAGE"
            }
        }
    }

    @Test
    fun `NEXT result page is always at least MIN_PAGE`() {
        for (p in 1..604) {
            val (page, _) = nav(p, SwipeDirection.NEXT)
            assert(page >= ReaderViewModel.MIN_PAGE) {
                "NEXT from page $p produced $page < MIN_PAGE"
            }
        }
    }

    @Test
    fun `NEXT emits no boundary hint for pages 1 to 603`() {
        for (p in 1..603) {
            val (_, hint) = nav(p, SwipeDirection.NEXT)
            assertNull(hint, "Expected no boundary hint for NEXT from page $p, got $hint")
        }
    }

    @Test
    fun `NEXT emits LAST_PAGE boundary hint only at page 604`() {
        val (_, hint) = nav(604, SwipeDirection.NEXT)
        assertEquals(BoundaryHint.LAST_PAGE, hint)
    }

    // ── PREVIOUS (left-to-right swipe) ────────────────────────────────────────

    @Test
    fun `PREVIOUS from page 604 retreats to page 603`() {
        val (page, hint) = nav(604, SwipeDirection.PREVIOUS)
        assertEquals(603, page)
        assertNull(hint)
    }

    @Test
    fun `PREVIOUS from page 100 retreats to page 99`() {
        val (page, hint) = nav(100, SwipeDirection.PREVIOUS)
        assertEquals(99, page)
        assertNull(hint)
    }

    @Test
    fun `PREVIOUS from page 2 retreats to page 1`() {
        val (page, hint) = nav(2, SwipeDirection.PREVIOUS)
        assertEquals(1, page)
        assertNull(hint)
    }

    @Test
    fun `PREVIOUS from page 1 stays at page 1 and emits FIRST_PAGE boundary hint`() {
        val (page, hint) = nav(1, SwipeDirection.PREVIOUS)
        assertEquals(1, page)
        assertEquals(BoundaryHint.FIRST_PAGE, hint)
    }

    @Test
    fun `PREVIOUS result page is always at least MIN_PAGE`() {
        for (p in 1..604) {
            val (page, _) = nav(p, SwipeDirection.PREVIOUS)
            assert(page >= ReaderViewModel.MIN_PAGE) {
                "PREVIOUS from page $p produced $page < MIN_PAGE"
            }
        }
    }

    @Test
    fun `PREVIOUS result page is always at most MAX_PAGE`() {
        for (p in 1..604) {
            val (page, _) = nav(p, SwipeDirection.PREVIOUS)
            assert(page <= ReaderViewModel.MAX_PAGE) {
                "PREVIOUS from page $p produced $page > MAX_PAGE"
            }
        }
    }

    @Test
    fun `PREVIOUS emits no boundary hint for pages 2 to 604`() {
        for (p in 2..604) {
            val (_, hint) = nav(p, SwipeDirection.PREVIOUS)
            assertNull(hint, "Expected no boundary hint for PREVIOUS from page $p, got $hint")
        }
    }

    @Test
    fun `PREVIOUS emits FIRST_PAGE boundary hint only at page 1`() {
        val (_, hint) = nav(1, SwipeDirection.PREVIOUS)
        assertEquals(BoundaryHint.FIRST_PAGE, hint)
    }

    // ── min/max clamping formulas ──────────────────────────────────────────────

    @Test
    fun `NEXT computes min(currentPage + 1, 604) for all valid pages`() {
        for (p in 1..604) {
            val expected = minOf(p + 1, 604)
            val (page, _) = nav(p, SwipeDirection.NEXT)
            assertEquals(expected, page, "NEXT from page $p: expected min($p+1,604)=$expected, got $page")
        }
    }

    @Test
    fun `PREVIOUS computes max(currentPage - 1, 1) for all valid pages`() {
        for (p in 1..604) {
            val expected = maxOf(p - 1, 1)
            val (page, _) = nav(p, SwipeDirection.PREVIOUS)
            assertEquals(expected, page, "PREVIOUS from page $p: expected max($p-1,1)=$expected, got $page")
        }
    }

    // ── Boundary hint symmetry ────────────────────────────────────────────────

    @Test
    fun `NEXT from page 604 returns LAST_PAGE hint not FIRST_PAGE`() {
        val (_, hint) = nav(604, SwipeDirection.NEXT)
        assertEquals(BoundaryHint.LAST_PAGE, hint)
        assert(hint != BoundaryHint.FIRST_PAGE)
    }

    @Test
    fun `PREVIOUS from page 1 returns FIRST_PAGE hint not LAST_PAGE`() {
        val (_, hint) = nav(1, SwipeDirection.PREVIOUS)
        assertEquals(BoundaryHint.FIRST_PAGE, hint)
        assert(hint != BoundaryHint.LAST_PAGE)
    }

    // ── Swipe threshold constant ───────────────────────────────────────────────

    @Test
    fun `swipe threshold is a fixed 80dp, independent of screen width`() {
        assertEquals(80f, ReaderViewModel.SWIPE_THRESHOLD_DP, 1e-6f)
    }
}
