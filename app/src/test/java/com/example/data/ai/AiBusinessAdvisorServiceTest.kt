package com.example.data.ai

import kotlinx.coroutines.TimeoutCancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiBusinessAdvisorServiceTest {

    @Test
    fun `extractRetryAfterSeconds parses fractional seconds and rounds up`() {
        val raw429 = """
            You exceeded your current quota, please check your plan and billing details. For more information on this error, head to: https://ai.google.dev/gemini-api/docs/rate-limits. To monitor your current usage, head to: https://ai.dev/rate-limit.
            * Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 5, model: gemini-3.8-flash
            Please retry in 12.905677702s.
        """.trimIndent()

        assertEquals(13, AiBusinessAdvisorService.extractRetryAfterSeconds(raw429))
    }

    @Test
    fun `extractRetryAfterSeconds clamps extreme values and returns null when absent`() {
        assertEquals(3, AiBusinessAdvisorService.extractRetryAfterSeconds("Please retry in 0.4s."))
        assertEquals(90, AiBusinessAdvisorService.extractRetryAfterSeconds("retryAfter: 240s"))
        assertNull(AiBusinessAdvisorService.extractRetryAfterSeconds("This model is currently experiencing high demand."))
        assertNull(AiBusinessAdvisorService.extractRetryAfterSeconds(null))
    }

    @Test
    fun `classifyAiFailure parses 429 quota error without leaking raw URLs or metric names`() {
        val raw429 = """
            You exceeded your current quota, please check your plan and billing details. For more information on this error, head to: https://ai.google.dev/gemini-api/docs/rate-limits.
            * Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 5, model: gemini-3.8-flash
            Please retry in 12.905677702s.
        """.trimIndent()

        val enError = AiBusinessAdvisorService.classifyAiFailure(
            e = RuntimeException(raw429),
            isBn = false,
            nowMillis = 1_000L
        )
        assertEquals(AiAdvisorErrorKind.RATE_LIMIT, enError.kind)
        assertEquals(13, enError.retryAfterSeconds)
        assertFalse(enError.message.contains("https://"))
        assertFalse(enError.message.contains("generativelanguage.googleapis.com"))
        assertTrue(enError.message.contains("13s"))

        val bnError = AiBusinessAdvisorService.classifyAiFailure(
            e = RuntimeException(raw429),
            isBn = true,
            nowMillis = 1_000L
        )
        assertEquals(AiAdvisorErrorKind.RATE_LIMIT, bnError.kind)
        assertEquals(13, bnError.retryAfterSeconds)
        assertTrue(bnError.message.contains("13 সেকেন্ড"))
    }

    @Test
    fun `classifyAiFailure parses 503 high demand error cleanly`() {
        val raw503 = "This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later."

        val error = AiBusinessAdvisorService.classifyAiFailure(
            e = RuntimeException(raw503),
            isBn = false,
            nowMillis = 2_000L
        )
        assertEquals(AiAdvisorErrorKind.HIGH_DEMAND, error.kind)
        assertEquals(8, error.retryAfterSeconds)
        assertTrue(error.message.contains("high demand", ignoreCase = true))
    }

    @Test
    fun `remainingCooldownSeconds counts down accurately over time`() {
        val error = AiAdvisorUiState.Error(
            message = "AI rate limit reached (13s)",
            kind = AiAdvisorErrorKind.RATE_LIMIT,
            retryAfterSeconds = 13,
            failedAtMillis = 10_000L
        )

        assertEquals(13, error.remainingCooldownSeconds(10_000L))
        assertEquals(10, error.remainingCooldownSeconds(13_000L))
        assertEquals(1, error.remainingCooldownSeconds(22_200L))
        assertEquals(0, error.remainingCooldownSeconds(23_000L))
        assertEquals(0, error.remainingCooldownSeconds(30_000L))
    }

    @Test
    fun `isTransientAiFailure identifies retryable rate limit, overload, and timeout errors`() {
        assertTrue(AiBusinessAdvisorService.isTransientAiFailure(RuntimeException("Quota exceeded, please retry in 12s")))
        assertTrue(AiBusinessAdvisorService.isTransientAiFailure(RuntimeException("This model is currently experiencing high demand (503)")))
        assertTrue(AiBusinessAdvisorService.isTransientAiFailure(RuntimeException("DEADLINE_EXCEEDED: Request timed out")))
        assertFalse(AiBusinessAdvisorService.isTransientAiFailure(IllegalArgumentException("Invalid prompt schema (400)")))
    }
}
