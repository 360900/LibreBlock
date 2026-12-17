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

package org.libreblock.gui.rendering.sky

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.loader.file.FileTextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["rendering_sky"], dependsOnGroups = ["rendering"])
class SkyRendererIT {

    private fun SkyRenderer.field(name: String): Any? = SkyRenderer::class.java.getDeclaredField(name).apply { isAccessible = true }[this]

    private fun celestial(name: String) = SpriteTextureLoader(TextureAtlasType.CELESTIALS, minecraft(name))

    /** The sun, the eight moon phases and the end flash are sprites of the celestials atlas; assets without them keep the legacy sun and moon sheet. */
    fun `celestial bodies come from the celestials atlas`() {
        val context = RenderTestUtil.context
        val renderer = SkyRenderer(createSession(), context).apply { init(SimpleLatch(0)) }
        assertEquals((renderer.field("endFlash") as Texture).loader, celestial("end_flash"))
        val modern = minecraft("textures/environment/celestial/sun.png") in context.environment.assets
        val sun = (renderer.field("sun") as Texture).loader
        assertEquals(if (modern) sun else (sun as FileTextureLoader).file, if (modern) celestial("sun") else minecraft("textures/environment/sun.png"))
        @Suppress("UNCHECKED_CAST")
        val moon = (renderer.field("moon") as List<Pair<Texture, *>>).map { it.first.loader }
        if (modern) assertEquals(moon, listOf("full_moon", "waning_gibbous", "third_quarter", "waning_crescent", "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous").map { celestial("moon/$it") })
    }
}
