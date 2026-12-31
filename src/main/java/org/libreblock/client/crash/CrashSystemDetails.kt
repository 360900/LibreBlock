/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.crash

import org.libreblock.util.logging.ArgumentSecrets
import oshi.SystemInfo
import java.lang.management.ManagementFactory
import java.lang.management.MemoryUsage
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.Locale

/** The host entries of the system section. */
object CrashSystemDetails {
    private const val MIB = 1048576
    val STORAGE = listOf("jna.tmpdir", "org.lwjgl.system.SharedLibraryExtractPath", "io.netty.native.workdir", "java.io.tmpdir")

    fun mib(bytes: Long) = String.format(Locale.ROOT, "%.2f", bytes.toFloat() / MIB)

    fun ghz(hertz: Long) = String.format(Locale.ROOT, "%.2f", hertz.toFloat() / 1.0E9f)

    fun memory(free: Long, total: Long, max: Long) = "$free bytes (${free / MIB} MiB) / $total bytes (${total / MIB} MiB) up to $max bytes (${max / MIB} MiB)"

    fun usage(init: Long, used: Long, committed: Long, max: Long): String {
        fun mib(bytes: Long) = String.format(Locale.ROOT, "%03d", bytes / MIB)
        return "init: ${mib(init)}MiB, used: ${mib(used)}MiB, committed: ${mib(committed)}MiB, max: ${mib(max)}MiB"
    }

    fun usage(usage: MemoryUsage) = usage(usage.init, usage.used, usage.committed, usage.max)

    fun storage(path: String?, exists: (Path) -> Boolean = Files::exists, space: (Path) -> Pair<Long, Long> = { Files.getFileStore(it).let { store -> store.usableSpace to store.totalSpace } }): String {
        if (path == null) return "<path not set>"
        return try {
            val folder = Path.of(path)
            if (!exists(folder)) return "<no such file>"
            val (usable, total) = space(folder)
            "available: ${mib(usable)}, total: ${mib(total)}"
        } catch (error: InvalidPathException) {
            "<invalid path>"
        } catch (error: Exception) {
            "ERR"
        }
    }

    fun processLoads(uptimeMs: Long, userMs: Long, kernelMs: Long): String {
        val uptime = uptimeMs / 1000.0
        val user = userMs / 1000.0
        val kernel = kernelMs / 1000.0
        val total = user + kernel
        fun seconds(value: Double) = String.format(Locale.ROOT, "%.0f", value)
        fun percent(value: Double) = String.format(Locale.ROOT, "%.2f", value / uptime * 100.0)
        return "Uptime: ${seconds(uptime)}s, user: ${seconds(user)}s (${percent(user)}%), kernel: ${seconds(kernel)}s (${percent(kernel)}%), total: ${seconds(total)}s (${percent(total)}%)"
    }

    fun flags(arguments: List<String>, prefix: String): String {
        val selected = arguments.filter { it.startsWith(prefix) }
        return "${selected.size} total; ${selected.joinToString(" ")}"
    }

    inline fun group(section: CrashReportSection, name: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            section[name] = CrashReportSection.error(error)
        }
    }

    fun fill(section: CrashReportSection, workdir: String = Path.of("").toAbsolutePath().toString()) {
        section["Operating System"] = "${System.getProperty("os.name")} (${System.getProperty("os.arch")}) version ${System.getProperty("os.version")}"
        section["Java Version"] = "${System.getProperty("java.version")}, ${System.getProperty("java.vendor")}"
        section["Java VM Version"] = "${System.getProperty("java.vm.name")} (${System.getProperty("java.vm.info")}), ${System.getProperty("java.vm.vendor")}"
        val runtime = Runtime.getRuntime()
        section["Memory"] = memory(runtime.freeMemory(), runtime.totalMemory(), runtime.maxMemory())
        val memory = ManagementFactory.getMemoryMXBean()
        section.detail("Memory (heap)") { usage(memory.heapMemoryUsage) }
        section.detail("Memory (non-heap)") { usage(memory.nonHeapMemoryUsage) }
        section["CPUs"] = runtime.availableProcessors()
        // the hardware and software groups read the system through JNA: once it failed to load they fail with its error, without trying again
        val system = NativeLibraries.jnaFailure?.let { Result.failure(it) } ?: runCatching { SystemInfo() }
        group(section, "hardware") {
            val hardware = system.getOrThrow().hardware
            group(section, "processor") {
                val processor = hardware.processor
                val id = processor.processorIdentifier
                section["Processor Vendor"] = id.vendor
                section["Processor Name"] = id.name
                section["Identifier"] = id.identifier
                section["Microarchitecture"] = id.microarchitecture
                section["Frequency (GHz)"] = ghz(id.vendorFreq)
                section["Number of physical packages"] = processor.physicalPackageCount
                section["Number of physical CPUs"] = processor.physicalProcessorCount
                section["Number of logical CPUs"] = processor.logicalProcessorCount
            }
            group(section, "graphics") {
                for ((index, card) in hardware.graphicsCards.withIndex()) {
                    section["Graphics card #$index name"] = card.name
                    section["Graphics card #$index vendor"] = card.vendor
                    section["Graphics card #$index VRAM (MiB)"] = mib(card.vRam)
                    section["Graphics card #$index deviceId"] = card.deviceId
                    section["Graphics card #$index versionInfo"] = card.versionInfo
                }
            }
            group(section, "memory") {
                val global = hardware.memory
                group(section, "physical memory") {
                    for ((index, slot) in global.physicalMemory.withIndex()) {
                        section["Memory slot #$index capacity (MiB)"] = mib(slot.capacity)
                        section["Memory slot #$index clockSpeed (GHz)"] = ghz(slot.clockSpeed)
                        section["Memory slot #$index type"] = slot.memoryType
                    }
                }
                group(section, "virtual memory") {
                    val virtual = global.virtualMemory
                    section["Virtual memory max (MiB)"] = mib(virtual.virtualMax)
                    section["Virtual memory used (MiB)"] = mib(virtual.virtualInUse)
                    section["Swap memory total (MiB)"] = mib(virtual.swapTotal)
                    section["Swap memory used (MiB)"] = mib(virtual.swapUsed)
                }
            }
            group(section, "storage") {
                for (id in STORAGE) section["Space in storage for $id (MiB)"] = storage(System.getProperty(id))
                section["Space in storage for workdir (MiB)"] = storage(workdir)
            }
        }
        group(section, "software") {
            val os = system.getOrThrow().operatingSystem
            section["Operating System Version"] = os.toString()
            section["Process Elevated"] = os.isElevated
            group(section, "process") {
                val process = os.getProcess(os.processId)
                section["Process Loads"] = processLoads(process.upTime, process.userTime, process.kernelTime)
                section["Process Virtual Size (MiB)"] = mib(process.virtualSize)
                section["Process Resident Size (MiB)"] = mib(process.residentMemory)
                section["Process Resident Private Size (MiB)"] = mib(process.privateResidentMemory)
            }
        }
        val arguments = ArgumentSecrets.hide(ManagementFactory.getRuntimeMXBean().inputArguments)
        section["JVM Flags"] = flags(arguments, "-X")
        section["Debug Flags"] = flags(arguments, "-DMC_DEBUG_")
    }
}
