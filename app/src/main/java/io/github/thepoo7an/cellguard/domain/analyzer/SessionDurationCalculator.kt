package io.github.thepoo7an.cellguard.domain.analyzer

import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.domain.model.EventType

/** Calculates actively monitored time while excluding explicit paused intervals. */
object SessionDurationCalculator {
  fun activeDurationMs(
    startedAt: Long,
    endedAt: Long,
    events: List<SessionEventEntity>,
  ): Long {
    val safeEnd = endedAt.coerceAtLeast(startedAt)
    var activeStartedAt = startedAt
    var activeDuration = 0L
    var paused = false

    events
      .asSequence()
      .filter { it.timestamp in startedAt..safeEnd }
      .sortedBy { it.timestamp }
      .forEach { event ->
        when (event.eventType) {
          EventType.SESSION_PAUSED.name -> if (!paused) {
            activeDuration += (event.timestamp - activeStartedAt).coerceAtLeast(0L)
            paused = true
          }
          EventType.SESSION_RESUMED.name -> if (paused) {
            activeStartedAt = event.timestamp
            paused = false
          }
        }
      }

    if (!paused) {
      activeDuration += (safeEnd - activeStartedAt).coerceAtLeast(0L)
    }
    return activeDuration
  }
}
