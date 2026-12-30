package com.baris.screenshotvault

import com.baris.screenshotvault.data.cloud.CloudClient
import com.baris.screenshotvault.data.cloud.CloudError
import com.baris.screenshotvault.data.cloud.CloudException
import com.baris.screenshotvault.data.cloud.Dropbox
import com.baris.screenshotvault.data.cloud.GoogleDrive
import com.baris.screenshotvault.data.cloud.LocalFile
import com.baris.screenshotvault.data.cloud.OAuth
import com.baris.screenshotvault.data.cloud.OneDrive
import com.baris.screenshotvault.data.cloud.WebDav
import com.baris.screenshotvault.data.cloud.challenge
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** What is really sent to each provider, and what is made of its answers. The answers follow the providers' documentation. */
class CloudClientsTest {
    private val server = MockWebServer()
    private val base get() = server.url("/").toString().trimEnd('/')
    private val bytes = ByteArray(5_000) { (it * 31).toByte() }
    private fun file(name: String = "a.png", content: ByteArray = bytes) = LocalFile(name, "image/png", content.size.toLong(), 1_700_000_000_123) { content.inputStream() }

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    private fun answer(body: String = "", code: Int = 200, vararg headers: Pair<String, String>) =
        server.enqueue(MockResponse().setResponseCode(code).setBody(body).apply { headers.forEach { addHeader(it.first, it.second) } })

    private fun taken(): RecordedRequest = server.takeRequest()

    private fun errorOf(action: suspend () -> Unit): CloudException {
        try {
            runBlocking { action() }
        } catch (e: CloudException) {
            return e
        }
        fail("Nothing was thrown")
        throw IllegalStateException()
    }

    // Google Drive

    private val drive get() = GoogleDrive(base) { "key" }

    @Test
    fun driveMakesItsFoldersOnlyIfTheyAreMissing() = runBlocking {
        answer("""{"files":[{"id":"root1"}]}""")
        answer("""{"files":[]}""")
        answer("""{"id":"new1"}""")
        assertEquals("new1", drive.folder("Ayşe's trip"))
        val root = taken()
        assertEquals("Bearer key", root.getHeader("Authorization"))
        assertTrue(root.requestUrl!!.queryParameter("q")!!.contains("'root' in parents and name='Screenshot Vault'"))
        assertTrue(taken().requestUrl!!.queryParameter("q")!!.contains("'root1' in parents and name='Ayşe\\'s trip'"))
        val made = JSONObject(taken().body.readUtf8())
        assertEquals("Ayşe's trip", made.getString("name"))
        assertEquals("root1", made.getJSONArray("parents").getString(0))
    }

    @Test
    fun driveListsEveryPage() = runBlocking {
        answer("""{"nextPageToken":"p2","files":[{"id":"1","name":"a.png","size":"10","md5Checksum":"x"}]}""")
        answer("""{"files":[{"id":"2","name":"b.png","size":"20"}]}""")
        val files = drive.files("f")
        assertEquals(listOf("1", "2"), files.map { it.id })
        assertEquals(listOf("x", null), files.map { it.hash })
        assertEquals(listOf(10L, 20L), files.map { it.size })
        taken()
        assertEquals("p2", taken().requestUrl!!.queryParameter("pageToken"))
    }

    @Test
    fun driveUploadsInTwoSteps() = runBlocking {
        answer("", 200, "Location" to "$base/place")
        answer("""{"id":"9","name":"a.png","size":"5000","md5Checksum":"${drive.hash(bytes.inputStream())}"}""")
        val stored = drive.upload("folder", file())
        assertEquals("9", stored.id)
        assertEquals(5_000L, stored.size)
        val about = taken()
        assertEquals("5000", about.getHeader("X-Upload-Content-Length"))
        val json = JSONObject(about.body.readUtf8())
        assertEquals("folder", json.getJSONArray("parents").getString(0))
        assertEquals("2023-11-14T22:13:20.123Z", json.getString("modifiedTime"))
        val sent = taken()
        assertEquals("PUT", sent.method)
        assertTrue(sent.body.readByteArray().contentEquals(bytes))
    }

    @Test
    fun driveTellsAFullAccountFromABusyOne() {
        fun error(reason: String) = """{"error":{"code":403,"errors":[{"reason":"$reason"}]}}"""
        answer(error("storageQuotaExceeded"), 403)
        assertEquals(CloudError.FULL, errorOf { drive.files("f") }.error)
        answer(error("userRateLimitExceeded"), 403)
        assertEquals(10L, errorOf { drive.files("f") }.waitSeconds)
        answer("""{"error":{"code":401}}""", 401)
        assertEquals(CloudError.SIGN_IN, errorOf { drive.files("f") }.error)
        answer("", 503, "Retry-After" to "7")
        errorOf { drive.files("f") }.run {
            assertEquals(CloudError.OFFLINE, error)
            assertEquals(7L, waitSeconds)
        }
    }

    @Test
    fun driveSaysWhoAndHowMuchRoom() = runBlocking {
        answer("""{"user":{"emailAddress":"a@b.c","permissionId":"17"}}""")
        assertEquals("17" to "a@b.c", drive.who())
        answer("""{"storageQuota":{"limit":"100","usage":"40"}}""")
        assertEquals(100L, drive.room().total)
        answer("""{"storageQuota":{"usage":"40"}}""")
        assertNull(drive.room().total)
    }

    // OneDrive

    private val oneDrive get() = OneDrive(base) { "key" }

    @Test
    fun oneDriveTakesTheFolderThatIsThere() = runBlocking {
        answer("""{"error":{"code":"nameAlreadyExists"}}""", 409)
        answer("""{"id":"f7"}""")
        assertEquals("f7", oneDrive.folder("Yemek & Kahve"))
        assertEquals("/me/drive/special/approot/children", taken().path)
        assertEquals("/me/drive/special/approot:/Yemek%20%26%20Kahve", taken().path)
    }

    @Test
    fun oneDriveSendsASmallFileAtOnce() = runBlocking {
        answer("""{"id":"1","name":"a b.png","size":5000}""", 201)
        assertEquals(5_000L, oneDrive.upload("f7", file("a b.png")).size)
        val sent = taken()
        assertEquals("/me/drive/items/f7:/a%20b.png:/content?@microsoft.graph.conflictBehavior=rename", sent.path)
        assertTrue(sent.body.readByteArray().contentEquals(bytes))
    }

    @Test
    fun oneDriveSendsALargeFileInPartsWithoutTheKey() = runBlocking {
        val part = 24 * 320 * 1024
        val large = ByteArray(part + 1_000) { (it * 7).toByte() }
        answer("""{"uploadUrl":"$base/session"}""")
        answer("""{"nextExpectedRanges":["$part-"]}""", 202)
        answer("""{"id":"2","name":"a.png","size":${large.size}}""", 201)
        assertEquals(large.size.toLong(), oneDrive.upload("f7", file(content = large)).size)
        taken()
        val first = taken()
        val second = taken()
        assertNull(first.getHeader("Authorization"))
        assertEquals("bytes 0-${part - 1}/${large.size}", first.getHeader("Content-Range"))
        assertEquals("bytes $part-${large.size - 1}/${large.size}", second.getHeader("Content-Range"))
        assertTrue((first.body.readByteArray() + second.body.readByteArray()).contentEquals(large))
    }

    @Test
    fun oneDriveListsFilesOnlyAndEveryPage() = runBlocking {
        answer("""{"value":[{"id":"1","name":"a","size":3,"file":{}},{"id":"2","name":"sub","folder":{}}],"@odata.nextLink":"$base/next"}""")
        answer("""{"value":[{"id":"3","name":"c","size":4,"file":{}}]}""")
        assertEquals(listOf("1", "3"), oneDrive.files("f7").map { it.id })
        taken()
        assertEquals("/next", taken().path)
    }

    @Test
    fun oneDriveTellsAFullAccount() {
        answer("""{"error":{"code":"quotaLimitReached"}}""", 507)
        assertEquals(CloudError.FULL, errorOf { oneDrive.upload("f7", file()) }.error)
        answer("""{"error":{"code":"InvalidAuthenticationToken"}}""", 401)
        assertEquals(CloudError.SIGN_IN, errorOf { oneDrive.upload("f7", file()) }.error)
    }

    // Dropbox

    private val dropbox get() = Dropbox(base, base) { "key" }

    @Test
    fun dropboxTakesTheFolderThatIsThere() = runBlocking {
        answer("""{"error_summary":"path/conflict/folder/..","error":{}}""", 409)
        assertEquals("/Alışveriş", dropbox.folder("Alışveriş"))
        assertEquals("/Alışveriş", JSONObject(taken().body.readUtf8()).getString("path"))
    }

    @Test
    fun dropboxPutsTheNameInPlainLetters() = runBlocking {
        answer("""{"id":"id:1","name":"Fiş ü.png","size":5000,"content_hash":"${dropbox.hash(bytes.inputStream())}"}""")
        val stored = dropbox.upload("/Fişler", file("Fiş ü.png"))
        assertEquals(dropbox.hash(bytes.inputStream()), stored.hash)
        val sent = taken()
        val about = sent.getHeader("Dropbox-API-Arg")!!
        assertTrue(about.all { it.code in 32..126 })
        assertEquals("/Fişler/Fiş ü.png", JSONObject(about).getString("path"))
        assertEquals("2023-11-14T22:13:20Z", JSONObject(about).getString("client_modified"))
        assertEquals("application/octet-stream", sent.getHeader("Content-Type"))
    }

    @Test
    fun dropboxListsEveryPage() = runBlocking {
        answer("""{"entries":[{".tag":"file","id":"1","name":"a","size":1},{".tag":"folder","id":"2","name":"b"}],"cursor":"c1","has_more":true}""")
        answer("""{"entries":[{".tag":"file","id":"3","name":"c","size":1}],"cursor":"c2","has_more":false}""")
        assertEquals(listOf("1", "3"), dropbox.files("/x").map { it.id })
        taken()
        assertEquals("c1", JSONObject(taken().body.readUtf8()).getString("cursor"))
    }

    @Test
    fun dropboxTellsWhatIsWrong() {
        answer("""{"error_summary":"path/insufficient_space/.."}""", 409)
        assertEquals(CloudError.FULL, errorOf { dropbox.upload("/x", file()) }.error)
        answer("""{"error_summary":"expired_access_token/."}""", 401)
        assertEquals(CloudError.SIGN_IN, errorOf { dropbox.upload("/x", file()) }.error)
        answer("""{"error_summary":"too_many_write_operations/."}""", 429, "Retry-After" to "3")
        assertEquals(3L, errorOf { dropbox.upload("/x", file()) }.waitSeconds)
    }

    /** 4 MB and a little: two parts. Worked out apart from this code, as Dropbox describes it. */
    @Test
    fun dropboxChecksumTakesFourMegabytesAtATime() {
        val part = 4 * 1024 * 1024
        val content = ByteArray(part + 10) { 1 }
        fun sha(of: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(of)
        val expected = sha(sha(content.copyOf(part)) + sha(content.copyOfRange(part, part + 10))).joinToString("") { "%02x".format(it) }
        assertEquals(expected, dropbox.hash(content.inputStream()))
    }

    // WebDAV

    private fun dav(address: String = "$base/remote.php/dav/files/me/"): CloudClient = WebDav(address, "me", "secret", allowPlain = true)

    @Test
    fun webDavRefusesAnAddressWithoutEncryption() {
        assertEquals(CloudError.REFUSED, errorOf { WebDav("http://example.org/dav", "me", "secret") }.error)
        assertEquals(CloudError.REFUSED, errorOf { WebDav("nonsense", "me", "secret") }.error)
    }

    @Test
    fun webDavMakesItsFolders() = runBlocking {
        answer("", 405)
        answer("", 201)
        assertEquals("$base/remote.php/dav/files/me/Screenshot%20Vault/Yemek", dav().folder("Yemek"))
        assertEquals("MKCOL", taken().method)
        assertEquals("/remote.php/dav/files/me/Screenshot%20Vault/Yemek", taken().path)
    }

    @Test
    fun webDavReadsTheListOfAnyServer() = runBlocking {
        answer(
            """<?xml version="1.0"?><D:multistatus xmlns:D="DAV:">
            <D:response><D:href>/dav/x/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response>
            <D:response xmlns:lp1="DAV:"><D:href>/dav/x/a%20b%2Bc.png</D:href><D:propstat><D:prop><lp1:getcontentlength>42</lp1:getcontentlength><D:resourcetype/></D:prop></D:propstat></D:response>
            </D:multistatus>""", 207,
        )
        val files = dav().files("$base/dav/x")
        assertEquals(listOf("a b+c.png"), files.map { it.name })
        assertEquals(42L, files[0].size)
        assertEquals("1", taken().getHeader("Depth"))
    }

    @Test
    fun webDavAsksWhatHasArrived() = runBlocking {
        answer("", 201)
        answer("""<multistatus><response><href>/a</href><prop><getcontentlength>4000</getcontentlength></prop></response></multistatus>""", 207)
        assertEquals(4_000L, dav().upload("$base/x", file()).size)
        val sent = taken()
        assertEquals("*", sent.getHeader("If-None-Match"))
        assertEquals(okhttp3.Credentials.basic("me", "secret"), sent.getHeader("Authorization"))
        answer("", 412)
        errorOf { dav().upload("$base/x", file()) }.run {
            assertEquals(CloudError.OFFLINE, error)
            assertEquals(0L, waitSeconds)
        }
    }

    // Signing in

    private val oauth get() = OAuth("app", "https://example.org/authorize", "$base/token", "a b", mapOf("prompt" to "select_account"))

    @Test
    fun theSignInPageOnlyGetsWhatItMayKnow() {
        val page = oauth.page("verifier", "state1").toHttpUrl()
        assertEquals("app", page.queryParameter("client_id"))
        assertEquals("com.baris.screenshotvault://cloud", page.queryParameter("redirect_uri"))
        assertEquals("a b", page.queryParameter("scope"))
        assertEquals("select_account", page.queryParameter("prompt"))
        assertEquals("S256", page.queryParameter("code_challenge_method"))
        assertEquals(challenge("verifier"), page.queryParameter("code_challenge"))
        assertTrue("verifier" !in page.toString())
        // The example in RFC 7636.
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun aNewKeyKeepsTheOldRefreshKeyIfThereIsNoNewOne() = runBlocking {
        answer("""{"access_token":"k1","refresh_token":"r1","expires_in":3600}""")
        assertEquals("r1", oauth.exchange("code", "verifier").refresh)
        assertTrue("code_verifier=verifier" in taken().body.readUtf8())
        answer("""{"access_token":"k2","expires_in":3600}""")
        val next = oauth.refresh("r1")
        assertEquals("k2" to "r1", next.access to next.refresh)
        answer("""{"error":"invalid_grant"}""", 400)
        assertEquals(CloudError.SIGN_IN, errorOf { oauth.refresh("r1") }.error)
        answer("", 500)
        assertEquals(CloudError.OFFLINE, errorOf { oauth.refresh("r1") }.error)
    }

    @Test
    fun noConnectionIsNoFailure() {
        val address = base
        server.shutdown()
        assertEquals(CloudError.OFFLINE, errorOf { GoogleDrive(address) { "key" }.files("f") }.error)
    }
}
