package app.takalif.ui

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room.RoomDatabase
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule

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
        runCatching { waitForIdle() }
        if (runCatching(condition).getOrDefault(false)) return
        if (System.currentTimeMillis() >= deadline) {
            throw AssertionError("Timed out after ${timeoutMillis}ms waiting for $description")
        }
        Thread.sleep(20)
    }
}

internal fun ComposeTestRule.waitForText(text: String, timeoutMillis: Long = 5_000) {
    waitUntilPumping("text '$text'", timeoutMillis) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}
