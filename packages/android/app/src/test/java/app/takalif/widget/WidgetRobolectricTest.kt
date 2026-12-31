package app.takalif.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import app.takalif.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The widget receiver and provider metadata load without WorkManager. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetRobolectricTest {

    @Test
    fun receiverLoadsAndProviderMetadataIsValid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receiver = TodayWidgetReceiver()
        assertTrue(receiver.glanceAppWidget is TodayWidget)

        val parser: XmlResourceParser = context.resources.getXml(R.xml.today_widget_info)
        var event = parser.eventType
        while (event != XmlResourceParser.START_TAG && event != XmlResourceParser.END_DOCUMENT) {
            event = parser.next()
        }
        assertTrue(parser.name == "appwidget-provider")
        assertTrue("widget provider metadata has no attributes", parser.attributeCount > 0)
        parser.close()

        // Must not throw when the WorkManager fallback class is absent.
        receiver.onReceive(context, Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE))
    }
}
