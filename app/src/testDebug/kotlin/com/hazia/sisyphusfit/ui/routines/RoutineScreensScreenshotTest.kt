package com.hazia.sisyphusfit.ui.routines

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.hazia.sisyphusfit.ui.gallery.RoutineSamples
import com.hazia.sisyphusfit.ui.theme.DensityMode
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val options = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.0002f))

/**
 * Goldens of the routine screens (SPEC:R130, SPEC:R132, SPEC:R133): the list, the editor and the values sheet on the
 * 6T's app area (384 x 756 dp at 450 dpi, SPEC:R55) balanced at font size 1.0, and the key pages at 360 dp and font
 * size 2.0 and in compact. `-Proborazzi.record=true` records them.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoutineScreensScreenshotTest {
    @get:Rule val rule = createComposeRule()

    // One composition per test; the pages switch through state.
    private fun pages(file: String, density: DensityMode, scale: Float, names: List<String>) {
        RuntimeEnvironment.setFontScale(scale)
        val page = mutableIntStateOf(0)
        rule.setContent { SisyphusTheme(density) { RoutineSamples.Page(page.intValue) } }
        names.forEach { name ->
            page.intValue = RoutineSamples.Pages.indexOf(name)
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_000)
            val slug = name.lowercase().replace(' ', '-')
            rule.onRoot().captureRoboImage("routines-$slug-$file.png", roborazziOptions = options)
        }
    }

    private val phonePages = listOf(
        "List", "Empty", "Archived", "New", "From session", "Legs", "Removed", "No exercise", "Discard", "Sheet Dynamic",
        "Sheet Isometric", "More", "More undo", "Add",
    )
    private val key = listOf("List", "From session", "Sheet Dynamic", "More", "Add")

    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-450dpi")
    fun phone() = pages("6t", DensityMode.Balanced, 1f, phonePages)

    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
    fun narrowAt2() = pages("360-200", DensityMode.Balanced, 2f, key)

    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-450dpi")
    fun compact() = pages("compact", DensityMode.Compact, 1f, key)

    // SPEC:R130: where the exercises end and the routines begin, in More's one scroll.
    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-450dpi")
    fun moreAtTheRoutines() {
        rule.setContent { SisyphusTheme { RoutineSamples.Page(RoutineSamples.Pages.indexOf("More")) } }
        rule.onNodeWithContentDescription("Bring back Upper body").performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("routines-more-routines-6t.png", roborazziOptions = options)
    }
}
