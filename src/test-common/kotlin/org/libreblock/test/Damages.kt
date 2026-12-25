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

package org.libreblock.test

import java.nio.file.Files
import java.nio.file.Path
import java.util.Random

/** What a power cut, another program or a mistake leaves in place of a file; the same [seed] gives the same damages. */
class Damages(seed: Long) {
    private val random = Random(seed)

    /** One damage under its [name]. [total]: nothing of the content can be read any more. */
    class Damage(val name: String, val total: Boolean, val apply: (Path) -> Unit)

    private fun content(name: String, total: Boolean = false, change: (ByteArray) -> ByteArray) = Damage(name, total) { Files.write(it, change(Files.readAllBytes(it))) }

    private fun bytes(count: Int) = ByteArray(count).also(random::nextBytes)

    /** Every kind once and [rounds] random cuts, flips and insertions. */
    fun all(rounds: Int): List<Damage> = buildList {
        add(content("empty") { ByteArray(0) })
        add(content("zeros", total = true) { ByteArray(maxOf(it.size, 32)) })
        add(content("random", total = true) { bytes(maxOf(it.size, 64)).also { bytes -> bytes[0] = -1 } })
        add(content("brackets") { "[".repeat(100_000).toByteArray() })
        add(content("compounds") { byteArrayOf(10, 0, 0) + ByteArray(300_000) { index -> if (index % 3 == 0) 10 else 0 } })
        add(content("other type") { "[1, {\"a\": null}]".toByteArray() })
        add(content("no text", total = true) { byteArrayOf(-1, -2) + it })
        add(Damage("folder", false) { Files.delete(it); Files.createDirectories(it.resolve("inner")) })
        if (LINKS) {
            add(Damage("dangling link", false) { Files.delete(it); Files.createSymbolicLink(it, it.resolveSibling("gone")) })
            add(Damage("link to itself", false) { Files.delete(it); Files.createSymbolicLink(it, it.fileName) })
        }
        repeat(rounds) {
            add(content("cut $it") { bytes -> bytes.copyOf(random.nextInt(bytes.size)) })
            add(content("zero tail $it") { bytes -> bytes.copyOf(random.nextInt(bytes.size)).copyOf(bytes.size) })
            add(content("flip $it") { bytes -> bytes.also { repeat(1 + random.nextInt(4)) { bytes[random.nextInt(bytes.size)] = random.nextInt().toByte() } } })
            add(content("insertion $it") { bytes -> random.nextInt(bytes.size).let { at -> bytes.copyOf(at) + bytes(8) + bytes.copyOfRange(at, bytes.size) } })
        }
    }

    companion object {
        /** Windows lets only some users create links. */
        val LINKS by lazy {
            val folder = Files.createTempDirectory("links")
            try {
                Files.createSymbolicLink(folder.resolve("link"), folder.resolve("gone"))
                true
            } catch (_: Exception) {
                false
            } finally {
                folder.toFile().deleteRecursively()
            }
        }
    }
}
