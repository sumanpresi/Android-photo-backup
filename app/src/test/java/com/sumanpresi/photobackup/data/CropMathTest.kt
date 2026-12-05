package com.sumanpresi.photobackup.data

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class CropMathTest {
    private val r = floatArrayOf(0.1f, 0.2f, 0.6f, 0.9f)
    private fun src(rot: Int) = PhotoEditor.toSourceRect(r, rot)

    @Test fun noRotationKeepsRect() = assertArrayEquals(r, src(0), 1e-6f)

    @Test fun rotate180() = assertArrayEquals(floatArrayOf(0.4f, 0.1f, 0.9f, 0.8f), src(180), 1e-6f)

    // A crop of the top-left corner of the picture after turning it right (90° clockwise)
    // is the bottom-left corner of the original picture.
    @Test fun rotate90TopLeftCornerIsSourceBottomLeft() =
        assertArrayEquals(floatArrayOf(0f, 0.5f, 0.5f, 1f), PhotoEditor.toSourceRect(floatArrayOf(0f, 0f, 0.5f, 0.5f), 90), 1e-6f)

    @Test fun rotate270TopLeftCornerIsSourceTopRight() =
        assertArrayEquals(floatArrayOf(0.5f, 0f, 1f, 0.5f), PhotoEditor.toSourceRect(floatArrayOf(0f, 0f, 0.5f, 0.5f), 270), 1e-6f)

    @Test fun negativeAnglesWork() = assertArrayEquals(src(270), src(-90), 1e-6f)

    @Test fun resultStaysInsidePicture() {
        for (rot in listOf(0, 90, 180, 270)) {
            val s = src(rot)
            for (v in s) assert(v in 0f..1f)
            assert(s[0] < s[2] && s[1] < s[3])
        }
    }
}
