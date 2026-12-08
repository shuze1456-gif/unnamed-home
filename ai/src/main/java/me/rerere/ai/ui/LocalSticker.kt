package me.rerere.ai.ui

import kotlinx.serialization.json.JsonPrimitive

const val LOCAL_STICKER_KEY = "unnamed_home_local_sticker_v1"

internal fun UIMessagePart.isLocalStickerImage(): Boolean =
    this is UIMessagePart.Image && metadata?.get(LOCAL_STICKER_KEY) == JsonPrimitive(true)
