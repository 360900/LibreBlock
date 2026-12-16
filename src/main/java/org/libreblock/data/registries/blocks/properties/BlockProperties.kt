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

package org.libreblock.data.registries.blocks.properties

import de.bixilon.kutil.enums.ValuesEnum
import de.bixilon.kutil.exception.FastException
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.list.BlockPropertyList
import org.libreblock.data.registries.blocks.properties.primitives.BooleanProperty
import org.libreblock.data.registries.blocks.properties.primitives.IntProperty
import org.libreblock.data.registries.blocks.properties.primitives.NamedProperty
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.building.SlabBlock
import org.libreblock.data.registries.blocks.types.building.StairsBlock
import org.libreblock.data.registries.blocks.types.building.dirt.SnowyBlock
import org.libreblock.data.registries.blocks.types.building.snow.SnowLayerBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock

@Deprecated("Fallback data")
object BlockProperties {
    private val list: MutableList<BlockProperty<*>> = mutableListOf()


    val POWERED = BooleanProperty("powered").register()
    val TRIGGERED = BooleanProperty("triggered").register()
    val INVERTED = BooleanProperty("inverted").register()
    val LIT = BooleanProperty("lit").register()
    val WATERLOGGED = BooleanProperty("waterlogged").register()
    val SLAB_HALF = EnumProperty("half", Halves).register()
    val SLAB_TYPE = SlabBlock.TYPE.register()
    val FLUID_LEVEL = FluidBlock.LEVEL.register()
    val MOISTURE_LEVEL = IntProperty("moisture", 0..7).register()
    val HONEY_LEVEL = IntProperty("honey_level", 0..5).register()
    val PISTON_EXTENDED = BooleanProperty("extended").register()
    val PISTON_TYPE = EnumProperty("type", PistonTypes).register()
    val PISTON_SHORT = BooleanProperty("short").register()
    val RAILS_SHAPE = EnumProperty("shape", Shapes).register()
    val STAIRS_SHAPE = EnumProperty("shape", StairsBlock.Shapes).register()
    val SNOWY = SnowyBlock.SNOWY.register()
    val STAGE = IntProperty("stage", 0..1).register()
    val DISTANCE = IntProperty("distance", 0..7).register()
    val LEAVES_PERSISTENT = BooleanProperty("persistent").register()
    val BED_PART = EnumProperty("part", BedParts).register()
    val BED_OCCUPIED = BooleanProperty("occupied").register()
    val TNT_UNSTABLE = BooleanProperty("unstable").register()
    val DOOR_HINGE = EnumProperty("hinge", Sides).register()
    val DOOR_OPEN = BooleanProperty("open").register()
    val AGE = IntProperty("age").register()
    val INSTRUMENT = EnumProperty("instrument", Instruments).register()
    val NOTE = IntProperty("note", 0..24).register()
    val REDSTONE_POWER = IntProperty("power", 0..15).register()

    val MULTIPART_NORTH = EnumProperty("north", MultipartDirections).register()
    val MULTIPART_WEST = EnumProperty("west", MultipartDirections).register()
    val MULTIPART_SOUTH = EnumProperty("south", MultipartDirections).register()
    val MULTIPART_EAST = EnumProperty("east", MultipartDirections).register()
    val MULTIPART_UP = EnumProperty("up", MultipartDirections).register()
    val MULTIPART_DOWN = EnumProperty("down", MultipartDirections).register()

    val SNOW_LAYERS = SnowLayerBlock.LAYERS.register()
    val FENCE_IN_WALL = BooleanProperty("in_wall").register()
    val SCAFFOLDING_BOTTOM = BooleanProperty("bottom").register()
    val TRIPWIRE_DISARMED = BooleanProperty("disarmed").register()
    val TRIPWIRE_IN_AIR = BooleanProperty("in_air").register()
    val TRIPWIRE_ATTACHED = BooleanProperty("attached").register()
    val STRUCTURE_BLOCK_MODE = EnumProperty("mode", StructureBlockModes, order = listOf(StructureBlockModes.SAVE, StructureBlockModes.LOAD, StructureBlockModes.CORNER, StructureBlockModes.DATA)).register()
    val COMPARATOR_MODE = EnumProperty("mode", StructureBlockModes, order = listOf(StructureBlockModes.COMPARE, StructureBlockModes.SUBTRACT)).register()
    val COMMAND_BLOCK_CONDITIONAL = BooleanProperty("conditional").register()
    val BUBBLE_COLUMN_DRAG = BooleanProperty("drag").register()
    val BELL_ATTACHMENT = EnumProperty("attachment", Attachments, allowed = Attachments.set(Attachments.FLOOR, Attachments.CEILING, Attachments.SINGLE_WALL, Attachments.DOUBLE_WALL)).register()
    val LANTERN_HANGING = BooleanProperty("hanging").register()
    val SEA_PICKLE_PICKLES = IntProperty("pickles", 1..4).register()
    val LECTERN_BOOK = BooleanProperty("has_book").register()

    val BREWING_STAND_BOTTLE_0 = BooleanProperty("has_bottle_0").register()
    val BREWING_STAND_BOTTLE_1 = BooleanProperty("has_bottle_1").register()
    val BREWING_STAND_BOTTLE_2 = BooleanProperty("has_bottle_2").register()

    val CHEST_TYPE = EnumProperty("type", ChestTypes).register()

    val CAKE_BITES = IntProperty("bites", 0..6).register()
    val BAMBOO_LEAVES = EnumProperty("leaves", BambooLeaves).register()
    val REPEATER_LOCKED = BooleanProperty("locked").register()
    val REPEATER_DELAY = IntProperty("delay", 1..4).register()
    val PORTAL_FRAME_EYE = BooleanProperty("eye").register()
    val JUKEBOX_HAS_RECORD = BooleanProperty("has_record").register()
    val CAMPFIRE_SIGNAL_FIRE = BooleanProperty("signal_fire").register()
    val TURTLE_EGS_EGGS = IntProperty("eggs", 1..4).register()
    val TURTLE_EGGS_HATCH = IntProperty("hatch", 0..2).register()
    val RESPAWN_ANCHOR_CHARGES = IntProperty("charges", 0..4).register()
    val CANDLES = IntProperty("candles", 1..4).register()
    val FACE = EnumProperty("face", Attachments, allowed = Attachments.set(Attachments.FLOOR, Attachments.WALL, Attachments.CEILING)).register()
    val HOPPER_ENABLED = BooleanProperty("enabled").register()

    val DRIPSTONE_THICKNESS = EnumProperty("thickness", Thicknesses).register()


    val LEGACY_BLOCK_UPDATE = BooleanProperty("block_update").register()
    val LEGACY_SMOOTH = BooleanProperty("smooth").register()
    val SCULK_SENSOR_PHASE = EnumProperty("sculk_sensor_phase", SensorPhases).register()
    val DRIPSTONE_TILT = EnumProperty("tilt", Tilts).register()
    val CAVE_VINES_BERRIES = BooleanProperty("berries").register()


    val VERTICAL_DIRECTION = EnumProperty("vertical_direction", VerticalDirections).register()


    val LEGACY_CHECK_DECAY = BooleanProperty("check_decay").register()
    val LEGACY_DECAYABLE = BooleanProperty("decayable").register()
    val LEGACY_NODROP = BooleanProperty("nodrop").register()

    val AXIS = EnumProperty("axis", Axes).register()
    val FACING = EnumProperty("facing", Directions, order = listOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST, Directions.UP, Directions.DOWN)).register()
    val FACING_HORIZONTAL = EnumProperty("facing", Directions, Directions.set(Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)).register()
    val FACING_HOPPER = EnumProperty("facing", Directions, Directions.set(Directions.DOWN, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)).register()
    val ROTATION = IntProperty("rotation", 0..15).register()
    val ORIENTATION = EnumProperty("orientation", Orientations).register()

    val BLOOM = BooleanProperty("bloom").register()

    val SHRIEKING = BooleanProperty("shrieking").register()
    val CAN_SUMMON = BooleanProperty("can_summon").register()

    // ToDo: used in models
    val MAP = BooleanProperty("map").register()

    val BOOKS_STORED = IntProperty("books_stored").register()
    val LAST_INTERACTION_BOOK_SLOT = IntProperty("last_interaction_book_slot").register()

    val BOOK_SLOT_OCCUPIED_0 = BooleanProperty("slot_0_occupied").register()
    val BOOK_SLOT_OCCUPIED_1 = BooleanProperty("slot_1_occupied").register()
    val BOOK_SLOT_OCCUPIED_2 = BooleanProperty("slot_2_occupied").register()
    val BOOK_SLOT_OCCUPIED_3 = BooleanProperty("slot_3_occupied").register()
    val BOOK_SLOT_OCCUPIED_4 = BooleanProperty("slot_4_occupied").register()
    val BOOK_SLOT_OCCUPIED_5 = BooleanProperty("slot_5_occupied").register()


    val DUSTED = IntProperty("dusted", 0..3).register()
    val FLOWER_AMOUNT = IntProperty("flower_amount", 1..4).register()

    val CRACKED = BooleanProperty("cracked").register()
    val CRAFTING = BooleanProperty("crafting").register()

    val TRIAL_SPAWNER_STATE = EnumProperty("trial_spawner_state", TrialSpawnerStates).register()


    @Deprecated("should not exist")
    fun <T : BlockProperty<*>> T.register(): T {
        list += this
        return this
    }


    val PROPERTIES: Map<String, List<BlockProperty<*>>> = run {
        val map: MutableMap<String, MutableList<BlockProperty<*>>> = mutableMapOf()

        for (value in list) {
            map.getOrPut(value.name) { mutableListOf() } += value
        }

        return@run map
    }

    /** Properties of [definitions] (name to all values) that neither [list] nor the known properties can parse. */
    fun unknown(list: BlockPropertyList, definitions: Map<String, List<String>>) = definitions.filterKeys { list[it] == null }.mapValues { (name, values) -> resolveProperty(name, values) }

    fun parseProperty(block: Block, group: String, value: Any): Pair<BlockProperty<*>, Any> {
        val property = block.properties[group]
            ?: block.states.default.properties.keys.firstOrNull { it.name == group }
            ?: return parseFallbackProperty(group, value)

        return Pair(property, property.parse(value)!!)
    }

    /**
     * The canonical property of [group] with the value domain [values]. [ordered] is true when the values are in their
     * declared order; legacy data derived from state maps has no declared order and prefers a known property.
     */
    fun resolveProperty(group: String, values: List<String>, ordered: Boolean = true): BlockProperty<*> {
        val normalized = values.map { it.lowercase() }
        val candidates = PROPERTIES[group].orEmpty()
        if (normalized.size == 2 && normalized.toSet() == setOf("true", "false")) {
            return candidates.filterIsInstance<BooleanProperty>().firstOrNull() ?: BooleanProperty(group)
        }
        val ints = normalized.mapNotNull { it.toIntOrNull() }
        if (ints.size == normalized.size && ints.isNotEmpty()) {
            val range = ints.min()..ints.max()
            if (ints.toSet().size == range.count()) {
                return candidates.filterIsInstance<IntProperty>().firstOrNull { it.range == range }
                    ?: (if (!ordered) candidates.filterIsInstance<IntProperty>().firstOrNull { it.range == null } else null)
                    ?: IntProperty(group, range)
            }
        }
        val enums = candidates.filterIsInstance<EnumProperty<*>>()
        for (candidate in enums) {
            val parsed = parseEnum(candidate, normalized) ?: continue
            if (candidate.domain.size == parsed.size && candidate.domain.toSet() == parsed.toSet()) return candidate
        }
        if (!ordered) {
            for (candidate in enums) {
                if (parseEnum(candidate, normalized) != null) return candidate
            }
        }
        for (candidate in enums) {
            val parsed = parseEnum(candidate, normalized) ?: continue
            return createEnum(candidate, group, if (ordered) parsed else parsed.sortedBy { it.ordinal })
        }
        val named = candidates.filterIsInstance<NamedProperty>()
        if (ordered) {
            named.firstOrNull { it.values == normalized }?.let { return it }
        } else {
            named.firstOrNull { it.values.size == normalized.size && it.values.toSet() == normalized.toSet() }?.let { return it }
        }
        return NamedProperty(group, if (ordered) normalized else normalized.sorted())
    }

    private fun <T : Enum<*>> parseEnum(property: EnumProperty<T>, values: List<String>): List<T>? {
        val parsed = ArrayList<T>(values.size)
        for (value in values) {
            val entry = property.values.getOrNull(value.lowercase()) ?: return null
            if (entry !in property.domain) return null
            parsed += entry
        }
        return parsed
    }

    @Suppress("UNCHECKED_CAST")
    private fun createEnum(property: EnumProperty<*>, name: String, order: List<*>): EnumProperty<*> {
        return EnumProperty(name, property.values as ValuesEnum<Enum<*>>, order = order as List<Enum<*>>)
    }

    @Deprecated("not block specific")
    fun parseFallbackProperty(group: String, value: Any): Pair<BlockProperty<*>, Any> {
        val properties = PROPERTIES[group] ?: throw FastException("Can not find group: $group, expected value $value")
        val matches = properties.mapNotNull { blockProperty ->
            runCatching { blockProperty.parse(value) }.getOrNull()?.let { blockProperty to it }
        }
        if (matches.isEmpty()) throw FastException("Can not parse value $value for group $group")
        if (matches.size > 1) throw FastException("Ambiguous value $value for group $group")
        return matches.single()
    }

    fun BlockState.getFacingOrNull(): Directions? = properties.entries.firstOrNull { it.key.name == "facing" }?.value as? Directions

    fun BlockState.getFacing(): Directions = getFacingOrNull() ?: throw IllegalArgumentException("$this has no facing property")

    fun BlockState.isPowered(): Boolean {
        return this[POWERED]
    }

    fun BlockState.isLit(): Boolean {
        return this[LIT]
    }
}
