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
package org.libreblock.data.registries.blocks.state

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.light.LightProperties
import org.libreblock.data.registries.blocks.light.OpaqueProperty
import org.libreblock.data.registries.blocks.light.StateLightProperties
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.FixedCollision
import org.libreblock.data.registries.blocks.shapes.Rule
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.pixlyzer.PixLyzerBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.text.BaseComponent
import org.libreblock.gui.rendering.models.block.state.render.BlockRender

class BlockState(
    val block: Block,
    val properties: Map<BlockProperty<*>, Any>,
    flags: IntInlineSet,
    val luminance: Int = 0,
    @Deprecated("access only via block") internal val collisionShape: Shape? = null,
    @Deprecated("access only via block") internal val outlineShape: Shape? = null,
    @Deprecated("access only via block") internal val lightProperties: LightProperties? = null,
) {
    val stateFlags: StateFlags? = BlockFlags.state(block.identifier, properties.entries.associate { it.key.name to it.value })
    val derivedLightProperties: LightProperties? = stateFlags?.let { StateLightProperties(it) }
    val flags = updateFlags(flags)
    private val hashCode = _hashCode()
    var model: BlockRender? = null

    @Volatile private var _fixedCollision: FixedCollision? = null
    /** Asked for each block near everything that moves, so it is worked out only once. */
    val fixedCollision: FixedCollision get() = _fixedCollision ?: FixedCollision.of(this).also { _fixedCollision = it }

    private fun updateFlags(flags: IntInlineSet): IntInlineSet {
        var flags = flags
        val state = stateFlags

        if (state != null) {
            if (state.solid) flags += BlockStateFlags.FULL_OPAQUE else flags -= BlockStateFlags.FULL_OPAQUE
            if (state.full && state.rule != StateFlags.Rule.SHULKER) flags += BlockStateFlags.FULL_COLLISION else flags -= BlockStateFlags.FULL_COLLISION
            if (!state.fluid.empty) flags += BlockStateFlags.FLUID
        }

        if (state == null && BlockStateFlags.FULL_OPAQUE !in flags && block.getLightProperties(this) == OpaqueProperty) flags += BlockStateFlags.FULL_OPAQUE

        if (BlockStateFlags.OFFSET !in flags) {
            if (state == null && BlockStateFlags.COLLISIONS in flags && BlockStateFlags.FULL_COLLISION !in flags && block is CollidableBlock && block.getCollisionShape(this) == AABB.BLOCK) flags += BlockStateFlags.FULL_COLLISION
            if (BlockStateFlags.OUTLINE in flags && BlockStateFlags.FULL_OUTLINE !in flags && block is OutlinedBlock && block.getOutlineShape(this) == AABB.BLOCK) flags += BlockStateFlags.FULL_OUTLINE
        }

        if (block is PixLyzerBlock) {
            if (block.getCollisionShape(this) == null && BlockShapes[block.identifier]?.rule != Rule.MOVING_PISTON) {
                flags -= BlockStateFlags.COLLISIONS
                flags -= BlockStateFlags.FULL_COLLISION
            }
            if (block.getOutlineShape(this) == null && BlockShapes[block.identifier]?.rule != Rule.LIGHT) {
                flags -= BlockStateFlags.OUTLINE
                flags -= BlockStateFlags.FULL_OUTLINE
            }
        }

        return flags
    }

    private fun _hashCode(): Int {
        var result = 1
        result = 31 * result + block.hashCode()
        result = 31 * result + properties.hashCode()
        return result
    }

    override fun hashCode() = hashCode

    override fun equals(other: Any?) = when (other) {
        is BlockState -> hashCode == other.hashCode && other.block == block && other.luminance == luminance && properties == other.properties
        is Block -> block == other
        is ResourceLocation -> block.identifier == other
        else -> false
    }


    private fun resolveProperty(property: BlockProperty<*>): BlockProperty<*> {
        this.properties.keys.firstOrNull { it == property }?.let { return it }
        return this.properties.keys.firstOrNull { it.name == property.name } ?: property
    }

    fun withProperties(vararg properties: Pair<BlockProperty<*>, Any>): BlockState {
        val nextProperties = this.properties.toMutableMap()

        for ((key, value) in properties) {
            nextProperties[resolveProperty(key)] = value
        }

        return getStateWith(nextProperties)
    }

    fun withProperties(properties: Map<BlockProperty<*>, Any>): BlockState {
        val nextProperties = this.properties.toMutableMap()

        for ((key, value) in properties) {
            nextProperties[resolveProperty(key)] = value
        }

        return getStateWith(nextProperties)
    }

    fun getStateWith(properties: Map<BlockProperty<*>, Any>): BlockState {
        for (state in this.block.states) {
            if (state.properties != properties) {
                continue
            }

            return state
        }

        throw IllegalArgumentException("Can not find ${this.block} with properties: $properties")
    }

    /** The next value of [property] in its declared order, wrapping from the last to the first. */
    fun cycle(property: BlockProperty<*>): BlockState {
        val manager = block.states as? PropertyStateManager ?: throw IllegalArgumentException("$block is stateless")
        val actual = manager.properties.keys.firstOrNull { it == property } ?: manager.properties.keys.firstOrNull { it.name == property.name } ?: throw IllegalArgumentException("$block has no property $property")
        val values = manager.properties[actual]!!
        val current = this[actual]
        return withProperties(actual to values[(values.indexOf(current) + 1) % values.size])
    }

    /** This state with every property of [source] that this block has with the same name and value domain; the others keep their values. */
    fun copy(source: BlockState): BlockState {
        val target = block.states as? PropertyStateManager ?: return this
        val domains = source.block.states as? PropertyStateManager ?: return this
        val copied: MutableMap<BlockProperty<*>, Any> = HashMap()
        for ((property, value) in source.properties) {
            val sourceProperty = domains.properties.keys.firstOrNull { it == property } ?: continue
            val domain = domains.properties[sourceProperty]?.map { domains.name(sourceProperty, it) } ?: continue
            val match = target.properties.keys.firstOrNull { it.name == sourceProperty.name && target.properties[it]!!.map { value -> target.name(it, value) } == domain } ?: continue
            copied[match] = target.value(match, domains.name(sourceProperty, value)) ?: continue
        }
        return withProperties(copied)
    }

    operator fun <T> get(property: BlockProperty<T>): T {
        val value = this.properties[property] ?: throw IllegalArgumentException("$this has no property $property")
        return value.unsafeCast()
    }

    fun <T> getOrNull(property: BlockProperty<T>): T? {
        return this.properties[property]?.unsafeCast()
    }


    fun toTextProperties(): BaseComponent {
        val component = BaseComponent()
        var first = true
        for ((property, value) in properties) {
            if (first) {
                first = false
            } else {
                component += "\n"
            }
            component += property
            component += ": "
            component += value
        }

        return component
    }

    override fun toString(): String {
        if (properties.isEmpty()) return block.toString()

        val manager = block.states as? PropertyStateManager
        return block.toString() + properties.entries.sortedBy { it.key.name }.joinToString(",", "[", "]") { (property, value) -> "${property.name}=${manager?.name(property, value) ?: value.toString().lowercase()}" }
    }
}
