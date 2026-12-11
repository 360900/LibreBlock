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

package org.libreblock.gui.rendering.gui.gui.screen.title.mods

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.pack.Pack
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen.Section
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.modding.loader.ModLoader
import org.libreblock.modding.loader.mod.LibreBlockMod
import org.libreblock.modding.loader.mod.manifest.ModManifest
import org.libreblock.modding.loader.mod.source.DirectorySource
import org.libreblock.modding.loader.phase.DefaultModPhases
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files

@Test(groups = ["gui"])
class ModsPacksScreenTest {

    private fun createRenderer(): GUIRenderer {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val renderer = GuiRenderTestUtil.create()
        val assets = AssetsLoader.createIntegrated(profiles.resources, Versions.AUTOMATIC).also { it.load() }
        renderer.context.environment = RenderEnvironment(profiles, assets, null)
        renderer.atlas.load()
        return renderer
    }

    fun `mods tab lists installed mods and renders`() {
        val renderer = createRenderer()
        val folder = Files.createTempDirectory("libreblock-mods-ui").toFile()
        val mod = LibreBlockMod(DirectorySource(folder), DefaultModPhases.POST, SimpleLatch(0))
        mod.manifest = ModManifest("Dummy", description = "A test mod", authors = listOf("Tester"), version = "1.2.3", main = "test.Main")
        ModLoader.mods += mod

        try {
            val screen = ModsPacksScreen(renderer, Section.MODS)
            screen.onOpen()

            assertEquals(screen.mods.map { it.manifest?.name }, listOf("Dummy"))
            assertTrue(screen.modEntries.first().selected)
            assertTrue(screen.modInfo.chatComponent.message.contains("Dummy"))
            assertTrue(screen.modInfo.chatComponent.message.contains("A test mod"))

            screen.modEntries.first().onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
            assertTrue(screen.modEntries.first().selected)

            render(screen)
        } finally {
            ModLoader.mods -= mod
            folder.deleteRecursively()
        }
    }

    fun `packs tab lists available and selected packs and renders`() {
        val renderer = createRenderer()
        val previous = PackService.folder
        val folder = Files.createTempDirectory("libreblock-packs-ui")
        PackService.folder = folder

        try {
            Files.createDirectories(folder.resolve("Test"))
            Files.writeString(folder.resolve("Test/pack.mcmeta"), """{"pack": {"description": "Test pack", "pack_format": 46}}""")
            PackService.refresh()
            val screen = ModsPacksScreen(renderer, Section.PACKS)
            screen.onOpen()
            assertEquals(screen.available.map { (it.value as Pack).id }, listOf("file/Test"))
            assertEquals((screen.selected.last().value as Pack).id, "vanilla")
            screen.available.first().onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
            assertTrue(screen.available.first().selected)
            assertTrue(screen.packInfo.chatComponent.message.isNotEmpty())
            render(screen)
            render(PackConfirmScreen(renderer, "title", "message") {})
        } finally {
            PackService.folder = previous
            PackService.refresh()
            folder.toFile().deleteRecursively()
        }
    }

    private fun render(screen: Menu) {
        val consumer = DummyComponentConsumer()
        screen.render(Vec2f.EMPTY, consumer, null)
        assertFalse(consumer.quads.isEmpty())
    }
}
