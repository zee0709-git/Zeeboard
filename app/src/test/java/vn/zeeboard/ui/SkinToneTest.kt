package vn.zeeboard.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinToneTest {
    private val wide = EmojiCompat.WIDE
    private val latest = EmojiCompat.LATEST

    @Test fun appliesAndStrips() {
        assertEquals("👍🏽", SkinTone.apply("👍", 3, wide))
        assertEquals("👍", SkinTone.apply("👍", 0, wide))
        assertEquals("😀", SkinTone.apply("😀", 3, latest))          // mặt cười không có màu da
        assertEquals("✌🏻", SkinTone.apply("✌️", 1, wide))        // bỏ FE0F khi gắn màu
        assertEquals("👍🏿", SkinTone.apply("👍🏽", 5, wide))       // đổi màu, không chồng hai màu
        assertEquals("🤷🏼‍♂️", SkinTone.apply("🤷‍♂️", 2, wide)) // chuỗi ZWJ
        assertEquals("👍", SkinTone.strip("👍🏽"))
    }

    @Test fun newTonesOnlyWhenLevelAllows() {
        assertEquals("🤝", SkinTone.apply("🤝", 3, wide))
        assertEquals("🤝🏽", SkinTone.apply("🤝", 3, latest))
        assertEquals("🫶🏽", SkinTone.apply("🫶", 3, EmojiCompat.IOS18))
        assertEquals("🫷🏽", SkinTone.apply("🫷", 3, latest))
        assertEquals("💑🏽", SkinTone.apply("💑", 3, latest))
    }

    @Test fun compatLevels() {
        assertTrue(EmojiCompat.safe("😀", wide))
        assertTrue(EmojiCompat.safe("👍🏽", wide))
        assertTrue(EmojiCompat.safe("❤️‍🔥", wide))        // tim lửa: cũ
        assertTrue(EmojiCompat.safe("🐈‍⬛", wide))        // mèo đen: cũ
        assertTrue(EmojiCompat.safe("🧑‍🤝‍🧑", wide))
        assertFalse(EmojiCompat.safe("🫠", wide))
        assertTrue(EmojiCompat.safe("🫠", EmojiCompat.IOS18))
        assertTrue(EmojiCompat.safe("🩷", EmojiCompat.IOS18))
        assertTrue(EmojiCompat.safe("🐦‍🔥", EmojiCompat.IOS18))
        assertFalse(EmojiCompat.safe("🫩", EmojiCompat.IOS18))   // 16.0
        assertTrue(EmojiCompat.safe("🫩", latest))
        assertFalse(EmojiCompat.safe("🤝🏽", wide))
        assertTrue(EmojiCompat.safe("🤝🏽", EmojiCompat.IOS18))
    }
}
