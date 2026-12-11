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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemBehaviorHelpersTest {

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap()) : Item(minecraft(id)) {
        init {
            this.defaults = defaults
        }
    }

    private class TestBlock(id: String) : Block(
        minecraft(id),
        BlockSettings(
            Version("26.4", 778, 778, VersionTypes.RELEASE, lazy { error("") }),
        ),
    )

    private class RecordingAudio : AbstractAudioPlayer {
        val played = mutableListOf<Triple<ResourceLocation, SoundCategories, Pair<Float, Float>>>()

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += Triple(sound, category, volume to pitch)
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    @Test
    fun `statement 1 world sound plays only when excluded entity is local player`() {
        val audio = RecordingAudio()
        val sound = minecraft("item.bucket.empty")
        assertFalse(ItemBehaviorHelpers.playWorldSound(audio, excludedIsLocalPlayer = false, sound, Vec3d.EMPTY, SoundCategories.BLOCK))
        assertTrue(audio.played.isEmpty())

        assertTrue(ItemBehaviorHelpers.playWorldSound(audio, excludedIsLocalPlayer = true, sound, Vec3d.EMPTY, SoundCategories.BLOCK, 0.8f, 1.2f))
        assertEquals(1, audio.played.size)
        assertEquals(Triple(sound, SoundCategories.BLOCK, 0.8f to 1.2f), audio.played[0])

        ItemBehaviorHelpers.playPlayerSound(audio, Vec3d.EMPTY, minecraft("item.spyglass.use"))
        assertEquals(2, audio.played.size)
        assertEquals(SoundCategories.PLAYER, audio.played[1].second)
    }

    @Test
    fun `statement 1a local drop and inventory insertion semantics`() {
        val stone = TestItem("stone", mapOf("minecraft:max_stack_size" to 64))
        var swings = 0
        assertFalse(ItemBehaviorHelpers.localDrop(null) { swings++ })
        assertEquals(0, swings)
        assertTrue(ItemBehaviorHelpers.localDrop(ItemStack(stone, 1)) { swings++ })
        assertEquals(1, swings)

        val inv = SlotArrayInventoryOps(arrayOf(ItemStack(stone, 63)))
        assertFalse(inv.insert(null, infiniteMaterials = false))
        assertFalse(inv.insert(null, infiniteMaterials = true))

        // Partial insertion takes 1, discards remainder locally, counts as fitting (true)
        assertTrue(inv.insert(ItemStack(stone, 5), infiniteMaterials = false))
        assertEquals(64, inv.slots[0]?.count)

        // Full inventory: survival returns false, infinite materials returns true (discarded)
        assertFalse(inv.insert(ItemStack(stone, 1), infiniteMaterials = false))
        assertTrue(inv.insert(ItemStack(stone, 1), infiniteMaterials = true))
    }

    @Test
    fun `statement 1b filled result rule survival and creative`() {
        val bucket = TestItem("bucket", mapOf("minecraft:max_stack_size" to 16))
        val waterBucket = TestItem("water_bucket", mapOf("minecraft:max_stack_size" to 1))
        val stone = TestItem("stone")

        // Survival count 1: replaced in hand
        val inv1 = SlotArrayInventoryOps(arrayOfNulls(4))
        var swings = 0
        val res1 = ItemBehaviorHelpers.filledResult(ItemStack(bucket, 1), ItemStack(waterBucket, 1), false, inv1) { swings++ }
        assertEquals(waterBucket, res1?.item)
        assertEquals(1, res1?.count)
        assertEquals(0, swings)

        // Survival count 16, full inventory: hand count 15, local drop starts swing
        val invFull = SlotArrayInventoryOps(arrayOf(ItemStack(stone, 64)))
        val res2 = ItemBehaviorHelpers.filledResult(ItemStack(bucket, 16), ItemStack(waterBucket, 1), false, invFull) { swings++ }
        assertEquals(bucket, res2?.item)
        assertEquals(15, res2?.count)
        assertEquals(1, swings)

        // Creative with already matching water_bucket in inventory: hand unchanged, inventory unchanged
        val invCreative = SlotArrayInventoryOps(arrayOf(ItemStack(waterBucket, 1), null))
        val res3 = ItemBehaviorHelpers.filledResult(ItemStack(bucket, 1), ItemStack(waterBucket, 1), true, invCreative) { swings++ }
        assertEquals(bucket, res3?.item)
        assertEquals(1, res3?.count)
        assertNull(invCreative.slots[1])
        assertEquals(1, swings)

        // Creative without matching water_bucket in inventory: adds it, keeps hand
        val invCreativeEmpty = SlotArrayInventoryOps(arrayOfNulls(2))
        val res4 = ItemBehaviorHelpers.filledResult(ItemStack(bucket, 1), ItemStack(waterBucket, 1), true, invCreativeEmpty) { swings++ }
        assertEquals(bucket, res4?.item)
        assertEquals(waterBucket, invCreativeEmpty.slots[0]?.item)
    }

    @Test
    fun `statement 1c may use item at check`() {
        val stone = TestBlock("stone")
        val dirt = TestBlock("dirt")
        val stoneState = BlockState(stone, emptyMap(), de.bixilon.kutil.enums.inline.IntInlineSet())
        val dirtState = BlockState(dirt, emptyMap(), de.bixilon.kutil.enums.inline.IntInlineSet())
        val bucket = TestItem("water_bucket")

        val posA = BlockPosition(0, 65, 0)
        val face = Directions.UP // against = (0, 64, 0)
        val blockAt: (BlockPosition) -> BlockState? = { p -> if (p == BlockPosition(0, 64, 0)) stoneState else dirtState }

        // Survival (mayBuild = true) always allowed
        assertTrue(ItemBehaviorHelpers.mayUseItemAt(true, ItemStack(bucket), posA, face, blockAt))

        // Adventure (mayBuild = false) without can_place_on denied
        assertFalse(ItemBehaviorHelpers.mayUseItemAt(false, ItemStack(bucket), posA, face, blockAt))

        // Adventure with matching can_place_on allowed
        val withCanPlace = ItemStack(
            bucket,
            components = ItemComponents(
                added = mapOf(minecraft("can_place_on") to listOf(mapOf("blocks" to "minecraft:stone")))
            ),
        )
        assertTrue(ItemBehaviorHelpers.mayUseItemAt(false, withCanPlace, posA, face, blockAt))

        val wrongCanPlace = ItemStack(
            bucket,
            components = ItemComponents(
                added = mapOf(minecraft("can_place_on") to listOf(mapOf("blocks" to "minecraft:dirt")))
            ),
        )
        assertFalse(ItemBehaviorHelpers.mayUseItemAt(false, wrongCanPlace, posA, face, blockAt))
    }
}
