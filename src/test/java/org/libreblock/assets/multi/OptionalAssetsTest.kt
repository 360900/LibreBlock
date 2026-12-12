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


package org.libreblock.assets.multi

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sources that need the network (the Mojang assets) are optional: a start or join without it continues with the others. */
class OptionalAssetsTest {
    private val path = minecraft("textures/block/stone.png")

    private class Source(private val content: String?, private val error: Throwable? = null) : AssetsManager {
        override var loaded = false

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = content?.let { ByteArrayInputStream(it.toByteArray()) }

        override fun load(latch: AbstractLatch?) {
            error?.let { throw it }
            loaded = true
        }

        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (content != null) this else null
    }

    private fun PriorityAssetsManager.read() = getOrNull(path)?.readBytes()?.decodeToString()

    @Test
    fun `optional source that can not be loaded is left out`() {
        val assets = PriorityAssetsManager()
        assets.addOptional(Source("mojang", IOException("Connection reset")))
        assets += Source("default")
        assets.load()

        assertEquals("default", assets.read())
        assertTrue(assets.loaded)
    }

    @Test
    fun `optional source that loads is used in its place`() {
        val assets = PriorityAssetsManager()
        assets.addOptional(Source("mojang"))
        assets += Source("default")
        assets.load()

        assertEquals("mojang", assets.read())
    }

    @Test
    fun `required source that can not be loaded still fails`() {
        val assets = PriorityAssetsManager()
        assets += Source("default", IOException("Connection reset"))
        assertFailsWith<IOException> { assets.load() }
    }

    @Test
    fun `only optional sources and none loads`() {
        val assets = PriorityAssetsManager()
        assets.addOptional(Source("mojang", IOException("Connection reset")))
        assets.load()

        assertNull(assets.read())
    }
}
