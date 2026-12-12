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

import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/** Output of the release's own data generator, run once on this machine. The client reads only its built-in data pack, for the known packs (`KnownPackRepository`); the parity tests compare with its reports. */
class VanillaData(val release: VanillaRelease) {
    val dir: Path = release.dir / "generated"

    init {
        if (!Files.isDirectory(dir)) generate() // moved in atomically, so present means complete
    }

    /** A file of the built-in data pack, e.g. `minecraft/dimension_type/overworld.json`. */
    fun data(path: String): Path = dir / "data" / path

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
