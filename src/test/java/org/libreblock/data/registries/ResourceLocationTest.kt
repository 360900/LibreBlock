/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries

import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertNotEquals

class ResourceLocationTest {

    @Test
    fun equals() {
        assertEquals(ResourceLocation("name", "path"), ResourceLocation("name", "path"))
    }

    @Test
    fun notEqualsNamespace() {
        assertNotEquals(ResourceLocation("name1", "path"), ResourceLocation("name", "path"))
    }

    @Test
    fun notEqualsPath() {
        assertNotEquals(ResourceLocation("name", "path1"), ResourceLocation("name", "path"))
    }

    @Test
    fun notEqualsBoth() {
        assertNotEquals(ResourceLocation("name1", "path1"), ResourceLocation("name", "path"))
    }

    @Test
    fun equalsHashCode() {
        assertEquals(ResourceLocation("name", "path").hashCode(), ResourceLocation("name", "path").hashCode())
    }

    @Test
    fun notEqualsHashCodeNamespace() {
        assertNotEquals(ResourceLocation("name1", "path").hashCode(), ResourceLocation("name", "path").hashCode())
    }

    @Test
    fun notEqualsHashCodePath() {
        assertNotEquals(ResourceLocation("name", "path1").hashCode(), ResourceLocation("name", "path").hashCode())
    }

    @Test
    fun notEqualsHashCodeBoth() {
        assertNotEquals(ResourceLocation("name1", "path1").hashCode(), ResourceLocation("name", "path").hashCode())
    }

    @Test
    fun invalidNamespace() {
        assertThrows<IllegalArgumentException> { ResourceLocation("in valid", "path") }
    }

    @Test
    fun integratedNamespaces() {
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace(Namespaces.MINECRAFT) }
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace(Namespaces.LIBREBLOCK) }
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace(Namespaces.DEFAULT) }
    }

    /**
     * @see [org.libreblock.data.registries.identified.ResourceLocation]
     */
    @Test
    fun testAllowedNamespaces() {
        // Should Pass
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace("minecraft") }
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace("min1234567890craft") }
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace("mine-craft") }
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace("mine_craft") }
        assertDoesNotThrow { ResourceLocationUtil.validateNamespace("mine.craft") }

        // Should Fail
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.validateNamespace("MineCraft") }
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.validateNamespace("mine craft") }
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.validateNamespace("minecraft!") }
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.validateNamespace("^minecraft") }
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.validateNamespace("mine/craft") }
    }

    /** The shared wire identifier grammar has no minimum path length: cookie keys, jigsaw names and command arguments all accept an empty path. */
    @Test
    fun identifierEmptyPath() {
        assertEquals(ResourceLocation("minecraft", ""), ResourceLocationUtil.identifier(""))
        assertEquals(ResourceLocation("minecraft", ""), ResourceLocationUtil.identifier(":"))
        assertEquals(ResourceLocation("minecraft", ""), ResourceLocationUtil.identifier("minecraft:"))
        assertEquals(ResourceLocation("foo", ""), ResourceLocationUtil.identifier("foo:"))
        assertEquals(ResourceLocation("minecraft", "foo"), ResourceLocationUtil.identifier(":foo"))
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.identifier("..:") }
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.identifier("a:b:") }
        assertThrows<IllegalArgumentException> { ResourceLocationUtil.identifier("A:") }
    }

    @Test
    fun `only the first colon separates the namespace`() {
        assertEquals("a" to "b:c", ResourceLocation.of("a:b:c").let { it.namespace to it.path })
        assertEquals(Namespaces.DEFAULT to "stone", ResourceLocation.of("stone").let { it.namespace to it.path })
        assertThrows<IllegalArgumentException> { ResourceLocation.of(":stone") }
        assertEquals("a" to "", ResourceLocation.of("a:").let { it.namespace to it.path })
    }
}
