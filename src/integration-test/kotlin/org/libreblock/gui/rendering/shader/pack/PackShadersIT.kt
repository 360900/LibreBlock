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

package org.libreblock.gui.rendering.shader.pack

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.shader.pack.world.PackTerrain
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class PackShadersIT {
    private class Backend : PackBackendFake() {
        val live = ArrayList<PackShaderVariant>()
        val builtin = ArrayList<PackShaderVariant>()
        var broken: String? = null
        var tries = 0
        var releases = 0
        var started = 0

        /** Whether it needs the code, as the real one */
        var checks = false
        override fun start(source: PackProgramSource) {
            started++
            if (checks) source.code
        }

        override fun compile(source: PackProgramSource): PackProgram {
            if (checks) source.code
            if (source.variant.name == broken) tries++
            if (source.variant.name == broken && !source.builtin) throw source.failure("broken")
            live += source.variant
            if (source.builtin) builtin += source.variant
            return object : PackProgram {
                override fun delete() { live -= source.variant }
            }
        }

        override fun release() { releases++ }
    }

    private val assets = MemoryAssetsManager()
    private val backend = Backend()
    private val context = GuiRenderTestUtil.create().context.apply {
        this::transparency.forceSet(ImprovedTransparency(this))
        environment = RenderEnvironment(createProfiles(), SessionAssetsManager(AssetsManagerProperties(PackProperties(104))), null)
        val renderers = RendererManager::class.java.allocate()
        RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(renderers, linkedMapOf<Any, Any>())
        this::renderer.forceSet(renderers)
        this::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply { this::world.forceSet(WorldFramebuffer::class.java.allocate().apply { polygonMode = PolygonModes.FILL }) })
        preparing = PlaySession::class.java.allocate()
    }
    private val shaders = PackShaders(context, backend)

    /** Those of a pack with [texts] over the game's */
    private fun assets(texts: Map<ResourceLocation, String>): SessionAssetsManager {
        val pack = MemoryAssetsManager().apply { for ((file, text) in texts) push(file, text) }
        val vanilla = MemoryAssetsManager().apply { push(minecraft("shaders/core/stars.fsh"), "the game's own") }
        val packs = listOf(PackSources.vanilla { AssetsManagerPackResources(vanilla) }, Pack("shaders", "shaders", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { AssetsManagerPackResources(pack, "shaders", setOf("minecraft")) })
        return SessionAssetsManager(AssetsManagerProperties(PackProperties(104))).apply { this.packs = PackStackAssetsManager(vanilla, packs).apply { load(null) }.also { this += it } }
    }

    private fun sources(): Map<PackShaderFamily, List<PackProgramSource>> {
        val file = PackShaderSource.File("#version 330 core\nvoid main() {}", true)
        val family = org.libreblock.gui.rendering.shader.pack.text.PackText.FAMILY
        return mapOf(family to family.variants.map { variant -> PackProgramSource.of(family, variant) { file } })
    }

    private fun prepared(sources: Map<PackShaderFamily, List<PackProgramSource>>, vararg errors: PackShaderException) = PackShaderSet(PackShaderFiles(Any()), sources, PackShaderOptions(false), errors.asList())

    fun `without a file of a pack nothing is compiled`() {
        assets.push(minecraft("shaders/core/text.vsh"), "#version 330 core")
        val prepared = shaders.prepare(assets, PackShaderOptions(false))
        assertTrue(prepared.sources.isEmpty())
        assertTrue(prepared.errors.isEmpty())
    }

    fun `a variant that fails at its use is the client's own one and tried again at every use`() {
        shaders.finish(prepared(sources()))
        val variant = PackText.FAMILY.variants.first { it.name == "oit_transmittance_text_world" }
        backend.broken = variant.name
        backend.builtin.clear()
        backend.tries = 0
        val own = shaders.program(variant)
        assertNotNull(own)
        assertEquals(backend.tries, 2) // the pack's and the client's own one
        repeat(2) { assertSame(shaders.program(variant), own) }
        assertEquals(backend.tries, 4)
        assertEquals(backend.builtin.map { it.name }, listOf(variant.name))
        assertNotNull(context.packText)
        assertEquals(backend.live.size, 5) // the ones of the other stages were not used

        backend.broken = null
        val pack = shaders.program(variant)
        assertNotSame(pack, own)
        assertSame(shaders.program(variant), pack)
        shaders.finish(prepared(emptyMap()))
        assertTrue(backend.live.isEmpty())
    }

    /** A shader that is only broken with improved transparency, which is switched on while the client is in a world and used by the join after that */
    fun `a join after improved transparency was switched on draws with the client's own shader where the pack's is broken`() {
        val own = PackShaders.builtin(PackText.FAMILY.fragment)!!.text!!
        val broken = own.lines().let { lines -> val first = lines.indexOfLast { it.startsWith("#version") || it.startsWith("#extension") } + 1; (lines.take(first) + listOf("#ifdef OIT", "broken", "#endif") + lines.drop(first)).joinToString("\n") }
        val pack = assets(mapOf(PackText.FAMILY.fragment to broken))
        context.environment = RenderEnvironment(context.environment.profiles, pack, null)
        val hud = context.environment.profiles.gui.hud
        val before = hud.oit
        try {
            backend.checks = true
            backend.builtin.clear()
            hud.oit = false
            shaders.finish(shaders.prepare(pack))
            assertNotNull(context.packText)
            hud.oit = true
            shaders.leave()
            val starts = shaders.starts()
            assertTrue(starts.size > 3)
            backend.started = 0
            for (start in starts) start()
            assertEquals(backend.started, starts.size)
            for (step in shaders.steps()) step()
            val staged = PackText.FAMILY.variants.filter { it.stage != 0 }
            for (variant in staged) assertNotNull(shaders.program(variant), variant.name)
            assertEquals(staged.filter { it !in backend.builtin }, emptyList<PackShaderVariant>())
            assertTrue(PackText.WORLD.none { it.solid in backend.builtin }) // these work
            shaders.leave()
            for (step in shaders.starts() + shaders.steps()) step() // and the next one
        } finally {
            hud.oit = before
            backend.checks = false
            shaders.finish(prepared(emptyMap()))
        }
        assertTrue(backend.live.isEmpty())
    }

    fun `every pipeline that fails is named`() {
        backend.broken = "text_world"
        val message = expectThrows(PackShaderException::class.java) { shaders.finish(prepared(sources())) }.message!!
        assertEquals(message.lines(), listOf("Failed to load required shader programs:", " - minecraft:pipeline/text_world", " - minecraft:pipeline/text_world"))
        backend.broken = null
    }

    fun `the variants of the pass are only compiled with it, and an error keeps what was used`() {
        shaders.finish(prepared(emptyMap()))
        val fonts = context.fontRevision
        shaders.finish(prepared(sources()))
        val text = context.packText
        assertNotNull(text)
        assertEquals(backend.live.map { it.stage }, listOf(0, 0, 0, 0))
        assertEquals(context.fontRevision, fonts + 1)

        shaders.finish(prepared(sources()))
        assertEquals(backend.live.size, 4)
        assertEquals(context.fontRevision, fonts + 1)

        val program = shaders.program(PackText.INTERFACE)
        backend.broken = "text_world"
        val error = expectThrows(PackShaderException::class.java) { shaders.finish(prepared(sources())) }
        assertTrue("text_world" in error.message!!)
        assertEquals(backend.live.size, 4) // what was new is deleted
        assertThrows(PackShaderException::class.java) { shaders.finish(prepared(emptyMap(), PackShaderException("missing", "minecraft:pipeline/text_world", missing = true))) }
        assertSame(context.packText, text)
        assertSame(shaders.program(PackText.INTERFACE), program)

        // the pack is removed
        backend.broken = null
        backend.releases = 0
        shaders.finish(prepared(emptyMap()))
        assertNull(context.packText)
        assertEquals(context.fontRevision, fonts + 2)
        assertTrue(backend.live.isEmpty())
        assertEquals(backend.releases, 1)
    }

    fun `a family that no pack changes is not resolved`() {
        val read = ArrayList<String>()
        val set = PackShaderSet.read(PackShaderFiles(Any()), PackShaderFamilies.ALL, PackShaderOptions(true), emptyMap()) { read += it.path; PackShaders.builtin(it) }
        assertTrue(set.sources.isEmpty())
        assertEquals(read.size, read.distinct().size)
    }

    fun `a reload that fails first gives back what it made`() {
        shaders.finish(prepared(emptyMap()))
        backend.releases = 0
        backend.broken = "text_world"
        expectThrows(PackShaderException::class.java) { shaders.finish(prepared(sources())) }
        backend.broken = null
        assertTrue(backend.live.isEmpty())
        assertEquals(backend.releases, 1)
    }

    fun `without a world only the shaders of menus stay and a join makes the others again`() {
        shaders.finish(prepared(sources()))
        val reloaded = backend.live.map { it.name }.toSet()
        shaders.program(PackText.INTERFACE)
        shaders.leave()
        assertTrue(backend.live.isNotEmpty())
        assertTrue(PackText.MENU.containsAll(backend.live))
        assertFalse("text_world" in backend.live.map { it.name })
        assertNotNull(context.packText)
        for (step in shaders.steps()) step()
        assertEquals(backend.live.map { it.name }.toSet(), reloaded)
        val session = context.preparing
        context.preparing = null
        shaders.finish(prepared(sources())) // the menu has assets of its own
        assertTrue(PackText.MENU.containsAll(backend.live), "${backend.live}")
        backend.broken = "text_world"
        assertThrows(PackShaderException::class.java) { shaders.finish(prepared(sources())) } // still checked
        backend.broken = null
        context.preparing = session
        for (step in shaders.steps()) step()
        assertTrue(shaders.steps().isEmpty())
        shaders.finish(prepared(emptyMap()))
        assertTrue(backend.live.isEmpty())
    }

    fun `the wireframe view has the terrain of the client's own shaders`() {
        val pack = assets(mapOf(PackShaderFamilies.TERRAIN.fragment to PackShaders.builtin(PackShaderFamilies.TERRAIN.fragment)!!.text!!))
        context.environment = RenderEnvironment(context.environment.profiles, pack, null)
        shaders.finish(shaders.prepare(pack, PackShaderOptions(false)))
        val world = context.framebuffer.world
        assertNotNull(context.packTerrain)
        repeat(2) {
            world.toggleWireframe()
            shaders.frame()
            assertNull(context.packTerrain)
            shaders.finish(shaders.prepare(pack, PackShaderOptions(false))) // a reload in it
            assertNull(context.packTerrain)
            world.toggleWireframe()
            shaders.frame()
            assertNotNull(context.packTerrain)
        }
        assertTrue(backend.live.none { "wireframe" in it.name })

        // terrain that could not be drawn stays with the client's own until the next reload
        shaders.dropTerrain(context.packTerrain!!)
        repeat(2) {
            world.toggleWireframe()
            shaders.frame()
            assertNull(context.packTerrain)
        }
        shaders.finish(shaders.prepare(pack, PackShaderOptions(false)))
        assertNotNull(context.packTerrain)
        shaders.finish(prepared(emptyMap()))
        assertNull(context.packTerrain)
    }

    /** Improved transparency always reads the clouds in the fog, but the first draw picks its variant by the option for the fog */
    fun `terrain in a reload with improved transparency and without improved fog`() {
        val options = PackShaderOptions(true, improvedFog = false)
        val pack = assets(mapOf(PackShaderFamilies.TERRAIN.fragment to PackShaders.builtin(PackShaderFamilies.TERRAIN.fragment)!!.text!!))
        val set = shaders.prepare(pack, options)
        assertTrue(set.errors.isEmpty())
        val required = set.sources.getValue(PackShaderFamilies.TERRAIN).map { it.variant }.filter { it.required(options) }.map { it.name }
        assertTrue("terrain_solid_with_clouds" in required, "$required")
        assertFalse("terrain_solid" in required)
        shaders.finish(set)
        assertFalse("terrain_solid" in backend.live.map { it.name })
        val drawn = PackTerrain.variant(ChunkMeshTypes.OPAQUE, mask = false, sky = false, clouds = false, stage = 0)!!
        assertEquals(drawn.name, "terrain_solid")
        assertNotNull(shaders.program(drawn))
        assertTrue(drawn in backend.live)
        shaders.finish(prepared(emptyMap()))
    }
}

private val PackProgramSource.builtin get() = !pack
