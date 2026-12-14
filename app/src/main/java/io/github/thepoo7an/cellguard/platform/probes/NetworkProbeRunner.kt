package io.github.thepoo7an.cellguard.platform.probes

import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import io.github.thepoo7an.cellguard.domain.model.DownloadTestProgress
import io.github.thepoo7an.cellguard.domain.model.ProbeAttempt
import io.github.thepoo7an.cellguard.domain.model.SpeedPoint
import io.github.thepoo7an.cellguard.domain.model.StabilityProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil

class NetworkProbeRunner {
  private val probeClient = OkHttpClient.Builder()
    .connectTimeout(3500, TimeUnit.MILLISECONDS)
    .readTimeout(3500, TimeUnit.MILLISECONDS)
    .writeTimeout(3500, TimeUnit.MILLISECONDS)
    .retryOnConnectionFailure(false)
    .build()

  private val downloadClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .retryOnConnectionFailure(false)
    .build()

  suspend fun runStabilityTest(
    targetUrl: String,
    probeCount: Int = 8,
    spacingMs: Long = 220L,
    onAttemptComplete: ((ProbeAttempt) -> Unit)? = null,
  ): StabilityProbeResult = withContext(Dispatchers.IO) {
    val attempts = mutableListOf<ProbeAttempt>()
    var totalBytes = 0L

    for (index in 1..probeCount) {
      if (!currentCoroutineContext().isActive) break
      val startNs = System.nanoTime()
      val attempt = try {
        val request = Request.Builder()
          .url(targetUrl)
          .cacheControl(CacheControl.FORCE_NETWORK)
          .header("User-Agent", "CellGuard-Probe/1.0")
          .get()
          .build()

        probeClient.newCall(request).execute().use { response ->
          val bodyBytes = response.body?.bytes()?.size?.toLong() ?: 0L
          totalBytes += bodyBytes + 320L
          val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
          val ok = response.code in 200..399
          ProbeAttempt(
            index = index,
            success = ok,
            latencyMs = if (ok) elapsedMs else null,
            httpCode = response.code,
            error = if (ok) null else "HTTP ${response.code}",
          )
        }
      } catch (e: Exception) {
        totalBytes += 128L
        ProbeAttempt(
          index = index,
          success = false,
          latencyMs = null,
          httpCode = null,
          error = e.javaClass.simpleName,
        )
      }
      attempts.add(attempt)
      onAttemptComplete?.invoke(attempt)
      if (index < probeCount) delay(spacingMs)
    }

    val successfulRtts = attempts.mapNotNull { it.latencyMs }
    val sorted = successfulRtts.sorted()
    val avg = if (successfulRtts.isNotEmpty()) successfulRtts.average() else null
    val median = if (sorted.isNotEmpty()) {
      val mid = sorted.size / 2
      if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    } else null
    val p95 = if (sorted.isNotEmpty()) {
      val idx = (ceil(sorted.size * 0.95).toInt() - 1).coerceIn(0, sorted.lastIndex)
      sorted[idx]
    } else null

    val jitter = if (successfulRtts.size >= 2) {
      val diffs = (1 until successfulRtts.size).map { i ->
        abs(successfulRtts[i] - successfulRtts[i - 1])
      }
      diffs.average()
    } else if (successfulRtts.size == 1) {
      0.0
    } else {
      null
    }

    val total = attempts.size.coerceAtLeast(1)
    val packetLoss = ((total - successfulRtts.size).toDouble() / total.toDouble()) * 100.0

    StabilityProbeResult(
      timestamp = System.currentTimeMillis(),
      targetUrl = targetUrl,
      methodology = "$total sequential HTTPS GET probes • 3.5s timeout • no-cache",
      totalProbes = attempts.size,
      successfulProbes = successfulRtts.size,
      avgLatencyMs = avg,
      medianLatencyMs = median,
      p95LatencyMs = p95,
      jitterMs = jitter,
      packetLossPercent = packetLoss,
      bytesTransferred = totalBytes,
      attempts = attempts,
    )
  }

  suspend fun runDownloadSimulation(
    baseUrl: String,
    targetSizeMb: Int,
    cellularSnapshotProvider: () -> CellularSnapshot,
    onProgress: (DownloadTestProgress) -> Unit,
  ): DownloadTestProgress = withContext(Dispatchers.IO) {
    val targetBytes = targetSizeMb.toLong() * 1024L * 1024L
    val resolvedUrl = if (baseUrl.endsWith("bytes=")) {
      "$baseUrl$targetBytes"
    } else {
      baseUrl
    }

    val speedHistory = mutableListOf<SpeedPoint>()
    var downloadedBytes = 0L
    var peakMbps = 0.0
    var minMbps = Double.MAX_VALUE
    var handovers = 0
    var lastCellId = cellularSnapshotProvider().cellId
    val testStartNs = System.nanoTime()

    onProgress(
      DownloadTestProgress(
        isRunning = true,
        targetUrl = resolvedUrl,
        targetBytes = targetBytes,
      )
    )

    try {
      val request = Request.Builder()
        .url(resolvedUrl)
        .cacheControl(CacheControl.FORCE_NETWORK)
        .header("User-Agent", "CellGuard-DownloadSim/1.0")
        .get()
        .build()

      downloadClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          val failed = DownloadTestProgress(
            isRunning = false,
            targetUrl = resolvedUrl,
            targetBytes = targetBytes,
            errorMessage = "Server responded with HTTP ${response.code}",
          )
          onProgress(failed)
          return@withContext failed
        }

        val body = response.body ?: throw IllegalStateException("Empty response stream")
        val input = body.byteStream()
        val buffer = ByteArray(32 * 1024)
        var windowBytes = 0L
        var windowStartNs = System.nanoTime()

        while (currentCoroutineContext().isActive && downloadedBytes < targetBytes) {
          val remaining = (targetBytes - downloadedBytes).coerceAtMost(buffer.size.toLong()).toInt()
          val read = input.read(buffer, 0, remaining)
          if (read == -1) break
          downloadedBytes += read
          windowBytes += read

          val nowNs = System.nanoTime()
          val windowSec = (nowNs - windowStartNs) / 1_000_000_000.0
          if (windowSec >= 0.45) {
            val instantMbps = (windowBytes * 8.0) / (windowSec * 1_000_000.0)
            val totalSec = ((nowNs - testStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            val avgMbps = (downloadedBytes * 8.0) / (totalSec * 1_000_000.0)
            if (instantMbps > peakMbps) peakMbps = instantMbps
            if (instantMbps < minMbps) minMbps = instantMbps

            val cell = cellularSnapshotProvider()
            if (cell.cellId != null && lastCellId != null && cell.cellId != lastCellId) {
              handovers++
            }
            if (cell.cellId != null) lastCellId = cell.cellId

            speedHistory.add(
              SpeedPoint(
                elapsedSec = totalSec.toFloat(),
                speedMbps = instantMbps,
                rsrp = cell.rsrp,
                cellId = cell.cellId,
              )
            )
            onProgress(
              DownloadTestProgress(
                isRunning = true,
                targetUrl = resolvedUrl,
                targetBytes = targetBytes,
                downloadedBytes = downloadedBytes,
                currentMbps = instantMbps,
                avgMbps = avgMbps,
                peakMbps = peakMbps,
                minMbps = if (minMbps == Double.MAX_VALUE) instantMbps else minMbps,
                elapsedMs = (nowNs - testStartNs) / 1_000_000L,
                speedHistory = speedHistory.toList(),
                cellHandoversDuringTest = handovers,
              )
            )
            windowBytes = 0L
            windowStartNs = nowNs
          }
        }
      }

      val totalElapsedMs = ((System.nanoTime() - testStartNs) / 1_000_000L).coerceAtLeast(1L)
      val finalAvgMbps = (downloadedBytes * 8.0) / ((totalElapsedMs / 1000.0) * 1_000_000.0)
      val finalState = DownloadTestProgress(
        isRunning = false,
        targetUrl = resolvedUrl,
        targetBytes = targetBytes,
        downloadedBytes = downloadedBytes,
        currentMbps = finalAvgMbps,
        avgMbps = finalAvgMbps,
        peakMbps = maxOf(peakMbps, finalAvgMbps),
        minMbps = if (minMbps == Double.MAX_VALUE) finalAvgMbps else minMbps,
        elapsedMs = totalElapsedMs,
        speedHistory = speedHistory.toList(),
        cellHandoversDuringTest = handovers,
        completed = currentCoroutineContext().isActive,
      )
      onProgress(finalState)
      finalState
    } catch (e: Exception) {
      val totalElapsedMs = ((System.nanoTime() - testStartNs) / 1_000_000L).coerceAtLeast(1L)
      val finalAvgMbps = if (downloadedBytes > 0) {
        (downloadedBytes * 8.0) / ((totalElapsedMs / 1000.0) * 1_000_000.0)
      } else 0.0
      val failed = DownloadTestProgress(
        isRunning = false,
        targetUrl = resolvedUrl,
        targetBytes = targetBytes,
        downloadedBytes = downloadedBytes,
        currentMbps = 0.0,
        avgMbps = finalAvgMbps,
        peakMbps = peakMbps,
        minMbps = if (minMbps == Double.MAX_VALUE) 0.0 else minMbps,
        elapsedMs = totalElapsedMs,
        speedHistory = speedHistory.toList(),
        cellHandoversDuringTest = handovers,
        errorMessage = e.message ?: e.javaClass.simpleName,
        completed = false,
      )
      onProgress(failed)
      failed
    }
  }
}
