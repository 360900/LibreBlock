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

package org.libreblock.util.logging

import org.junit.jupiter.api.Test
import org.libreblock.util.crash.ReportPrivacy
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArgumentSecretsTest {

    private fun hide(vararg arguments: String) = ArgumentSecrets.hide(arguments.toList()).joinToString(" ")

    @Test
    fun `the value after an option with a secret`() {
        assertEquals("--accessToken <hidden> --width 5", hide("--accessToken", "abc", "--width", "5"))
        assertEquals("--accessToken=<hidden> --width=5", hide("--accessToken=a=b", "--width=5"))
        for (name in listOf("--session", "--proxyPass", "--proxypass", "--password", "--client-secret", "--api_key", "--userProperties", "--uuid", "--xuid", "--clientId", "-token")) {
            assertEquals("$name <hidden> x", hide(name, "abc", "x"), name)
        }
    }

    @Test
    fun `an option without its value hides no secret less`() {
        assertEquals("--accessToken <hidden> <hidden> x", hide("--accessToken", "--session", "abc", "x"))
        assertEquals("--accessToken", hide("--accessToken"))
    }

    @Test
    fun `flags of Java`() {
        assertEquals("-Dhttp.proxyPassword=<hidden> -Dhttp.proxyHost=host -Xmx2G", hide("-Dhttp.proxyPassword=abc", "-Dhttp.proxyHost=host", "-Xmx2G"))
        assertEquals("-Djavax.net.ssl.trustStorePassword=<hidden>", hide("-Djavax.net.ssl.trustStorePassword=a b"))
        assertEquals("-javaagent:a.jar=host=b,apiKey=<hidden>", hide("-javaagent:a.jar=host=b,apiKey=abc,c=d"))
        assertEquals("-Dproxy=http://user:<hidden>", hide("-Dproxy=http://user:abc@host:80/a?token=def&b=c"))
        assertEquals("-Dpage=http://host:80/a?b=c&token=<hidden>", hide("-Dpage=http://host:80/a?b=c&token=def&d=e"))
        assertEquals("-Dx={\"access_token\":<hidden>", hide("""-Dx={"access_token":"abc","b":1}"""))
    }

    /** Where it ends depends on the program that reads it. */
    @Test
    fun `all of an argument behind the first secret is hidden`() {
        for (value in listOf(
            "abc", "one,tail=two", "one,--tail two", "a b --c", "a b --width 5", "a;b=c,d", "--a b", "-", "null", "a\\ --b c", "a\" --b c\" d", "a' --b c'",
        )) {
            assertEquals("-Dx=--password <hidden>", hide("-Dx=--password $value"), value)
            assertEquals("-Dx=password=<hidden>", hide("-Dx=password=$value"), value)
            assertEquals("--password=<hidden>", hide("--password=$value"), value)
        }
        for (quote in listOf("\"", "'", "\\\"", "\\\\\\\"", "\\\\\"")) for (value in listOf("a${quote}", "a b$quote,\"b\":1", "a\\${quote}b c$quote --d", "a'\\''b --c d")) {
            assertEquals("-Dx={password:<hidden>", hide("-Dx={password:$quote$value"))
        }
        assertEquals("-Dx=[\"--password\",<hidden>", hide("""-Dx=["--password","a b","--width","5"]"""))
        assertEquals("-Dx=password=<hidden>", hide("-Dx=password=" + "\"a b\\".repeat(50_000)))
    }

    @Test
    fun `an address with an unusual password`() {
        assertEquals("-Dproxy=http://user:<hidden>", hide("-Dproxy=http://user:a/b@host:80"))
        assertEquals("-Dproxy=http://user:<hidden>", hide("-Dproxy=http://user:80/b@host:80"))
        assertEquals("-Dproxy=http://user:<hidden>", hide("-Dproxy=http://user:a@b@host:80"))
        assertEquals("-Dproxy=http://<hidden>", hide("-Dproxy=http://key@host:80")) // a token without a name
        assertEquals("-Dproxy=http://host:80/a", hide("-Dproxy=http://host:80/a"))
    }

    @Test
    fun `the options of launchers`() {
        val secrets = listOf(
            "--accessToken", "--uuid", "--xuid", "--clientId", "--session", "--proxyPass", "--userProperties", "--profileProperties", "--password",
        )
        for (option in secrets) assertEquals("$option <hidden> --width 5", hide(option, "a b", "--width", "5"))
        val harmless = arrayOf(
            "--username", "Tester", "--version", "26.4", "--gameDir", "/g", "--assetsDir", "/a", "--assetIndex", "30", "--userType", "msa", "--versionType",
            "release", "--quickPlayPath", "/q", "--quickPlaySingleplayer", "World", "--quickPlayMultiplayer", "host:1", "--quickPlayRealms", "1",
            "--server", "host", "--port", "1", "--proxyHost", "host", "--proxyPort", "1", "--proxyUser", "tester", "--demo", "--width", "5",
            "--launchTarget", "client", "--tweakClass", "a.B", "--resourcePackDir", "/r",
            "-Dminecraft.api.auth.host=https://a.b", "-Dminecraft.api.session.host=https://a.b", "-Dminecraft.launcher.brand=x", "-Djava.library.path=/n",
            "-Dauthlibinjector.side=client", "-javaagent:authlib-injector.jar=https://a.b/api", "-XX:HeapDumpPath=x.heapdump", "-Dlog4j.configurationFile=x.xml",
        )
        assertEquals(harmless.joinToString(" "), hide(*harmless))
        for (name in listOf("tokenizer", "bypass", "passthrough", "compass", "author", "authority", "secretary", "passenger", "sessions", "clientIdentity")) {
            assertFalse(ArgumentSecrets.secret("--$name"), name)
        }
    }

    @Test
    fun `other options stay`() {
        val options = arrayOf(
            "--connect", "--address", "localhost:25565", "--account", "tester", "--username", "tester", "--home", "/home/tester/passage", "--no-profile-saving",
            "-XX:+UseCompactObjectHeaders", "-Dfile.encoding=UTF-8", "--enable-native-access=ALL-UNNAMED", "-XX:ErrorFile=/a/b.log",
            "-agentlib:jdwp=transport=dt_socket,server=y,address=127.0.0.1:0",
        )
        assertEquals(options.joinToString(" "), hide(*options))
    }

    @Test
    fun `a secret is hidden in any text of a report`() {
        ArgumentSecrets.register(listOf("--accessToken", "quite-a-secret", "--session", "--fullscreen"))
        val text = ReportPrivacy.hide("Can not read quite-a-secret with --fullscreen")
        assertEquals("Can not read <hidden> with --fullscreen", text)
        assertFalse("quite" in text)
        assertTrue(ArgumentSecrets.secret("accesstoken"))
    }

    @Test
    fun `a short secret is hidden as a word, not within others`() {
        ArgumentSecrets.register(listOf("--proxyPass", "q7z", "--password", "null", "--session", "token:k9x4:id77", "-Dx=apiKey=\"w3e, r5t\""))
        assertEquals("refused <hidden>: q7za and null", ReportPrivacy.hide("refused q7z: q7za and null"))
        assertEquals("no session <hidden>, a token", ReportPrivacy.hide("no session k9x4, a token"))
        assertEquals("key '<hidden>'", ReportPrivacy.hide("key 'w3e, r5t'"))
    }

    @Test
    fun `a secret that looks like an option is hidden, an option is not`() {
        ArgumentSecrets.register(listOf("--password", "--x7!", "--session", "--fullscreen", "--proxyPass", "--long-word-9", "-Dx=--token --k3y5"))
        assertEquals("no <hidden>, <hidden>, \"<hidden>\", --fullscreen", ReportPrivacy.hide("no --x7!, --long-word-9, \"--k3y5\", --fullscreen"))
    }

    @Test
    fun `a secret is known in the ways programs read it`() {
        ArgumentSecrets.register(listOf("""-Dx={\"password\":\"m9\\\"n8 o7\"}""", "-Dx=--password 'r6'\\''s5 --t4'", "--password", "u3\"v2"))
        assertEquals("<hidden>, <hidden>, <hidden>", ReportPrivacy.hide("""m9"n8 o7, r6's5 --t4, u3\"v2"""))
    }

    @Test
    fun `what only part of an argument says is known too`() {
        ArgumentSecrets.register(listOf("-Dopts=--password one7,tail=two7", "--password=--no-updater", "-Dx={\\\"password\\\":\\\"q\\\\\\\"8\\\"}", "-Dy=http://u:v6@host/a?token=w5w&b=c"))
        assertEquals("no <hidden>; no <hidden>", ReportPrivacy.hide("no one7; no one7,tail=two7"))
        assertEquals("no <hidden>, no '<hidden>'", ReportPrivacy.hide("no --no-updater, no 'q\"8'"))
        assertEquals("no <hidden> and <hidden>", ReportPrivacy.hide("no v6 and w5w"))
    }

    @Test
    fun `secrets that overlap leave nothing of each other`() {
        ArgumentSecrets.register(listOf("--password", "overlap-one-end", "--proxyPass", "end-two-overlap", "--session", "p4p", "--token", "p4p.o3o"))
        assertEquals("<hidden> <hidden>", ReportPrivacy.hide("overlap-one-end-two-overlap p4p.o3o"))
        assertEquals("a<hidden>b", ReportPrivacy.hide("aoverlap-one-END-two-overlap-one-endb"))
    }

    /** The one of an account without a token would hide each count, and "null" says what an error is about. */
    @Test
    fun `what launchers give instead of a secret is only hidden at its option`() {
        val arguments = listOf("--accessToken", "0", "--uuid", "-", "--session", "null")
        ArgumentSecrets.register(arguments)
        assertEquals("--accessToken <hidden> --uuid <hidden> --session <hidden>", ArgumentSecrets.hide(arguments).joinToString(" "))
        assertEquals("Chunks: 0 - \"a\" is null", ReportPrivacy.hide("Chunks: 0 - \"a\" is null"))
    }

    @Test
    fun `a short secret is hidden in a pair`() {
        ArgumentSecrets.register(listOf("--credential", "x2"))
        assertEquals("refused credential=<hidden>, ax2 x2a", ReportPrivacy.hide("refused credential=x2, ax2 x2a"))
    }

    @Test
    fun `one or two letters are hidden where they stand alone`() {
        ArgumentSecrets.register(listOf("--password", "z", "--proxyPass", "y9"))
        assertEquals("wrong password '<hidden>' for <hidden>: a.z(y9.java) z=y9x", ReportPrivacy.hide("wrong password 'z' for y9: a.z(y9.java) z=y9x"))
    }

    @Test
    fun `a short token of an account hides no part of a trace`() {
        LogSecrets.add("access")
        val frame = "\tat a.B.access$000(B.java:1)"
        assertEquals(frame, ReportPrivacy.hide(frame))
    }
}
