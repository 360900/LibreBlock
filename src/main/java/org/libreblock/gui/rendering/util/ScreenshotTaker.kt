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

package org.libreblock.gui.rendering.util

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.config.KeptFiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.system.base.RenderSystem.Readback
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerState
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.terminal.RunConfiguration
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.ArrayDeque
import java.util.Locale
import javax.imageio.ImageIO
import org.lwjgl.stb.STBImageResize
import org.lwjgl.system.MemoryUtil


class ScreenshotTaker(
    private val context: RenderContext,
) {

    private class Pending(val readback: Readback, val finish: (TextureBuffer) -> Unit, val fail: (Throwable) -> Unit)
    private val pending = ArrayDeque<Pending>()
    private var thumbnailSession: PlaySession? = null
    private var thumbnailDone = false
    private var lastThumbnailAttempt = 0L
    private var thumbnail: File? = null

    private fun postSystemMessage(factory: (Translator) -> ChatComponent) {
        context.queue += {
            val session = context.session
            if (session != null) session.util.sendSystem(factory(session.languageView))
            else context.narrator.say(NarratorChannels.SYSTEM_QUEUED, factory(ScreenText.loadedLanguage() ?: IntegratedLanguage.LANGUAGE).plain)
        }
    }

    /** Completes ready GPU-fenced tasks in FIFO order, stopping at the first unfinished fence. */
    fun poll() {
        while (pending.isNotEmpty()) {
            val task = pending.first()
            val ready = try {
                task.readback.ready
            } catch (exception: Exception) {
                pending.removeFirst()
                runCatching { task.readback.cancel() }
                task.fail(exception)
                continue
            }
            if (!ready) return
            pending.removeFirst()
            try {
                task.finish(task.readback.take())
            } catch (exception: Exception) {
                runCatching { task.readback.cancel() }
                task.fail(exception)
            }
        }
    }

    /** Cancels every pending capture and frees its readback resources without saving or posting a message. */
    fun cancel() {
        while (pending.isNotEmpty()) {
            val task = pending.removeFirst()
            runCatching { task.readback.cancel() }.onFailure { it.printStackTrace() }
        }
    }

    fun takeScreenshot(downscale: Int = 1) {
        try {
            val source = context.framebuffer.main
            val size = source.size
            require(downscale >= 1) { "Downscale factor must be >= 1: $downscale" }
            require(size.x > 0 && size.y > 0) { "Screenshot dimensions must be positive: ${size.x}x${size.y}" }
            require(size.x % downscale == 0 && size.y % downscale == 0) { "Dimensions ${size.x}x${size.y} are not divisible by downscale factor $downscale" }
            val readback = context.system.readColorAsync(source)
            pending += Pending(readback, { completeScreenshot(it, downscale) }, ::fail)
        } catch (exception: Exception) {
            fail(exception)
        }
    }

    private fun completeScreenshot(buffer: TextureBuffer, downscale: Int) {
        try {
            val directory = RunConfiguration.home / SCREENSHOT_DIR
            directory.toFile().mkdir()
            val file = nextFile(directory, LocalDateTime.now())
            val image = convert(buffer, downscale)
            DefaultIOPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.HIGHER) {
                try {
                    encodePng(file, image)
                    postSystemMessage { successMessage(it, file) }
                } catch (exception: Exception) {
                    if (file.length() == 0L) file.delete()
                    fail(exception)
                }
            }
        } catch (exception: Exception) {
            fail(exception)
        }
    }

    /** Decides before the frame is drawn whether it captures the world thumbnail. */
    fun tickThumbnail(nowMs: Long) {
        thumbnail = null
        val session = context.session ?: run { thumbnailSession = null; return }
        if (session !== thumbnailSession) {
            thumbnailSession = session
            thumbnailDone = false
            lastThumbnailAttempt = nowMs - THUMBNAIL_INTERVAL
        }
        if (!thumbnailDue(thumbnailDone, lastThumbnailAttempt, nowMs)) return
        val manager = SingleplayerSessions.manager(session) ?: return
        lastThumbnailAttempt = nowMs
        val directory = manager.directory ?: return
        if (manager.state != SingleplayerState.RUNNING) return
        val file = directory.resolve(ServerConfig.WORLD).resolve(ICON_FILE).toFile()
        if (file.isFile) {
            thumbnailDone = true
            return
        }
        val chunks = context.renderer[ChunkRenderer] ?: return
        if (chunks.meshes.sections <= THUMBNAIL_MIN_SECTIONS) return
        if (chunks.sections.queue.size > 0 || chunks.sections.activeWorkers > 0 || chunks.loadingQueue.size > 0) return
        thumbnail = file
    }

    /** Reads the bound world target of [size] pixels into the thumbnail decided for this frame: with the hand and the overlays of the world pass, before glow outlines, post effects and the HUD. */
    fun captureThumbnail(size: Vec2i) {
        val file = thumbnail ?: return
        thumbnail = null
        try {
            require(size.x > 0 && size.y > 0)
            val readback = context.system.readPixelsAsync(Vec2i.EMPTY, size)
            pending += Pending(readback, { buffer ->
                try {
                    val image = convert(buffer)
                    DefaultIOPool += ThreadPoolRunnable(forcePool = true) {
                        try {
                            encodePng(file, createThumbnail(image))
                        } catch (exception: Exception) {
                            exception.printStackTrace()
                        }
                    }
                } catch (exception: Exception) {
                    exception.printStackTrace()
                }
            }, { it.printStackTrace() })
        } catch (exception: Exception) {
            exception.printStackTrace()
        }
    }

    private fun fail(exception: Throwable) {
        exception.printStackTrace()
        val message = exception.message ?: exception.toString()
        postSystemMessage { failureMessage(it, message) }
    }

    companion object {
        const val SCREENSHOT_DIR = "screenshots"
        const val THUMBNAIL_SIZE = 64
        const val THUMBNAIL_INTERVAL = 1000L
        const val THUMBNAIL_MIN_SECTIONS = 10
        const val ICON_FILE = "icon.png"
        val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss", Locale.ROOT)

        fun thumbnailDue(done: Boolean, lastAttemptMs: Long, nowMs: Long) = !done && nowMs - lastAttemptMs >= THUMBNAIL_INTERVAL

        /** Creates the file at once: the image is written later, when the next screenshot may already look for its name. */
        fun nextFile(directory: Path, time: LocalDateTime): File {
            val timestamp = DATE_FORMATTER.format(time)
            return KeptFiles.create { directory / if (it == 1) "$timestamp.png" else "${timestamp}_$it.png" }.toFile()
        }

        fun clampedEncodedHeight(width: Int, height: Int): Int {
            if (width <= 0 || height <= 0) return 0
            val bytes = width.toLong() * height.toLong() * 4L
            return if (bytes > Int.MAX_VALUE) (Int.MAX_VALUE / width / 4) else height
        }

        fun convert(buffer: TextureBuffer, downscale: Int = 1): BufferedImage {
            val width = buffer.size.x
            val height = buffer.size.y
            require(downscale >= 1) { "Downscale factor must be >= 1: $downscale" }
            require(width > 0 && height > 0) { "Screenshot dimensions must be positive: ${width}x$height" }
            require(width % downscale == 0 && height % downscale == 0) {
                "Dimensions ${width}x$height are not divisible by downscale factor $downscale"
            }

            val outWidth = width / downscale
            val outHeight = clampedEncodedHeight(outWidth, height / downscale)
            val image = BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_ARGB)

            if (downscale == 1) {
                for (y in 0 until outHeight) {
                    val destY = outHeight - 1 - y
                    for (x in 0 until outWidth) {
                        val rgba = buffer.getRGBA(x, y)
                        image.setRGB(x, destY, (0xFF shl 24) or rgba.rgb)
                    }
                }
                return image
            }

            val area = downscale * downscale
            for (by in 0 until outHeight) {
                val destY = outHeight - 1 - by
                val startY = by * downscale
                for (bx in 0 until outWidth) {
                    val startX = bx * downscale
                    var sumR = 0
                    var sumG = 0
                    var sumB = 0
                    for (dy in 0 until downscale) {
                        for (dx in 0 until downscale) {
                            val rgba = buffer.getRGBA(startX + dx, startY + dy)
                            sumR += rgba.red
                            sumG += rgba.green
                            sumB += rgba.blue
                        }
                    }
                    val r = sumR / area
                    val g = sumG / area
                    val b = sumB / area
                    image.setRGB(bx, destY, (0xFF shl 24) or (r shl 16) or (g shl 8) or b)
                }
            }
            return image
        }

        fun encodePng(file: File, image: BufferedImage) {
            file.parentFile?.mkdir()
            val bytes = ByteArrayOutputStream()
            if (!ImageIO.write(image, "png", bytes)) {
                throw IllegalStateException("No PNG writer available")
            }
            KeptFiles.replace(file.toPath(), bytes.toByteArray())
        }

        fun createThumbnail(source: BufferedImage): BufferedImage {
            val side = minOf(source.width, source.height)
            val cropX = if (source.width > source.height) (source.width - source.height) / 2 else 0
            val cropY = if (source.height > source.width) (source.height - source.width) / 2 else 0
            val input = MemoryUtil.memAlloc(side * side * 4)
            val output = MemoryUtil.memAlloc(THUMBNAIL_SIZE * THUMBNAIL_SIZE * 4)
            try {
                for (y in 0 until side) for (x in 0 until side) {
                    val argb = source.getRGB(cropX + x, cropY + y)
                    input.put((argb shr 16).toByte()).put((argb shr 8).toByte()).put(argb.toByte()).put((argb ushr 24).toByte())
                }
                input.flip()
                checkNotNull(STBImageResize.stbir_resize_uint8_linear(input, side, side, 0, output, THUMBNAIL_SIZE, THUMBNAIL_SIZE, 0, STBImageResize.STBIR_RGBA)) { "Could not resize the world icon" }
                val result = BufferedImage(THUMBNAIL_SIZE, THUMBNAIL_SIZE, BufferedImage.TYPE_INT_ARGB)
                for (y in 0 until THUMBNAIL_SIZE) for (x in 0 until THUMBNAIL_SIZE) {
                    val index = (y * THUMBNAIL_SIZE + x) * 4
                    fun channel(offset: Int) = output.get(index + offset).toInt() and 0xFF
                    result.setRGB(x, y, (channel(3) shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2))
                }
                return result
            } finally {
                MemoryUtil.memFree(input)
                MemoryUtil.memFree(output)
            }
        }

        fun successMessage(translator: Translator, file: File): ChatComponent {
            val link = TextComponent(file.name).apply {
                underline()
                clickEvent = OpenFileClickEvent(file.absoluteFile)
            }
            return translator.forceTranslate(minecraft("screenshot.success"), null, false, null, link)
        }

        fun failureMessage(translator: Translator, error: String): ChatComponent {
            return translator.forceTranslate(minecraft("screenshot.failure"), error)
        }
    }
}
