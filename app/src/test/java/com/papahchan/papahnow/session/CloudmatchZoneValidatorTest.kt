package com.papahchan.papahnow.session

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudmatchZoneValidatorTest {
    @Test
    fun validZones() {
        assertTrue(CloudmatchZoneValidator.isValid("prod"))
        assertTrue(CloudmatchZoneValidator.isValid("ap-india"))
        assertTrue(CloudmatchZoneValidator.isValid("ap-southeast-1"))
    }

    @Test
    fun invalidZones() {
        assertFalse(CloudmatchZoneValidator.isValid("evil.com/"))
        assertFalse(CloudmatchZoneValidator.isValid("a.b"))
        assertFalse(CloudmatchZoneValidator.isValid("a:b"))
        assertFalse(CloudmatchZoneValidator.isValid("a b"))
    }
}
