package app.takalif.ui

/**
 * Coordinates the single tick haptic for tab changes. A nav tap ticks
 * immediately and remembers the target so the pager's settle callback does
 * not tick again; a swipe ticks once when [onSettled] reports a new page; a
 * cancelled swipe never reports a new page.
 */
class TabHapticGate(
    initialPage: Int,
    private val performTick: () -> Unit,
) {
    private var lastPage: Int = initialPage

    fun tickForNavigation(targetPage: Int) {
        lastPage = targetPage
        performTick()
    }

    fun onSettled(page: Int) {
        if (page != lastPage) {
            lastPage = page
            performTick()
        }
    }
}
