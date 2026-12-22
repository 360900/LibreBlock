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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.EntityTestUtil
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.util.nbt.Snbt
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** other/gaps-5 statement 29: what the fluid entries read of the ray. */
@Test(groups = ["gui"])
class DebugFluidRayTest {

    private fun session(): PlaySession {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        createPlayer(session)
        return session
    }

    private fun s(name: String, vararg properties: Pair<String, String>): BlockState {
        var state = CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default
        for ((key, value) in properties) {
            val property = state.properties.keys.first { it.name == key }
            state = state.withProperties(property to (state.block.states as PropertyStateManager).value(property, value)!!)
        }
        return state
    }

    private fun PlaySession.down(): BlockTarget? = camera.target.raycastBlock(Vec3d(0.5, 70.0, 0.5), Vec3d(0.0, -1.0, 0.0)).second

    private fun BlockTarget.fluid() = state.stateFlags?.fluid ?: FluidContent.EMPTY

    private fun facts(hit: BlockTarget): List<String> {
        val builder = DebugGroupBuilder()
        DebugFluid.state(builder, hit.blockPosition, hit.fluid())
        return builder.build(null).single().facts.map { "${it.name}: ${it.value.message}" }
    }

    /** A client copy holds the block entity data only with permission. */
    fun `client block copy keeps block entity data with permission`() {
        val session = session()
        val position = BlockPosition(1, 64, 1)
        session.world[position] = s("chest")
        val entity = session.world.getBlockEntity(position)!!
        val text = DebugFormat.clientBlockNbt(entity, permission = true)!!
        assertEquals(text, DebugFormat.tagText(entity.toNbt()))
        assertEquals(Snbt.read(text), entity.toNbt())
        assertNull(DebugFormat.clientBlockNbt(entity, permission = false))
        assertNull(DebugFormat.clientBlockNbt(null, permission = true))
    }

    /** ui/debug-overlay 4.7, 6.5: the same serialized names as in a block command. */
    fun `target properties show boolean wall posts and copy the correct stair half`() {
        val builder = DebugGroupBuilder()
        DebugHUDElement.blockProperties(builder, s("cobblestone_wall"))
        val facts = builder[DebugGroups.LOOKING_AT_BLOCK].facts
        assertEquals(facts.map { "${it.name}=${it.value.message}" }, listOf("east=none", "north=none", "south=none", "up=true", "waterlogged=false", "west=none"))
        assertEquals((facts[3].value as TextComponent).color, DebugFluid.TRUE.rgba())
        assertEquals((facts[4].value as TextComponent).color, DebugFluid.FALSE.rgba())

        val stairs = s("oak_stairs", "half" to "top")
        assertEquals(DebugFormat.setblockCommand(0, 120, 2, stairs.block.identifier.toString(), BlockStateDataCodec.properties(stairs)), "/setblock 0 120 2 minecraft:oak_stairs[facing=north,half=top,shape=straight,waterlogged=false]")
    }

    fun `a dry block is hit and shows the empty fluid`() {
        val session = session()
        session.world[BlockPosition(0, 64, 0)] = s("stone")
        val hit = session.down()!!
        assertEquals(hit.blockPosition, BlockPosition(0, 64, 0))
        assertEquals(facts(hit), listOf("Coordinates: 0, 64, 0", "Type: minecraft:empty"))
    }

    fun `the first fluid stops the ray`() {
        val session = session()
        session.world[BlockPosition(0, 64, 0)] = s("stone")
        session.world[BlockPosition(0, 66, 0)] = s("water")
        val hit = session.down()!!
        assertEquals(hit.blockPosition, BlockPosition(0, 66, 0))
        assertEquals(facts(hit), listOf("Coordinates: 0, 66, 0", "Type: minecraft:water", "level: 8", "source: true"))
        session.world[BlockPosition(0, 66, 0)] = s("water", "level" to "8")
        assertEquals(facts(session.down()!!).drop(2), listOf("level: 8", "source: false"))
        session.world[BlockPosition(0, 66, 0)] = s("lava", "level" to "5")
        assertEquals(facts(session.down()!!).drop(1), listOf("Type: minecraft:lava", "level: 3", "source: false"))
    }

    fun `a waterlogged block hit on its shape reports water`() {
        val session = session()
        session.world[BlockPosition(0, 64, 0)] = s("oak_stairs", "waterlogged" to "true")
        val hit = session.down()!!
        assertEquals(hit.fluid().kind, FluidKind.WATER)
        assertEquals(facts(hit).drop(1), listOf("Type: minecraft:water", "level: 8", "source: true"))
    }

    fun `nothing within 20 blocks`() {
        val session = session()
        session.world[BlockPosition(0, 48, 0)] = s("stone")
        assertNull(session.down())
        session.world[BlockPosition(0, 50, 0)] = s("stone")
        assertEquals(session.down()!!.blockPosition, BlockPosition(0, 50, 0))
    }

    fun `the ray starts at the pose of the previous tick`() {
        val session = session()
        session.world[BlockPosition(0, 64, 0)] = s("stone")
        session.world[BlockPosition(4, 64, 0)] = s("dirt")
        val sheep = EntityTestUtil.createEntity(session, Sheep)!!.apply { init() }
        for (entity in listOf(session.player, sheep)) {
            entity.physics.forceTeleport(Vec3d(4.5, 66.0, 0.5))
            entity.physics.forceSetRotation(EntityRotation(0.0f, 90.0f))
            entity.physics.setOld(Vec3d(0.5, 66.0, 0.5), EntityRotation(0.0f, 90.0f))
            assertEquals(session.camera.target.raycastBlock(entity).first!!.blockPosition, BlockPosition(0, 64, 0))
            entity.physics.setOld(Vec3d(4.5, 66.0, 0.5), EntityRotation(0.0f, -90.0f))
            assertNull(session.camera.target.raycastBlock(entity).first)
        }
        session.world[BlockPosition(-3, 67, 0)] = s("stone")
        sheep.physics.setOld(Vec3d(0.5, 66.0, 0.5), EntityRotation(0.0f, 0.0f))
        sheep.oldHeadYaw = 90.0f
        assertEquals(session.camera.target.raycastBlock(sheep).first!!.blockPosition, BlockPosition(-3, 67, 0))
    }
}
