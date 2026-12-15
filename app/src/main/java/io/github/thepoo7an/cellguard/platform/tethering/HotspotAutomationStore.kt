package io.github.thepoo7an.cellguard.platform.tethering

import android.content.Context
import java.util.Locale

enum class HotspotAutomationAction {
  START,
  STOP,
}

enum class HotspotAutomationResult {
  NONE,
  PENDING,
  NAVIGATING,
  TOGGLE_CLICKED,
  ALREADY_IN_REQUESTED_STATE,
  TIMED_OUT,
}

data class PendingHotspotAutomation(
  val action: HotspotAutomationAction,
  val requestedAtMs: Long,
)

data class HotspotAutomationSnapshot(
  val result: HotspotAutomationResult,
  val resultAtMs: Long,
)

object HotspotAutomationPolicy {
  const val REQUEST_TTL_MS = 20_000L

  private val directLabels = listOf(
    "wi-fi hotspot",
    "wifi hotspot",
    "portable wi-fi hotspot",
    "portable wifi hotspot",
    "portable hotspot",
    "mobile hotspot",
  )

  fun isFresh(requestedAtMs: Long, nowMs: Long): Boolean =
    requestedAtMs > 0L && nowMs >= requestedAtMs && nowMs - requestedAtMs <= REQUEST_TTL_MS

  fun isHotspotLabel(text: CharSequence?): Boolean {
    val normalized = text
      ?.toString()
      ?.trim()
      ?.lowercase(Locale.US)
      ?.replace('‑', '-')
      ?.replace('–', '-')
      ?: return false
    return directLabels.any(normalized::contains) ||
      (normalized.contains("hotspot") && normalized.contains("wi")) ||
      (normalized.contains("tether") && normalized.contains("wi"))
  }

  fun needsToggle(action: HotspotAutomationAction, isChecked: Boolean): Boolean =
    when (action) {
      HotspotAutomationAction.START -> !isChecked
      HotspotAutomationAction.STOP -> isChecked
    }
}

object HotspotAutomationStore {
  private const val PREFS_NAME = "hotspot_automation"
  private const val KEY_ACTION = "pending_action"
  private const val KEY_REQUESTED_AT = "requested_at"
  private const val KEY_RESULT = "result"
  private const val KEY_RESULT_AT = "result_at"

  fun request(
    context: Context,
    action: HotspotAutomationAction,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    preferences(context).edit()
      .putString(KEY_ACTION, action.name)
      .putLong(KEY_REQUESTED_AT, nowMs)
      .putString(KEY_RESULT, HotspotAutomationResult.PENDING.name)
      .putLong(KEY_RESULT_AT, nowMs)
      .apply()
  }

  fun pending(
    context: Context,
    nowMs: Long = System.currentTimeMillis(),
  ): PendingHotspotAutomation? {
    val preferences = preferences(context)
    val action = preferences.getString(KEY_ACTION, null)
      ?.let { runCatching { HotspotAutomationAction.valueOf(it) }.getOrNull() }
      ?: return null
    val requestedAt = preferences.getLong(KEY_REQUESTED_AT, 0L)
    if (!HotspotAutomationPolicy.isFresh(requestedAt, nowMs)) {
      finish(context, HotspotAutomationResult.TIMED_OUT, nowMs)
      return null
    }
    return PendingHotspotAutomation(action, requestedAt)
  }

  fun markNavigating(context: Context, nowMs: Long = System.currentTimeMillis()) {
    preferences(context).edit()
      .putString(KEY_RESULT, HotspotAutomationResult.NAVIGATING.name)
      .putLong(KEY_RESULT_AT, nowMs)
      .apply()
  }

  fun finish(
    context: Context,
    result: HotspotAutomationResult,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    preferences(context).edit()
      .remove(KEY_ACTION)
      .remove(KEY_REQUESTED_AT)
      .putString(KEY_RESULT, result.name)
      .putLong(KEY_RESULT_AT, nowMs)
      .apply()
  }

  fun cancel(context: Context) {
    preferences(context).edit()
      .remove(KEY_ACTION)
      .remove(KEY_REQUESTED_AT)
      .remove(KEY_RESULT)
      .remove(KEY_RESULT_AT)
      .apply()
  }

  fun snapshot(context: Context): HotspotAutomationSnapshot {
    val preferences = preferences(context)
    val result = preferences.getString(KEY_RESULT, null)
      ?.let { runCatching { HotspotAutomationResult.valueOf(it) }.getOrNull() }
      ?: HotspotAutomationResult.NONE
    return HotspotAutomationSnapshot(
      result = result,
      resultAtMs = preferences.getLong(KEY_RESULT_AT, 0L),
    )
  }

  private fun preferences(context: Context) =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
