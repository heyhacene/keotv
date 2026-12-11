package fr.keo.tv;

/**
 * Pure navigation, focus-guard, and carousel wrap calculations extracted from {@link MainActivity}
 * so D-Pad remote behavior can be unit-tested deterministically without Android UI instrumentation.
 */
final class RemoteNavigationLogic {

    static final long CAROUSEL_PAUSE_MS = 1000L;
    static final long CAROUSEL_RESET_WINDOW_MS = 2500L;
    static final long SIDEBAR_INTENTIONAL_WINDOW_MS = 350L;

    static final class CarouselStep {
        final int targetIndex;
        final long newBoundaryTimeMs;
        final boolean wrapped;
        final boolean focusLiveSearch;
        final boolean focusSearchFilter;

        CarouselStep(int targetIndex, long newBoundaryTimeMs, boolean wrapped,
                     boolean focusLiveSearch, boolean focusSearchFilter) {
            this.targetIndex = targetIndex;
            this.newBoundaryTimeMs = newBoundaryTimeMs;
            this.wrapped = wrapped;
            this.focusLiveSearch = focusLiveSearch;
            this.focusSearchFilter = focusSearchFilter;
        }
    }

    private RemoteNavigationLogic() {}

    static CarouselStep stepCarouselDown(int currentPos, int totalCount, int span, boolean isVod,
                                         boolean isSearchMode, long lastBottomReachedTimeMs, long nowMs) {
        if (totalCount <= 0) {
            return new CarouselStep(-1, lastBottomReachedTimeMs, false, false, false);
        }
        int effectiveSpan = isVod ? Math.max(1, span) : 1;
        int lastRowStart = isVod ? ((totalCount - 1) - ((totalCount - 1) % effectiveSpan)) : (totalCount - 1);

        if (currentPos < lastRowStart) {
            int nextPos = Math.min(currentPos + effectiveSpan, totalCount - 1);
            return new CarouselStep(nextPos, 0L, false, false, false);
        }

        if (isSearchMode) {
            return new CarouselStep(-1, lastBottomReachedTimeMs, false, false, false);
        }

        if (lastBottomReachedTimeMs == 0L || (nowMs - lastBottomReachedTimeMs > CAROUSEL_RESET_WINDOW_MS)) {
            return new CarouselStep(-1, nowMs, false, false, false);
        }
        if (nowMs - lastBottomReachedTimeMs >= CAROUSEL_PAUSE_MS) {
            int targetPos = isVod ? Math.min(currentPos % effectiveSpan, totalCount - 1) : 0;
            return new CarouselStep(targetPos, 0L, true, false, false);
        }
        return new CarouselStep(-1, lastBottomReachedTimeMs, false, false, false);
    }

    static CarouselStep stepCarouselUp(int currentPos, int totalCount, int span, boolean isVod,
                                       boolean isSearchMode, boolean liveSearchVisible,
                                       long lastTopReachedTimeMs, long nowMs) {
        if (totalCount <= 0) {
            return new CarouselStep(-1, lastTopReachedTimeMs, false, false, false);
        }
        int effectiveSpan = isVod ? Math.max(1, span) : 1;

        if (currentPos >= effectiveSpan) {
            int prevPos = Math.max(0, currentPos - effectiveSpan);
            return new CarouselStep(prevPos, 0L, false, false, false);
        }

        if (isSearchMode) {
            return new CarouselStep(-1, lastTopReachedTimeMs, false, false, true);
        }

        if (lastTopReachedTimeMs == 0L || (nowMs - lastTopReachedTimeMs > CAROUSEL_RESET_WINDOW_MS)) {
            return new CarouselStep(-1, nowMs, false, false, false);
        }
        if (nowMs - lastTopReachedTimeMs >= CAROUSEL_PAUSE_MS) {
            if (!isVod && liveSearchVisible) {
                return new CarouselStep(-1, 0L, true, true, false);
            }
            int lastRowStart = isVod ? ((totalCount - 1) - ((totalCount - 1) % effectiveSpan)) : (totalCount - 1);
            int targetPos = isVod ? Math.min(lastRowStart + (currentPos % effectiveSpan), totalCount - 1) : (totalCount - 1);
            return new CarouselStep(targetPos, 0L, true, false, false);
        }
        return new CarouselStep(-1, lastTopReachedTimeMs, false, false, false);
    }

    static CarouselStep stepCategoryCarouselDown(int currentPos, int totalCount, long lastBottomTimeMs, long nowMs) {
        if (totalCount <= 0) {
            return new CarouselStep(-1, lastBottomTimeMs, false, false, false);
        }
        if (currentPos < totalCount - 1) {
            return new CarouselStep(currentPos + 1, 0L, false, false, false);
        }
        if (lastBottomTimeMs == 0L || (nowMs - lastBottomTimeMs > CAROUSEL_RESET_WINDOW_MS)) {
            return new CarouselStep(-1, nowMs, false, false, false);
        }
        if (nowMs - lastBottomTimeMs >= CAROUSEL_PAUSE_MS) {
            return new CarouselStep(0, 0L, true, false, false);
        }
        return new CarouselStep(-1, lastBottomTimeMs, false, false, false);
    }

    static CarouselStep stepCategoryCarouselUp(int currentPos, int totalCount, long lastTopTimeMs, long nowMs) {
        if (totalCount <= 0) {
            return new CarouselStep(-1, lastTopTimeMs, false, false, false);
        }
        if (currentPos > 0) {
            return new CarouselStep(currentPos - 1, 0L, false, false, false);
        }
        if (lastTopTimeMs == 0L || (nowMs - lastTopTimeMs > CAROUSEL_RESET_WINDOW_MS)) {
            return new CarouselStep(-1, nowMs, false, false, false);
        }
        if (nowMs - lastTopTimeMs >= CAROUSEL_PAUSE_MS) {
            return new CarouselStep(totalCount - 1, 0L, true, false, false);
        }
        return new CarouselStep(-1, lastTopTimeMs, false, false, false);
    }

    static boolean shouldBlockUnexpectedNavLiveFocus(long nowMs, long lastIntentionalSidebarFocusMs,
                                                     String oldZone, String lastValidFocusZone) {
        boolean intentional = (nowMs - lastIntentionalSidebarFocusMs < SIDEBAR_INTENTIONAL_WINDOW_MS)
                || "sidebar".equals(oldZone)
                || "header".equals(oldZone);
        return !intentional && !"sidebar".equals(lastValidFocusZone);
    }

    static int clampSelectionIndex(int savedPos, int matchedIdPos, int totalCount) {
        if (totalCount <= 0) return 0;
        if (matchedIdPos >= 0 && matchedIdPos < totalCount) return matchedIdPos;
        return Math.max(0, Math.min(savedPos, totalCount - 1));
    }
}
