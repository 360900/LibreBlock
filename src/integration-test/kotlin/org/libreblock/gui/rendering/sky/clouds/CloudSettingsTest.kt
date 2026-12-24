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

package org.libreblock.gui.rendering.sky.clouds

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.environment.AttributeModifier.Override
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil.Pack
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** The movement, distance and layer settings change what the cloud renderer draws. */
@Test(groups = ["rendering"])
class CloudSettingsTest {

    private class Fixture {
        val context = EntityRendererTestUtil.createContext()
        val session = context.requireSession()
        val clouds: CloudRenderer

        init {
            val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += Pack(mutableMapOf(minecraft("textures/environment/clouds.png") to png(256, 256, 0xFFFFFFFF.toInt()))) }
            context.environment = RenderEnvironment(createProfiles(), assets, null)
            session.world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.CLOUD_COLOR to Override(EnvColor.WHITE))))
            (context.camera.view.view as FirstPersonView).eyePosition = Vec3d(8.0, 64.0, 8.0)
            clouds = CloudRenderer(session, context).apply { reload() }
        }

        val settings get() = context.environment.profiles.rendering.sky.clouds

        fun frame(age: Long = 0L): List<CloudRenderer.Layer> {
            session.world.time = WorldTime(age = age)
            clouds.prepareDrawAsync()
            clouds.postPrepareDraw()
            return clouds.stack
        }
    }

    private fun CloudRenderer.Layer.x() = origin.cellX * CloudGrid.CELL + origin.offsetX

    fun `the defaults draw one moving layer at the cloud height`() {
        val fixture = Fixture()
        val layer = fixture.frame().single()
        assertEquals(layer.bottom, 192.33f)
        assertNotNull(layer.mesh)
        val x = layer.x()
        assertEquals(fixture.frame(100L).single().x(), x + 3.0f, 0.01f)
        fixture.clouds.unload()
    }

    fun `clouds stay in place while movement is off`() {
        val fixture = Fixture()
        val x = fixture.frame(100L).single().x()
        fixture.settings.movement = false
        assertEquals(fixture.frame(1000L).single().x(), x)
        fixture.settings.movement = true
        assertNotEquals(fixture.frame(1000L).single().x(), x)
        fixture.clouds.unload()
    }

    fun `the distance limit lowers the clouds`() {
        val fixture = Fixture()
        fixture.settings.maxDistance = 60.0f
        assertEquals(fixture.frame().single().bottom, 124.0f)
        fixture.clouds.unload()
    }

    fun `layers are added and removed`() {
        val fixture = Fixture()
        fixture.settings.layers = 3
        val layers = fixture.frame()
        assertEquals(layers.map { it.bottom }, listOf(192.33f, 192.33f + 4.0f, 192.33f + 8.0f))
        for (layer in layers) assertNotNull(layer.mesh)

        fixture.settings.layers = 1
        assertEquals(fixture.frame(), layers.take(1))
        assertNotNull(layers[0].mesh)
        assertNull(layers[2].mesh)
        fixture.clouds.unload()
    }
}
