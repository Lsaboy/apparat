package com.omniforge.apparat.feature.video

import androidx.annotation.StringRes
import com.omniforge.apparat.R
import com.omniforge.apparat.engine.video.VideoCodecChoice
import com.omniforge.apparat.engine.video.VideoShrinkPreset

// The engine's enums keep English labels for its own progress text; screens show these.

@get:StringRes
val VideoShrinkPreset.labelRes: Int
    get() = when (this) {
        VideoShrinkPreset.DISCORD_FAST -> R.string.video_preset_discord
        VideoShrinkPreset.WHATSAPP -> R.string.video_preset_whatsapp
        VideoShrinkPreset.HIGH_QUALITY -> R.string.video_preset_light
        VideoShrinkPreset.MAX_SHRINK -> R.string.video_preset_extreme
    }

@get:StringRes
val VideoCodecChoice.labelRes: Int
    get() = when (this) {
        VideoCodecChoice.H264 -> R.string.video_codec_h264
        VideoCodecChoice.HEVC -> R.string.video_codec_hevc
        VideoCodecChoice.AV1 -> R.string.video_codec_av1
    }
