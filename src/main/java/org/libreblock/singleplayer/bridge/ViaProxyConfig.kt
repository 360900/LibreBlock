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

package org.libreblock.singleplayer.bridge

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

data class ViaProxyConfig(
    val bindPort: Int,
    val targetPort: Int,
    val targetVersion: String,
    val connectTimeout: Int = 8000,
    val compressionThreshold: Int = 256,
    val logIps: Boolean = false,
) {
    init {
        require(bindPort in 1..65535) { "Invalid bind port: $bindPort" }
        require(targetPort in 1..65535) { "Invalid target port: $targetPort" }
        require(targetVersion.isNotBlank()) { "Target version must not be blank" }
        require(connectTimeout > 0) { "Invalid connect timeout: $connectTimeout" }
    }

    val bindAddress get() = "127.0.0.1:$bindPort"
    val targetAddress get() = "127.0.0.1:$targetPort"

    fun arguments(): List<String> = listOf(
        "cli",
        "--bind-address", bindAddress,
        "--target-address", targetAddress,
        "--target-version", targetVersion,
        "--proxy-online-mode", "false",
        "--auth-method", "NONE",
        "--connect-timeout", connectTimeout.toString(),
        "--compression-threshold", compressionThreshold.toString(),
    )

    fun command(java: Path, jar: Path): List<String> = listOf(java.toString(), "-DskipUpdateCheck", "-jar", jar.toString()) + arguments()

    fun render(): String = buildString {
        appendLine("bind-address: ${yaml(bindAddress)}")
        appendLine("target-address: ${yaml(targetAddress)}")
        appendLine("target-version: ${yaml(targetVersion)}")
        appendLine("connect-timeout: $connectTimeout")
        appendLine("compression-threshold: $compressionThreshold")
        appendLine("proxy-online-mode: false")
        appendLine("auth-method: NONE")
        appendLine("log-ips: $logIps")
    }

    fun write(directory: Path): Path {
        Files.createDirectories(directory)
        val file = directory.resolve(FILE)
        Files.writeString(file, render(), UTF_8)
        return file
    }

    companion object {
        const val FILE = "viaproxy.yml"

        private fun yaml(value: String): String = buildString {
            append('"')
            for (char in value) {
                when (char) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(char)
                }
            }
            append('"')
        }
    }
}
