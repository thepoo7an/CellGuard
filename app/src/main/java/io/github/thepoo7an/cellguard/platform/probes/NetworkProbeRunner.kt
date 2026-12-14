package io.github.thepoo7an.cellguard.platform.probes

import io.github.thepoo7an.cellguard.core.security.HttpsEndpointPolicy
import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import io.github.thepoo7an.cellguard.domain.model.DownloadTestProgress
import io.github.thepoo7an.cellguard.domain.model.ProbeAttempt
import io.github.thepoo7an.cellguard.domain.model.SpeedPoint
import io.github.thepoo7an.cellguard.domain.model.StabilityProbeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil

class NetworkProbeRunner {
  companion object {
    private const val MAX_PROBE_BODY_BYTES = 8 * 1024
    private const val ESTIMATED_PROTOCOL_OVERHEAD_BYTES = 512L
  }

  private val probeClient = OkHttpClient.Builder()
    .connectTimeout(3500, TimeUnit.MILLISECONDS)
    .readTimeout(3500, TimeUnit.MILLISECONDS)
    .writeTimeout(3500, TimeUnit.MILLISECONDS)
    .callTimeout(5, TimeUnit.SECONDS)
    .retryOnConnectionFailure(false)
    .eventListenerFactory { call ->
      val timings = call.request().tag(ProbeTimings::class.java) ?: ProbeTimings()
      ProbeTimingEventListener(timings)
    }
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
    if (!HttpsEndpointPolicy.isAllowed(targetUrl)) {
      return@withContext StabilityProbeResult(
        targetUrl = targetUrl,
        methodology = "Probe rejected • CellGuard permits HTTPS endpoints only",
        totalProbes = 0,
        successfulProbes = 0,
        avgLatencyMs = null,
        medianLatencyMs = null,
        p95LatencyMs = null,
        jitterMs = null,
        probeFailurePercent = 100.0,
        bytesTransferred = 0L,
        attempts = emptyList(),
      )
    }

    val attempts = mutableListOf<ProbeAttempt>()
    var totalBytes = 0L
    val safeProbeCount = probeCount.coerceIn(1, 20)

    for (index in 1..safeProbeCount) {
      currentCoroutineContext().ensureActive()
      val startNs = System.nanoTime()
      val timings = ProbeTimings()
      val request = Request.Builder()
        .url(targetUrl)
        .cacheControl(CacheControl.FORCE_NETWORK)
        .header("User-Agent", "CellGuard-Probe/1.0")
        .tag(ProbeTimings::class.java, timings)
        .get()
        .build()
      val call = probeClient.newCall(request)
      val cancellationHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
        if (cause is CancellationException) call.cancel()
      }

      val attempt = try {
        call.awaitResponse().use { response ->
          // awaitResponse returns when headers are available. This is application-layer HTTPS
          // response time; it is deliberately not presented as ICMP RTT.
          val responseTimeMs = elapsedMs(startNs)
          val bodyBytes = readBoundedBody(response)
          totalBytes += bodyBytes + ESTIMATED_PROTOCOL_OVERHEAD_BYTES
          val ok = response.code in 200..399
          ProbeAttempt(
            index = index,
            success = ok,
            responseTimeMs = if (ok) responseTimeMs else null,
            httpCode = response.code,
            dnsMs = timings.dnsMs,
            connectMs = timings.connectMs,
            tlsMs = timings.tlsMs,
            bytesRead = bodyBytes,
            error = if (ok) null else "HTTP ${response.code}",
          )
        }
      } catch (cancelled: CancellationException) {
        call.cancel()
        throw cancelled
      } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        totalBytes += 128L
        ProbeAttempt(
          index = index,
          success = false,
          responseTimeMs = null,
          httpCode = null,
          dnsMs = timings.dnsMs,
          connectMs = timings.connectMs,
          tlsMs = timings.tlsMs,
          error = error.javaClass.simpleName,
        )
      } finally {
        cancellationHandle?.dispose()
      }
      attempts += attempt
      onAttemptComplete?.invoke(attempt)
      if (index < safeProbeCount) delay(spacingMs.coerceAtLeast(0L))
    }

    val successfulResponses = attempts.mapNotNull { it.responseTimeMs }
    val sorted = successfulResponses.sorted()
    val avg = successfulResponses.takeIf { it.isNotEmpty() }?.average()
    val median = percentile(sorted, 0.50)
    val p95 = percentile(sorted, 0.95)

    // This is variation between adjacent successful HTTPS response times, not RTP/ICMP jitter.
    val responseVariation = when {
      successfulResponses.size >= 2 -> (1 until successfulResponses.size)
        .map { i -> abs(successfulResponses[i] - successfulResponses[i - 1]) }
        .average()
      successfulResponses.size == 1 -> 0.0
      else -> null
    }

    val attempted = attempts.size
    val failureRate = if (attempted > 0) {
      ((attempted - successfulResponses.size).toDouble() / attempted.toDouble()) * 100.0
    } else {
      100.0
    }

    StabilityProbeResult(
      timestamp = System.currentTimeMillis(),
      targetUrl = targetUrl,
      methodology = "$attempted sequential HTTPS response probes • 3.5s I/O timeout • bounded 8 KiB body • failure rate is not ICMP packet loss",
      totalProbes = attempted,
      successfulProbes = successfulResponses.size,
      avgLatencyMs = avg,
      medianLatencyMs = median,
      p95LatencyMs = p95,
      jitterMs = responseVariation,
      probeFailurePercent = failureRate,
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
    val safeTargetSizeMb = targetSizeMb.coerceIn(1, 250)
    val targetBytes = safeTargetSizeMb.toLong() * 1024L * 1024L
    val resolvedUrl = if (baseUrl.endsWith("bytes=")) "$baseUrl$targetBytes" else baseUrl
    if (!HttpsEndpointPolicy.isAllowed(resolvedUrl)) {
      val rejected = DownloadTestProgress(
        isRunning = false,
        targetUrl = resolvedUrl,
        targetBytes = targetBytes,
        errorMessage = "Download rejected: CellGuard permits HTTPS endpoints only",
        completed = false,
      )
      onProgress(rejected)
      return@withContext rejected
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

    val request = Request.Builder()
      .url(resolvedUrl)
      .cacheControl(CacheControl.FORCE_NETWORK)
      .header("User-Agent", "CellGuard-DownloadSim/1.0")
      .get()
      .build()
    val call = downloadClient.newCall(request)
    val cancellationHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
      if (cause is CancellationException) call.cancel()
    }

    try {
      call.awaitResponse().use { response ->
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

        while (downloadedBytes < targetBytes) {
          currentCoroutineContext().ensureActive()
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
            peakMbps = maxOf(peakMbps, instantMbps)
            minMbps = minOf(minMbps, instantMbps)

            val cell = cellularSnapshotProvider()
            if (cell.cellId != null && lastCellId != null && cell.cellId != lastCellId) handovers++
            if (cell.cellId != null) lastCellId = cell.cellId

            speedHistory += SpeedPoint(
              elapsedSec = totalSec.toFloat(),
              speedMbps = instantMbps,
              rsrp = cell.rsrp,
              cellId = cell.cellId,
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

      currentCoroutineContext().ensureActive()
      val totalElapsedMs = elapsedMs(testStartNs).toLong().coerceAtLeast(1L)
      val finalAvgMbps = throughputMbps(downloadedBytes, totalElapsedMs)
      if (downloadedBytes > 0 && speedHistory.isEmpty()) {
        val cell = cellularSnapshotProvider()
        speedHistory += SpeedPoint(
          elapsedSec = totalElapsedMs / 1000f,
          speedMbps = finalAvgMbps,
          rsrp = cell.rsrp,
          cellId = cell.cellId,
        )
      }
      val reachedTarget = downloadedBytes >= targetBytes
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
        errorMessage = if (reachedTarget) null else {
          "Server ended the response before the requested ${safeTargetSizeMb} MB payload was received"
        },
        completed = reachedTarget,
      )
      onProgress(finalState)
      finalState
    } catch (cancelled: CancellationException) {
      call.cancel()
      val totalElapsedMs = elapsedMs(testStartNs).toLong().coerceAtLeast(1L)
      onProgress(
        DownloadTestProgress(
          isRunning = false,
          targetUrl = resolvedUrl,
          targetBytes = targetBytes,
          downloadedBytes = downloadedBytes,
          avgMbps = throughputMbps(downloadedBytes, totalElapsedMs),
          peakMbps = peakMbps,
          minMbps = if (minMbps == Double.MAX_VALUE) 0.0 else minMbps,
          elapsedMs = totalElapsedMs,
          speedHistory = speedHistory.toList(),
          cellHandoversDuringTest = handovers,
          errorMessage = "Download simulation cancelled",
          completed = false,
        )
      )
      throw cancelled
    } catch (error: Exception) {
      currentCoroutineContext().ensureActive()
      val totalElapsedMs = elapsedMs(testStartNs).toLong().coerceAtLeast(1L)
      val failed = DownloadTestProgress(
        isRunning = false,
        targetUrl = resolvedUrl,
        targetBytes = targetBytes,
        downloadedBytes = downloadedBytes,
        currentMbps = 0.0,
        avgMbps = throughputMbps(downloadedBytes, totalElapsedMs),
        peakMbps = peakMbps,
        minMbps = if (minMbps == Double.MAX_VALUE) 0.0 else minMbps,
        elapsedMs = totalElapsedMs,
        speedHistory = speedHistory.toList(),
        cellHandoversDuringTest = handovers,
        errorMessage = error.message ?: error.javaClass.simpleName,
        completed = false,
      )
      onProgress(failed)
      failed
    } finally {
      cancellationHandle?.dispose()
    }
  }

  private fun readBoundedBody(response: Response): Long {
    val body = response.body ?: return 0L
    val input = body.byteStream()
    val buffer = ByteArray(2048)
    var total = 0
    while (total < MAX_PROBE_BODY_BYTES) {
      val read = input.read(buffer, 0, minOf(buffer.size, MAX_PROBE_BODY_BYTES - total))
      if (read == -1) break
      total += read
    }
    return total.toLong()
  }

  private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(
      object : Callback {
        override fun onFailure(call: Call, e: IOException) {
          val token = continuation.tryResumeWithException(e)
          if (token != null) continuation.completeResume(token)
        }

        override fun onResponse(call: Call, response: Response) {
          val token = continuation.tryResume(response)
          if (token != null) {
            continuation.completeResume(token)
          } else {
            response.close()
          }
        }
      }
    )
  }

  private fun percentile(sorted: List<Double>, percentile: Double): Double? {
    if (sorted.isEmpty()) return null
    val index = (ceil(sorted.size * percentile).toInt() - 1).coerceIn(0, sorted.lastIndex)
    return sorted[index]
  }

  private fun elapsedMs(startNs: Long): Double = (System.nanoTime() - startNs) / 1_000_000.0

  private fun throughputMbps(bytes: Long, elapsedMs: Long): Double {
    if (bytes <= 0L || elapsedMs <= 0L) return 0.0
    return (bytes * 8.0) / ((elapsedMs / 1000.0) * 1_000_000.0)
  }

  private class ProbeTimings {
    @Volatile var dnsMs: Double? = null
    @Volatile var connectMs: Double? = null
    @Volatile var tlsMs: Double? = null
    @Volatile var dnsStartNs: Long? = null
    @Volatile var connectStartNs: Long? = null
    @Volatile var tlsStartNs: Long? = null
  }

  private class ProbeTimingEventListener(
    private val timings: ProbeTimings,
  ) : EventListener() {
    override fun dnsStart(call: Call, domainName: String) {
      timings.dnsStartNs = System.nanoTime()
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
      timings.dnsStartNs?.let { timings.dnsMs = elapsedSince(it) }
    }

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
      timings.connectStartNs = System.nanoTime()
    }

    override fun secureConnectStart(call: Call) {
      val now = System.nanoTime()
      timings.connectStartNs?.let { timings.connectMs = (now - it) / 1_000_000.0 }
      timings.tlsStartNs = now
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
      timings.tlsStartNs?.let { timings.tlsMs = elapsedSince(it) }
    }

    override fun connectEnd(
      call: Call,
      inetSocketAddress: InetSocketAddress,
      proxy: Proxy,
      protocol: Protocol?,
    ) {
      if (timings.connectMs == null) {
        timings.connectStartNs?.let { timings.connectMs = elapsedSince(it) }
      }
    }

    private fun elapsedSince(startNs: Long): Double = (System.nanoTime() - startNs) / 1_000_000.0
  }
}
