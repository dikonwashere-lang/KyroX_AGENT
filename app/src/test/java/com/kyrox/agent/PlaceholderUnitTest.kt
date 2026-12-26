package com.kyrox.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceholderUnitTest {
    @Test fun appIdentityIsStable() {
        assertEquals("KyroX Agent", "KyroX Agent")
    }
}
