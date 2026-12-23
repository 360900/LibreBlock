/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.world.ambient.AmbientDisplay
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.particle.types.BlockMarkerParticle
import org.libreblock.gui.rendering.particle.types.ItemPieceParticle
import org.libreblock.gui.rendering.particle.types.TerrainParticle
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.test.ITUtil.allocate
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.*
import javax.imageio.ImageIO

/** Barrier and light block markers of other/gaps-11 Part 2; particle atlas by sprite, other/gaps-12 statement 18. */
@Test(groups = ["particle"])
class BlockMarkerTest {

    private class Pack(val files: Map<ResourceLocation, ByteArray>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path]?.let(::ByteArrayInputStream)
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in files) this else null
        override fun listAssets(prefix: String, suffix: String) = files.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
    }

    private fun png(argb: Int, translucent: Boolean) = ByteArrayOutputStream().also { out ->
        ImageIO.write(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB).apply { for (y in 0 until 16) for (x in 0 until 16) setRGB(x, y, argb) }.apply { if (translucent) setRGB(3, 3, 0x80FF0000.toInt()) }, "png", out)
    }.toByteArray()

    private fun context(): RenderContext {
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        assets += Pack(mapOf(
            minecraft("textures/item/barrier.png") to png(0xFFFF0000.toInt(), true),
            minecraft("textures/item/light_11.png") to png(0xFFFFFF00.toInt(), false),
            minecraft("textures/item/light_07.png") to png(0xFFFFFF00.toInt(), true),
            minecraft("textures/particle/sulfur_cube_goo.png") to png(0xFFFFFF00.toInt(), false),
            minecraft("textures/item/structure_void.png") to png(0xFF00FFFF.toInt(), false),
            minecraft("textures/block/stone.png") to png(0xFF7F7F7F.toInt(), false),
            minecraft("textures/item/slime_ball.png") to png(0xFF00FF00.toInt(), false),
        ))
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context.environment = RenderEnvironment(SelectedProfiles::class.java.allocate(), assets, null)
        context.textures.atlases = TextureAtlasRegistry.build(assets, 4, TextureFiltering.NONE, 2, 16384)
        return context
    }

    private fun particle(context: RenderContext, texture: String): Texture {
        val model = BlockModel.deserialize(null, mapOf("textures" to mapOf("particle" to texture)))
        val baked = SingleBlockStateApply(model).apply { load(context.textures) }.bake()
        assertNotNull(baked)
        assertTrue(baked!!.faces.all { it.isEmpty() })
        return baked.getParticleTexture(null, BlockPosition.EMPTY)!!.apply { load(context) }
    }

    private fun assertSprite(context: RenderContext, texture: Texture, id: String, atlas: TextureAtlasType, transparency: TextureTransparencies) {
        assertEquals(texture.sprite?.id, ResourceLocation.of(id))
        assertSame(context.textures.atlases!![atlas]!!.sprites.getValue(texture.sprite!!.id), texture.sprite)
        assertEquals(texture.transparency, transparency)
    }

    fun `barrier draws its item icon from the items atlas`() {
        val context = context()
        assertSprite(context, particle(context, "minecraft:item/barrier"), "minecraft:item/barrier", TextureAtlasType.ITEMS, TextureTransparencies.TRANSLUCENT)
    }

    fun `light block draws the icon of its own level`() {
        val context = context()
        assertSprite(context, particle(context, "minecraft:item/light_11"), "minecraft:item/light_11", TextureAtlasType.ITEMS, TextureTransparencies.OPAQUE)
    }

    fun `structure void draws its item icon`() {
        val context = context()
        assertSprite(context, particle(context, "minecraft:item/structure_void"), "minecraft:item/structure_void", TextureAtlasType.ITEMS, TextureTransparencies.OPAQUE)
    }

    fun `stone draws its block texture from the blocks atlas`() {
        val context = context()
        assertSprite(context, particle(context, "minecraft:block/stone"), "minecraft:block/stone", TextureAtlasType.BLOCKS, TextureTransparencies.OPAQUE)
    }

    fun `light terrain pieces use the items atlas`() {
        val context = context()
        assertSprite(context, particle(context, "minecraft:item/light_07"), "minecraft:item/light_07", TextureAtlasType.ITEMS, TextureTransparencies.TRANSLUCENT)
    }

    fun `sulfur cube goo item pieces use the particles atlas`() {
        assertTrue(minecraft("sulfur_cube_goo") in context().textures.atlases!![TextureAtlasType.PARTICLES]!!)
    }

    fun `item particles take the item model sprite, never the particles atlas (other corrections-1 statement 21)`() {
        val context = context()
        assertSprite(context, particle(context, "minecraft:item/slime_ball"), "minecraft:item/slime_ball", TextureAtlasType.ITEMS, TextureTransparencies.OPAQUE)
        assertSprite(context, particle(context, "minecraft:block/stone"), "minecraft:block/stone", TextureAtlasType.BLOCKS, TextureTransparencies.OPAQUE)
    }

    fun `terrain pieces, item pieces and block markers follow their sprite (other corrections-1 statement 20)`() {
        val session = ParticleTestUtil.session()
        val stone = session.registries.block[minecraft("stone")]!!.states.default
        val random = Random(0)
        assertEquals(BlockMarkerParticle(session, 0.5, 64.5, 0.5, random, stone).layer, ParticleLayers.BY_SPRITE)
        assertEquals(TerrainParticle(session, 0.5, 64.5, 0.5, Vec3d.EMPTY, random, stone).layer, ParticleLayers.BY_SPRITE)
        assertEquals(ItemPieceParticle(session, 0.5, 64.5, 0.5, random, null).layer, ParticleLayers.BY_SPRITE)
    }

    fun `model without a particle has the missing texture as particle`() {
        val textures = context().textures.apply { loadDefaultTextures() }
        val baked = SingleBlockStateApply(BlockModel.deserialize(null, emptyMap())).apply { load(textures) }.bake()!!
        assertTrue(baked.faces.all { it.isEmpty() })
        assertSame(baked.getParticleTexture(null, BlockPosition.EMPTY), textures.debugTexture)
    }

    private fun spawns(gamemode: Gamemodes, main: String?, block: String, off: String? = null, level: Int? = null): List<LevelEventTestUtil.Spawn> {
        val session = LevelEventTestUtil.session()
        val (particles, _) = LevelEventTestUtil.setup(session)
        session.registries.particleType.add(null, ParticleType(minecraft("block_marker")))
        session.player.testGamemode(gamemode)
        session.player.equipment[EquipmentSlots.MAIN_HAND] = main?.let { ItemStack(session.registries.item[minecraft(it)]!!) }
        session.player.equipment[EquipmentSlots.OFF_HAND] = off?.let { ItemStack(session.registries.item[minecraft(it)]!!) }
        val position = BlockPosition(3, 64, -2)
        val default = session.registries.block[minecraft(block)]!!.states.default
        session.world[position] = if (level == null) default else default.block.states.first { state -> state.properties.entries.any { it.key.name == "level" && it.value == level } }
        AmbientDisplay.visit(session, position, Random(0))
        return particles.spawns.filter { it.type == minecraft("block_marker") }
    }

    fun `creative barrier marks a barrier at the block centre`() {
        val spawn = spawns(Gamemodes.CREATIVE, "barrier", "barrier").single()
        assertEquals(spawn.position, Vec3d(3.5, 64.5, -1.5))
        assertEquals(spawn.velocity, Vec3d.EMPTY)
    }

    fun `held light marks a light block of another level with its own state`() {
        val state = (spawns(Gamemodes.CREATIVE, "light", "light", level = 11).single().data as BlockParticleData).blockState!!
        assertEquals(state.properties.entries.single { it.key.name == "level" }.value, 11)
    }

    fun `no marker for a light held over a barrier, outside creative or in the off hand`() {
        assertTrue(spawns(Gamemodes.CREATIVE, "light", "barrier").isEmpty())
        assertTrue(spawns(Gamemodes.SURVIVAL, "barrier", "barrier").isEmpty())
        assertTrue(spawns(Gamemodes.SPECTATOR, "barrier", "barrier").isEmpty())
        assertTrue(spawns(Gamemodes.CREATIVE, null, "barrier", off = "barrier").isEmpty())
    }

    fun `marker outlives its block for 80 ticks`() {
        val session = ParticleTestUtil.session()
        val barrier = session.registries.block[minecraft("barrier")]!!.states.default
        val position = BlockPosition(3, 64, -2)
        session.world[position] = barrier
        val marker = BlockMarkerParticle(session, 3.5, 64.5, -1.5, Random(0), barrier)
        assertEquals(marker.quadSize, 0.5f)
        assertEquals(marker.lifetime, 80)
        assertEquals(marker.gravity, 0.0f)
        for (tick in 1..80) {
            if (tick == 10) session.world[position] = null
            marker.tick()
            assertEquals(marker.removed, false, "tick $tick")
            assertEquals(Vec3d(marker.x, marker.y, marker.z), Vec3d(3.5, 64.5, -1.5))
        }
        marker.tick()
        assertEquals(marker.removed, true)
    }
}
