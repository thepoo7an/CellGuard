package io.github.thepoo7an.cellguard.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.github.thepoo7an.cellguard.platform.tethering.HotspotAutomationPolicy
import io.github.thepoo7an.cellguard.platform.tethering.HotspotAutomationResult
import io.github.thepoo7an.cellguard.platform.tethering.HotspotAutomationStore
import io.github.thepoo7an.cellguard.platform.tethering.PendingHotspotAutomation

/**
 * Performs one narrowly scoped action after an explicit in-app request: it opens the English
 * Android/ZenUI Hotspot row and toggles its switch. It ignores every other package and does
 * nothing when the short-lived request token is absent or expired.
 */
class HotspotAutomationAccessibilityService : AccessibilityService() {
  private var lastNavigationClickElapsedMs = 0L

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    val pending = HotspotAutomationStore.pending(this) ?: return
    if (event?.packageName?.toString() != SETTINGS_PACKAGE) return
    val root = rootInActiveWindow ?: return
    handleSettingsWindow(root, pending)
  }

  override fun onInterrupt() = Unit

  private fun handleSettingsWindow(
    root: AccessibilityNodeInfo,
    pending: PendingHotspotAutomation,
  ) {
    val allNodes = flatten(root)
    val labelNodes = allNodes.filter { node ->
      HotspotAutomationPolicy.isHotspotLabel(node.text) ||
        HotspotAutomationPolicy.isHotspotLabel(node.contentDescription)
    }
    if (labelNodes.isEmpty()) return

    labelNodes.forEach { label ->
      findRelatedSwitch(label)?.let { switch ->
        handleSwitch(switch, pending)
        return
      }
    }

    val switches = allNodes.filter(::isSwitchNode)
    if (switches.size == 1) {
      handleSwitch(switches.single(), pending)
      return
    }

    val nowElapsed = SystemClock.elapsedRealtime()
    if (nowElapsed - lastNavigationClickElapsedMs < NAVIGATION_CLICK_THROTTLE_MS) return
    val row = labelNodes.firstNotNullOfOrNull(::nearestClickableAncestor) ?: return
    if (row.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
      lastNavigationClickElapsedMs = nowElapsed
      HotspotAutomationStore.markNavigating(this)
    }
  }

  private fun handleSwitch(
    switch: AccessibilityNodeInfo,
    pending: PendingHotspotAutomation,
  ) {
    if (!switch.isEnabled) return
    if (!HotspotAutomationPolicy.needsToggle(pending.action, switch.isChecked)) {
      HotspotAutomationStore.finish(
        this,
        HotspotAutomationResult.ALREADY_IN_REQUESTED_STATE,
      )
      return
    }

    val clickable = if (switch.isClickable) switch else nearestClickableAncestor(switch)
    if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
      HotspotAutomationStore.finish(this, HotspotAutomationResult.TOGGLE_CLICKED)
    }
  }

  private fun findRelatedSwitch(label: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    var ancestor: AccessibilityNodeInfo? = label
    repeat(MAX_ANCESTOR_DEPTH) {
      val current = ancestor ?: return null
      val switches = flatten(current, MAX_RELATED_NODES).filter(::isSwitchNode)
      if (switches.size == 1) return switches.single()
      if (switches.size > 1) return null
      ancestor = current.parent
    }
    return null
  }

  private fun nearestClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    var current: AccessibilityNodeInfo? = node
    repeat(MAX_ANCESTOR_DEPTH) {
      val candidate = current ?: return null
      if (candidate.isClickable && candidate.isEnabled) return candidate
      current = candidate.parent
    }
    return null
  }

  private fun isSwitchNode(node: AccessibilityNodeInfo): Boolean {
    val className = node.className?.toString().orEmpty()
    return node.isCheckable ||
      className.endsWith("Switch") ||
      className.endsWith("SwitchCompat")
  }

  private fun flatten(
    root: AccessibilityNodeInfo,
    maxNodes: Int = MAX_WINDOW_NODES,
  ): List<AccessibilityNodeInfo> {
    val result = ArrayList<AccessibilityNodeInfo>()
    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    while (queue.isNotEmpty() && result.size < maxNodes) {
      val node = queue.removeFirst()
      result.add(node)
      for (index in 0 until node.childCount) {
        node.getChild(index)?.let(queue::addLast)
      }
    }
    return result
  }

  companion object {
    private const val SETTINGS_PACKAGE = "com.android.settings"
    private const val MAX_WINDOW_NODES = 250
    private const val MAX_RELATED_NODES = 40
    private const val MAX_ANCESTOR_DEPTH = 5
    private const val NAVIGATION_CLICK_THROTTLE_MS = 750L
  }
}
