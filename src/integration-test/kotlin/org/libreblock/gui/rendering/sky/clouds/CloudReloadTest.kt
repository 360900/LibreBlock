/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.sky.clouds

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.environment.AttributeModifier.Override
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil.Pack
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** A reload reads the cloud texture again and rebuilds the cloud mesh. */
@Test(groups = ["rendering"])
class CloudReloadTest {
    private val path = minecraft("textures/environment/clouds.png")

    private fun create(files: Map<ResourceLocation, ByteArray>): CloudRenderer {
        val context = EntityRendererTestUtil.createContext()
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += Pack(files) }
        context.environment = RenderEnvironment(createProfiles(), assets, null)
        context.requireSession().world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.CLOUD_COLOR to Override(EnvColor.WHITE))))
        return CloudRenderer(context.requireSession(), context).apply { reload() }
    }

    private fun CloudRenderer.frame(): Mesh? {
        prepareDrawAsync()
        postPrepareDraw()
        return mesh
    }

    fun `reload reads the cloud texture of the new packs and rebuilds the mesh`() {
        val files = mutableMapOf(path to png(4, 2, 0xFFFFFFFF.toInt()))
        val clouds = create(files)
        assertEquals(clouds.texture!!.width, 4)
        val old = clouds.frame()
        assertNotNull(old)

        files[path] = png(8, 2, 0xFFFFFFFF.toInt())
        clouds.reload()
        assertEquals(clouds.texture!!.width, 8)
        assertNull(clouds.mesh)
        val rebuilt = clouds.frame()
        assertNotNull(rebuilt)
        assertNotSame(rebuilt, old)
        clouds.unload()
    }

    fun `the first frame of a join does not wait for the clouds`() {
        val clouds = create(mapOf(path to png(4, 2, 0xFFFFFFFF.toInt())))
        clouds.asyncInit(SimpleLatch(0))
        clouds.prepareDrawAsync()
        val layer = clouds.stack.first()
        assertNull(layer.pending)
        assertNotNull(layer.building)
        clouds.postPrepareDraw()

        val end = System.nanoTime() + 10_000_000_000L
        while (clouds.frame() == null && System.nanoTime() < end) Thread.sleep(1)
        assertNotNull(clouds.mesh)
        assertNull(layer.building)
        clouds.unload()
    }

    fun `a mesh a worker builds for a frame that is gone is dropped`() {
        val clouds = create(mapOf(path to png(4, 2, 0xFFFFFFFF.toInt())))
        clouds.asyncInit(SimpleLatch(0))
        clouds.prepareDrawAsync()
        val building = clouds.stack.first().building!!
        clouds.unload()
        Thread.sleep(200)
        assertNull(building.take())
        assertNull(clouds.mesh)
    }

    fun `reload without a cloud texture drops the clouds`() {
        val files = mutableMapOf(path to png(4, 2, 0xFFFFFFFF.toInt()))
        val clouds = create(files)
        assertNotNull(clouds.frame())

        files.remove(path)
        clouds.reload()
        assertNull(clouds.texture)
        assertNull(clouds.mesh)
        assertNull(clouds.frame())
        clouds.unload()
    }

    fun `a mesh still building when the packs reload is never drawn`() {
        val files = mutableMapOf(path to png(4, 2, 0xFFFFFFFF.toInt()))
        val clouds = create(files)
        assertNotNull(clouds.frame())
        files[path] = png(8, 2, 0xFFFFFFFF.toInt())
        clouds.reload()
        clouds.prepareDrawAsync()

        files.remove(path)
        clouds.reload()
        clouds.postPrepareDraw()
        assertNull(clouds.mesh)
        clouds.unload()
    }

    fun `no cloud cells in range make no mesh`() {
        val files = mutableMapOf(path to png(4, 2, 0xFFFFFFFF.toInt()))
        val clouds = create(files)
        assertNotNull(clouds.frame())

        files[path] = png(4, 2, 0x00000000)
        clouds.reload()
        assertNotNull(clouds.texture)
        assertNull(clouds.frame())
        assertNull(clouds.frame())
        clouds.unload()
    }
}
