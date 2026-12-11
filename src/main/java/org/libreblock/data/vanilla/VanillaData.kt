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

package org.libreblock.data.vanilla

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/** Output of the release's own data generator, run once on this machine: reports and the built-in data pack. */
class VanillaData(val release: VanillaRelease) {
    val dir: Path = release.dir / "generated"

    init {
        if (!Files.isDirectory(dir)) generate() // moved in atomically, so present means complete
    }

    /** `reports/blocks.json` by block id. */
    val blocks: Map<String, Block> by lazy { report("blocks.json").properties().associate { (id, json) -> id to Block(json) } }

    /** Built-in registries: registry id -> entry id -> protocol id. Only read for those `BuiltinRegistries` has no table of. */
    val registries: Map<String, Map<String, Int>> by lazy { report("registries.json").properties().associate { (registry, json) -> registry to json["entries"].properties().associate { (id, entry) -> id to entry["protocol_id"].asInt() } } }

    /** Packet ids: protocol state -> direction (`clientbound`, `serverbound`) -> packet id -> numeric id. */
    val packets: Map<String, Map<String, Map<String, Int>>> by lazy { report("packets.json").properties().associate { (state, json) -> state to json.properties().associate { (direction, packets) -> direction to packets.properties().associate { (id, packet) -> id to packet["protocol_id"].asInt() } } } }

    /** `reports/<namespace>/components/item/`: default data components by item id. */
    val items: Map<String, JsonNode> by lazy {
        Files.list(dir / "reports").use { namespaces -> namespaces.toList() }.filter { Files.isDirectory(it / "components" / "item") }.flatMap { namespace ->
            Files.list(namespace / "components" / "item").use { it.toList() }.map { "${namespace.fileName}:${it.fileName.toString().removeSuffix(".json")}" to Files.newInputStream(it).use { input -> Jackson.MAPPER.readTree(input)["components"] } }
        }.toMap()
    }

    /** A file of the built-in data pack, e.g. `minecraft/dimension_type/overworld.json`. */
    fun data(path: String): Path = dir / "data" / path

    class Block(json: JsonNode) {
        /** Property name -> allowed values. */
        val properties: Map<String, List<String>> = json["properties"]?.properties()?.associate { (name, values) -> name to values.map { it.asText() } } ?: emptyMap()

        /** State id -> property values. */
        val states: Map<Int, Map<String, String>> = json["states"].associate { it["id"].asInt() to (it["properties"]?.properties()?.associate { (name, value) -> name to value.asText() } ?: emptyMap()) }
        val default: Int = json["states"].first { it["default"]?.asBoolean() == true }["id"].asInt()
    }

    private fun report(name: String): JsonNode = Files.newInputStream(dir / "reports" / name).use { Jackson.MAPPER.readTree(it) }

    private fun generate() {
        Log.log(LogMessageType.ASSETS, LogLevels.INFO) { "Generating data for ${release.name}, only needed once" }
        val server = release.server // also creates the release's directory
        val work = Files.createTempDirectory(release.dir, "generate-") // same file system as dir, for the atomic move
        try {
            val output = work / "generated"
            val process = ProcessBuilder(release.java, "-DbundlerMainClass=net.minecraft.data.Main", "-jar", server.toString(), "--server", "--reports", "--output", output.toString())
                .directory(work.toFile()).redirectErrorStream(true).start()
            val log = process.inputStream.bufferedReader().readText()
            check(process.waitFor(10, TimeUnit.MINUTES) && process.exitValue() == 0) { "Data generator failed for ${release.name}:\n$log" }
            check(Files.exists(output / "reports" / "blocks.json")) { "Data generator wrote no reports for ${release.name}:\n$log" }
            Files.move(output, dir, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            work.toFile().deleteRecursively()
        }
    }
}
