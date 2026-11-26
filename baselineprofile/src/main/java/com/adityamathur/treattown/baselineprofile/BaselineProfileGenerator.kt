package com.adityamathur.treattown.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The journey every player takes: cold start, the story intro, home, level start, a few
 * swipes on the board (the animation and rendering hot path), pause, quit, then the map.
 * The device language must be English (the journey finds buttons by their text).
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startupAndFirstLevel() = rule.collect(packageName = PACKAGE, maxIterations = 5, stableIterations = 2, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()

        // A fresh install opens with the story intro (and maybe Google's consent form).
        repeat(4) {
            device.findObject(By.text("Do not consent"))?.click()
            device.findObject(By.text("Next"))?.click()
            device.waitForIdle()
        }

        device.wait(Until.hasObject(By.textStartsWith("Play level")), TIMEOUT)
        device.findObject(By.textStartsWith("Play level"))?.click() ?: return@collect
        device.wait(Until.hasObject(By.text("Play")), TIMEOUT)
        device.findObject(By.text("Play"))?.click()

        // The board: swipe across it in both directions to run swaps, cascades and effects.
        device.wait(Until.hasObject(By.descStartsWith("Game board")), TIMEOUT)
        val board = device.findObject(By.descStartsWith("Game board")) ?: return@collect
        repeat(3) {
            board.swipe(Direction.RIGHT, 0.15f)
            device.waitForIdle()
            board.swipe(Direction.DOWN, 0.15f)
            device.waitForIdle()
        }
        Thread.sleep(1_500)

        // Pause and leave, then the map.
        device.pressBack()
        device.wait(Until.hasObject(By.text("Quit level")), TIMEOUT)
        device.findObject(By.text("Quit level"))?.click()
        device.wait(Until.hasObject(By.text("Map")), TIMEOUT)
        device.findObject(By.text("Map"))?.click()
        device.waitForIdle()
    }

    private companion object {
        const val PACKAGE = "com.adityamathur.treattown"
        const val TIMEOUT = 10_000L
    }
}
