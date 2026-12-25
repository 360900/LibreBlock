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

package org.libreblock.packaging

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class PackageFilesTest {

    @Test
    fun `the rpm depends on xargs, the start script needs it`() {
        val rpm = File("packaging/linux/nfpm.yaml").readText().substringAfter("  rpm:\n")
        assertTrue("findutils" in rpm, rpm)
    }

    @Test
    fun `the libraries of the error dialogs are dependencies`() { // needed by JavaFX' libglassgtk3.so; gtk itself does not bring them everywhere
        val (deb, rpm) = File("packaging/linux/nfpm.yaml").readText().substringAfter("  deb:\n").split("  rpm:\n")
        assertTrue("libxtst6" in deb, deb)
        for (library in listOf("libXtst.so.6()(64bit)", "libgthread-2.0.so.0()(64bit)")) assertTrue(library in rpm, rpm)
    }

    @Test
    fun `the release jar uses the classes for newer java of its libraries`() {
        val task = File("build.gradle.kts").readText().substringAfter("tasks.register(\"fatJar\"").substringBefore("duplicatesStrategy")
        assertTrue("\"Multi-Release\"" in task, task)
    }

    @Test
    fun `every package has the licence`() {
        for (path in listOf("packaging/linux/nfpm.yaml", "packaging/appimage/build.sh", "packaging/aur/libreblock/PKGBUILD", "packaging/aur/libreblock-bin/PKGBUILD")) assertTrue("LICENSE.md" in File(path).readText(), path)
    }
}
