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

package org.libreblock.protocol.packets.c2s.play

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.chat.signature.Acknowledgement
import org.libreblock.data.chat.signature.LastSeenMessageList
import org.libreblock.data.chat.signature.lastSeen.MessageSignatureData
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementCloseTabC2SP
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementOpenTabC2SP
import org.libreblock.protocol.packets.c2s.play.block.BeaconEffectC2SP
import org.libreblock.protocol.packets.c2s.play.block.JigsawBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.SetTestBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.SignTextC2SP
import org.libreblock.protocol.packets.c2s.play.block.StructureBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.TestInstanceBlockActionC2SP
import org.libreblock.protocol.packets.c2s.play.chat.ChatCommandSignedC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandSuggestionsC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.libreblock.protocol.packets.c2s.play.chat.SignedChatMessageC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.difficulty.DifficultyC2SP
import org.libreblock.protocol.packets.c2s.play.entity.SpectatorActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ToggleFlyC2SP
import org.libreblock.protocol.packets.c2s.play.item.BookC2SP
import org.libreblock.protocol.packets.c2s.play.item.BundleItemSelectedC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap
import java.nio.ByteBuffer
import java.security.PublicKey
import java.time.Instant
import java.util.*

@Test(groups = ["network"])
class PlayServerboundPacketsTest {
    private val session: PlaySession by lazy { createSession() }

    private fun PlaySession.bytes(packet: PlayC2SPacket): ByteArray {
        val buffer = PlayOutByteBuffer(this)
        packet.write(buffer)
        return buffer.toArray()
    }

    fun `change difficulty`() {
        assertEquals(session.bytes(DifficultyC2SP(Difficulties.PEACEFUL)), byteArrayOf(0x00))
        assertEquals(session.bytes(DifficultyC2SP(Difficulties.EASY)), byteArrayOf(0x01))
        assertEquals(session.bytes(DifficultyC2SP(Difficulties.NORMAL)), byteArrayOf(0x02))
        assertEquals(session.bytes(DifficultyC2SP(Difficulties.HARD)), byteArrayOf(0x03))
    }

    fun `ping request timestamp`() {
        assertEquals(session.bytes(PingC2SP(1000)), byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x03, 0xE8.toByte()))
    }

    fun `chat without signature`() {
        val packet = SignedChatMessageC2SP("hi".encodeNetwork(), time = Instant.ofEpochMilli(1000), salt = 0, acknowledgement = Acknowledgement.EMPTY)

        assertEquals(
            session.bytes(packet),
            bytes(0x02, 0x68, 0x69, 0, 0, 0, 0, 0, 0, 0x03, 0xE8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        )
    }

    fun `chat with signature and acknowledgement`() {
        val lastSeen = LastSeenMessageList(arrayOf(MessageSignatureData(UUID(0, 0), byteArrayOf(28))))
        val acknowledged = BitSet().apply {
            set(0)
            set(9)
        }
        val packet = SignedChatMessageC2SP(
            "hi".encodeNetwork(),
            time = Instant.ofEpochMilli(1000),
            salt = 1,
            signature = ByteArray(256) { 0xAB.toByte() },
            acknowledgement = Acknowledgement(2, lastSeen, acknowledged = acknowledged),
        )

        assertEquals(
            session.bytes(packet),
            bytes(0x02, 0x68, 0x69, 0, 0, 0, 0, 0, 0, 0x03, 0xE8, 0, 0, 0, 0, 0, 0, 0, 1, 0x01) +
                ByteArray(256) { 0xAB.toByte() } +
                bytes(0x02, 0x01, 0x02, 0x00, 0x5A),
        )
    }

    fun `chat session update`() {
        val key = object : PublicKey {
            override fun getAlgorithm() = "RSA"
            override fun getFormat() = "X.509"
            override fun getEncoded() = byteArrayOf(0x00)
        }
        val packet = SessionDataC2SP(UUID(0, 0), PlayerPublicKey(Instant.ofEpochMilli(0), key, byteArrayOf()))

        assertEquals(session.bytes(packet), ByteArray(16) + ByteArray(8) + bytes(0x01, 0x00, 0x00))
    }

    fun `interact not a number offset`() {
        val packet = EntityInteractPositionC2SP(5, Vec3f(Float.NaN, 1.0f, 0.0f), Hands.MAIN, false)

        assertEquals(session.bytes(packet), bytes(0x05, 0x00, 0xF9, 0xFF, 0x7F, 0xFF, 0xFF, 0xF9, 0x00))
    }

    fun `interact infinite offset`() {
        val packet = EntityInteractPositionC2SP(5, Vec3f(Float.POSITIVE_INFINITY, 0.0f, 0.0f), Hands.MAIN, false)

        assertEquals(session.bytes(packet), bytes(0x05, 0x00, 0xF7, 0xFF, 0x7F, 0xFE, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x0F, 0x00))
    }

    fun `spectator action target`() {
        assertEquals(session.bytes(SpectatorActionC2SP(5)), bytes(0x06))
        assertEquals(session.bytes(SpectatorActionC2SP(null)), bytes(0x00))
        assertEquals(session.bytes(SpectatorActionC2SP(-1)), bytes(0x00))
        assertEquals(session.bytes(SpectatorActionC2SP(Int.MAX_VALUE)), bytes(0x80, 0x80, 0x80, 0x80, 0x08))
    }

    fun `command suggestion`() {
        assertEquals(session.bytes(CommandSuggestionsC2SP(1, "a".repeat(256))), bytes(0x01, 0x80, 0x02) + ByteArray(256) { 0x61 })
        assertEquals(session.bytes(CommandSuggestionsC2SP(1, "a".repeat(257))), bytes(0x01, 0x81, 0x02) + ByteArray(257) { 0x61 })
        assertEquals(session.bytes(CommandSuggestionsC2SP(1, "a".repeat(32500))), bytes(0x01, 0xF4, 0xFD, 0x01) + ByteArray(32500) { 0x61 })
        val surrogate = bytes(0xF0, 0x90, 0x80, 0x80)
        assertEquals(session.bytes(CommandSuggestionsC2SP(1, "\uD800\uDC00".repeat(128) + "a")), bytes(0x01, 0x81, 0x04) + ByteArray(128 * 4) { surrogate[it % 4] } + bytes(0x61))
    }

    fun `set creative mode slot empty`() {
        assertEquals(session.bytes(ItemStackCreateC2SP(36, null)), bytes(0x00, 0x24, 0x00))
    }

    fun `set creative mode slot component`() {
        val maxStackSize = ResourceLocation.of("minecraft:max_stack_size")
        session.registries.dataComponentType.addItem(maxStackSize, 1)
        val item = session.registries.item[1]
        val stack = ItemStack(item, count = 1, components = ItemComponents(mapOf(maxStackSize to 32)))
        val itemId = session.registries.item.getId(item)

        assertEquals(session.bytes(ItemStackCreateC2SP(36, stack)), bytes(0x00, 0x24, 0x01, itemId, 0x01, 0x00, 0x01, 0x01, 0x20))
    }

    fun `sign update`() {
        val lines = arrayOf(ChatComponent.of("a"), ChatComponent.of(""), ChatComponent.of(""), ChatComponent.of(""))
        val front = SignTextC2SP(BlockPosition(0, 0, 0), SignSides.FRONT, lines)
        val back = SignTextC2SP(BlockPosition(0, 0, 0), SignSides.BACK, lines)

        assertEquals(session.bytes(front), ByteArray(8) + bytes(0x01, 0x61, 0x00, 0x00, 0x00, 0x01))
        assertEquals(session.bytes(back), ByteArray(8) + bytes(0x01, 0x61, 0x00, 0x00, 0x00, 0x00))
    }

    fun `custom payload brand`() {
        val buffer = PlayOutByteBuffer(session)
        buffer.writeString("vanilla")
        val packet = org.libreblock.protocol.packets.c2s.common.ChannelC2SP(ResourceLocation.of("minecraft:brand"), buffer)

        assertEquals(session.bytes(packet), bytes(0x0F) + "minecraft:brand".toByteArray() + bytes(0x07) + "vanilla".toByteArray())
    }

    fun `custom payload raw`() {
        val packet = org.libreblock.protocol.packets.c2s.common.ChannelC2SP(ResourceLocation.of("example:raw"), ByteArray(32767))

        assertEquals(session.bytes(packet), bytes(0x0B) + "example:raw".toByteArray() + ByteArray(32767))
    }

    fun `custom payload mod list empty`() {
        assertEquals(session.bytes(ModListC2SP(emptyMap())), bytes(0x12) + "minecraft:mod_list".toByteArray() + bytes(0x00))
    }

    fun `custom payload mod list entry`() {
        val packet = ModListC2SP(mapOf(ResourceLocation.of("example:mod") to mapOf(ResourceLocation.of("example:key") to "1")))
        val a = ModListC2SP(mapOf(ResourceLocation.of("minecraft:a") to mapOf(ResourceLocation.of("minecraft:b") to "c")))

        assertEquals(
            session.bytes(packet),
            bytes(0x12) + "minecraft:mod_list".toByteArray() + bytes(0x01, 0x0B) + "example:mod".toByteArray() +
                bytes(0x01, 0x0B) + "example:key".toByteArray() + bytes(0x01) + "1".toByteArray(),
        )
        assertEquals(
            session.bytes(a),
            bytes(0x12) + "minecraft:mod_list".toByteArray() + bytes(0x01, 0x0B) + "minecraft:a".toByteArray() +
                bytes(0x01, 0x0B) + "minecraft:b".toByteArray() + bytes(0x01) + "c".toByteArray(),
        )
    }

    fun `bundle item selected`() {
        assertEquals(session.bytes(BundleItemSelectedC2SP(0, -1)), bytes(0x00, 0xFF, 0xFF, 0xFF, 0xFF, 0x0F))
        assertEquals(session.bytes(BundleItemSelectedC2SP(0, -2)), bytes(0x00, 0xFE, 0xFF, 0xFF, 0xFF, 0x0F))
    }

    fun `player action change face`() {
        val packet = PlayerActionC2SP(PlayerActionC2SP.Actions.CHANGE_FACE, BlockPosition(0, 0, 0), Directions.EAST, 0)

        assertEquals(session.bytes(packet), bytes(0x01, 0, 0, 0, 0, 0, 0, 0, 0, 0x05, 0x00))
    }

    fun `player action status ids`() {
        fun body(action: PlayerActionC2SP.Actions) = session.bytes(PlayerActionC2SP(action, BlockPosition(0, 0, 0), Directions.DOWN, 0))

        assertEquals(body(PlayerActionC2SP.Actions.START_DIGGING), bytes(0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.CHANGE_FACE), bytes(0x01, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.CANCELLED_DIGGING), bytes(0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.FINISHED_DIGGING), bytes(0x03, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.DROP_ITEM_STACK), bytes(0x04, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.DROP_ITEM), bytes(0x05, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.RELEASE_ITEM), bytes(0x06, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.CANCEL_ITEM_USE), bytes(0x07, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.SWAP_ITEMS_IN_HAND), bytes(0x08, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
        assertEquals(body(PlayerActionC2SP.Actions.STAB), bytes(0x09, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x00))
    }

    fun `player abilities`() {
        val packet = ToggleFlyC2SP(Abilities(invulnerable = true, flying = true, allowFly = true, flyingSpeed = 0.05f, walkingSpeed = 0.1f))
        val expected = ByteBuffer.allocate(9).put(0x07).putFloat(0.05f).putFloat(0.1f).array()

        assertEquals(session.bytes(packet), expected)
    }

    fun `set beacon`() {
        assertEquals(session.bytes(BeaconEffectC2SP(0, null)), bytes(0x01, 0x00, 0x00))
        assertEquals(session.bytes(BeaconEffectC2SP(41, null)), bytes(0x01, 0x29, 0x00))
    }

    fun `set game rule unknown key`() {
        val packet = SetGameRuleC2SP(mapOf(ResourceLocation.of("example:unknown") to "true"))

        assertEquals(session.bytes(packet), bytes(0x01, 0x0F) + "example:unknown".toByteArray() + bytes(0x04) + "true".toByteArray())
    }

    fun `set structure block`() {
        val packet = StructureBlockC2SP(
            BlockPosition(0, 0, 0),
            StructureBlockC2SP.StructureBlockActions.UPDATE,
            StructureBlockC2SP.StructureBlockModes.SAVE,
            "",
            127, -128, 0,
            -1, 64, 0,
            StructureBlockC2SP.StructureBlockMirrors.NONE,
            StructureBlockC2SP.StructureBlockRotations.NONE,
            "",
            2.0f,
            0,
            0,
        )

        assertEquals(session.bytes(packet), ByteArray(8) + bytes(0x00, 0x00, 0x00, 0x7F, 0x80, 0x00, 0xFF, 0x40, 0x00, 0x00, 0x00, 0x00, 0x40, 0x00, 0x00, 0x00, 0x00, 0x00))
    }

    fun `set jigsaw block joint`() {
        fun body(joint: String) = session.bytes(JigsawBlockC2SP(BlockPosition(0, 0, 0), "a", "a", "", "a", "a", joint, 0, 0))
        val prefix = ByteArray(8) + bytes(0x01, 0x61, 0x01, 0x61, 0x01, 0x61, 0x01, 0x61)

        assertEquals(body("rollable"), prefix + bytes(0x08) + "rollable".toByteArray() + bytes(0x00, 0x00))
        assertEquals(body("aligned"), prefix + bytes(0x07) + "aligned".toByteArray() + bytes(0x00, 0x00))
        assertEquals(body("x"), prefix + bytes(0x01, 0x78, 0x00, 0x00))
    }

    fun `seen advancements`() {
        assertEquals(session.bytes(AdvancementOpenTabC2SP(ResourceLocation.of("minecraft:foo"))), bytes(0x00, 0x0D) + "minecraft:foo".toByteArray())
        assertEquals(session.bytes(AdvancementCloseTabC2SP()), bytes(0x01))
    }

    fun `set test block`() {
        assertEquals(session.bytes(SetTestBlockC2SP(BlockPosition(0, 0, 0), 4, "")), ByteArray(8) + bytes(0x04, 0x00))
    }

    fun `test instance block action`() {
        val packet = TestInstanceBlockActionC2SP(BlockPosition(0, 0, 0), 7, null, 0, 0, 0, 5, false, 4, null)
        val init = TestInstanceBlockActionC2SP(BlockPosition(0, 0, 0), 0, null, 1, 1, 1, 0, false, 0, null)

        assertEquals(session.bytes(packet), ByteArray(8) + bytes(0x07, 0x00, 0x00, 0x00, 0x00, 0x05, 0x00, 0x04, 0x00))
        assertEquals(session.bytes(init), ByteArray(8) + bytes(0x00, 0x00, 0x01, 0x01, 0x01, 0x00, 0x00, 0x00, 0x00))
    }

    fun `custom click action`() {
        val packet = CustomClickActionC2SP(ResourceLocation.of("example:action"), null)

        assertEquals(session.bytes(packet), bytes(0x0E) + "example:action".toByteArray() + bytes(0x01, 0x00))
    }

    fun `container click changed slots`() {
        val changes = Int2ObjectLinkedOpenHashMap<ItemStack?>().apply { for (slot in 0 until 128) put(slot, null) }
        val packet = ContainerClickC2SP(0, 0, 0, 0, 0, 0, changes, null)
        val expected = mutableListOf<Byte>()
        expected.addAll(bytes(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x80, 0x01).toList())
        for (slot in 0 until 128) expected.addAll(bytes(slot shr 8, slot, 0x00).toList())
        expected += 0x00.toByte()

        assertEquals(session.bytes(packet), expected.toByteArray())
    }

    fun `debug subscription request`() {
        assertEquals(session.bytes(DebugSubscriptionRequestC2SP(IntArray(32))), bytes(0x20) + ByteArray(32))
        assertEquals(session.bytes(DebugSubscriptionRequestC2SP(IntArray(32) { 13 })), bytes(0x20) + ByteArray(32) { 13 })
    }

    fun `edit book`() {
        val page = "a".repeat(1024)
        val packet = BookC2SP(0, Array(100) { page }, null)
        val expected = mutableListOf<Byte>()
        expected.addAll(bytes(0x00, 0x64).toList())
        repeat(100) {
            expected.addAll(bytes(0x80, 0x08).toList())
            expected.addAll(page.toByteArray().toList())
        }
        expected += 0x00.toByte()

        assertEquals(session.bytes(packet), expected.toByteArray())
    }

    fun `signed chat command`() {
        val signatures = (0 until 8).associate { ('a' + it).toString() to ByteArray(256) }
        val packet = ChatCommandSignedC2SP("a", Instant.ofEpochMilli(0), salt = 0, signature = signatures, acknowledgement = Acknowledgement.EMPTY)
        val expected = mutableListOf<Byte>()
        expected.addAll(bytes(0x01, 0x61).toList())
        expected.addAll(ByteArray(16).toList())
        expected += 0x08.toByte()
        for (name in signatures.keys) {
            expected += name.length.toByte()
            expected.addAll(name.toByteArray().toList())
            expected.addAll(ByteArray(256).toList())
        }
        expected.addAll(ByteArray(5).toList())

        assertEquals(session.bytes(packet), expected.toByteArray())
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
