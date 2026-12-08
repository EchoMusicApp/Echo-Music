package com.music.echo.metadata.cleaner

import com.music.echo.metadata.models.CleanedMetadata

internal object NativeMetadataCleaner {
  val nativeLoaded: Boolean =
    try {
      System.loadLibrary("echo_metadata")
      true
    } catch (_: UnsatisfiedLinkError) {
      false
    }

  external fun nativeClean(rawTitle: String, rawArtist: String): CleanedMetadata?
}
