package com.example

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.ui.AdminCategoryManagementTab
import com.example.ui.MainViewModel
import com.example.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminFuelCategoriesTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun adminCategoriesScreenRendersOnlyTheThreeFuelProducts() {
        val viewModel = MainViewModel(ApplicationProvider.getApplicationContext())
        composeTestRule.setContent {
            MyApplicationTheme {
                AdminCategoryManagementTab(viewModel, Modifier.fillMaxSize())
            }
        }

        composeTestRule.onNodeWithTag("admin_fuel_product_petrol").assertExists()
        composeTestRule.onNodeWithTag("admin_fuel_product_diesel").assertExists()
        composeTestRule.onNodeWithTag("admin_fuel_product_high_octane").assertExists()
        composeTestRule.onNodeWithText("Petrol", substring = false).assertExists()
        composeTestRule.onNodeWithText("Diesel", substring = false).assertExists()
        composeTestRule.onNodeWithText("High Octane", substring = false).assertExists()
        composeTestRule.onNodeWithText("Automotive Repair", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("Roadside Assistance", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("Water", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("LPG", substring = true).assertDoesNotExist()
    }
}
