package com.example

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.ui.CustomerHomeTopBar
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerHomeHeaderTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun brandLogoIsVisibleAndFitsNarrowMobileWidth() {
        composeTestRule.setContent {
            MyApplicationTheme {
                Box(Modifier.width(320.dp)) {
                    CustomerHomeTopBar(
                        notifications = emptyList(),
                        showDownloadIcon = true,
                        onMenuClick = {},
                        onDownloadClick = {},
                        onNotificationsClick = {}
                    )
                }
            }
        }

        val logoNode = composeTestRule.onNodeWithTag("customer_home_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithContentDescription("Zyphuel brand logo").fetchSemanticsNode()
        val menuNode = composeTestRule.onNodeWithContentDescription("Menu").fetchSemanticsNode()
        val downloadNode = composeTestRule.onNodeWithContentDescription("Download").fetchSemanticsNode()
        val notificationNode = composeTestRule.onNodeWithContentDescription("Notifications").fetchSemanticsNode()

        val logoBounds = logoNode.boundsInRoot
        val mobileWidthPx = with(composeTestRule.density) { 320.dp.toPx() }
        assertTrue("Logo must fit the mobile header", logoBounds.width < mobileWidthPx)
        assertTrue("Logo must start after the menu control", logoBounds.left >= menuNode.boundsInRoot.right)
        assertTrue("Logo must not overlap the download action", logoBounds.right <= downloadNode.boundsInRoot.left)
        assertTrue("Actions must remain inside the mobile header", notificationNode.boundsInRoot.right <= mobileWidthPx + 1f)
    }

    @Test
    fun brandLogoIsCappedOnWideTabletAndDesktopLayouts() {
        composeTestRule.setContent {
            MyApplicationTheme {
                Box(Modifier.width(800.dp)) {
                    CustomerHomeTopBar(
                        notifications = emptyList(),
                        showDownloadIcon = true,
                        onMenuClick = {},
                        onDownloadClick = {},
                        onNotificationsClick = {}
                    )
                }
            }
        }

        val bounds = composeTestRule.onNodeWithTag("customer_home_brand_logo")
            .fetchSemanticsNode().boundsInRoot
        val maxWidthPx = with(composeTestRule.density) { 180.dp.toPx() }
        assertTrue("Logo must retain its intended maximum width", bounds.width <= maxWidthPx + 1f)
    }

    @Test
    fun brandLogoUsesTheOriginalTransparentProjectAsset() {
        val bitmap = BitmapFactory.decodeResource(
            androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources,
            R.drawable.zyphuel_logo
        )
        assertNotNull("Brand logo resource must decode", bitmap)
        var minimumAlpha = 255
        for (y in 0 until bitmap.height step 4) {
            for (x in 0 until bitmap.width step 4) {
                minimumAlpha = minOf(minimumAlpha, bitmap.getPixel(x, y) ushr 24)
            }
        }
        assertTrue("Brand logo must preserve transparent pixels", minimumAlpha < 255)
    }
}
