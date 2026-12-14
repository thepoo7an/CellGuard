package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.core.monitoring.AlertRateLimiter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertRateLimiterTest {
  @Test
  fun sameAlertIsSuppressedUntilCooldownExpires() {
    val limiter = AlertRateLimiter()

    assertTrue(limiter.shouldEmit("probe_failure", nowMs = 1_000L, cooldownMs = 5_000L))
    assertFalse(limiter.shouldEmit("probe_failure", nowMs = 5_999L, cooldownMs = 5_000L))
    assertTrue(limiter.shouldEmit("probe_failure", nowMs = 6_000L, cooldownMs = 5_000L))
  }

  @Test
  fun alertTypesHaveIndependentCooldownsAndResetClearsState() {
    val limiter = AlertRateLimiter()

    assertTrue(limiter.shouldEmit("probe_failure", nowMs = 10_000L, cooldownMs = 60_000L))
    assertTrue(limiter.shouldEmit("high_temperature", nowMs = 10_000L, cooldownMs = 60_000L))
    limiter.reset()
    assertTrue(limiter.shouldEmit("probe_failure", nowMs = 10_001L, cooldownMs = 60_000L))
  }
}
