package fr.lulu.unison

import fr.lulu.unison.update.ApkInstaller
import fr.lulu.unison.update.GhAsset
import fr.lulu.unison.update.GhRelease
import fr.lulu.unison.update.hex
import fr.lulu.unison.youtube.MicroGRelease
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class MicroGInstallerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val base = "https://github.com/MorpheApp/morphe-microg/releases/download/8.0.2/"
    private fun asset(name: String, digest: String? = "sha256:" + "a".repeat(64), url: String = base + name) = GhAsset(name, 10, url, digest)
    private val names = listOf("icon-arm64-v8a", "icon-armeabi-v7a", "noicon-arm64-v8a", "noicon").map { "microg-8.0.2-$it.apk" } + "microg-8.0.2.apk"
    private fun release(assets: List<GhAsset> = names.map { asset(it) }) = GhRelease(tag_name = "8.0.2", assets = assets)

    @Test fun picksTheFileForThePhone() {
        assertEquals(base + "microg-8.0.2-icon-arm64-v8a.apk", MicroGRelease.pick(release(), "arm64-v8a")?.apkUrl)
        assertEquals(base + "microg-8.0.2-icon-armeabi-v7a.apk", MicroGRelease.pick(release(), "armeabi-v7a")?.apkUrl)
        assertEquals(base + "microg-8.0.2.apk", MicroGRelease.pick(release(), "x86_64")?.apkUrl)
    }

    @Test fun acceptsARenamedRepository() {
        val url = "https://github.com/MorpheApp/nouveau-nom/releases/download/8.0.2/microg-8.0.2.apk"
        assertEquals(url, MicroGRelease.pick(release(listOf(asset("microg-8.0.2.apk", url = url))), "arm64-v8a")?.apkUrl)
    }

    @Test fun refusesFilesWithoutDigestOrFromElsewhere() {
        assertNull(MicroGRelease.pick(release(listOf(asset("microg-8.0.2.apk", digest = null))), "arm64-v8a"))
        assertNull(MicroGRelease.pick(release(listOf(asset("microg-8.0.2.apk", url = "https://example.com/microg-8.0.2.apk"))), "arm64-v8a"))
        assertNull(MicroGRelease.pick(release(listOf(asset("microg-8.0.2.apk", url = "https://github.com/autre/morphe-microg/releases/download/8.0.2/microg-8.0.2.apk"))), "arm64-v8a"))
    }

    @Test fun trustsOnlyTheExpectedSigner() {
        val cert = "certificat".toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(cert).hex()
        assertTrue(MicroGRelease.isTrusted(listOf(cert), hash))
        assertFalse(MicroGRelease.isTrusted(listOf("autre".toByteArray()), hash))
        assertFalse(MicroGRelease.isTrusted(listOf(cert, "autre".toByteArray()), hash))
        assertFalse(MicroGRelease.isTrusted(emptyList(), hash))
    }

    private val content = ByteArray(200_000) { it.toByte() }
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(content.toResponseBody()).build()
    }.build()

    @Test fun keepsAFileWithTheRightDigest() = runBlocking {
        val target = File(tmp.root, "app.apk")
        var progress = 0f
        ApkInstaller.download(http, base, 0, MessageDigest.getInstance("SHA-256").digest(content).hex(), target) { progress = it }
        assertArrayEquals(content, target.readBytes())
        assertEquals(1f, progress)
    }

    @Test fun dropsAFileWithTheWrongDigest() {
        val target = File(tmp.root, "app.apk")
        assertThrows(IllegalStateException::class.java) { runBlocking { ApkInstaller.download(http, base, 0, "b".repeat(64), target) {} } }
        assertEquals(0, tmp.root.listFiles()!!.size)
    }
}
