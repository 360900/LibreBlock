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

package org.libreblock.gui.rendering.system.base.layer

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.particle.ParticleRenderer
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** rendering/terrain rules 85 and 86, rendering/shaders-core 8: which layers draw in order and which through the improved transparency pass. */
class LayerTransparencyTest {

    @Test
    fun `classic transparency draws every layer but the pass-only ones in order`() {
        assertTrue(LayerTransparency.OPAQUE.inOrder(false))
        assertTrue(LayerTransparency.TRANSLUCENT.inOrder(false))
        assertTrue(LayerTransparency.CLASSIC.inOrder(false))
        assertFalse(LayerTransparency.IMPROVED.inOrder(false))
        for (transparency in LayerTransparency.entries) assertFalse(transparency.inPass(false))
    }

    @Test
    fun `improved transparency draws translucent layers through the pass`() {
        assertEquals(listOf(LayerTransparency.OPAQUE), LayerTransparency.entries.filter { it.inOrder(true) })
        assertEquals(listOf(LayerTransparency.TRANSLUCENT, LayerTransparency.IMPROVED), LayerTransparency.entries.filter { it.inPass(true) })
    }

    @Test
    fun `translucent terrain, entities, shadows, particles and the world border go through the pass`() {
        for (layer in listOf(TranslucentLayer, EntityLayer.Translucent, EntityLayer.Shadow, ParticleRenderer.PARTICLE_TRANSLUCENT, WorldBorderRenderer.WorldBorderLayer)) {
            assertEquals(LayerTransparency.TRANSLUCENT, layer.transparency, layer.toString())
        }
        for (layer in listOf(OpaqueLayer, EntityLayer.Opaque, EntityLayer.OpaqueText, EntityLayer.SeeThrough)) assertEquals(LayerTransparency.OPAQUE, layer.transparency, layer.toString())
    }
}
