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

package org.libreblock.modding.loader.mod

import org.libreblock.assets.util.FileAssetsUtil.normalizePath
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/** The classes of one mod: its own first, then the client's, then those the mods in [dependencies] brought themselves. */
class ModClassLoader(parent: ClassLoader = ModClassLoader::class.java.classLoader) : ClassLoader(parent) {
    private val files: MutableMap<String, ByteArray> = ConcurrentHashMap()

    @Volatile
    var dependencies: List<ModClassLoader> = emptyList()

    fun add(name: String, data: ByteArray) {
        files[name.normalizePath().replace(" ", "").replace(":", "")] = data // class loaders just work with /
    }

    fun clear() {
        files.clear()
        dependencies = emptyList()
    }

    private fun file(name: String) = name.replace('.', '/') + ".class"

    /** Only what this mod brought, so mods that need each other never ask in a circle. */
    private fun own(name: String): Class<*>? {
        if (file(name) !in files) return null
        synchronized(getClassLoadingLock(name)) {
            findLoadedClass(name)?.let { return it }
            val data = files[file(name)] ?: return null
            return defineClass(name, data, 0, data.size)
        }
    }

    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        val type = own(name) ?: try {
            parent.loadClass(name)
        } catch (error: ClassNotFoundException) {
            dependencies.firstNotNullOfOrNull { it.own(name) } ?: throw error
        }
        if (resolve) resolveClass(type)
        return type
    }

    override fun getResourceAsStream(name: String): InputStream? = files[name]?.let(::ByteArrayInputStream) ?: super.getResourceAsStream(name)

    private companion object {
        init {
            // no lock on the whole loader: two mods that need each other would wait for one another
            registerAsParallelCapable()
        }
    }
}
