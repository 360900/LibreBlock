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

package org.libreblock.gui.rendering

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PlayCodeTest {

    /** A worker loads it, where nothing of a world or of a window can be used */
    @Test
    fun `the code of a world loads without a world`() {
        val errors = ArrayList<Throwable>()
        PlayCode.load { errors += it }
        assertEquals(emptyList(), errors)
        assertEquals(PlayCode.classes.size, PlayCode.classes.toSet().size)
    }

    private class Missing
    private class Broken {
        @Suppress("unused")
        fun use(missing: Missing) = missing
    }

    /** Loads the classes of this test itself, all but [Missing] */
    private class Incomplete : ClassLoader(PlayCodeTest::class.java.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name == Missing::class.java.name) throw ClassNotFoundException(name)
            if (name != Broken::class.java.name) return super.loadClass(name, resolve)
            findLoadedClass(name)?.let { return it }
            val code = parent.getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
            return defineClass(name, code, 0, code.size)
        }
    }

    @Test
    fun `a class that does not load is reported and keeps none of the others`() {
        val errors = ArrayList<Throwable>()
        val broken = Incomplete().loadClass(Broken::class.java.name)
        PlayCode.load(listOf(broken) + PlayCode.classes) { errors += it }
        assertIs<NoClassDefFoundError>(errors.single())
    }
}
