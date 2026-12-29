package com.pulsetv.youtube.data.stream

import android.media.MediaCodecList
import android.os.Build

object HardwareCodecDetector {
    data class SupportedCodecs(
        val av1: Boolean,
        val vp9: Boolean,
        val hevc: Boolean,
        val h264: Boolean = true,
    )

    fun detect(): SupportedCodecs {
        val codecInfos = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        }.getOrDefault(emptyArray())

        fun hasHw(mime: String): Boolean = codecInfos.any { info ->
            if (info.isEncoder) return@any false
            if (!info.supportedTypes.any { it.equals(mime, ignoreCase = true) }) return@any false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated
            } else {
                val lower = info.name.lowercase()
                !lower.startsWith("omx.google.") && !lower.startsWith("c2.android.")
            }
        }

        return SupportedCodecs(
            av1 = hasHw("video/av01"),
            vp9 = hasHw("video/x-vnd.on2.vp9"),
            hevc = hasHw("video/hevc"),
            h264 = true,
        )
    }
}
