package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.domain.analyzer.SessionDurationCalculator
import io.github.thepoo7an.cellguard.domain.model.EventType
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionDurationCalculatorTest {
  @Test
  fun excludesCompletedPauseIntervalsFromActiveDuration() {
    val start = 1_000L
    val events = listOf(
      event(start + 4_000L, EventType.SESSION_PAUSED),
      event(start + 10_000L, EventType.SESSION_RESUMED),
      event(start + 14_000L, EventType.SESSION_PAUSED),
      event(start + 16_000L, EventType.SESSION_RESUMED),
    )

    val duration = SessionDurationCalculator.activeDurationMs(
      startedAt = start,
      endedAt = start + 20_000L,
      events = events,
    )

    assertEquals(12_000L, duration)
  }

  @Test
  fun openPauseFreezesDurationAtPauseTimestamp() {
    val start = 5_000L
    val duration = SessionDurationCalculator.activeDurationMs(
      startedAt = start,
      endedAt = start + 60_000L,
      events = listOf(event(start + 7_000L, EventType.SESSION_PAUSED)),
    )

    assertEquals(7_000L, duration)
  }

  @Test
  fun duplicateOrOutOfRangeTransitionsDoNotCreateNegativeTime() {
    val start = 10_000L
    val events = listOf(
      event(start - 1_000L, EventType.SESSION_PAUSED),
      event(start + 2_000L, EventType.SESSION_RESUMED),
      event(start + 4_000L, EventType.SESSION_PAUSED),
      event(start + 5_000L, EventType.SESSION_PAUSED),
      event(start + 20_000L, EventType.SESSION_RESUMED),
    )

    assertEquals(
      4_000L,
      SessionDurationCalculator.activeDurationMs(start, start + 10_000L, events),
    )
  }

  private fun event(timestamp: Long, type: EventType) = SessionEventEntity(
    sessionId = "session",
    timestamp = timestamp,
    eventType = type.name,
    title = type.label,
    details = "test",
  )
}
