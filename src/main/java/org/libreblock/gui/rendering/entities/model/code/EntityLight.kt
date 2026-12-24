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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.animal.water.GlowSquid
import org.libreblock.data.entities.entities.decoration.GlowItemFrame
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.display.DisplayEntity
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.entities.renderer.display.DisplayRenderLogic
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimation

/** rendering/entity-light-shadows part A: the light probe and the packed light of an entity. */
object EntityLight {
    const val FULL_BRIGHT = 15728880
    private const val MARKER_WIDTH = 0.5
    private const val MARKER_HEIGHT = 1.975
    private const val SMALL_MARKER_WIDTH = 0.25
    private const val SMALL_MARKER_HEIGHT = 0.9875

    /** A7: entities whose block level is always 15. */
    val FULL_BRIGHT_TYPES = setOf("allay", "vex", "blaze", "magma_cube", "wither", "wither_skull", "shulker_bullet", "dragon_fireball", "eye_of_ender", "fireball", "small_fireball").map { minecraft(it) }.toSet()

    /** A12: block in bits 4 to 7, sky in bits 20 to 23. */
    fun pack(block: Int, sky: Int) = block * 16 + sky * 1048576

    fun pack(light: LightLevel) = pack(light.block, light.sky)

    /** A2: the tick-previous to current position at partial tick [partial], lifted by the current eye height. */
    fun probe(previous: Vec3d, current: Vec3d, partial: Float, eyeHeight: Float): Vec3d {
        val p = partial.toDouble()
        return Vec3d(previous.x + p * (current.x - previous.x), previous.y + p * (current.y - previous.y) + eyeHeight.toDouble(), previous.z + p * (current.z - previous.z))
    }

    fun probe(entity: Entity, partial: Float) = probe(entity.physics.tickOldPosition, entity.physics.position, partial, entity.eyeHeight)

    /** A8: the first cell of maximal max(block, sky) in the unmarked box of a marker armor stand at [position], stopping at 15. */
    fun markerCell(position: Vec3d, small: Boolean, light: (BlockPosition) -> LightLevel): BlockPosition {
        val half = (if (small) SMALL_MARKER_WIDTH else MARKER_WIDTH) / 2.0
        val height = if (small) SMALL_MARKER_HEIGHT else MARKER_HEIGHT
        var best: BlockPosition? = null
        var max = -1
        for (z in (position.z - half).floor..(position.z + half).floor) {
            for (y in position.y.floor..(position.y + height).floor) {
                for (x in (position.x - half).floor..(position.x + half).floor) {
                    val cell = BlockPosition(x.clampX(), y.clampY(), z.clampZ())
                    val level = light(cell).let { maxOf(it.block, it.sky) }
                    if (level == LightLevel.MAX_LEVEL) return cell
                    if (level > max) {
                        max = level
                        best = cell
                    }
                }
            }
        }
        return best!!
    }

    /** A4 and A8: the probe cell. */
    fun cell(entity: Entity, partial: Float, light: (BlockPosition) -> LightLevel): BlockPosition {
        if (entity is ArmorStand && entity.isMarker) return markerCell(entity.physics.position, entity.isSmall, light)
        val probe = probe(entity, partial)
        return BlockPosition(probe.x.floor.clampX(), probe.y.floor.clampY(), probe.z.floor.clampZ())
    }

    /** A7: the block level of [entity] from its A6 level. */
    fun blockLevel(entity: Entity, level: Int): Int = when {
        entity.type.identifier in FULL_BRIGHT_TYPES -> LightLevel.MAX_LEVEL
        entity is ExperienceOrb -> minOf(LightLevel.MAX_LEVEL, level + 7)
        entity is GlowItemFrame -> maxOf(5, level)
        entity is GlowSquid -> CreatureAnimation.glowBlockLight(entity.darkTicksRemaining, level)
        else -> level
    }

    /** A5 to A7 at [cell]: the stored levels, block 15 while on fire, then the per-type block level. */
    fun light(entity: Entity, cell: BlockPosition, light: (BlockPosition) -> LightLevel) = light(entity, light(cell))

    private fun light(entity: Entity, base: LightLevel) = LightLevel(blockLevel(entity, if (entity.showsFire) LightLevel.MAX_LEVEL else base.block), base.sky)

    fun light(entity: Entity, partial: Float, light: (BlockPosition) -> LightLevel) = light(entity, cell(entity, partial, light), light)

    /** A7: a display's brightness override other than −1 replaces both levels, only with a render state. */
    fun display(brightness: Int, hasState: Boolean) = if (hasState) DisplayRenderLogic.brightness(brightness) else null

    /** A1: the flame is drawn for an entity on fire that is not a spectator, never for a falling block. */
    fun flame(entity: Entity) = entity.showsFire && entity !is FallingBlockEntity && !(entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR)

    /** A1: the flame takes the sky level of the entity light with block level 15. */
    fun flameLight(light: LightLevel) = light.with(block = LightLevel.MAX_LEVEL)

    /** A11: the leash end light, block level from the entity light at its eye cell, sky level plain. */
    fun leash(entity: Entity, partial: Float, light: (BlockPosition) -> LightLevel): LightLevel {
        val probe = probe(entity, partial)
        val base = light(BlockPosition(probe.x.floor.clampX(), probe.y.floor.clampY(), probe.z.floor.clampZ()))
        val brightness = (entity as? DisplayEntity)?.interpolation?.current?.brightness?.let(DisplayRenderLogic::brightness)
        return (brightness ?: light(entity, base)).with(sky = base.sky)
    }
}
