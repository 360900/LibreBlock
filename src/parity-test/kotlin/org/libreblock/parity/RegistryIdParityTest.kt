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

package org.libreblock.parity

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.versions.VersionLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.fail
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test

/** Every registry the client builds for [VersionLoader.VANILLA] has the ids of vanilla's `reports/registries.json`. */
class RegistryIdParityTest {
    private lateinit var vanilla: Map<String, Map<String, Int>>
    private lateinit var registries: Registries

    @BeforeClass
    fun setup() {
        vanilla = ParityUtil.release(VersionLoader.VANILLA).data.registries
        registries = ParityClient.version(VersionLoader.VANILLA).load(ResourcesProfile(), SimpleLatch(0))
    }

    @Test
    fun `registry ids match vanilla`() {
        val errors = mutableListOf<String>()
        for ((name, registry) in mapOf<String, AbstractRegistry<*>>(
            "block" to registries.block, "item" to registries.item, "sound_event" to registries.soundEvent, "particle_type" to registries.particleType,
            "mob_effect" to registries.statusEffect, "fluid" to registries.fluid, "villager_profession" to registries.villagerProfession, "villager_type" to registries.villagerType,
            "position_source_type" to registries.vibrationSource, "attribute" to registries.attribute, "recipe_display" to registries.recipeDisplay, "slot_display" to registries.slotDisplay, "menu" to registries.containerType, "command_argument_type" to registries.argumentType, "data_component_type" to registries.dataComponentType,
        )) {
            for ((id, protocolId) in vanilla["minecraft:$name"]!!) {
                if (registry == registries.item && id == "minecraft:air") continue // air stacks are no stacks
                val ours = when (val entry = registry.getOrNull(protocolId)) {
                    is Identified -> entry.identifier.toString()
                    else -> entry?.toString()
                }
                if (ours != id) errors += "$name #$protocolId: ours=$ours vanilla=$id"
            }
        }
        if (errors.isNotEmpty()) fail("${errors.size} id mismatches:\n" + errors.joinToString("\n"))
    }

    @Test
    fun `entity data indices follow the class hierarchy`() {
        assertEquals(registries.getEntityDataIndex(Entity.FLAGS_DATA), 0)
        assertEquals(registries.getEntityDataIndex(Entity.TICKS_FROZEN_DATA), 7)
    }
}
