package com.afkeyboard.bubble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleLayoutTest {
    private val screen = ScreenArea(left = 0, top = 80, right = 1080, bottom = 2200)
    private val idle = 168 // 56dp @ 3x
    private val cancel = 144 // 48dp @ 3x
    private val gap = 24 // 8dp @ 3x
    private val margin = 24 // 8dp @ 3x

    @Test
    fun `right-edge message expands inward and stays inside screen bounds`() {
        val anchorX = screen.right - margin - idle // docked at right edge
        val messageWidth = 620
        val placement = BubbleLayout.place(
            bubbleX = anchorX,
            bubbleY = 700,
            idleSize = idle,
            bubbleWidth = messageWidth,
            bubbleHeight = 160,
            accessoryWidth = 0,
            gap = gap,
            screen = screen,
            margin = margin,
        )

        assertTrue(placement.accessoryOnLeft)
        assertTrue(placement.windowX >= screen.left + margin)
        assertTrue(placement.windowX + messageWidth <= screen.right - margin)
        // Right edge aligns with the bubble's right edge at the right dock
        assertEquals(anchorX + idle, placement.windowX + messageWidth)
    }

    @Test
    fun `left-edge message with Retry stays inside screen bounds and leaves room for Retry`() {
        val anchorX = screen.left + margin // docked at left edge
        val retryWidth = 260
        val placement = BubbleLayout.place(
            bubbleX = anchorX,
            bubbleY = 700,
            idleSize = idle,
            bubbleWidth = 650,
            bubbleHeight = 160,
            accessoryWidth = retryWidth,
            gap = gap,
            screen = screen,
            margin = margin,
        )

        assertFalse(placement.accessoryOnLeft)
        assertEquals(anchorX, placement.windowX)
        assertTrue(placement.windowX + 650 + gap + retryWidth <= screen.right - margin)
        assertEquals(screen.width - 2 * margin - retryWidth - gap, placement.maxBubbleWidth)
    }

    @Test
    fun `at largest font size, maxBubbleWidth reserves space so message never covers cancel or overflows`() {
        val narrowScreen = ScreenArea(left = 0, top = 0, right = 720, bottom = 1280)
        val hugeBubbleWidth = 900
        val placement = BubbleLayout.place(
            bubbleX = 600,
            bubbleY = 1200,
            idleSize = idle,
            bubbleWidth = hugeBubbleWidth,
            bubbleHeight = 320,
            accessoryWidth = cancel,
            gap = gap,
            screen = narrowScreen,
            margin = margin,
        )

        val expectedMax = narrowScreen.width - 2 * margin - cancel - gap
        assertEquals(expectedMax, placement.maxBubbleWidth)
        assertTrue(placement.windowX >= narrowScreen.left + margin)
        assertTrue(placement.windowX + placement.maxBubbleWidth + gap + cancel <= narrowScreen.right - margin)
        // Clamped vertically inside safe bottom
        assertTrue(placement.windowY >= narrowScreen.top + margin)
        assertTrue(placement.windowY + 320 <= narrowScreen.bottom - margin)
    }

    @Test
    fun `cancel stays beside the bubble on the inward side at both edges`() {
        val rightSide = BubbleLayout.place(
            bubbleX = screen.right - margin - idle,
            bubbleY = 500,
            idleSize = idle,
            bubbleWidth = 300,
            bubbleHeight = idle,
            accessoryWidth = cancel,
            gap = gap,
            screen = screen,
            margin = margin,
        )
        assertTrue(rightSide.accessoryOnLeft)
        assertEquals(screen.right - margin - 300 - gap - cancel, rightSide.windowX)

        val leftSide = BubbleLayout.place(
            bubbleX = screen.left + margin,
            bubbleY = 500,
            idleSize = idle,
            bubbleWidth = 300,
            bubbleHeight = idle,
            accessoryWidth = cancel,
            gap = gap,
            screen = screen,
            margin = margin,
        )
        assertFalse(leftSide.accessoryOnLeft)
        assertEquals(screen.left + margin, leftSide.windowX)
    }

    @Test
    fun `clampAnchor keeps dragged bubble inside safe screen area`() {
        assertEquals(
            Pair(screen.left + margin, screen.top + margin),
            BubbleLayout.clampAnchor(-50, 0, idle, screen, margin),
        )
        assertEquals(
            Pair(screen.right - margin - idle, screen.bottom - margin - idle),
            BubbleLayout.clampAnchor(2000, 3000, idle, screen, margin),
        )
    }
}
