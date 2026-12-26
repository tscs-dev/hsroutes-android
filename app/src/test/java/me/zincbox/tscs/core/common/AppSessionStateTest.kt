package me.zincbox.tscs.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppSessionStateTest {

    @Test
    fun `session token is stable per instance and differs across instances`() {
        val first = AppSessionState()
        val second = AppSessionState()
        assertNotEquals(first.sessionToken, second.sessionToken)
        val token = first.sessionToken
        first.requestReload()
        assertEquals(token, first.sessionToken)
    }
}
