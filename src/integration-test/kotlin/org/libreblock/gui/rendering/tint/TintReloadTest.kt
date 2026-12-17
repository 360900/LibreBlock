/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.tint

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO

/** Colour maps are read again and the block tint cache is cleared on every resource reload (world/biome-blending 2.1 and 5.4). */
@Test(groups = ["rendering"])
class TintReloadTest {

    private fun pack(argb: Int): AssetsManager {
        val root = Files.createTempDirectory("tint-reload")
        val file = root.resolve("assets/minecraft/textures/colormap/grass.png")
        Files.createDirectories(file.parent)
        val image = BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 256) for (x in 0 until 256) image.setRGB(x, y, argb)
        ImageIO.write(image, "png", file.toFile())
        return DirectoryAssetsManager(root).apply { load() }
    }

    fun `reload reads the colour maps again and clears the tint cache`() {
        val session = SessionTestUtil.createSession()
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        val tints = TintManager(context)

        tints.loadColorMaps(pack(0xFF112233.toInt()))
        assertEquals(tints.grass.lookup(0.5, 1.0), 0xFF112233.toInt())
        val cache = session.world.biomes.tints
        cache.get(this, 0, 64, 0) { 0x123 }
        assertEquals(cache.get(this, 0, 64, 0) { 0x456 }, 0x123)

        tints.loadColorMaps(pack(0xFF445566.toInt()))
        assertEquals(tints.grass.lookup(0.5, 1.0), 0xFF445566.toInt())
        assertEquals(cache.get(this, 0, 64, 0) { 0x456 }, 0x456)
    }

    fun `color maps keep the png alpha channel`() {
        val session = SessionTestUtil.createSession()
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        val tints = TintManager(context)
        val argb = 0x80112233.toInt()
        tints.loadColorMaps(pack(argb))
        assertEquals(tints.grass.lookup(0.5, 1.0), argb)
    }
}
