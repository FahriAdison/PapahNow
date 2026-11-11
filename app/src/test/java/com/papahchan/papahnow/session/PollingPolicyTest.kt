package com.papahchan.papahnow.session

import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class PollingPolicyTest {
    @Test
    fun permanentErrors() {
        assertTrue(GfnSessionClient.isPermanentPollError(401))
        assertTrue(GfnSessionClient.isPermanentPollError(403))
        assertTrue(GfnSessionClient.isPermanentPollError(404))
        assertFalse(GfnSessionClient.isPermanentPollError(429))
        assertFalse(GfnSessionClient.isPermanentPollError(408))
        assertFalse(GfnSessionClient.isPermanentPollError(500))
    }
}
