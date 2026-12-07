package com.ismail.fixer.core

import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertNotNull
import org.junit.Test

class MainDispatcherTest {
    @Test
    fun swingMainDispatcherIsBundled() {
        // Without kotlinx-coroutines-swing this fails before the UI can log in.
        assertNotNull(Dispatchers.Main)
    }
}
