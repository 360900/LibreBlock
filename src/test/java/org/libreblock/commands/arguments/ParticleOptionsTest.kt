/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.arguments

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** other/gaps-6 test vectors, Part 2, particle options. */
class ParticleOptionsTest {
    private val registries = object : CommandRegistryView {
        override fun hasLookupRegistry(registry: ResourceLocation) = registry in setOf(CommandRegistryView.BLOCK_REGISTRY, CommandRegistryView.ITEM_REGISTRY, CommandRegistryView.PARTICLE_TYPE_REGISTRY)

        override fun elementIds(registry: ResourceLocation): Collection<ResourceLocation> = when (registry) {
            CommandRegistryView.BLOCK_REGISTRY -> listOf(minecraft("stone"), minecraft("oak_log"))
            CommandRegistryView.ITEM_REGISTRY -> listOf(minecraft("air"), minecraft("apple"), minecraft("stone"))
            CommandRegistryView.PARTICLE_TYPE_REGISTRY -> listOf("dust", "entity_effect", "effect", "bubble_column_up", "block", "falling_dust", "item", "vibration", "trail", "angry_villager", "shriek", "geyser").map { minecraft(it) }
            else -> emptyList()
        }

        override fun blockProperties(blockId: ResourceLocation) = if (blockId == minecraft("oak_log")) mapOf("axis" to listOf("x", "y", "z")) else emptyMap()
        override fun blockDefaultProperties(blockId: ResourceLocation) = if (blockId == minecraft("oak_log")) mapOf("axis" to "y") else emptyMap()
    }

    private val withComponents = object : CommandRegistryView {
        override fun hasLookupRegistry(registry: ResourceLocation) = registry == CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY || registries.hasLookupRegistry(registry)

        override fun elementIds(registry: ResourceLocation): Collection<ResourceLocation> = when (registry) {
            CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY -> listOf("max_stack_size", "damage", "creative_slot_lock").map { minecraft(it) }
            else -> registries.elementIds(registry)
        }
    }

    private val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = registries)

    private fun parse(text: String, context: CommandParseContext = this.context) = ParticleArgumentType.parse(BrigadierReader(text), context).options

    private fun components(components: String, context: CommandParseContext = this.context) = (parse("minecraft:item{item:{id:\"minecraft:apple\",components:$components}}", context)["item"] as ParticleOptions.ItemValue).components

    private fun invalid(text: String, context: CommandParseContext = this.context): String {
        val error = assertThrows<CommandSyntaxError> { parse(text, context) }
        assertEquals("particle.invalidOptions", error.key)
        assertEquals(-1, error.position)
        return error.args.single() as String
    }

    @Test
    fun `dust colors and scale`() {
        assertEquals(mapOf("color" to 0xFF7F7F7F.toInt(), "scale" to 1.5f), parse("minecraft:dust{color:[0.5,0.5,0.5],scale:1.5}"))
        assertEquals(0xFF7E0000.toInt(), parse("minecraft:dust{color:[1.5,0.0,0.0],scale:1}")["color"])
        assertEquals(126, ParticleOptions.channel(1.5f))
        assertEquals("Value must be within range [0.01;4.0]: 5.0", invalid("minecraft:dust{color:[1.0,0.0,0.0],scale:5}"))
        assertEquals(0x00FF0000, parse("minecraft:dust{color:16711680,scale:1}")["color"])
        assertEquals(0xFFFF0000.toInt(), parse("minecraft:dust{color:[1.0,0.0,0.0],scale:1}")["color"])
    }

    @Test
    fun `colors with alpha, defaults and ranges`() {
        assertEquals(mapOf("color" to 0x7FFF0000), parse("minecraft:entity_effect{color:[1.0,0.0,0.0,0.5]}"))
        assertTrue("color" in invalid("minecraft:entity_effect"))
        assertEquals(mapOf("color" to -1, "power" to 1.0f), parse("minecraft:effect"))
        assertEquals(mapOf("pop_chance" to 0.0f), parse("minecraft:bubble_column_up"))
        assertEquals("Value must be within range [0.0;1.0]: 1.5", invalid("minecraft:bubble_column_up{pop_chance:1.5}"))
        assertEquals(emptyMap(), parse("minecraft:angry_villager{x:1}"))
    }

    @Test
    fun `block states`() {
        assertEquals(ParticleOptions.BlockStateValue(minecraft("oak_log"), mapOf("axis" to "x")), parse("minecraft:block{block_state:{id:\"minecraft:oak_log\",properties:{axis:\"x\"}}}")["block_state"])
        assertEquals(ParticleOptions.BlockStateValue(minecraft("stone"), emptyMap()), parse("minecraft:block{block_state:\"minecraft:stone\"}")["block_state"])
        assertEquals(ParticleOptions.BlockStateValue(minecraft("oak_log"), mapOf("axis" to "y")), parse("minecraft:falling_dust{block_state:\"minecraft:oak_log\"}")["block_state"])
    }

    @Test
    fun `items, position sources and vectors`() {
        assertEquals(ParticleOptions.ItemValue(minecraft("apple"), 3, emptyMap<String, Any>()), parse("minecraft:item{item:{id:\"minecraft:apple\",count:3}}")["item"])
        assertEquals("Item must not be minecraft:air", invalid("minecraft:item{item:\"minecraft:air\"}"))
        assertEquals(mapOf("minecraft:max_stack_size" to 5), (parse("minecraft:item{item:{id:\"minecraft:apple\",components:{\"minecraft:max_stack_size\":5}}}")["item"] as ParticleOptions.ItemValue).components)
        assertEquals("Not a map: 3", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:3}}"))
        assertEquals("Value must be within range [1;99]: 100", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"minecraft:max_stack_size\":100}}}"))
        assertEquals(mapOf("destination" to ParticleOptions.BlockPositionSource(1, 2, 3), "arrival_in_ticks" to 20), parse("minecraft:vibration{destination:{type:\"minecraft:block\",pos:[1,2,3]},arrival_in_ticks:20}"))
        assertEquals("Entity position sources are not allowed", invalid("minecraft:vibration{destination:{type:\"minecraft:entity\"},arrival_in_ticks:20}"))
        assertEquals("Value must be positive: 0", invalid("minecraft:trail{target:[0.0,64.0,0.0],color:16711680,duration:0}"))
    }

    @Test
    fun `component keys without a component registry`() {
        assertEquals(mapOf("minecraft:no_such_component" to 1), components("{\"minecraft:no_such_component\":1}"))
        assertEquals("Unknown component type: minecraft:creative_slot_lock", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"minecraft:creative_slot_lock\":{}}}}"))
        assertEquals("Unknown component type: minecraft:map_post_processing", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"!minecraft:map_post_processing\":{}}}}"))
    }

    @Test
    fun `component keys with a component registry`() {
        val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = withComponents)
        assertEquals(mapOf("minecraft:max_stack_size" to 5), components("{\"minecraft:max_stack_size\":5}", context))
        assertEquals("Unknown component type: minecraft:no_such_component", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"minecraft:no_such_component\":1}}}", context))
        assertEquals("Unknown component type: minecraft:no_such_component", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"!minecraft:no_such_component\":{}}}}", context))
        assertEquals("Unknown component type: minecraft:creative_slot_lock", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"minecraft:creative_slot_lock\":{}}}}", context))
        assertEquals("Unknown component type: minecraft:creative_slot_lock", invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"!minecraft:creative_slot_lock\":{}}}}", context))
    }

    @Test
    fun `removed components take an empty map`() {
        assertEquals(mapOf("!minecraft:damage" to emptyMap<String, Any>()), components("{\"!minecraft:damage\":{}}"))
        assertEquals(mapOf("!minecraft:damage" to emptyMap<String, Any>()), components("{\"!minecraft:damage\":{}}", CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = withComponents)))
        assertTrue("minecraft:damage" in invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"!minecraft:damage\":{x:1}}}}"))
        assertTrue("minecraft:damage" in invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"!minecraft:damage\":5}}}"))
        assertTrue("minecraft:damage" in invalid("minecraft:item{item:{id:\"minecraft:apple\",components:{\"!minecraft:damage\":[]}}}"))
    }

    @Test
    fun `fractional numbers truncate toward zero`() {
        assertEquals(mapOf("delay" to 2), parse("minecraft:shriek{delay:2.7}"))
        assertEquals(mapOf("delay" to -2), parse("minecraft:shriek{delay:-2.7d}"))
        assertEquals(mapOf("water_blocks" to 1), parse("minecraft:geyser{water_blocks:1.9f}"))
        assertEquals("Value must be positive: 0", invalid("minecraft:geyser{water_blocks:0.9}"))
        assertEquals(0x00FF0000, parse("minecraft:dust{color:16711680.7,scale:1}")["color"])
        assertEquals(3, (parse("minecraft:item{item:{id:\"minecraft:apple\",count:3.9}}")["item"] as ParticleOptions.ItemValue).count)
        assertEquals(ParticleOptions.BlockPositionSource(1, 2, -3), parse("minecraft:vibration{destination:{type:\"minecraft:block\",pos:[1.5,2.9,-3.5]},arrival_in_ticks:20.5}")["destination"])
    }
}
