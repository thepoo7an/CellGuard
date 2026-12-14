package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.core.monitoring.SessionContinuityPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionContinuityPolicyTest {
  @Test
  fun shortIntervalsUseNinetySecondRestartWindow() {
    assertFalse(SessionContinuityPolicy.isStale(90_000L, 0L, intervalSec = 5))
    assertTrue(SessionContinuityPolicy.isStale(90_001L, 0L, intervalSec = 5))
  }

  @Test
  fun longIntervalsAllowThreeFullIntervals() {
    assertFalse(SessionContinuityPolicy.isStale(360_000L, 0L, intervalSec = 120))
    assertTrue(SessionContinuityPolicy.isStale(360_001L, 0L, intervalSec = 120))
  }

  @Test
  fun wallClockMovingBackDoesNotMarkSessionStale() {
    assertFalse(SessionContinuityPolicy.isStale(nowMs = 1_000L, lastEvidenceAtMs = 2_000L, intervalSec = 15))
  }
}
