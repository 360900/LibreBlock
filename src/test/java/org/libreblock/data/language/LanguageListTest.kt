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

package org.libreblock.data.language

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.data.language.lang.LanguageInfo
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

class LanguageListTest {

    private class Meta(private val json: String?) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation) = json?.takeIf { path == LanguageUtil.PACK_META }?.let { ByteArrayInputStream(it.toByteArray()) }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation) = if (getOrNull(path) != null) this else null
    }

    private fun meta(vararg languages: Pair<String, String>) = Meta(languages.joinToString(",", """{"language":{""", "}}") { (code, name) -> """"$code":{"name":"$name","region":"R"}""" })

    private fun info(name: String) = LanguageInfo(name, "R")

    private fun list(vararg packs: Meta) = PriorityAssetsManager().apply { packs.forEach { this += it } }.languages()

    @Test
    fun `merges every pack and the lower one keeps a language`() {
        assertEquals(mapOf("de_de" to info("Deutsch"), "en_us" to info("English"), "fr_fr" to info("Francais")), list(meta("de_de" to "Pack"), meta("de_de" to "Deutsch", "en_us" to "English"), meta("fr_fr" to "Francais")))
    }

    @Test
    fun `skips packs without a valid list`() {
        assertEquals(mapOf("en_us" to info("English")), list(Meta("""{"pack":{}}"""), Meta("{"), meta("en_us" to "English")))
    }

    @Test
    fun `falls back without any list`() {
        assertEquals(mapOf(LanguageUtil.FALLBACK_LANGUAGE to LanguageUtil.ENGLISH), list(Meta(null)))
    }

    @Test
    fun `bundled pack meta matches bundled language files`() {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        val listed = IntegratedAssets.DEFAULTS.languages()
        assertTrue(LanguageUtil.FALLBACK_LANGUAGE in listed)
        assertTrue(listed.size > 1, "expected bundled translations beyond en_us")

        val dir = IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")
        assertNotNull(dir)
        val files = Files.list(Path.of(dir!!.toURI())).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.extension == "json" }
                .map { it.nameWithoutExtension }
                .toList()
                .toSet()
        }
        assertEquals(files, listed.keys)
        for ((code, info) in listed) {
            assertFalse(info.name.isBlank() || info.region.isBlank(), "invalid display name for $code: $info")
            val stream = IntegratedAssets.DEFAULTS.getOrNull(ResourceLocation(Namespaces.MINECRAFT, "lang/$code.json"))
            assertNotNull(stream, "missing bundled language file for $code")
            stream!!.close()
        }
    }
}
