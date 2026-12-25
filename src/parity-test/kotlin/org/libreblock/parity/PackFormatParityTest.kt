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

import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackType
import org.libreblock.protocol.versions.VersionLoader
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.nio.file.Files

/** An unreadable number in an overlay entry hides the whole pack, so the list of data packs shows how the server reads each form. */
class PackFormatParityTest {

    @Test
    fun numberFormsEqualServer() {
        val packs = LinkedHashMap<String, String>()
        for (value in VALUES) {
            packs += """"min_format": $value, "max_format": $value"""
            packs += """"min_format": $value, "max_format": 129"""
            packs += """"min_format": 129, "max_format": $value"""
            packs += """"min_format": [129, $value], "max_format": [129, 0]"""
            packs += """"formats": [80, $value]"""
            packs += """"formats": {"min_inclusive": $value, "max_inclusive": 81}"""
            packs += """"formats": $value, "min_format": 129, "max_format": 129"""
        }
        VanillaServer(ParityUtil.release(VersionLoader.VANILLA)).use { server ->
            for ((name, json) in packs) Files.writeString(Files.createDirectories(server.dir.resolve("world/datapacks/$name")).resolve("pack.mcmeta"), json)
            server.command("reload")
            Thread.sleep(RELOAD)
            val listed = Regex("file/(p\\d+)").findAll(server.command("datapack list")).mapTo(HashSet()) { it.groupValues[1] }
            val client = packs.filterValues { PackMetadata.read(it.toByteArray(), type = PackType.DATA, warn = {}) != null }.keys
            assertEquals(packs.filterKeys { it in client }.values.toList(), packs.filterKeys { it in listed }.values.toList())
        }
    }

    private operator fun LinkedHashMap<String, String>.plusAssign(range: String) {
        this["p$size"] = """{"pack": {"description": "d", "min_format": 129, "max_format": 129}, "overlays": {"entries": [{"directory": "o", $range}]}}"""
    }

    private companion object {
        const val RELOAD = 5000L
        val VALUES = listOf(
            "129", "129.0", "129.5", "129.9", "1.29e2", "129e0", "\"129\"", "4294967425", "4294967425.5", "18446744073709551745", "18446744073709551745.0", "-4294967167", "9999999999999",
            "80", "80.9", "81.5", "82", "0", "1", "-0", "-0.5", "-1", "1e30", "1e64", "1e9999", "1e10000", "1e-9999", "1e-10000", "null", "true", "\"0\"", "[]", "{}", "0129", "+129", ".5", "0x81", "NaN",
        )
    }
}
