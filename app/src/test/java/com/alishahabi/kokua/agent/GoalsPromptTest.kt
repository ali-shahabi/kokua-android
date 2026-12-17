package com.alishahabi.kokua.agent

import com.alishahabi.kokua.data.GoalItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalsPromptTest {

    @Test
    fun emptyGoalsReturnHelperPlaceholder() {
        val prompt = goalsPrompt(emptyList())
        assertTrue(prompt.contains("no goals yet"))
        assertTrue(prompt.contains("Goals tab"))
    }

    @Test
    fun activeItemsComeFirstWithIdsAndDetailsWhileDoneIsLast() {
        val goals = listOf(
            GoalItem("g_open", "Run a 5K", "Three short runs this week", "goal", done = false),
            GoalItem("g_done", "Inbox zero", "Cleared on Sunday", "tracking", done = true),
            GoalItem("g_track", "Morning workout streak", "Session at 7:00", "tracking", done = false),
        )
        val prompt = goalsPrompt(goals)
        val trackingAt = prompt.indexOf("Tracking:")
        val goalsAt = prompt.indexOf("Goals:")
        val doneAt = prompt.indexOf("Done:")
        assertTrue(trackingAt in 0 until goalsAt)
        assertTrue(goalsAt < doneAt)
        assertTrue(prompt.contains("- [id: g_track] Morning workout streak — Session at 7:00"))
        assertTrue(prompt.contains("- [id: g_open] Run a 5K — Three short runs this week"))
        assertTrue(prompt.contains("- [id: g_done] Inbox zero — Cleared on Sunday"))
    }

    @Test
    fun longDetailsAreTruncatedAndOldSectionsReportOverflow() {
        val longDetails = "x".repeat(300)
        val tracking = (1..23).map { GoalItem("t$it", "Tracking item $it", longDetails, "tracking") }
        val done = (1..7).map { GoalItem("d$it", "Done item $it", "", "goal", done = true) }
        val prompt = goalsPrompt(tracking + done)
        assertTrue(prompt.contains("Tracking item 20"))
        assertFalse(prompt.contains("Tracking item 21"))
        assertTrue(prompt.contains("…and 3 more"))
        assertTrue(prompt.contains("Done item 5"))
        assertFalse(prompt.contains("Done item 6"))
        assertTrue(prompt.contains("…and 2 more"))
        // Details are capped at 160 characters in the prompt line.
        assertTrue(prompt.contains("x".repeat(160)))
        assertFalse(prompt.contains("x".repeat(161)))
    }

    @Test
    fun goalsOnlyDoneStillRendersDoneSection() {
        val prompt = goalsPrompt(listOf(GoalItem("d1", "Finished thing", "", "goal", done = true)))
        assertFalse(prompt.contains("Tracking:"))
        assertFalse(prompt.contains("Goals:"))
        assertTrue(prompt.startsWith("Done:"))
    }
}
