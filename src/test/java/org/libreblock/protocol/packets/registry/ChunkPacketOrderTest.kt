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

package org.libreblock.protocol.packets.registry

import org.junit.jupiter.api.Test
import org.libreblock.protocol.protocol.ProtocolStates
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Chunk storage, block changes and light tasks keep packet order; batch start and finish are handled on arrival, ahead of queued chunks. */
class ChunkPacketOrderTest {

    @Test
    fun `chunk, light and block packets are handled in packet order`() {
        val play = DefaultPackets.S2C[ProtocolStates.PLAY]!!
        val ordered = listOf(
            "level_chunk_with_light", "light_update", "forget_level_chunk", "chunks_biomes", "block_update", "section_blocks_update",
            "set_chunk_cache_center", "set_chunk_cache_radius", "chunk_batch_start", "chunk_batch_finished",
        )
        for (name in ordered) {
            val type = assertNotNull(play[name], name)
            assertEquals(false, type.threadSafe, "$name must not be handled out of packet order")
        }
    }

    /** Each finds what an earlier packet created or replaced: a menu, an entity, a block entity, a held item, a sound or a waypoint. */
    @Test
    fun `packets that build on earlier packets are handled in packet order`() {
        val play = DefaultPackets.S2C[ProtocolStates.PLAY]!!
        val ordered = listOf(
            "merchant_offers", "place_ghost_recipe", "update_recipes", "recipe",
            "animate", "hurt_animation", "damage_event", "swing_animation", "projectile_power",
            "sound", "sound_entity", "stop_sound", "open_sign_editor", "open_book", "waypoint", "block_destruction", "post_effects",
        )
        assertEquals(emptyList(), ordered.filter { assertNotNull(play[it], it).threadSafe })
    }

    @Test
    fun `chunk packets are queued behind batch packets handled on arrival`() {
        val play = DefaultPackets.S2C[ProtocolStates.PLAY]!!
        for (name in listOf("level_chunk_with_light", "light_update", "forget_level_chunk", "chunks_biomes")) assertEquals(true, play[name]!!.world, name)
        for (name in listOf("chunk_batch_start", "chunk_batch_finished")) assertEquals(true, play[name]!!.immediate, name)
    }

    @Test
    fun `packets that change decoding or end the connection wait on the receiving thread`() {
        val play = DefaultPackets.S2C[ProtocolStates.PLAY]!!
        for (name in listOf("login", "respawn", "start_configuration", "transfer", "disconnect")) assertEquals(true, play[name]!!.barrier, name)
        for (name in listOf("set_time", "set_entity_data", "level_chunk_with_light", "store_cookie", "cookie_request")) assertEquals(false, play[name]!!.barrier, name)
    }
}
