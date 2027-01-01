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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft

class IntegratedLanguageTest {

    @Test
    fun `english text resolves without a session`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        IntegratedLanguage.load("en_us")

        assertEquals("Accounts", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("main.account.title")).message)
        assertEquals("Downloading server.jar", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("singleplayer.progress.downloading"), "server.jar").message)
    }

    @Test
    fun `Spanish account screens include all labels and format the sign-in prompts without fallback`() {
        val assets = IntegratedAssets.DEFAULT
        if (!assets.loaded) assets.load()
        val spanish = checkNotNull(LanguageUtil.loadLanguage("es_es", assets, json = false, path = libreblock("language/")))
        val english = assets[libreblock("language/en_us.lang")].bufferedReader().use { LanguageUtil.loadLanguage(it) }
        val labels = english.keys.filter { it.startsWith("main.account.") }
        assertTrue(labels.size > 30, "${labels.size}")
        for (key in labels + listOf("menu.no_account", "disconnect.unexpected")) {
            assertFalse(spanish.template(libreblock(key)).isNullOrBlank(), key)
        }
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        val game = checkNotNull(LanguageUtil.loadLanguage("es_es", IntegratedAssets.DEFAULTS, json = true, path = minecraft("lang/")))
        assertEquals(listOf("Hecho", "Cancelar", "Quitar"), listOf("gui.done", "gui.cancel", "gui.remove").map { game.template(minecraft(it)) })
        assertEquals("Perfil supermolón", spanish.template(libreblock("general.dialog.profile.create.name.placeholder")))

        assertEquals("Cuentas", spanish.template(libreblock("main.account.title")))
        assertEquals("Añadir cuenta en línea", spanish.template(libreblock("main.account.button.add_microsoft")))
        val uri = "https://example.invalid"
        assertTrue(uri in spanish.forceTranslate(libreblock("main.account.add.microsoft.header"), uri).message)
        assertEquals("No se pudo iniciar sesión: Prueba", spanish.forceTranslate(libreblock("main.account.add.microsoft.status.error"), "Prueba").message)
    }
}
