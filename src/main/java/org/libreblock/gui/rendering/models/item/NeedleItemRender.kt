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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.NeedleAngleCalculator
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/**
 * Dynamic needle renderer for compass, recovery compass and clock (spec item/client-behavior statements 40-42).
 */
class NeedleItemRender(
    private val context: RenderContext,
    private val kind: Kind,
    private val frames: Array<ItemRender>,
) : ItemRender {
    enum class Kind { COMPASS, RECOVERY_COMPASS, CLOCK }

    private val spawnCompass = NeedleAngleCalculator.CompassNode(wobble = true, targetMode = NeedleAngleCalculator.CompassTarget.SPAWN)
    private val lodestoneCompass = NeedleAngleCalculator.CompassNode(wobble = true, targetMode = NeedleAngleCalculator.CompassTarget.LODESTONE)
    private val recoveryCompass = NeedleAngleCalculator.CompassNode(wobble = true, targetMode = NeedleAngleCalculator.CompassTarget.RECOVERY)
    private val daytimeClock = NeedleAngleCalculator.ClockNode(wobble = true, source = NeedleAngleCalculator.ClockSource.DAYTIME)
    private val randomClock = NeedleAngleCalculator.ClockNode(wobble = true, source = NeedleAngleCalculator.ClockSource.RANDOM)

    override val particle: Texture? get() = frames.firstOrNull()?.particle

    private fun selectFrame(stack: ItemStack): ItemRender {
        val session = context.session ?: return frames[0]
        val player = session.player
        val world = session.world
        val gameTime = world.time.age
        val dimension = world.name
        val pos = player.physics.position
        val yaw = player.physics.rotation.yaw

        val index = when (kind) {
            Kind.COMPASS -> {
                val hasLodestone = ItemData.has(stack, "minecraft:lodestone_tracker")
                val node = if (hasLodestone) lodestoneCompass else spawnCompass
                val spawn = NeedleAngleCalculator.TargetPosition(dimension ?: OVERWORLD, player.compass.position)
                val value = node.evaluate(
                    stack = stack,
                    hasOwner = true,
                    hasClientLevel = true,
                    levelDimension = dimension,
                    gameTime = gameTime,
                    runsNormally = world.runsNormally,
                    ownerPosition = pos,
                    ownerVisualYaw = yaw,
                    isLocalPlayer = true,
                    seed = 0,
                    spawnPosition = spawn,
                )
                NeedleAngleCalculator.compassSpriteIndex(value)
            }

            Kind.RECOVERY_COMPASS -> {
                val death = player.lastDeathPosition?.let { d ->
                    d.dimension?.identifier?.let { NeedleAngleCalculator.TargetPosition(it, d.position) }
                }
                val value = recoveryCompass.evaluate(
                    stack = stack,
                    hasOwner = true,
                    hasClientLevel = true,
                    levelDimension = dimension,
                    gameTime = gameTime,
                    runsNormally = world.runsNormally,
                    ownerPosition = pos,
                    ownerVisualYaw = yaw,
                    isLocalPlayer = true,
                    seed = 0,
                    lastDeathPosition = death,
                )
                NeedleAngleCalculator.compassSpriteIndex(value)
            }

            Kind.CLOCK -> {
                val inOverworld = dimension == OVERWORLD
                val value = if (inOverworld) {
                    val sunAngle = world.environment.evaluate(EnvironmentAttributes.SUN_ANGLE, pos)
                    daytimeClock.evaluate(true, true, gameTime, sunAngleDegrees = sunAngle)
                } else {
                    randomClock.evaluate(true, true, gameTime)
                }
                NeedleAngleCalculator.clockSpriteIndex(value)
            }
        }
        return frames[index.coerceIn(0, frames.lastIndex)]
    }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        selectFrame(stack).render(gui, offset, consumer, options, size, stack, tints)
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        selectFrame(stack).render(offset, consumer, stack, tints)
    }

    private companion object {
        val OVERWORLD = minecraft("overworld")
    }
}
