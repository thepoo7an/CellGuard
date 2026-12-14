package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import io.github.thepoo7an.cellguard.domain.model.DownloadTestProgress
import io.github.thepoo7an.cellguard.platform.probes.NetworkProbeRunner
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkProbeRunnerPolicyTest {
  private val runner = NetworkProbeRunner()

  @Test
  fun stabilityProbeRejectsCleartextBeforeCreatingNetworkCall() = runTest {
    val result = runner.runStabilityTest("http://example.com/probe")

    assertEquals(0, result.totalProbes)
    assertEquals(100.0, result.probeFailurePercent, 0.0)
    assertEquals(0L, result.bytesTransferred)
    assertTrue(result.methodology.contains("HTTPS endpoints only"))
  }

  @Test
  fun downloadSimulationRejectsCleartextAndReportsTerminalFailure() = runTest {
    val updates = mutableListOf<DownloadTestProgress>()

    val result = runner.runDownloadSimulation(
      baseUrl = "http://example.com/file.bin",
      targetSizeMb = 5,
      cellularSnapshotProvider = { CellularSnapshot() },
      onProgress = updates::add,
    )

    assertFalse(result.isRunning)
    assertFalse(result.completed)
    assertTrue(result.errorMessage.orEmpty().contains("HTTPS endpoints only"))
    assertEquals(listOf(result), updates)
  }
}
