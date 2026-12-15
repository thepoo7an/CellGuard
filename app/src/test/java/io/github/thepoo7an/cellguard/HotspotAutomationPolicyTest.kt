package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.platform.tethering.HotspotAutomationAction
import io.github.thepoo7an.cellguard.platform.tethering.HotspotAutomationPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HotspotAutomationPolicyTest {
  @Test
  fun `recognizes English ZenUI hotspot labels only`() {
    assertTrue(HotspotAutomationPolicy.isHotspotLabel("Portable Wi-Fi hotspot"))
    assertTrue(HotspotAutomationPolicy.isHotspotLabel("WiFi Hotspot settings"))
    assertTrue(HotspotAutomationPolicy.isHotspotLabel("Wi-Fi tethering"))
    assertFalse(HotspotAutomationPolicy.isHotspotLabel("USB tethering"))
    assertFalse(HotspotAutomationPolicy.isHotspotLabel("Bluetooth"))
  }

  @Test
  fun `request is accepted only inside the short user initiated window`() {
    val requestedAt = 100_000L
    assertTrue(HotspotAutomationPolicy.isFresh(requestedAt, requestedAt))
    assertTrue(
      HotspotAutomationPolicy.isFresh(
        requestedAt,
        requestedAt + HotspotAutomationPolicy.REQUEST_TTL_MS,
      )
    )
    assertFalse(
      HotspotAutomationPolicy.isFresh(
        requestedAt,
        requestedAt + HotspotAutomationPolicy.REQUEST_TTL_MS + 1L,
      )
    )
    assertFalse(HotspotAutomationPolicy.isFresh(requestedAt, requestedAt - 1L))
  }

  @Test
  fun `start and stop never click a switch already in the requested state`() {
    assertFalse(HotspotAutomationPolicy.needsToggle(HotspotAutomationAction.START, isChecked = true))
    assertTrue(HotspotAutomationPolicy.needsToggle(HotspotAutomationAction.START, isChecked = false))
    assertFalse(HotspotAutomationPolicy.needsToggle(HotspotAutomationAction.STOP, isChecked = false))
    assertTrue(HotspotAutomationPolicy.needsToggle(HotspotAutomationAction.STOP, isChecked = true))
  }
}
