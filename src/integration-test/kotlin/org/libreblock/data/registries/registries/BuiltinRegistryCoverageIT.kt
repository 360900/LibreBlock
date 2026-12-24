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

package org.libreblock.data.registries.registries

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.registries.effects.PixlyzerStatusEffectType
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.fluid.FluidFactories
import org.libreblock.gui.rendering.entities.factory.DefaultEntityModels
import org.libreblock.gui.rendering.particle.ParticleProviders
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Whether the client knows what the built-in 26.4 registries hold. */
@Test(groups = ["registries"])
class BuiltinRegistryCoverageIT {
    private val registries get() = CreativeTestUtil.vanilla

    fun entities() {
        assertEquals(registries.entityType.map { it.identifier }.toSet().size, 163)
        assertEquals(registries.entityType.filter { DefaultEntityFactories[it.identifier] == null }.map { it.identifier.path }, emptyList<String>())
    }

    /** The types without a renderer draw nothing. */
    fun `entity renderers`() {
        val missing = registries.entityType.filter { DefaultEntityModels[it.identifier] == null }.map { it.identifier.path }.toSet()
        assertEquals(missing, setOf("area_effect_cloud", "interaction", "marker"))
    }

    fun particles() {
        assertEquals(registries.particleType.filter { it.identifier !in ParticleProviders }.map { it.identifier.path }, emptyList<String>())
    }

    fun effects() {
        assertEquals(registries.statusEffect.filter { it is PixlyzerStatusEffectType }.map { it.identifier.path }, emptyList<String>())
    }

    fun fluids() {
        assertEquals(registries.fluid.filter { FluidFactories[it.identifier] == null }.map { it.identifier.path }, emptyList<String>())
    }

    fun `block entities`() {
        val built = registries.block.mapNotNull { BlockEntityTypes.typeOf(it.identifier)?.identifier }.toSet()
        assertEquals(registries.blockEntityType.map { it.identifier }.filter { it !in built }.map { it.path }, emptyList<String>())
    }
}
