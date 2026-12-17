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

import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.blocks.TestBlocks.TestBlock
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

@Test(groups = ["rendering"])
class ModelRetryTest {
    private val file = libreblock("textures/block/retry.png")
    private val pack = MemoryAssetsManager().apply {
        push(minecraft("atlases/blocks.json"), """{"sources":[{"type":"single","resource":"libreblock:block/retry"}]}""")
        push(file, ByteArrayOutputStream().also { ImageIO.write(BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray())
        push(libreblock("blockstates/retry.json"), """{"variants":{"":{"model":"libreblock:block/retry"}}}""")
        push(libreblock("models/block/retry.json"), """{"textures":{"top":"libreblock:block/retry"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#top"}}}]}""")
    }

    private enum class End { CANCEL_BEFORE_PLACEMENT, CANCEL_AFTER_PLACEMENT, FAILURE, DISCONNECT }

    fun `retry when cancelled before texture placement`() = retry(End.CANCEL_BEFORE_PLACEMENT)
    fun `retry when cancelled after texture placement`() = retry(End.CANCEL_AFTER_PLACEMENT)
    fun `retry after a failed preparation`() = retry(End.FAILURE)
    fun `ordinary reconnect`() = retry(End.DISCONNECT)

    /**
     * ui/screens 28, rendering/textures 2 and 42, data/resource-packs 37: the next join must
     * bake with its own placed sprite, even if the previous one already had usable UVs.
     */
    private fun retry(end: End) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val context = client.context
        val rendering = client.rendering
        val textures = context.textures.static

        var releases = 0
        fun session(block: TestBlock) = createSession().also {
            it.registries.block.add(null, block)
            it.assets += object : AssetsManager by pack {
                override fun unload() {
                    releases++
                }
            }
            it.assets += AssetsLoader.createIntegrated(it.profiles.resources, it.version)
        }

        try {
            client.start(audio = false, assets = false)
            val first = TestBlock(libreblock("retry"))
            val original = session(first)
            val failure = IllegalStateException("preparation failed")
            lateinit var previous: Texture
            val error = runCatching {
                rendering.attachSession(original) {
                    // Stop at the actual texture boundary, independent of how uploads are spread over frames.
                    val texture = textures[file] ?: return@attachSession false
                    previous = texture
                    if (end == End.DISCONNECT) return@attachSession false
                    if (end == End.CANCEL_AFTER_PLACEMENT && !texture.uploaded) return@attachSession false

                    original.releaseAssets()
                    assertEquals(releases, 0, "still preparing")
                    if (end == End.FAILURE) throw failure
                    true
                }
            }.exceptionOrNull()
            if (end == End.FAILURE) {
                assertSame(error, failure)
                assertTrue(failure.suppressed.isEmpty())
            } else if (error != null) throw error

            if (end == End.CANCEL_AFTER_PLACEMENT || end == End.DISCONNECT) {
                assertSame((first.states.default.model as BakedModel).faces.flatten().single().texture, previous)
            } else {
                assertFalse(previous.uploaded)
            }
            if (end == End.DISCONNECT) {
                assertSame(context.session, original)
                original.releaseAssets()
                rendering.detachSession()
            }
            assertEquals(releases, 1)
            assertNull(context.preparing)
            assertNull(context.session)
            assertNull(context.textures.atlases)
            assertNull(textures[file])
            assertFalse(previous in textures.uploaded())

            // A fresh registry entry, but the same model path and render context.
            val next = TestBlock(first.identifier)
            val joined = session(next)
            rendering.attachSession(joined)
            assertSame(context.session, joined)
            val model = next.states.default.model
            assertTrue(model is BakedModel, "terrain was not baked after $end")
            val face = (model as BakedModel).faces.flatten().single()
            val texture = face.texture
            assertNotSame(texture, previous, "reused the previous session's texture after $end")
            assertSame(texture, textures[file])
            assertTrue(texture in textures.uploaded())
            assertSame(texture.sprite, context.textures.atlases!!.model(libreblock("block/retry"))!!)
            assertTrue(face.uv.raw.all { it.isFinite() })

            joined.releaseAssets()
            rendering.detachSession()
            assertEquals(releases, 2)
        } finally {
            if (context.session != null) rendering.detachSession()
            client.stop()
        }
    }
}
