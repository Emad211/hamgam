package com.olerast.suflyor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroTest {
    @Test fun sampleCreatedAfterFirstLaunchDoesNotFinishIntro() {
        var saved: Boolean? = null
        fun launch(hasScript: Boolean) = initialIntroPending(saved, hasScript) { saved = it }

        assertTrue(launch(hasScript = false))
        assertTrue(launch(hasScript = true))
        saved = false
        assertFalse(launch(hasScript = false))
        saved = null
        assertFalse(launch(hasScript = true))
    }
}
