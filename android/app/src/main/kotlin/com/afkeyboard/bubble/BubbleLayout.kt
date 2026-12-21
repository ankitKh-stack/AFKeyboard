package com.afkeyboard.bubble

/** Usable screen rectangle (excluding system bars / display cutouts) in screen pixels. */
data class ScreenArea(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/** Where the overlay window sits, which side accessories go on, and how wide the bubble pill may grow. */
data class BubblePlacement(
    val windowX: Int,
    val windowY: Int,
    val accessoryOnLeft: Boolean,
    val maxBubbleWidth: Int,
)

/**
 * Pure placement math for the floating bubble cluster so messages and accessories stay on screen
 * wherever the bubble is dragged and never overlap each other, even at the largest font size.
 */
object BubbleLayout {
    fun clampAnchor(
        bubbleX: Int,
        bubbleY: Int,
        idleSize: Int,
        screen: ScreenArea,
        margin: Int,
    ): Pair<Int, Int> {
        val minX = screen.left + margin
        val maxX = (screen.right - margin - idleSize).coerceAtLeast(minX)
        val minY = screen.top + margin
        val maxY = (screen.bottom - margin - idleSize).coerceAtLeast(minY)
        return bubbleX.coerceIn(minX, maxX) to bubbleY.coerceIn(minY, maxY)
    }

    fun place(
        bubbleX: Int,
        bubbleY: Int,
        idleSize: Int,
        bubbleWidth: Int,
        bubbleHeight: Int,
        accessoryWidth: Int,
        gap: Int,
        screen: ScreenArea,
        margin: Int,
    ): BubblePlacement {
        val safeLeft = screen.left + margin
        val safeRight = (screen.right - margin).coerceAtLeast(safeLeft)
        val safeTop = screen.top + margin
        val safeBottom = (screen.bottom - margin).coerceAtLeast(safeTop)
        val availableWidth = (safeRight - safeLeft).coerceAtLeast(0)

        val accessoryOnLeft = bubbleX + idleSize / 2 >= (screen.left + screen.right) / 2
        val accessorySpan = if (accessoryWidth > 0) accessoryWidth + gap else 0
        val maxBubbleWidth = (availableWidth - accessorySpan).coerceAtLeast(idleSize.coerceAtMost(availableWidth))
        val clampedBubbleWidth = bubbleWidth.coerceAtMost(maxBubbleWidth)
        val totalWidth = clampedBubbleWidth + accessorySpan

        val desiredX = if (accessoryOnLeft) {
            bubbleX + idleSize - totalWidth
        } else {
            bubbleX
        }
        val windowX = desiredX.coerceIn(safeLeft, (safeRight - totalWidth).coerceAtLeast(safeLeft))

        val desiredY = bubbleY + (idleSize - bubbleHeight) / 2
        val windowY = desiredY.coerceIn(safeTop, (safeBottom - bubbleHeight).coerceAtLeast(safeTop))

        return BubblePlacement(
            windowX = windowX,
            windowY = windowY,
            accessoryOnLeft = accessoryOnLeft,
            maxBubbleWidth = maxBubbleWidth,
        )
    }
}
