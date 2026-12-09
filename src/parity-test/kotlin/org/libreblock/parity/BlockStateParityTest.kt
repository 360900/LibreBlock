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

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.vanilla.VanillaData
import org.libreblock.parity.ParityUtil.format
import org.libreblock.parity.ParityUtil.vanillaProperties
import org.testng.Assert.fail
import org.libreblock.protocol.versions.VersionLoader
import org.testng.annotations.BeforeClass
import org.testng.annotations.DataProvider
import org.testng.annotations.Factory
import org.testng.annotations.Test

/**
 * The client's block registry for [version] matches vanilla's `reports/blocks.json`.
 * Values are compared by meaning: a vanilla value matches the client value it parses to.
 */
class BlockStateParityTest @Factory(dataProvider = "versions") constructor(private val version: String) {
    private lateinit var vanilla: Map<String, VanillaData.Block>
    private lateinit var registries: Registries

    @BeforeClass
    fun setup() {
        vanilla = ParityUtil.release(version).data.blocks
        registries = ParityClient.version(version).load(ResourcesProfile(), SimpleLatch(0))
    }

    @Test
    fun `every vanilla block exists`() {
        val ours = registries.block.map { it.identifier.toString() }.toSet()
        assertNone("blocks missing or extra", vanilla.keys.filter { it !in ours }.map { "missing $it" } + ours.filter { it !in vanilla }.map { "extra $it" })
    }

    @Test
    fun `blocks have the same properties and values`() = assertBlocks("property mismatches") { id, vanilla, block ->
        val ours = block.states.flatMap { it.vanillaProperties(vanilla).entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.toSet() }
        (vanilla.properties.keys + ours.keys).sorted().mapNotNull { name ->
            val expected = vanilla.properties[name]?.toSet()
            val actual = ours[name]
            when {
                expected == null -> "$id: extra property $name=${actual!!.sorted()}"
                actual == null -> "$id: missing property $name=${expected.sorted()}"
                expected != actual -> "$id: $name=${actual.sorted()}, vanilla ${expected.sorted()}"
                else -> null
            }
        }
    }

    @Test
    fun `blocks have the same number of states`() = assertBlocks("state count mismatches") { id, vanilla, block ->
        val count = block.states.count()
        if (count == vanilla.states.size) emptyList() else listOf("$id: $count states, vanilla ${vanilla.states.size}")
    }

    @Test
    fun `state ids map to the same states`() = assertBlocks("state id mismatches") { id, vanilla, _ ->
        vanilla.states.mapNotNull { (stateId, properties) ->
            val expected = format(id, properties)
            val actual = registries.blockState.forceGet(stateId)?.format(this.vanilla)
            if (actual == expected) null else "#$stateId: $actual, vanilla $expected"
        }
    }

    @Test
    fun `default states match`() = assertBlocks("default state mismatches") { id, vanilla, block ->
        val expected = format(id, vanilla.states.getValue(vanilla.default))
        val actual = block.states.default.format(this.vanilla)
        if (actual == expected) emptyList() else listOf("$id: $actual, vanilla $expected")
    }

    /** Runs [check] for every vanilla block the client has, missing ones are reported by `every vanilla block exists`. */
    private fun assertBlocks(what: String, check: (id: String, vanilla: VanillaData.Block, block: Block) -> List<String>) {
        assertNone(what, vanilla.flatMap { (id, block) -> registries.block[id]?.takeIf { it.identifier.toString() == id }?.let { check(id, block, it) } ?: emptyList() })
    }

    private fun assertNone(what: String, errors: List<String>) {
        if (errors.isEmpty()) return
        fail("${errors.size} $what against vanilla $version:\n" + errors.joinToString("\n"))
    }

    companion object {
        @JvmStatic
        @DataProvider
        fun versions() = arrayOf(arrayOf<Any>(ParityUtil.VERSION), arrayOf<Any>(VersionLoader.VANILLA))
    }
}
