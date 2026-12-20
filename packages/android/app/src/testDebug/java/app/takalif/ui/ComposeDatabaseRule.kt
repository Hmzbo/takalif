package app.takalif.ui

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
