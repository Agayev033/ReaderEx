package com.example.data.ai

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class GgufInspection(
  val version: Int,
  val tensorCount: Long,
  val metadataKvCount: Long,
  val fileSizeMb: Long,
  val estimatedRamMb: Long,
  val deviceRamMb: Long,
  val fitsComfortably: Boolean,
)

/**
 * Real GGUF binary header parser (mirrors Rust `model-manager::parse_gguf_header`).
 * Reads only the first 24 bytes from a SAF InputStream — never loads multi-GB weights into heap.
 */
object GgufMetadataParser {
  fun inspectHeader(input: InputStream, fileSizeBytes: Long, contextLength: Int = 4096, deviceRamMb: Long = 12_288L): Result<GgufInspection> =
    runCatching {
      val header = ByteArray(24)
      var totalRead = 0
      while (totalRead < 24) {
        val n = input.read(header, totalRead, 24 - totalRead)
        if (n <= 0) error("File truncated: expected at least 24 bytes for GGUF header.")
        totalRead += n
      }
      val magic = String(header, 0, 4, Charsets.US_ASCII)
      require(magic == "GGUF") { "Not a valid GGUF model file (found magic '$magic')." }
      val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
      val version = bb.getInt(4)
      require(version in 1..3) { "Unsupported GGUF version: $version" }
      val tensorCount = bb.getLong(8)
      val kvCount = bb.getLong(16)

      val fileSizeMb = (fileSizeBytes / (1024L * 1024L)).coerceAtLeast(0L)
      val kvOverheadMb = (contextLength.toLong() * 192L) / 1024L
      val estimatedRamMb = fileSizeMb + 512L + kvOverheadMb
      val safeBudgetMb = (deviceRamMb - 3584L).coerceAtLeast(512L)

      GgufInspection(
        version = version,
        tensorCount = tensorCount,
        metadataKvCount = kvCount,
        fileSizeMb = fileSizeMb,
        estimatedRamMb = estimatedRamMb,
        deviceRamMb = deviceRamMb,
        fitsComfortably = estimatedRamMb <= safeBudgetMb,
      )
    }
}
