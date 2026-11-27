package com.hazia.sisyphusfit.ui.exercises

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.hazia.sisyphusfit.ui.gallery.ExerciseSamples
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
 * Goldens of the exercise screens and sheets (SPEC:R99, SPEC:R101-R109, SPEC:R129): every page on the 6T's app area
 * (384 x 756 dp at 450 dpi, SPEC:R55) balanced at font size 1.0, and the list, both forms and the categories sheet at
 * 360 dp and font size 2.0 and in compact. `-Proborazzi.record=true` records them.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseScreensScreenshotTest {
    @get:Rule val rule = createComposeRule()

    // One composition per test; the pages switch through state.
    private fun pages(file: String, density: DensityMode, scale: Float, names: List<String>) {
        RuntimeEnvironment.setFontScale(scale)
        val page = androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent { SisyphusTheme(density) { ExerciseSamples.Page(page.intValue) } }
        names.forEach { name ->
            page.intValue = ExerciseSamples.Pages.indexOf(name)
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_000)
            val slug = name.lowercase().replace(' ', '-')
            rule.onRoot().captureRoboImage("exercises-$slug-$file.png", roborazziOptions = options)
        }
    }

    private val key = listOf("List", "New", "Logged", "Categories")

    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-450dpi")
    fun phone() = pages("6t", DensityMode.Balanced, 1f, ExerciseSamples.Pages)

    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
    fun narrowAt2() = pages("360-200", DensityMode.Balanced, 2f, key)

    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-450dpi")
    fun compact() = pages("compact", DensityMode.Compact, 1f, key)
}
