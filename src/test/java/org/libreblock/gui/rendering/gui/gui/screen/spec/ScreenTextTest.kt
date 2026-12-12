/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class ScreenTextTest {

    private fun assets(vararg files: Pair<String, String>) = PriorityAssetsManager().apply { this += MemoryPack(mapOf(*files)) }

    @Test
    fun `without a world the game keys come from the client assets`() {
        ScreenText.invalidate()
        val assets = assets("minecraft:lang/en_us.json" to """{"options.vsync":"VSync","options.videoTitle":"Video Settings"}""")
        val language = ScreenText.client(assets, "en_us")!!
        assertEquals("VSync", language.forceTranslate(minecraft("options.vsync")).message)
        assertEquals("Video Settings", language.forceTranslate(minecraft("options.videoTitle")).message)
    }

    @Test
    fun `the client language is kept until the assets, the code or a reload change it`() {
        ScreenText.invalidate()
        val assets = assets("minecraft:lang/en_us.json" to """{"a":"A"}""")
        val first = ScreenText.client(assets, "en_us")
        assertSame(first, ScreenText.client(assets, "en_us"))
        ScreenText.invalidate()
        assertNotSame(first, ScreenText.client(assets, "en_us"))
        assertNotSame(ScreenText.client(assets, "en_us"), ScreenText.client(assets("minecraft:lang/en_us.json" to """{"a":"B"}"""), "en_us"))
    }

    @Test
    fun `a reload that can not load the language keeps the previous one`() {
        ScreenText.invalidate()
        val files = mutableMapOf("minecraft:lang/en_us.json" to """{"a":"A"}""")
        val assets = PriorityAssetsManager().apply { this += MemoryPack(files) }
        val first = ScreenText.client(assets, "en_us")!!
        val revision = ScreenText.revision
        files["minecraft:lang/en_us.json"] = """{"a":"""
        ScreenText.invalidate()
        assertEquals(revision + 1, ScreenText.revision)
        assertSame(first, ScreenText.client(assets, "en_us"))
        assertEquals("A", ScreenText.client(assets, "en_us")!!.forceTranslate(minecraft("a")).message)
        assertSame(first, ScreenText.client(assets, "xx_yy_missing"))
    }
}
