package com.alishahabi.kokua.device

import com.alishahabi.kokua.data.ApprovalRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionPlannerTest {
    private fun request(
        title: String = "Action",
        merchant: String = "",
        description: String = "Please confirm this action.",
        url: String = "",
        action: String = "",
        target: String = "",
        body: String = "",
    ) = ApprovalRequest(
        id = "test",
        title = title,
        merchant = merchant,
        description = description,
        url = url,
        action = action,
        target = target,
        body = body,
    )

    @Test
    fun smsActionSanitizesPhoneAndPrefillsBody() {
        val plan = ActionPlanner.plan(
            request(
                title = "Text Sara",
                action = "SMS",
                target = "+1 (555) 123-4567",
                body = "Running 10 minutes late!",
                description = "fallback body",
            )
        )!!
        assertEquals("sms", plan.kind)
        assertEquals("+15551234567", plan.target)
        assertEquals("Running 10 minutes late!", plan.text)
        assertTrue(plan.summary().contains("Messages composer"))
        assertTrue(plan.summary().contains("+15551234567"))
    }

    @Test
    fun emailActionUsesSubjectAndDescriptionFallback() {
        val plan = ActionPlanner.plan(
            request(title = "Trip dates", action = "email", target = "host@example.com")
        )!!
        assertEquals("email", plan.kind)
        assertEquals("host@example.com", plan.target)
        assertEquals("Trip dates", plan.subject)
        assertEquals("Please confirm this action.", plan.text)
        assertTrue(plan.summary().contains("email composer"))
    }

    @Test
    fun mapsActionResolvesTargetFromTargetOrMerchant() {
        val maps = ActionPlanner.plan(request(action = "maps", target = "Azadi Tower, Tehran"))!!
        assertEquals("maps", maps.kind)
        assertEquals("Azadi Tower, Tehran", maps.target)

        val mapsFromMerchant = ActionPlanner.plan(request(action = "maps", merchant = "Echo Hill Camp"))!!
        assertEquals("Echo Hill Camp", mapsFromMerchant.target)
    }

    @Test
    fun urlActionPrefersExplicitLinkThenMerchantDomain() {
        val explicit = ActionPlanner.plan(
            request(action = "open_url", merchant = "shop.test", url = "https://shop.test/cart/checkout")
        )!!
        assertEquals("url", explicit.kind)
        assertEquals("https://shop.test/cart/checkout", explicit.target)
        assertTrue(explicit.summary().contains("in browser"))

        val implicit = ActionPlanner.plan(request(merchant = "Example-Store.com"))!!
        assertEquals("url", implicit.kind)
        assertEquals("https://example-store.com", implicit.target)

        // Blank action + merchant domain also plans an open_url action.
        val defaulted = ActionPlanner.plan(request(merchant = "shop.test"))!!
        assertEquals("url", defaulted.kind)
    }

    @Test
    fun incompleteRequestsDoNotPlanInvalidActions() {
        assertNull(ActionPlanner.plan(request(action = "sms", target = "")))
        assertNull(ActionPlanner.plan(request(action = "email")))
        // Dialer/call approvals were removed: legacy stored requests must never plan an action.
        assertNull(ActionPlanner.plan(request(action = "dial", target = "+98 912 000 0000")))
        assertNull(ActionPlanner.plan(request(action = "dial", merchant = "shop.test")))
        assertNull(ActionPlanner.plan(request(action = "open_url", merchant = "not a domain")))
        assertNull(ActionPlanner.plan(request(action = "open_url", url = "javascript:alert(1)")))
        assertNull(ActionPlanner.plan(request(description = "")))
    }
}
