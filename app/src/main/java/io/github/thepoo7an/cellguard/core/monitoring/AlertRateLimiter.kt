package io.github.thepoo7an.cellguard.core.monitoring

/** Simple in-memory cooldown gate used to prevent repeated samples from spamming notifications. */
class AlertRateLimiter {
  private val lastEmissionMs = mutableMapOf<String, Long>()

  @Synchronized
  fun shouldEmit(key: String, nowMs: Long, cooldownMs: Long): Boolean {
    val previous = lastEmissionMs[key]
    if (previous != null && nowMs >= previous && nowMs - previous < cooldownMs) return false
    lastEmissionMs[key] = nowMs
    return true
  }

  @Synchronized
  fun reset() {
    lastEmissionMs.clear()
  }
}
