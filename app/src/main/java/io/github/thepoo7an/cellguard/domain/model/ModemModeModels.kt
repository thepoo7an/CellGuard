package io.github.thepoo7an.cellguard.domain.model

enum class ModemModePhase {
  READY,
  PREPARING,
  WAITING_FOR_SYSTEM,
  ACTIVE,
  ATTENTION_REQUIRED,
}

enum class ModemReadinessLevel {
  READY,
  WARNING,
  ACTION_REQUIRED,
}

data class ModemReadinessCheck(
  val label: String,
  val detail: String,
  val level: ModemReadinessLevel,
)

data class ModemModeState(
  val phase: ModemModePhase = ModemModePhase.READY,
  val title: String = "Ready for modem mode",
  val detail: String = "Prepare the cellular path, then open Android's Hotspot controls.",
  val deviceLabel: String = "Android device",
  val accessibilityEnabled: Boolean = false,
  val hotspotActive: Boolean = false,
  val wifiDisableAttempted: Boolean = false,
  val checks: List<ModemReadinessCheck> = emptyList(),
)
