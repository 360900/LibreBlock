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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.renderer.structure.StructureBoxRenderer
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.PI

@Test(groups = ["block_entity_rendering"])
class BlockEntityRenderLogicTest {
    private fun assertClose(expected: Float, actual: Float, epsilon: Float = 0.00001f) {
        assertTrue(kotlin.math.abs(expected - actual) < epsilon, "expected $expected, got $actual")
    }

    fun `test instance error text sits above the marker`() {
        val label = StructureBoxRenderer.labelPosition(intArrayOf(10, 64, -3), BlockPosition(8, 60, 0))
        assertClose(2.5f, label.x)
        assertClose(5.2f, label.y)
        assertClose(-2.5f, label.z)
    }

    fun `test instance error marker grows by the single precision margin`() {
        val margin = 0.0199999995529651641845703125
        val box = StructureBoxRenderer.errorBox(intArrayOf(10, 64, -3))
        assertEquals(box.min, Vec3d(10 - margin, 64 - margin, -3 - margin))
        assertEquals(box.max, Vec3d(11 + margin, 65 + margin, -2 + margin))
    }

    fun `chest sprites follow material and type`() {
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockEntityRenderLogic.ChestMaterial.REGULAR, ChestTypes.SINGLE), "entity/chest/normal")
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockEntityRenderLogic.ChestMaterial.CHRISTMAS, ChestTypes.SINGLE), "entity/chest/christmas")
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockEntityRenderLogic.ChestMaterial.CHRISTMAS, ChestTypes.LEFT), "entity/chest/christmas_left")
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockEntityRenderLogic.ChestMaterial.ENDER, ChestTypes.SINGLE), "entity/chest/ender")
        assertEquals(BlockEntityRenderLogic.chestSprite(BlockEntityRenderLogic.ChestMaterial.COPPER_EXPOSED, ChestTypes.RIGHT), "entity/chest/copper_exposed_right")
    }

    fun `christmas overrides trapped`() {
        assertEquals(BlockEntityRenderLogic.chestMaterial(null, false, true, true), BlockEntityRenderLogic.ChestMaterial.CHRISTMAS)
        assertEquals(BlockEntityRenderLogic.chestMaterial("exposed", false, false, true), BlockEntityRenderLogic.ChestMaterial.COPPER_EXPOSED)
    }

    fun `chest lid angles`() {
        assertClose(-PI.toFloat() / 2 * 0.875f, BlockEntityRenderLogic.chestAngle(0.5f, true))
        assertClose(-PI.toFloat() / 2 * 0.5f, BlockEntityRenderLogic.chestAngle(0.5f, false))
    }

    fun `double chest light combines channels`() {
        assertEquals(BlockEntityRenderLogic.combineLight(15 shl 4, 15 shl 20), 15728880)
    }

    fun `shulker sprites`() {
        assertEquals(BlockEntityRenderLogic.shulkerSprite(DyeColors.WHITE), "entity/shulker/shulker_white")
        assertEquals(BlockEntityRenderLogic.shulkerSprite(null), "entity/shulker/shulker")
    }

    fun `banner phase and rotation`() {
        val phase = BlockEntityRenderLogic.bannerPhase(1, 0, 0, 0, 0.0f)
        assertClose(0.07f, phase)
        assertClose(-0.010844f, BlockEntityRenderLogic.bannerFlagXRotation(phase), 0.000001f)
        assertEquals(BlockEntityRenderLogic.bannerFlagXRotation(0.64f), -0.059295267f)
        assertEquals(BlockEntityRenderLogic.bookHeight(3.7f), 0.10361594f)
    }

    fun `banner tints`() {
        assertEquals(BlockEntityRenderLogic.dyeTint(DyeColors.WHITE), -393218)
        assertEquals(BlockEntityRenderLogic.dyeTint(DyeColors.RED), -5231066)
    }

    fun `banner base color comes from the block`() {
        assertEquals(BlockEntityRenderLogic.bannerColor("red_banner"), DyeColors.RED)
        assertEquals(BlockEntityRenderLogic.bannerColor("light_blue_wall_banner"), DyeColors.LIGHT_BLUE)
        assertEquals(BlockEntityRenderLogic.bannerColor("white_banner"), DyeColors.WHITE)
        assertNull(BlockEntityRenderLogic.bannerColor("oak_sign"))
    }

    fun `sign line positions and dark color`() {
        assertEquals(BlockEntityRenderLogic.signLineY(1, false), -10.0f)
        assertEquals(BlockEntityRenderLogic.signLineY(1, true), -9.0f)
        assertEquals(BlockEntityRenderLogic.darkColor(-65536), -10092544)
    }

    fun `player skin indices`() {
        assertEquals(BlockEntityRenderLogic.playerSkinIndex(0L, 1L), 1)
        assertEquals(BlockEntityRenderLogic.playerSkin(1), "textures/entity/player/slim/ari.png")
        assertEquals(BlockEntityRenderLogic.playerSkinIndex(0L, 0xFFFFFFFFL), 17)
        assertEquals(BlockEntityRenderLogic.playerSkin(17), "textures/entity/player/wide/zuri.png")
        assertEquals(BlockEntityRenderLogic.playerSkinIndex(0L, 0L), 0)
        assertEquals(BlockEntityRenderLogic.playerSkin(0), "textures/entity/player/slim/alex.png")
    }

    fun `bell rotation`() {
        assertEquals(BlockEntityRenderLogic.bellRotation(0.0f, null), de.bixilon.kmath.vec.vec3.f.Vec3f.EMPTY)
        assertNotNull(BlockEntityRenderLogic.bellRotation(5.0f, Directions.NORTH))
    }

    fun `book state`() {
        assertClose(0.625f, BlockEntityRenderLogic.bookOpenness(0.0f, 0.5f))
        assertClose(PI.toFloat() + 0.625f, BlockEntityRenderLogic.bookLidRotation(0.625f, true))
        assertClose(-0.625f, BlockEntityRenderLogic.bookLidRotation(0.625f, false))
        assertClose(0.1f, BlockEntityRenderLogic.bookPageFlip(0.0f, false), 0.0001f)
        assertClose(0.9f, BlockEntityRenderLogic.bookPageFlip(0.0f, true), 0.0001f)
    }

    fun `conduit phase and rotation`() {
        assertEquals(BlockEntityRenderLogic.conduitPhase(0), 0)
        assertEquals(BlockEntityRenderLogic.conduitPhase(66), 1)
        assertEquals(BlockEntityRenderLogic.conduitPhase(132), 2)
        assertEquals(BlockEntityRenderLogic.conduitPhase(198), 0)
        assertClose(-0.0375f, BlockEntityRenderLogic.conduitRotation(1.0f, 0.0f, false))
    }

    fun `beacon radius and texture extents`() {
        assertEquals(BlockEntityRenderLogic.beaconRadiusScale(192.0f, false), 2.0f)
        assertEquals(BlockEntityRenderLogic.beaconRadiusScale(10.0f, false), 1.0f)
        assertClose(0.7f, BlockEntityRenderLogic.beaconVOffset(1.5f, 3.0f))
        assertClose(-0.3f, BlockEntityRenderLogic.beaconVOffset(1.5f, 3.0f) - 1.0f)
        assertClose(7.2f, BlockEntityRenderLogic.beaconSolidTop(3.0f, 1.0f, 0.2f, 1.5f))
        assertClose(2.7f, BlockEntityRenderLogic.beaconGlowTop(3.0f, 1.0f, 1.5f))
    }

    fun `beacon time stays positive before game time 0`() {
        assertEquals(BlockEntityRenderLogic.beaconTime(81L, 0.5f), 1.5f)
        assertEquals(BlockEntityRenderLogic.beaconTime(-1L, 0.5f), 39.5f)
        assertEquals(BlockEntityRenderLogic.beaconTime(-40L, 0.0f), 0.0f)
    }

    fun `beacon rings`() {
        val solid = BlockEntityRenderLogic.beaconRing(0.2f, 10 * 2.25f - 45.0f)
        assertClose(0.423464f, solid[0].x)
        assertClose(0.684776f, solid[0].z)
        assertClose(0.684776f, solid[1].x)
        assertClose(0.576536f, solid[1].z)
        assertClose(0.576536f, solid[2].x)
        assertClose(0.315224f, solid[2].z)
        assertClose(0.315224f, solid[3].x)
        assertClose(0.423464f, solid[3].z)

        val glow = BlockEntityRenderLogic.beaconGlowRing(0.25f)
        assertClose(0.25f, glow[0].x)
        assertClose(0.25f, glow[0].z)
        assertClose(0.75f, glow[1].x)
        assertClose(0.25f, glow[1].z)
    }

    fun `gateway beam vectors`() {
        val beam = BlockEntityRenderLogic.gatewayBeam(100, 0, 0.5f, 320)!!
        assertClose(0.5025f, beam.percent)
        assertEquals(beam.height, 319)
        assertTrue(beam.magenta)
        assertClose(0.0f, BlockEntityRenderLogic.beaconVOffset(20.0f, 10.0f))
        assertClose(15.666667f, BlockEntityRenderLogic.beaconSolidTop(10.0f, 0.5f, 0.15f, 20.0f))
        assertClose(4.0f, BlockEntityRenderLogic.beaconGlowTop(10.0f, 0.5f, 20.0f))
        assertClose(0.5125f, BlockEntityRenderLogic.gatewayBeam(200, 20, 0.5f, 320)!!.percent)
        assertEquals(BlockEntityRenderLogic.gatewayBeam(200, 20, 0.5f, 320)!!.magenta, false)
    }

    fun `campfire directions`() {
        assertEquals(BlockEntityRenderLogic.campfireDirection(2, Directions.NORTH), Directions.SOUTH)
        assertEquals(BlockEntityRenderLogic.campfireDirection(0, Directions.NORTH), Directions.NORTH)
    }

    fun `brushable offset`() {
        val offset = BlockEntityRenderLogic.brushableOffset(2, Directions.EAST)
        assertClose(0.88f, offset.x)
        assertClose(0.0f, offset.y)
        assertClose(0.5f, offset.z)
        assertClose(176.0f, BlockEntityRenderLogic.brushableRotation(Directions.EAST))
        assertClose(86.0f, BlockEntityRenderLogic.brushableRotation(Directions.UP))
    }

    fun `spawner scale and vault amount`() {
        assertClose(0.2951389f, BlockEntityRenderLogic.spawnerScale(0.6f, 1.8f), 0.000001f)
        assertEquals(BlockEntityRenderLogic.vaultAmount(1), 1)
        assertEquals(BlockEntityRenderLogic.vaultAmount(2), 2)
        assertEquals(BlockEntityRenderLogic.vaultAmount(17), 3)
        assertEquals(BlockEntityRenderLogic.vaultAmount(33), 4)
        assertEquals(BlockEntityRenderLogic.vaultAmount(49), 5)
    }

    fun `vault flat cluster layout`() {
        assertEquals(BlockEntityRenderLogic.vaultAmount(20), 3)
        val spacing = 1.5f * 0.0625f
        assertClose(0.09375f, spacing)
        assertClose(-0.09375f, -spacing * (3 - 1) / 2)
        assertEquals(BlockEntityRenderLogic.spin(0.0f, 45.0f, 1.0f), 45.0f)
    }

    fun `piston drawn states`() {
        val retracting = BlockEntityRenderLogic.pistonPlan(0.6f, movedHead = false, source = true, extending = false)
        assertTrue(retracting.head)
        assertTrue(retracting.base)
        assertEquals(retracting.short, true)
        val head = BlockEntityRenderLogic.pistonPlan(0.4f, movedHead = true, source = false, extending = true)
        assertEquals(head.short, true)
        assertTrue(!head.base)
        assertTrue(!head.head)
        val plain = BlockEntityRenderLogic.pistonPlan(0.5f, movedHead = false, source = false, extending = true)
        assertNull(plain.short)
        assertTrue(!plain.base)
    }

    fun `piston offsets`() {
        val offset = BlockEntityRenderLogic.pistonOffset(Directions.EAST, 0.5f, true)
        assertClose(-0.5f, offset.x)
        assertClose(0.0f, offset.y)
        assertClose(0.0f, offset.z)
        assertClose(0.5f, BlockEntityRenderLogic.pistonOffset(Directions.EAST, 0.5f, false).x)
        assertEquals(BlockEntityRenderLogic.pistonProgress(0.5f, 0.5f, 3.0f), 0.5f)
        assertClose(1.0f, BlockEntityRenderLogic.pistonProgress(0.5f, 1.0f, 2.0f))
        assertClose(0.75f, BlockEntityRenderLogic.pistonProgress(0.5f, 1.0f, 0.5f))
    }

    private fun model(vararg transparencies: TextureTransparencies) = BakedModel(Array(Directions.SIZE) { side ->
        transparencies.map { BakedFace(FloatArray(12), UnpackedUVArray(FloatArray(8)), Shades.UP, -1, Directions[side], Texture::class.java.allocate(), transparency = it) }.toTypedArray()
    }, arrayOfNulls(Directions.SIZE), null, null)

    fun `moving blocks are lit at and around their lookup position`() {
        val lookup = BlockPosition(10, 64, 0)
        val lights = mapOf(lookup to LightLevel.EMPTY, lookup + Directions.UP to LightLevel(0, 15), lookup + Directions.WEST to LightLevel(7, 3), lookup + Directions.UP + Directions.UP to LightLevel.MAX)
        val light = BlockEntityRenderLogic.pistonLight(lookup) { lights[it] ?: LightLevel.EMPTY }
        assertEquals(light.sky, 15)
        assertEquals(light.block, 7)
        assertEquals(BlockEntityRenderLogic.pistonLight(lookup) { if (it == lookup) LightLevel(4, 9) else LightLevel(2, 1) }.raw, LightLevel(4, 9).raw)
    }

    fun `moving block pipelines`() {
        for (model in listOf(null, model(TextureTransparencies.OPAQUE), model(TextureTransparencies.OPAQUE, TextureTransparencies.TRANSPARENT))) {
            val settings = BlockEntityRenderLogic.pistonSettings(model)
            assertFalse(settings.blending)
            assertTrue(settings.faceCulling)
            assertTrue(settings.depthMask)
        }
        val translucent = BlockEntityRenderLogic.pistonSettings(model(TextureTransparencies.TRANSPARENT, TextureTransparencies.TRANSLUCENT))
        assertTrue(translucent.blending)
        assertTrue(translucent.faceCulling)
        assertTrue(translucent.depthMask)
        assertEquals(translucent.sourceRGB, BlendingFunctions.SOURCE_ALPHA)
        assertEquals(translucent.destinationRGB, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
    }

    fun `moving block cutouts`() {
        assertEquals(BlockEntityRenderLogic.pistonCutout(null), 0.0f)
        assertEquals(BlockEntityRenderLogic.pistonCutout(model(TextureTransparencies.OPAQUE)), 0.0f)
        assertEquals(BlockEntityRenderLogic.pistonCutout(model(TextureTransparencies.OPAQUE, TextureTransparencies.TRANSPARENT)), 0.5f)
        assertEquals(BlockEntityRenderLogic.pistonCutout(model(TextureTransparencies.TRANSPARENT, TextureTransparencies.TRANSLUCENT)), 0.1f)
    }

    fun `structure colors and cell bounds`() {
        assertEquals(BlockEntityRenderLogic.structureTint(BlockEntityRenderLogic.STRUCTURE_ORIGIN_EDGES[0]) and 0xFFFFFF, 0xE56A6A)
        assertEquals(BlockEntityRenderLogic.structureTint(BlockEntityRenderLogic.STRUCTURE_ORIGIN_EDGES[1]) and 0xFFFFFF, 0x6AE56A)
        assertEquals(BlockEntityRenderLogic.structureTint(BlockEntityRenderLogic.STRUCTURE_ORIGIN_EDGES[2]) and 0xFFFFFF, 0x6A6AE5)
        assertEquals(BlockEntityRenderLogic.structureCellColor("air"), 0xFF7F7FFF.toInt())
        assertEquals(BlockEntityRenderLogic.structureCellColor("structure_void"), 0xFFFFBFBF.toInt())
        assertNull(BlockEntityRenderLogic.structureCellColor("stone"))
        assertEquals(BlockEntityRenderLogic.structureCellColor("barrier"), -65536)
        assertEquals(BlockEntityRenderLogic.structureCellColor("light"), -256)
        assertEquals(BlockEntityRenderLogic.structureCellInflation("air"), 0.05f)
        assertClose(0.4f, 0.45f - BlockEntityRenderLogic.structureCellInflation("air"))
        assertClose(0.6f, 0.55f + BlockEntityRenderLogic.structureCellInflation("air"))
    }

    fun `structure box needs game master blocks or spectator`() {
        assertTrue(BlockEntityRenderLogic.structureBoxVisible(spectator = false, instantBuild = true, permissionLevel = 2))
        assertTrue(BlockEntityRenderLogic.structureBoxVisible(spectator = true, instantBuild = false, permissionLevel = 0))
        assertFalse(BlockEntityRenderLogic.structureBoxVisible(spectator = false, instantBuild = true, permissionLevel = 1))
        assertFalse(BlockEntityRenderLogic.structureBoxVisible(spectator = false, instantBuild = false, permissionLevel = 4))
    }

    fun `copper golem angle and texture`() {
        assertClose(-PI.toFloat() / 2, BlockEntityRenderLogic.golemAngle(Directions.EAST))
        assertEquals(BlockEntityRenderLogic.golemTexture("exposed"), "entity/copper_golem/copper_golem_exposed")
    }

    fun `item sprites and glint`() {
        assertEquals(BlockEntityRenderLogic.chestItemSprite("minecraft:normal"), "minecraft:entity/chest/normal")
        assertEquals(BlockEntityRenderLogic.chestItemSprite("minecraft:normal_left"), "minecraft:entity/chest/normal_left")
        assertEquals(BlockEntityRenderLogic.chestItemSprite("custom:gold"), "custom:entity/chest/gold")
        assertEquals(BlockEntityRenderLogic.shulkerItemSprite("minecraft:shulker_white"), "minecraft:entity/shulker/shulker_white")
        assertEquals(BlockEntityRenderLogic.headItemTexture("minecraft:foo/bar"), "minecraft:textures/entity/foo/bar.png")
        assertClose(0.492404f, BlockEntityRenderLogic.endGlintU(0L, 1.0f, 0.0f))
        assertClose(0.086824f, BlockEntityRenderLogic.endGlintV(0L, 1.0f, 0.0f))
    }

    fun `end portal slab transform`() {
        assertClose(0.375f, BlockEntityRenderLogic.endPortalY(0.0f))
        assertClose(0.75f, BlockEntityRenderLogic.endPortalY(1.0f))
    }

    fun `no overlay constant`() {
        assertEquals(BlockEntityRenderLogic.NO_OVERLAY, 655360)
        assertEquals(BlockEntityRenderLogic.NO_OVERLAY shr 16, 10)
    }

    fun `block state gate vectors`() {
        assertNull(BlockEntityRenderLogic.gatewayBeam(200, 0, 0.0f, 320))
    }
}
