package com.joseantony.seastone


import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.joseantony.seastone.ui.theme.Honeycomb
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Stones may nest, but one never lies on another. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class HoneycombTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()

    private fun noneCollide(rows: List<Int>) {
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        screen.get().setContent {
            Honeycomb(rows, 40.dp) {
                repeat(rows.sum()) { Box(Modifier.fillMaxSize().testTag("stone$it")) }
            }
        }
        idle(500)
        val stones = (0 until rows.sum()).map { compose.onNodeWithTag("stone$it").fetchSemanticsNode().boundsInRoot }
        stones.forEachIndexed { i, a ->
            stones.drop(i + 1).forEach { b ->
                // Straight above one another, their points must not cross.
                val collide = kotlin.math.abs(a.center.x - b.center.x) < 1f && a.overlaps(b)
                assertFalse("$rows: $a and $b", collide)
            }
        }
        screen.pause().stop().destroy()
    }

    @Test fun twoUnderTwo() = noneCollide(listOf(2, 3, 2, 2))

    @Test fun oneUnderThree() = noneCollide(listOf(2, 3, 1))

    @Test fun nestedRows() = noneCollide(listOf(2, 3, 2, 1))
}
