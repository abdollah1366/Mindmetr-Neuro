package ir.mindmetr.neuro

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun persianNavigationReadsFromRightToLeft() {
        val home = compose.onNodeWithText("خانه").assertIsDisplayed().getUnclippedBoundsInRoot()
        val profile = compose.onNodeWithText("پروفایل").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(home.left > profile.left)
    }
}
