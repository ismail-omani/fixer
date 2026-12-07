package com.ismail.fixer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticVersionTest {
    @Test
    fun comparesNumericComponentsNotText() {
        val older = SemanticVersion.parse("1.9.0")!!
        val newer = SemanticVersion.parse("v1.10.0")!!
        assertTrue(newer > older)
        assertTrue(older < newer)
    }

    @Test
    fun stableReleaseIsNewerThanPrerelease() {
        val candidate = SemanticVersion.parse("1.0.0-rc.1")!!
        val stable = SemanticVersion.parse("1.0.0")!!
        assertTrue(stable > candidate)
        assertEquals(0, stable.compareTo(SemanticVersion.parse("1.0.0+build.4")!!))
    }

    @Test
    fun missingComponentsAreZero() {
        assertEquals(0, SemanticVersion.parse("1.0")!!.compareTo(SemanticVersion.parse("1.0.0")!!))
    }

    @Test
    fun rejectsInvalidVersions() {
        assertNull(SemanticVersion.parse(""))
        assertNull(SemanticVersion.parse("one.two"))
        assertNull(SemanticVersion.parse("1..0"))
    }
}
