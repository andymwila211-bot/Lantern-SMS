package com.lantern.sms.ui.lantern

/**
 * Per-message deterministic silhouette variation so no two bubbles look identical.
 */
enum class BubbleShapeVariant {
    STRAIGHT,
    BENT_UP,
    BENT_DOWN,
    WITH_LEAF,
    BENT_WITH_LEAF
}

object BubbleVariationPicker {
    /**
     * Produces a stable non-negative 32-bit seed from message id and body content.
     */
    fun seedFor(messageId: Long, body: String): Int {
        var h = (messageId xor (messageId ushr 32)).toInt() * -1640531527
        h = h xor body.hashCode()
        h = ((h xor (h ushr 16)) * 0x45d9f3b)
        h = h xor (h ushr 16)
        return (h and 0x7FFFFFFF).coerceAtLeast(1)
    }

    /** Selects a board shape from the message seed. */
    fun variantFor(seed: Int): BubbleShapeVariant {
        val roll = seed % 100
        return when {
            roll < 22 -> BubbleShapeVariant.WITH_LEAF
            roll < 32 -> BubbleShapeVariant.BENT_WITH_LEAF
            roll < 56 -> BubbleShapeVariant.BENT_UP
            roll < 80 -> BubbleShapeVariant.BENT_DOWN
            else -> BubbleShapeVariant.STRAIGHT
        }
    }
}
