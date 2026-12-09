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

package org.libreblock.parity

import org.libreblock.data.vanilla.VanillaData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.parity.ParityUtil.await
import org.libreblock.parity.ParityUtil.format
import org.testng.Assert.assertEquals
import org.testng.annotations.AfterClass
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test

/** Block changes made on a vanilla [VersionLoader.VANILLA] server show up in the client's world. */
class WorldSyncParityTest {
    private lateinit var server: VanillaServer
    private lateinit var client: ParityClient
    private lateinit var blocks: Map<String, VanillaData.Block>

    @BeforeClass
    fun setup() {
        val release = ParityUtil.release(VersionLoader.VANILLA)
        blocks = release.data.blocks
        server = VanillaServer(release)
        client = ParityClient(server)
        await(TIMEOUT, { "Chunk ${POSITION.chunkPosition} not loaded" }) { client.world.chunks[POSITION.chunkPosition] != null }
    }

    @AfterClass(alwaysRun = true)
    fun teardown() {
        if (::client.isInitialized) client.close()
        if (::server.isInitialized) server.close()
    }

    @Test
    fun `placed block reaches the client`() {
        assertState("minecraft:air")
        setblock("minecraft:oak_stairs[facing=east,half=top]")
        assertState("minecraft:oak_stairs[facing=east,half=top,shape=straight,waterlogged=false]")
    }

    @Test(dependsOnMethods = ["placed block reaches the client"])
    fun `removed block reaches the client`() {
        setblock("minecraft:air")
        assertState("minecraft:air")
    }

    private fun setblock(state: String) {
        assertEquals(server.command("setblock ${POSITION.x} ${POSITION.y} ${POSITION.z} $state"), "Changed the block at ${POSITION.x}, ${POSITION.y}, ${POSITION.z}")
    }

    private fun assertState(expected: String) {
        await(TIMEOUT, { "Client has ${client.world[POSITION].format(blocks)} at $POSITION, expected $expected" }) { client.world[POSITION].format(blocks) == expected }
    }

    private companion object {
        const val TIMEOUT = 10_000L
        val POSITION = BlockPosition(2, -50, 3) // air above the flat world's spawn, away from the player
    }
}
