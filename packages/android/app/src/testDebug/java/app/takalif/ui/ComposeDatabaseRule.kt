package app.takalif.ui

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import java.time.Duration
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room.RoomDatabase
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.robolectric.Shadows.shadowOf

/**
 * Closes the test database after the wrapped Compose rule has disposed the
 * composition and cancelled its `LaunchedEffect` coroutines.
 *
 * JUnit runs `@After` before rule teardown, so closing the database there can
 * race a Room query that is still queued on the query executor. The query then
 * starts after the connection pool is closed and fails with
 * "Cannot perform this operation because the connection pool has been closed".
 */
internal class CloseDatabaseAfterComposeRule(
    private val database: () -> RoomDatabase?,
) : ExternalResource() {
    override fun after() {
        database()?.close()
    }
}

/** Places the database cleanup outside [composeRule], so it runs last. */
internal fun composeRuleWithDatabase(
    composeRule: TestRule,
    database: () -> RoomDatabase?,
): RuleChain = RuleChain
    .outerRule(CloseDatabaseAfterComposeRule(database))
    .around(composeRule)

/**
 * Polls Compose semantics while yielding real time and pumping the Robolectric
 * main looper, so Room query continuations can finish instead of starving
 * behind a tight `waitUntil` spin under load.
 */
internal fun ComposeTestRule.waitUntilPumping(
    description: String,
    timeoutMillis: Long = 5_000,
    condition: () -> Boolean,
) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (true) {
        // Yield to Room's query executor, then drain the Robolectric main
        // looper and advance Compose frames without waitForIdle(): the loading
        // spinner is an infinite animation, so idling would stall behind it.
        Thread.sleep(15)
        // Advance the Robolectric main looper's clock too, so delayed work
        // (debounced auto-save, animations) can fire under tests.
        runCatching { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        runCatching { mainClock.advanceTimeByFrame() }
        if (runCatching(condition).getOrDefault(false)) return
        if (System.currentTimeMillis() >= deadline) {
            throw AssertionError("Timed out after ${timeoutMillis}ms waiting for $description")
        }
    }
}

internal fun ComposeTestRule.waitForText(text: String, timeoutMillis: Long = 5_000) {
    waitUntilPumping("text '$text'", timeoutMillis) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}
