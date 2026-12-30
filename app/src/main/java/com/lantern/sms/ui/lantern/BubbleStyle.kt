package com.lantern.sms.ui.lantern

/**
 * Physical material styles for Lantern SMS message bubbles.
 * Each procedural style generates unique, non-identical organic silhouettes,
 * surface normals, cracks/knots/creases, and optional details per message seed.
 */
enum class BubbleStyle(val label: String) {
    FROSTED("Frosted"),
    JELLY("Jelly"),
    STONE("Stone"),
    WOOD("Wood"),
    STAMP("Stamp");

    val usesSerifTypography: Boolean
        get() = this == STAMP
}

/**
 * Per-message deterministic silhouette variation so no two bubbles look identical.
 */
enum class BubbleShapeVariant {
    STRAIGHT,
    BENT_UP,
    BENT_DOWN,
    SPLIT_ROCK,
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

    /**
     * Selects an organic shape variant based on material and message seed.
     */
    fun variantFor(style: BubbleStyle, seed: Int): BubbleShapeVariant {
        val roll = (seed % 100)
        return when (style) {
            BubbleStyle.STONE -> when {
                roll < 22 -> BubbleShapeVariant.SPLIT_ROCK
                roll < 38 -> BubbleShapeVariant.WITH_LEAF
                roll < 52 -> BubbleShapeVariant.BENT_UP
                roll < 66 -> BubbleShapeVariant.BENT_DOWN
                else -> BubbleShapeVariant.STRAIGHT
            }
            BubbleStyle.WOOD -> when {
                roll < 22 -> BubbleShapeVariant.WITH_LEAF
                roll < 32 -> BubbleShapeVariant.BENT_WITH_LEAF
                roll < 56 -> BubbleShapeVariant.BENT_UP
                roll < 80 -> BubbleShapeVariant.BENT_DOWN
                else -> BubbleShapeVariant.STRAIGHT
            }
            BubbleStyle.JELLY -> when {
                roll < 34 -> BubbleShapeVariant.BENT_UP
                roll < 68 -> BubbleShapeVariant.BENT_DOWN
                else -> BubbleShapeVariant.STRAIGHT
            }
            BubbleStyle.STAMP, BubbleStyle.FROSTED -> BubbleShapeVariant.STRAIGHT
        }
    }
}
