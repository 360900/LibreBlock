/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.identified

import org.libreblock.config.StaticConfiguration
import org.libreblock.util.KUtil.toResourceLocation

object ResourceLocationUtil {

    fun validateNamespace(namespace: String) {
        if (!StaticConfiguration.VALIDATE_RESOURCE_LOCATION) {
            return
        }
        if (namespace.isEmpty()) {
            throw IllegalArgumentException("Namespace is blank!")
        }
        val stream = namespace.codePoints().iterator()
        while (stream.hasNext()) {
            val code = stream.nextInt()
            if (
                code in 'a'.code..'z'.code ||
                code in '0'.code..'9'.code ||
                code == '_'.code ||
                code == '-'.code ||
                code == '.'.code
            ) {
                continue
            }

            throw IllegalArgumentException("Namespace is illegal: $namespace")
        }
    }


    fun validatePath(path: String) {
        for (char in path) {
            if (char in 'a'..'z' || char in '0'..'9' || char == '_' || char == '-' || char == '.' || char == '/') continue
            throw IllegalArgumentException("Path is illegal: $path")
        }
    }

    fun ResourceLocation.validate(): ResourceLocation {
        validatePath(path)
        return this
    }

    /** Parses a namespaced identifier strictly, defaulting the namespace to minecraft when there is no colon or it leads */
    fun identifier(string: String): ResourceLocation {
        val colon = string.indexOf(':')
        val namespace = if (colon <= 0) Namespaces.DEFAULT else string.substring(0, colon)
        val path = if (colon < 0) string else string.substring(colon + 1)
        require(namespace != ".." && namespace.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' || it == '-' }) { "Invalid identifier namespace: $string" }
        require(path.isNotEmpty()) { "Invalid identifier path: $string" }
        require(path.all { it in 'a'..'z' || it in '0'..'9' || it == '/' || it == '.' || it == '_' || it == '-' }) { "Invalid identifier path: $string" }
        return ResourceLocation(namespace, path)
    }
    fun ResourceLocation.extend(prefix: String? = null, suffix: String? = null): ResourceLocation {
        if (prefix == null && suffix == null) return this
        var path = ""

        if (prefix != null && !this.path.startsWith(prefix)) {
            path += prefix
        }
        path += this.path

        if (suffix != null && !path.endsWith(suffix)) {
            path += suffix
        }

        return "$namespace:$path".toResourceLocation()
    }
}
