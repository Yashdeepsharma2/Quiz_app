package com.studypur.quizx.app

import com.studypur.quizx.BuildConfig
import com.studypur.quizx.ui.state.LoadPhase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FoundationTest {
    @Test
    fun appAndSharedStateAreAvailableWithoutFirebase() = runTest {
        assertEquals("com.studypur.quizx", BuildConfig.APPLICATION_ID)
        val state: LoadPhase<Int> = flowOf(LoadPhase.Success(42)).first()
        assertEquals(LoadPhase.Success(42), state)
    }
}
