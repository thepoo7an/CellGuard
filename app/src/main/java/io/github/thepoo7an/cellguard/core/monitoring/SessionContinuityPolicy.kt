package io.github.thepoo7an.cellguard.core.monitoring

/** Defines how long an ACTIVE session can have no persisted sample before it is interrupted. */
object SessionContinuityPolicy {
  private const val MIN_CONTINUITY_WINDOW_MS = 90_000L

  fun continuityWindowMs(intervalSec: Int): Long =
    maxOf(MIN_CONTINUITY_WINDOW_MS, intervalSec.coerceIn(3, 120) * 3_000L)

  fun isStale(nowMs: Long, lastEvidenceAtMs: Long, intervalSec: Int): Boolean =
    nowMs >= lastEvidenceAtMs &&
      nowMs - lastEvidenceAtMs > continuityWindowMs(intervalSec)
}
