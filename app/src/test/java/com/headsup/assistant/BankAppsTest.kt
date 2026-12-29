package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BankAppsTest {
    private fun app(label: String, id: String = "com.example.app") = AppEntry(label, "$id/x.Main")

    @Test fun `known banks and wallets are marked by themselves`() {
        for (name in listOf("K PLUS", "SCB EASY", "Krungthai NEXT", "Bangkok Bank", "ttb touch", "krungsri", "MyMo", "TrueMoney",
            "PayPal", "Wise", "เป๋าตัง", "ธนาคารทดสอบ")) assertTrue(name, isBank(app(name), emptyMap()))
        assertTrue("by package", isBank(app("Next", "com.some.mbanking"), emptyMap()))
    }

    @Test fun `everyday apps are not marked`() {
        for (name in listOf("YouTube", "TikTok", "LINE", "Camera", "Facebook", "Otherwise", "Nextcloud", "Likewise"))
            assertFalse(name, isBank(app(name), emptyMap()))
    }

    @Test fun `the user's choice wins both ways`() {
        assertFalse(isBank(app("K PLUS", "a.b"), mapOf("a.b" to false)))
        assertTrue(isBank(app("YouTube", "a.b"), mapOf("a.b" to true)))
    }

    @Test fun `keyboards and system windows do not count as leaving the bank`() {
        val real = setOf("bank", "launcher", "youtube")
        assertEquals("bank", openAppAfter("launcher", "bank", real))
        assertEquals("bank", openAppAfter("bank", "com.android.systemui", real))
        assertEquals("bank", openAppAfter("bank", "keyboard", real))
        assertEquals("launcher", openAppAfter("bank", "launcher", real))
    }
}
