package org.tasks.files

import org.junit.Assert.assertEquals
import org.junit.Test

class FileHelperTest {
    @Test
    fun baseNameDropsTheExtension() {
        assertEquals("photo", FileHelper.baseName("photo.png"))
    }

    @Test
    fun missingFilenameGetsAGeneratedName() {
        assertEquals("attachment", FileHelper.baseName(null))
    }

    @Test
    fun blankFilenameGetsAGeneratedName() {
        assertEquals("attachment", FileHelper.baseName(".png"))
    }

    @Test
    fun extensionGetsADot() {
        assertEquals(".png", FileHelper.extensionSuffix("png"))
        assertEquals(".png", FileHelper.extensionSuffix(".png"))
    }

    @Test
    fun missingExtensionIsLeftOff() {
        assertEquals("", FileHelper.extensionSuffix(null))
        assertEquals("", FileHelper.extensionSuffix(""))
    }
}
