package com.example.data.network

import com.example.core.model.SpeedProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class ThroughputProbe {
  private val client = OkHttpClient.Builder()
    .connectTimeout(6, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .callTimeout(14, TimeUnit.SECONDS)
    .build()

  /**
   * User-triggered lightweight probe (~512 KB download) to measure real latency
   * and throughput at the current phone direction & angle without wasting data.
   */
  suspend fun runProbe(
    azimuthDeg: Float,
    pitchDeg: Float,
    rsrpDbm: Int?,
    sinrDb: Int?,
  ): SpeedProbeResult = withContext(Dispatchers.IO) {
    val startNs = System.nanoTime()
    var firstByteNs = startNs
    var totalBytes = 0L

    try {
      // Lightweight HTTPS edge payload from Cloudflare Speed Test endpoint
      val request = Request.Builder()
        .url("https://speed.cloudflare.com/__down?bytes=524288")
        .header("Cache-Control", "no-store")
        .build()

      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          return@withContext SpeedProbeResult(
            isRunning = false,
            errorMessage = "Server responded HTTP ${response.code}",
            azimuthAtTest = azimuthDeg,
            pitchAtTest = pitchDeg,
            rsrpAtTest = rsrpDbm,
            sinrAtTest = sinrDb,
            completedAtMs = System.currentTimeMillis(),
          )
        }
        val body = response.body ?: throw IOException("Empty response body")
        val stream = body.byteStream()
        val buffer = ByteArray(16 * 1024)
        var gotFirstChunk = false
        while (true) {
          val read = stream.read(buffer)
          if (read == -1) break
          if (!gotFirstChunk) {
            firstByteNs = System.nanoTime()
            gotFirstChunk = true
          }
          totalBytes += read
        }
      }

      val endNs = System.nanoTime()
      val ttfbMs = ((firstByteNs - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
      val downloadSec = ((endNs - firstByteNs).coerceAtLeast(1_000_000L)) / 1_000_000_000.0
      val mbps = ((totalBytes * 8.0) / downloadSec / 1_000_000.0).toFloat()

      com.example.core.logging.SinfigLogger.info(
        com.example.core.logging.TraceCategory.PROBE,
        "Speed probe finished",
        "mbps=${"%.1f".format(mbps)}, ttfb=${ttfbMs}ms, az=${azimuthDeg.toInt()}°, pitch=${pitchDeg.toInt()}°, rsrp=${rsrpDbm ?: "—"}",
      )

      SpeedProbeResult(
        isRunning = false,
        latencyMs = ttfbMs,
        downloadMbps = mbps,
        bytesTransferred = totalBytes,
        azimuthAtTest = azimuthDeg,
        pitchAtTest = pitchDeg,
        rsrpAtTest = rsrpDbm,
        sinrAtTest = sinrDb,
        completedAtMs = System.currentTimeMillis(),
      )
    } catch (e: Exception) {
      val msg = e.localizedMessage?.take(80) ?: "Network unavailable"
      com.example.core.logging.SinfigLogger.error(
        com.example.core.logging.TraceCategory.PROBE,
        "Speed probe failed",
        msg,
      )
      SpeedProbeResult(
        isRunning = false,
        errorMessage = msg,
        azimuthAtTest = azimuthDeg,
        pitchAtTest = pitchDeg,
        rsrpAtTest = rsrpDbm,
        sinrAtTest = sinrDb,
        completedAtMs = System.currentTimeMillis(),
      )
    }
  }
}
