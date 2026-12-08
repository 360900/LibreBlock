/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import com.fasterxml.jackson.databind.JsonNode
import org.libreblock.parity.ParityUtil.deleteRecursively
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/** Output of the vanilla data generator (`--reports`), generated once per version and cached next to the server jar. */
class DataReports(val version: VanillaVersion) {
    val dir: Path = version.dir.resolve("generated")

    init {
        if (!Files.exists(dir.resolve("reports").resolve("blocks.json"))) generate()
    }

    /** `reports/blocks.json` by block id. */
    val blocks: Map<String, Block> by lazy { read("blocks.json").fields().asSequence().associate { (id, json) -> id to Block(json) } }

    /** `reports/registries.json`: registry id -> { entries: { id: { protocol_id } } } */
    val registries: JsonNode by lazy { read("registries.json") }

    class Block(json: JsonNode) {
        /** Property name -> allowed values. */
        val properties: Map<String, List<String>> = json["properties"]?.fields()?.asSequence()?.associate { (name, values) -> name to values.map { it.asText() } } ?: emptyMap()

        /** State id -> property values. */
        val states: Map<Int, Map<String, String>> = json["states"].associate { it["id"].asInt() to (it["properties"]?.fields()?.asSequence()?.associate { (name, value) -> name to value.asText() } ?: emptyMap()) }
        val default: Int = json["states"].first { it["default"]?.asBoolean() == true }["id"].asInt()
    }

    private fun read(name: String) = Files.newInputStream(dir.resolve("reports").resolve(name)).use { Jackson.MAPPER.readTree(it) }

    private fun generate() {
        val work = Files.createTempDirectory(version.dir, "datagen-") // same fs as dir for the atomic move
        try {
            val output = work.resolve("generated")
            val process = ProcessBuilder(version.java, "-DbundlerMainClass=net.minecraft.data.Main", "-jar", version.jar.toString(), "--reports", "--output", output.toString())
                .directory(work.toFile()).redirectErrorStream(true).start()
            val log = process.inputStream.bufferedReader().readText()
            check(process.waitFor(10, TimeUnit.MINUTES) && process.exitValue() == 0) { "Data generator failed for ${version.name}:\n$log" }
            check(Files.exists(output.resolve("reports").resolve("blocks.json"))) { "Data generator wrote no blocks report for ${version.name}:\n$log" }

            dir.deleteRecursively()
            Files.move(output, dir, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            work.deleteRecursively()
        }
    }
}
