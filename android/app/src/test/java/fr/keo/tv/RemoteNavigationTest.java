package fr.keo.tv;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Tests unitaires déterministes (horloge injectée via paramètre {@code nowMs})
 * pour la logique de focus et de navigation carrousel/grille à la télécommande ({@link RemoteNavigationLogic}).
 */
public class RemoteNavigationTest {

    @Test
    public void liveListCarouselDownMovesSequentiallyAndPausesBeforeWrapping() {
        // Normal step before end
        RemoteNavigationLogic.CarouselStep s1 = RemoteNavigationLogic.stepCarouselDown(
                1, 5, 1, false, false, 0L, 1000L);
        assertEquals(2, s1.targetIndex);
        assertEquals(0L, s1.newBoundaryTimeMs);
        assertFalse(s1.wrapped);

        // First press on bottom boundary arms pause timer
        RemoteNavigationLogic.CarouselStep pause = RemoteNavigationLogic.stepCarouselDown(
                4, 5, 1, false, false, 0L, 5000L);
        assertEquals(-1, pause.targetIndex);
        assertEquals(5000L, pause.newBoundaryTimeMs);
        assertFalse(pause.wrapped);

        // Second press too early (< 1000ms) keeps waiting
        RemoteNavigationLogic.CarouselStep tooSoon = RemoteNavigationLogic.stepCarouselDown(
                4, 5, 1, false, false, 5000L, 5600L);
        assertEquals(-1, tooSoon.targetIndex);
        assertEquals(5000L, tooSoon.newBoundaryTimeMs);

        // Press after CAROUSEL_PAUSE_MS (1000ms) wraps to index 0
        RemoteNavigationLogic.CarouselStep wrap = RemoteNavigationLogic.stepCarouselDown(
                4, 5, 1, false, false, 5000L, 6100L);
        assertEquals(0, wrap.targetIndex);
        assertEquals(0L, wrap.newBoundaryTimeMs);
        assertTrue(wrap.wrapped);
    }

    @Test
    public void liveListCarouselUpMovesSequentiallyAndFocusesLiveSearchOnWrap() {
        RemoteNavigationLogic.CarouselStep s1 = RemoteNavigationLogic.stepCarouselUp(
                3, 5, 1, false, false, true, 0L, 1000L);
        assertEquals(2, s1.targetIndex);
        assertFalse(s1.wrapped);

        // Top boundary with live search bar visible: pause then focus live search
        RemoteNavigationLogic.CarouselStep pause = RemoteNavigationLogic.stepCarouselUp(
                0, 5, 1, false, false, true, 0L, 2000L);
        assertEquals(-1, pause.targetIndex);
        assertEquals(2000L, pause.newBoundaryTimeMs);
        assertFalse(pause.focusLiveSearch);

        RemoteNavigationLogic.CarouselStep toSearch = RemoteNavigationLogic.stepCarouselUp(
                0, 5, 1, false, false, true, 2000L, 3100L);
        assertEquals(-1, toSearch.targetIndex);
        assertTrue(toSearch.focusLiveSearch);
        assertTrue(toSearch.wrapped);

        // Top boundary without live search bar: wraps to last channel
        RemoteNavigationLogic.CarouselStep wrapBottom = RemoteNavigationLogic.stepCarouselUp(
                0, 5, 1, false, false, false, 2000L, 3100L);
        assertEquals(4, wrapBottom.targetIndex);
        assertTrue(wrapBottom.wrapped);
    }

    @Test
    public void vodGridCarouselDownPreservesColumnAndClampsOnShortLastRow() {
        // 12 items, span 5 -> rows: [0..4], [5..9], [10,11]
        // Column 4 on row 1 (index 9) moving down clamps to last item (11)
        RemoteNavigationLogic.CarouselStep stepToPartialRow = RemoteNavigationLogic.stepCarouselDown(
                4, 12, 5, true, false, 0L, 1000L);
        assertEquals(9, stepToPartialRow.targetIndex);

        RemoteNavigationLogic.CarouselStep clampEnd = RemoteNavigationLogic.stepCarouselDown(
                9, 12, 5, true, false, 0L, 1000L);
        assertEquals(11, clampEnd.targetIndex);

        // On last row (index 11 -> col 1), wrap returns to column 1 in first row (index 1)
        RemoteNavigationLogic.CarouselStep wrapCol = RemoteNavigationLogic.stepCarouselDown(
                11, 12, 5, true, false, 2000L, 3100L);
        assertEquals(1, wrapCol.targetIndex);
        assertTrue(wrapCol.wrapped);
    }

    @Test
    public void vodGridCarouselUpPreservesColumnWhenWrappingToLastRow() {
        // 12 items, span 5 -> lastRowStart = 10
        // From column 0 (index 0) wraps to index 10; from column 3 (index 3) clamps to 11
        RemoteNavigationLogic.CarouselStep wrapCol0 = RemoteNavigationLogic.stepCarouselUp(
                0, 12, 5, true, false, false, 1000L, 2100L);
        assertEquals(10, wrapCol0.targetIndex);
        assertTrue(wrapCol0.wrapped);

        RemoteNavigationLogic.CarouselStep wrapCol3 = RemoteNavigationLogic.stepCarouselUp(
                3, 12, 5, true, false, false, 1000L, 2100L);
        assertEquals(11, wrapCol3.targetIndex);
        assertTrue(wrapCol3.wrapped);
    }

    @Test
    public void searchModeDisablesWrapDownAndUpFocusesSearchFilter() {
        RemoteNavigationLogic.CarouselStep downAtEnd = RemoteNavigationLogic.stepCarouselDown(
                4, 5, 1, false, true, 1000L, 5000L);
        assertEquals(-1, downAtEnd.targetIndex);
        assertFalse(downAtEnd.wrapped);

        RemoteNavigationLogic.CarouselStep upAtTop = RemoteNavigationLogic.stepCarouselUp(
                0, 5, 1, false, true, false, 0L, 5000L);
        assertEquals(-1, upAtTop.targetIndex);
        assertTrue(upAtTop.focusSearchFilter);
    }

    @Test
    public void categoryCarouselWrapsBidirectionallyAfterPause() {
        // Stale boundary timestamp (> 2500ms) resets timer instead of wrapping
        RemoteNavigationLogic.CarouselStep staleDown = RemoteNavigationLogic.stepCategoryCarouselDown(
                3, 4, 1000L, 4000L);
        assertEquals(-1, staleDown.targetIndex);
        assertEquals(4000L, staleDown.newBoundaryTimeMs);

        RemoteNavigationLogic.CarouselStep validWrapDown = RemoteNavigationLogic.stepCategoryCarouselDown(
                3, 4, 4000L, 5100L);
        assertEquals(0, validWrapDown.targetIndex);
        assertTrue(validWrapDown.wrapped);

        RemoteNavigationLogic.CarouselStep pauseUp = RemoteNavigationLogic.stepCategoryCarouselUp(
                0, 4, 0L, 6000L);
        assertEquals(-1, pauseUp.targetIndex);
        assertEquals(6000L, pauseUp.newBoundaryTimeMs);

        RemoteNavigationLogic.CarouselStep validWrapUp = RemoteNavigationLogic.stepCategoryCarouselUp(
                0, 4, 6000L, 7100L);
        assertEquals(3, validWrapUp.targetIndex);
        assertTrue(validWrapUp.wrapped);
    }

    @Test
    public void focusGuardBlocksAccidentalNavLiveJumpFromContentZones() {
        assertTrue(RemoteNavigationLogic.shouldBlockUnexpectedNavLiveFocus(
                5000L, 1000L, "channels", "channels"));
        assertTrue(RemoteNavigationLogic.shouldBlockUnexpectedNavLiveFocus(
                5000L, 1000L, "categories", "categories"));
        assertTrue(RemoteNavigationLogic.shouldBlockUnexpectedNavLiveFocus(
                5000L, 1000L, null, "channels"));
    }

    @Test
    public void focusGuardAllowsIntentionalOrSidebarHeaderTransitions() {
        // Recent intentional sidebar transition (< 350ms)
        assertFalse(RemoteNavigationLogic.shouldBlockUnexpectedNavLiveFocus(
                5200L, 5000L, "categories", "categories"));
        // Navigating within sidebar or from header
        assertFalse(RemoteNavigationLogic.shouldBlockUnexpectedNavLiveFocus(
                5000L, 1000L, "sidebar", "categories"));
        assertFalse(RemoteNavigationLogic.shouldBlockUnexpectedNavLiveFocus(
                5000L, 1000L, "header", "categories"));
        // Already focused in sidebar
        assertFalse(RemoteNavigationLogic.shouldBlockUnexpectedNavLiveFocus(
                5000L, 1000L, null, "sidebar"));
    }

    @Test
    public void clampSelectionIndexPrefersMatchedIdAndClampsBounds() {
        assertEquals(3, RemoteNavigationLogic.clampSelectionIndex(1, 3, 10));
        assertEquals(4, RemoteNavigationLogic.clampSelectionIndex(4, -1, 10));
        assertEquals(9, RemoteNavigationLogic.clampSelectionIndex(25, -1, 10));
        assertEquals(0, RemoteNavigationLogic.clampSelectionIndex(-3, -1, 10));
        assertEquals(0, RemoteNavigationLogic.clampSelectionIndex(5, 2, 0));
    }
}
