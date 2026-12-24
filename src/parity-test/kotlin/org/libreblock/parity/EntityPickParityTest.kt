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

import org.libreblock.data.entities.entities.Entity
import org.libreblock.input.interaction.LocalPick
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP
import org.libreblock.protocol.versions.VersionLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterClass
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test

/** The item the client takes itself for a picked entity is the one the server gives. */
class EntityPickParityTest {
    private lateinit var server: VanillaServer
    private lateinit var client: ParityClient

    @BeforeClass
    fun setup() {
        server = VanillaServer(ParityUtil.release(VersionLoader.VANILLA))
        client = ParityClient(server)
        server.command("tp Parity 0.5 -60 0.5")
        server.command("gamemode creative Parity")
    }

    @AfterClass(alwaysRun = true)
    fun teardown() {
        if (::client.isInitialized) client.close()
        if (::server.isInitialized) server.close()
    }

    /** Summons [type] and returns it once the client has it, null if the server never shows it. */
    private fun summon(type: String, nbt: String): Entity? {
        val before = entities()
        if ("Summoned" !in server.command("summon $type 0.5 -60 2.5 $nbt")) return null
        val end = System.nanoTime() + SEEN
        while (System.nanoTime() < end) {
            (entities() - before).firstOrNull { it.type.identifier.path == type }?.let { return it }
            Thread.sleep(5)
        }
        return null
    }

    private fun entities() = client.world.entities.toList().toSet()

    /** The item the server gives; [expected] only decides how long to wait for it. */
    private fun pick(entity: Entity, expected: Boolean): String {
        server.command("clear Parity")
        client.session.connection.send(PickItemFromEntityC2SP(entity.id!!, false))
        val end = System.nanoTime() + if (expected) GIVEN else NOTHING
        while (System.nanoTime() < end) {
            Thread.sleep(25)
            NAME.find(server.command("data get entity Parity SelectedItem").substringAfter("entity data: ", ""))?.let { return it.groupValues[1] }
        }
        return "nothing"
    }

    @Test
    fun givenItemsEqualServer() {
        val pick = LocalPick(client.session)
        val wrong = ArrayList<String>()
        var seen = 0
        fun check(type: String, nbt: String) {
            val entity = summon(type, nbt) ?: return
            seen++
            val local = pick.stack(entity)?.item?.identifier?.toString() ?: "nothing"
            val remote = pick(entity, local != "nothing")
            if (local != remote) wrong += "$type: client $local, server $remote"
            server.command("tp @e[type=!player] 0.5 -200 0.5")
        }
        for (type in client.session.registries.entityType.map { it.identifier.path }.sorted() - NEW) check(type, "{NoAI:1b,NoGravity:1b,Invulnerable:1b,Size:1}")
        check("item_frame", "{Facing:1b,Item:{id:\"minecraft:diamond\",count:1}}")
        check("glow_item_frame", "{Facing:1b,Item:{id:\"minecraft:stone\",count:1}}")
        assertEquals(wrong.joinToString("\n"), "")
        assertTrue(seen > 140, "$seen")
    }

    private companion object {
        /** Newer than every server that leaves picking to the client. */
        val NEW = setOf("cushion")
        val NAME = Regex("(?<![{\\w])id: \"([^\"]+)\"")
        const val SEEN = 400_000_000L
        const val GIVEN = 3_000_000_000L
        const val NOTHING = 200_000_000L
    }
}
