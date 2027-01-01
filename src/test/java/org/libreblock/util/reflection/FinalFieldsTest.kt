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

package org.libreblock.util.reflection

import org.junit.jupiter.api.Test
import org.libreblock.camera.SessionCamera
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.datafixer.rls.ResourceLocationFixer
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.collections.floats.FragmentedFloatList
import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Java 26 and newer warn when a final field is written by reflection, a later one refuses it. */
class FinalFieldsTest {

    private fun Class<*>.finals() = declaredFields.filter { Modifier.isFinal(it.modifiers) && !Modifier.isStatic(it.modifiers) }

    @Test
    fun `what is set after the constructor is not final`() {
        val late = mapOf(
            SessionCamera::class to setOf("interactions"),
            Directions::class to setOf("inverted"),
            Entity::class to setOf("defaultAABB", "physics", "interpolator", "renderInfo"),
            Block::class to setOf("states"),
            RegistryItem::class to setOf("injects"),
            ResourceLocationFixer::class to setOf("renames"),
            RenderContext::class to setOf("thread"),
            AtlasManager::class to setOf("atlas"),
            GUIMeshElement::class to setOf("data", "index", "uploaded"),
            PlaySession::class to setOf("legacyTags", "player"),
            FragmentedFloatList::class to setOf("complete", "incomplete"),
        )
        assertEquals(emptyList(), late.flatMap { (type, names) -> type.java.finals().map { it.name }.filter { it in names }.map { "${type.simpleName}.$it" } })
    }

    /** Registry items get the other items they name once all are there, and their tint once there is a window. */
    @Test
    fun `registry items have no final fields for other items`() {
        val root = File(RegistryItem::class.java.protectionDomain.codeSource.location.toURI())
        val names = if (root.isDirectory) root.walk().filter { it.extension == "class" }.map { it.relativeTo(root).path.replace(File.separatorChar, '.') }.toList()
        else java.util.zip.ZipFile(root).use { zip -> zip.entries().toList().map { it.name.replace('/', '.') }.filter { it.endsWith(".class") } }
        val items = names.map { it.removeSuffix(".class") }.filter { it.startsWith("org.libreblock.data.registries.") }
            .map { Class.forName(it, false, RegistryItem::class.java.classLoader) }.filter { RegistryItem::class.java.isAssignableFrom(it) }
        assertTrue(items.size > 100, "${items.size}")
        val finals = items.flatMap { type ->
            type.finals().filter { RegistryItem::class.java.isAssignableFrom(it.type) || (TintedBlock::class.java.isAssignableFrom(type) && it.type == TintProvider::class.java) }.map { "${type.simpleName}.${it.name}" }
        }
        assertEquals(CONSTRUCTED, finals.toSet())
    }

    private companion object {
        /** These get theirs in the constructor. */
        val CONSTRUCTED = setOf("KelpBlock.fluid", "KelpPlantBlock.fluid", "SeagrassBlock.fluid")
    }
}
