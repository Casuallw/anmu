package com.anmu.dimmer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportTest {

    @Test
    fun douyinIdIsElevenDigits() {
        assertEquals(11, Support.DOUYIN_ID.length)
        assertTrue(Support.DOUYIN_ID.all { it in '0'..'9' })
    }

    @Test
    fun douyinProfileUrlIsHttpsProfileLink() {
        assertTrue(Support.DOUYIN_PROFILE_URL.startsWith("https://www.douyin.com/user/"))
        assertTrue(Support.DOUYIN_PROFILE_URL.endsWith(Support.DOUYIN_SEC_UID))
        assertTrue(Support.DOUYIN_SEC_UID.startsWith("MS4w"))
        assertFalse(Support.DOUYIN_PROFILE_URL.any { it.isWhitespace() })
    }

    @Test
    fun douyinUidIsNumeric() {
        assertTrue(Support.DOUYIN_UID.length >= 10)
        assertTrue(Support.DOUYIN_UID.all { it in '0'..'9' })
    }

    @Test
    fun douyinAppUrlIsNativeProfileScheme() {
        assertEquals("snssdk1128://user/profile/524893981778240", Support.DOUYIN_APP_URL)
        assertTrue(Support.DOUYIN_APP_URL.endsWith(Support.DOUYIN_UID))
    }
}
