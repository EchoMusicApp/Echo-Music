package echo.music.dsp.core

import java.nio.ByteBuffer

object NativeDspBridge {
  val nativeLoaded: Boolean =
    try {
      System.loadLibrary("echo_dsp")
      true
    } catch (_: UnsatisfiedLinkError) {
      false
    }

  external fun nativeEqCreate(): Long

  external fun nativeEqDestroy(handle: Long)

  external fun nativeEqConfigure(
    handle: Long,
    sampleRate: Int,
    preampDb: Double,
    freqs: DoubleArray,
    gains: DoubleArray,
    qs: DoubleArray,
    types: IntArray,
  )

  external fun nativeEqReset(handle: Long)

  external fun nativeEqProcessPcm16(
    handle: Long,
    channels: Int,
    inputBuf: ByteBuffer,
    inputOffset: Int,
    inputBytes: Int,
    outputBuf: ByteBuffer,
  ): Boolean

  external fun nativeStereoWidenerProcessPcm16(
    width: Float,
    channels: Int,
    inputBuf: ByteBuffer,
    inputOffset: Int,
    inputBytes: Int,
    outputBuf: ByteBuffer,
  ): Boolean

  external fun nativeReverbCreate(): Long

  external fun nativeReverbDestroy(handle: Long)

  external fun nativeReverbConfigure(handle: Long, sampleRate: Int)

  external fun nativeReverbFlush(handle: Long)

  external fun nativeReverbProcessPcm16(
    handle: Long,
    reverbOn: Boolean,
    roomSize: Float,
    wet: Float,
    damping: Float,
    spatialOn: Boolean,
    spatialSpeedHz: Float,
    spatialDepth: Float,
    inputBuf: ByteBuffer,
    inputOffset: Int,
    inputBytes: Int,
    outputBuf: ByteBuffer,
  ): Boolean

  external fun nativeDuckCreate(): Long

  external fun nativeDuckDestroy(handle: Long)

  external fun nativeDuckConfigure(
    handle: Long,
    sampleRate: Int,
    shelfFreqHz: Double,
    maxDuckDb: Double,
  )

  external fun nativeDuckFlush(handle: Long)

  external fun nativeDuckProcessPcm16(
    handle: Long,
    targetMix: Float,
    channels: Int,
    inputBuf: ByteBuffer,
    inputOffset: Int,
    inputBytes: Int,
    outputBuf: ByteBuffer,
  ): Boolean
}
