package tech.printbuddy.mobile.phone.data

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.printbuddy.mobile.phone.data.model.MakerWorldImportRequest
import tech.printbuddy.mobile.phone.data.model.MakerWorldImportResponse
import tech.printbuddy.mobile.phone.data.model.MakerWorldRecentImport
import tech.printbuddy.mobile.phone.data.model.MakerWorldResolvedModel
import tech.printbuddy.mobile.phone.data.model.MakerWorldStatus
import tech.printbuddy.mobile.phone.data.model.ZipExtractResponse
import tech.printbuddy.mobile.phone.data.net.ParsedImportUrl
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.net.PublicDownloadException
import tech.printbuddy.mobile.phone.data.net.PublicFileDownloader
import tech.printbuddy.mobile.phone.data.net.UrlRejectionReason
import tech.printbuddy.mobile.phone.data.net.WebImportUrl
import tech.printbuddy.mobile.phone.data.repo.FilesRepository
import tech.printbuddy.mobile.phone.data.repo.MakerWorldRepository
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.webimport.BlobDownloadBridge
import tech.printbuddy.mobile.phone.ui.webimport.CapturedWebDownload
import tech.printbuddy.mobile.phone.ui.webimport.CompletedBlobDownload
import tech.printbuddy.mobile.phone.ui.webimport.buildBlobReaderJs
import okio.ByteString.Companion.encodeUtf8
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class WebImportTest {

    @Test
    fun parseInput_extractsAndPrefersMakerWorldAndAcceptsPublicSites() {
        val share = WebImportUrl.parseInput(
            "Saw this on https://reddit.com/r/3Dprinting/abc — model is https://makerworld.com/en/models/1400373-box#profileId-999!",
            serverBaseUrl = "https://printbuddy.example.com",
        )
        assertEquals(
            ParsedImportUrl.Valid("https://makerworld.com/en/models/1400373-box#profileId-999"),
            share,
        )

        val printables = WebImportUrl.parseInput(
            "Check out Gridfinity: (https://www.printables.com/model/12345-gridfinity_(v2)).",
            serverBaseUrl = "https://printbuddy.example.com",
        )
        assertEquals(
            ParsedImportUrl.Valid("https://www.printables.com/model/12345-gridfinity_(v2)"),
            printables,
        )

        val schemeless = WebImportUrl.parseInput("makerworld.com/en/models/42")
        assertEquals(ParsedImportUrl.Valid("https://makerworld.com/en/models/42"), schemeless)

        val prefixed = WebImportUrl.parseInput("Model: https://makerworld.com/en/models/42")
        assertEquals(ParsedImportUrl.Valid("https://makerworld.com/en/models/42"), prefixed)

        assertTrue(WebImportUrl.isMakerWorldModelUrl("https://makerworld.com/en/models/42"))
        assertTrue(WebImportUrl.isMakerWorldModelUrl("https://www.makerworld.com/de/models/42#profileId-7"))
        assertFalse(WebImportUrl.isMakerWorldModelUrl("https://makerworld.com/en/3d-models"))
        assertTrue(WebImportUrl.isMakerWorldHost("https://makerworld.com/"))
        assertFalse(WebImportUrl.isMakerWorldHost("https://evilmakerworld.com/models/42"))
        assertFalse(WebImportUrl.isMakerWorldModelUrl("http://makerworld.com/en/models/42"))
    }

    @Test
    fun parseInput_rejectsUnsafeAndPrivateUrls() {
        fun reasonOf(raw: String): UrlRejectionReason =
            (WebImportUrl.parseInput(raw, serverBaseUrl = "https://pb.example.com") as ParsedImportUrl.Rejected).reason

        assertEquals(UrlRejectionReason.EMPTY, reasonOf("   "))
        assertEquals(UrlRejectionReason.NO_URL, reasonOf("hello world no link here"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("http://example.com/model.3mf"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("javascript:alert(1)"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("file:///etc/passwd"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("content://media/1"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("data:text/plain,hi"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("blob:https://example.com/abc"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("javascript:fetch('https://example.com')"))
        assertEquals(UrlRejectionReason.NO_URL, reasonOf("Check blob:https://example.com/abc"))
        assertEquals(UrlRejectionReason.NOT_HTTPS, reasonOf("ftp://files.example.com/a.3mf"))
        assertEquals(UrlRejectionReason.HAS_CREDENTIALS, reasonOf("https://user:pass@example.com/a.3mf"))
        assertEquals(UrlRejectionReason.SAME_SERVER_HOST, reasonOf("https://pb.example.com/library"))

        for (blocked in listOf(
            "https://localhost/a.3mf",
            "https://foo.localhost/a.3mf",
            "https://printer.local/a.3mf",
            "https://nas.home.arpa/a.3mf",
            "https://intranet/a.3mf",
            "https://127.0.0.1/a.3mf",
            "https://10.0.0.5/a.3mf",
            "https://172.16.0.1/a.3mf",
            "https://192.168.1.10/a.3mf",
            "https://169.254.169.254/latest/meta-data/",
            "https://100.64.0.1/a.3mf",
            "https://[::1]/a.3mf",
            "https://[fc00::1]/a.3mf",
            "https://[fe80::1]/a.3mf",
            "https://[::ffff:127.0.0.1]/a.3mf",
        )) {
            assertEquals("Expected PRIVATE_HOST for $blocked", UrlRejectionReason.PRIVATE_HOST, reasonOf(blocked))
        }

        assertTrue(WebImportUrl.isPublicAddress(InetAddress.getByName("8.8.8.8")))
        assertTrue(WebImportUrl.isPublicAddress(InetAddress.getByName("2606:4700:4700::1111")))
        assertFalse(WebImportUrl.isPublicAddress(InetAddress.getByName("100.100.100.100")))
        assertFalse(WebImportUrl.isPublicAddress(InetAddress.getByName("127.0.0.1")))
    }

    @Test
    fun filenameAndClassification_handlesDispositionAndSanitizes() {
        assertTrue(WebImportUrl.isDirectModelUrl("https://cdn.example.com/part.gcode.3mf?sig=1"))
        assertTrue(WebImportUrl.isDirectModelUrl("https://cdn.example.com/pack.ZIP"))
        assertFalse(WebImportUrl.isDirectModelUrl("https://cdn.example.com/model/12345"))
        assertTrue(WebImportUrl.isZipFilename("files.zip"))
        assertFalse(WebImportUrl.isZipFilename("files.3mf"))

        assertEquals(
            "Gridfinity Box v2.3mf",
            WebImportUrl.filenameFromUrlOrDisposition(
                url = "https://cdn.example.com/dl/abc",
                contentDisposition = "attachment; filename*=UTF-8''Gridfinity%20Box%20v2.3mf",
            ),
        )
        assertEquals(
            "a+b test.stl",
            WebImportUrl.filenameFromUrlOrDisposition(
                url = "https://cdn.example.com/files/a+b%20test.stl",
            ),
        )
        assertEquals(
            "passwd",
            WebImportUrl.filenameFromUrlOrDisposition(
                url = "https://cdn.example.com/dl",
                contentDisposition = """attachment; filename="../../etc/passwd"""",
            ),
        )
        assertEquals(
            "bad_name_.3mf",
            WebImportUrl.filenameFromUrlOrDisposition(
                url = "https://cdn.example.com/dl",
                contentDisposition = """attachment; filename="bad:name?" """,
                mimeType = "model/3mf",
            ),
        )
        assertEquals(
            "archive.zip",
            WebImportUrl.filenameFromUrlOrDisposition(
                url = "https://cdn.example.com/archive",
                mimeType = "application/zip; charset=binary",
            ),
        )
    }

    @Test
    fun makerWorldModels_parseAndSelectLinkedInstance() {
        val status = MakerWorldStatus.fromJson(
            JSONObject("""{"has_cloud_token":true,"can_download":false,"sign_in_expired":true}"""),
        )
        assertTrue(status.hasCloudToken)
        assertFalse(status.canDownload)
        assertTrue(status.signInExpired)

        val resolved = MakerWorldResolvedModel.fromJson(
            JSONObject(
                """
                {
                  "model_id": 1400373,
                  "profile_id": 222,
                  "design": {
                    "title": "Silica Dry Pod",
                    "coverUrl": "https://makerworld.bblmw.com/cover.png",
                    "designCreator": {"name": "Alice"}
                  },
                  "instances": [
                    {"id": 111, "profileId": 9001, "title": "0.2mm Standard"},
                    {"id": 222, "profileId": 9002, "name": "0.16mm Fine"}
                  ],
                  "already_imported_library_ids": [12, 13]
                }
                """.trimIndent(),
            ),
        )
        assertEquals("Silica Dry Pod", resolved.design.title)
        assertEquals("Alice", resolved.design.creatorName)
        assertEquals(setOf(12, 13), resolved.alreadyImportedLibraryIds)
        assertEquals(9002, resolved.selectedInstance?.profileId)
        assertEquals("0.16mm Fine", resolved.selectedInstance?.name)

        val reqJson = MakerWorldImportRequest(
            modelId = 1400373,
            profileId = 9002,
            folderId = 5,
            archiveDetails = true,
            archiveImageCount = 9,
            useCoverAsThumbnail = true,
        ).toJson()
        assertEquals("makerworld", reqJson.getString("source_type"))
        assertEquals(3, reqJson.getInt("archive_image_count"))
        assertTrue(reqJson.getBoolean("use_cover_as_thumbnail"))

        val resp = MakerWorldImportResponse.fromJson(
            JSONObject(
                """{"library_file_id":44,"filename":"pod.3mf","folder_id":5,"profile_id":9002,"was_existing":false,"source_archive":{"saved":true,"image_count":1,"warning":null}}""",
            ),
        )
        assertEquals(44, resp.libraryFileId)
        assertTrue(resp.sourceArchive?.saved == true)

        val recent = MakerWorldRecentImport.fromMap(
            mapOf("library_file_id" to 44, "filename" to "pod.3mf", "thumbnail_path" to "thumbs/44.png"),
        )!!
        assertTrue(recent.hasThumbnail)

        val zip = ZipExtractResponse.fromJson(
            JSONObject(
                """{"extracted":2,"folders_created":1,"files":[{"id":1},{"id":2}],"errors":[{"filename":"readme.txt","error":"ignored"}]}""",
            ),
        )
        assertEquals(2, zip.extracted)
        assertEquals(listOf(1, 2), zip.fileIds)
        assertEquals(listOf("readme.txt: ignored"), zip.errors)

        assertFalse(Permissions.isDeniedForApiKey(Permissions.MAKERWORLD_VIEW))
        assertFalse(Permissions.isDeniedForApiKey(Permissions.MAKERWORLD_IMPORT))

        val captured = CapturedWebDownload(
            downloadUrl = "https://example.com/a.3mf",
            pageUrl = "https://example.com/model",
            filename = "a.3mf",
            mimeType = "model/3mf",
            contentLength = 100L,
            cookieHeader = "session=super-secret-cookie",
            userAgent = "UA",
        )
        assertFalse("super-secret-cookie" in captured.toString())
    }

    @Test
    fun makerWorldRepositoryAndZipExtract_roundTripOverLoopback() = runTest {
        val lastPath = AtomicReference<String?>()
        val lastQuery = AtomicReference<String?>()
        val lastBody = AtomicReference<String?>()
        val return404 = AtomicBoolean(false)

        MiniServer { req ->
            lastPath.set(req.path)
            lastQuery.set(req.query)
            lastBody.set(req.body.toString(Charsets.UTF_8))
            when {
                req.path == "/api/v1/makerworld/status" && return404.get() ->
                    MiniResponse(404, """{"detail":"Not found"}""")
                req.path == "/api/v1/makerworld/status" ->
                    MiniResponse(200, """{"has_cloud_token":true,"can_download":true,"sign_in_expired":false}""")
                req.path == "/api/v1/makerworld/resolve" ->
                    MiniResponse(200, """{"model_id":77,"design":{"title":"Test"},"instances":[{"id":1,"profileId":2,"name":"P1"}]}""")
                req.path == "/api/v1/makerworld/import" ->
                    MiniResponse(200, """{"library_file_id":99,"filename":"test.3mf","folder_id":3,"profile_id":2,"was_existing":false}""")
                req.path == "/api/v1/makerworld/recent-imports" ->
                    MiniResponse(200, """[{"library_file_id":99,"filename":"test.3mf","folder_id":3,"created_at":"2026-12-16T00:00:00Z"}]""")
                req.path == "/api/v1/library/files/extract-zip" ->
                    MiniResponse(200, """{"extracted":1,"folders_created":1,"files":[{"id":101}],"errors":[]}""")
                else -> MiniResponse(404, """{"detail":"Not found"}""")
            }
        }.use { server ->
            PrintbuddyApiClient.forProbe(baseUrl = server.baseUrl, jwt = "jwt-1").use { api ->
                val mw = MakerWorldRepository(api)
                assertTrue(mw.getStatus()!!.canDownload)
                val resolved = mw.resolve("https://makerworld.com/en/models/77")
                assertEquals(77, resolved.modelId)
                val imported = mw.importModel(MakerWorldImportRequest(modelId = 77, profileId = 2, folderId = 3))
                assertEquals(99, imported.libraryFileId)
                assertEquals(1, mw.getRecentImports(limit = 5).size)
                assertEquals("limit=5", lastQuery.get())
                val thumb = mw.thumbnailUrl("https://makerworld.bblmw.com/a b.png")
                assertNotNull(thumb)
                assertTrue(thumb!!.startsWith("${server.baseUrl}/api/v1/makerworld/thumbnail?url="))

                return404.set(true)
                assertNull(mw.getStatus())

                val files = FilesRepository(api)
                val zipResp = files.extractZip(
                    body = "PK\u0003\u0004dummy".toRequestBody("application/zip".toMediaType()),
                    fileName = "pack.zip",
                    folderId = 3,
                    createFolderFromZip = true,
                )
                assertEquals(1, zipResp.extracted)
                assertTrue(lastQuery.get()!!.contains("folder_id=3"))
                assertTrue(lastQuery.get()!!.contains("create_folder_from_zip=true"))
                assertEquals("/api/v1/library/files/extract-zip", lastPath.get())
            }
        }
    }

    @Test
    fun publicFileDownloader_enforcesCapHtmlCheckAndStripsCookieOnCrossHostRedirect() = runTest {
        val cacheDir = Files.createTempDirectory("pb-web-import-test").toFile()
        val seenCookies = AtomicReference<List<String?>>(emptyList())
        try {
            MiniServer { req ->
                seenCookies.set(seenCookies.get() + req.headers["cookie"])
                when (req.path) {
                    "/start" -> {
                        val target = "http://localhost:${req.port}/final"
                        MiniResponse(302, "", headers = mapOf("Location" to target))
                    }
                    "/final" -> MiniResponse(
                        status = 200,
                        body = "PK\u0003\u0004data",
                        contentType = "application/octet-stream",
                        headers = mapOf("Content-Disposition" to """attachment; filename="ok.3mf""""),
                    )
                    "/html" -> MiniResponse(200, "<html>login</html>", contentType = "text/html; charset=utf-8")
                    "/big" -> MiniResponse(200, "x".repeat(64), contentType = "application/octet-stream")
                    else -> MiniResponse(404, "missing")
                }
            }.use { server ->
                // Default production downloader blocks loopback and HTTP immediately.
                PublicFileDownloader().use { strict ->
                    val err = runCatching {
                        strict.downloadToTempFile("${server.baseUrl}/final", cacheDir)
                    }.exceptionOrNull()
                    assertTrue(err is PublicDownloadException)
                }

                PublicFileDownloader(maxBytes = 32L, allowPrivateForTest = true, allowHttpForTest = true).use { dl ->
                    val ok = dl.downloadToTempFile(
                        url = "${server.baseUrl}/start",
                        cacheDir = cacheDir,
                        cookieHeader = "sid=secret",
                    )
                    try {
                        assertEquals("ok.3mf", ok.filename)
                        assertEquals(8L, ok.byteCount)
                        // Initial 127.0.0.1 hop received cookie; redirected localhost hop did NOT.
                        assertEquals(listOf("sid=secret", null), seenCookies.get())
                    } finally {
                        ok.file.delete()
                    }

                    val htmlErr = runCatching {
                        dl.downloadToTempFile("${server.baseUrl}/html", cacheDir)
                    }.exceptionOrNull()
                    assertTrue(htmlErr is PublicDownloadException)

                    val bigErr = runCatching {
                        dl.downloadToTempFile("${server.baseUrl}/big", cacheDir)
                    }.exceptionOrNull()
                    assertTrue(bigErr is PublicDownloadException)
                }
                assertTrue("Temp files must be cleaned up on failure", cacheDir.listFiles().isNullOrEmpty())
            }
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun sanitizeFilename_andDataUrlDecoding_validateAndCleanUp() {
        assertEquals("my_file.zip", WebImportUrl.sanitizeFilename("../../my:file", "application/zip"))
        assertEquals("a%20b.stl", WebImportUrl.sanitizeFilename("a%20b.stl"))
        assertEquals("a b.stl", WebImportUrl.sanitizeFilename("a%20b.stl", decodePercent = true))
        assertEquals("pack.zip", WebImportUrl.sanitizeFilename("pack.zip", "application/zip"))
        assertEquals("model.3mf", WebImportUrl.sanitizeFilename("   ", "model/3mf"))

        assertTrue(WebImportUrl.isHtmlContentType("text/html; charset=utf-8"))
        assertTrue(WebImportUrl.isHtmlContentType("application/xhtml+xml"))
        assertFalse(WebImportUrl.isHtmlContentType("application/zip"))

        val cacheDir = Files.createTempDirectory("pb-data-url-test").toFile()
        try {
            // 1 byte -> "QQ==" (double padding), 2 bytes -> "QUI=" (single padding), 3 bytes -> "QUJD"
            for (text in listOf("A", "AB", "ABC", "PK\u0003\u0004hello-zip-world!")) {
                val b64 = text.encodeUtf8().base64()
                val decoded = WebImportUrl.writeDataUrlToTempFile(
                    raw = "data:application/zip;base64, $b64 \r\n",
                    cacheDir = cacheDir,
                    maxBytes = 64L,
                )
                try {
                    assertEquals("application/zip", decoded.mimeType)
                    assertEquals(text.toByteArray(Charsets.UTF_8).size.toLong(), decoded.byteCount)
                    assertEquals(text, decoded.file.readText(Charsets.UTF_8))
                } finally {
                    decoded.file.delete()
                }
            }

            // Percent-encoded padding (%3D).
            val pct = WebImportUrl.writeDataUrlToTempFile(
                raw = "data:;base64,QQ%3D%3D",
                cacheDir = cacheDir,
                maxBytes = 16L,
            )
            try {
                assertEquals("application/octet-stream", pct.mimeType)
                assertEquals("A", pct.file.readText(Charsets.UTF_8))
            } finally {
                pct.file.delete()
            }

            val oversized = "x".repeat(40).encodeUtf8().base64()
            val invalidInputs = listOf(
                "https://example.com/a.zip",
                "data:application/zip;base64",
                "data:text/plain,hello",
                "data:text/html;base64,${"<html></html>".encodeUtf8().base64()}",
                "data:application/xhtml+xml;charset=utf-8;base64,${"<html/>".encodeUtf8().base64()}",
                "data:application/zip;base64,",
                "data:application/zip;base64,   ",
                "data:application/zip;base64,$oversized",
                "data:application/zip;base64,QQ==QQ==",
                "data:application/zip;base64,!!!not-base64!!!",
            )
            for (bad in invalidInputs) {
                val err = runCatching {
                    WebImportUrl.writeDataUrlToTempFile(bad, cacheDir, maxBytes = 32L)
                }.exceptionOrNull()
                assertTrue("Expected PublicDownloadException for $bad, got $err", err is PublicDownloadException)
            }
            assertTrue("No temp files should remain after data: failures", cacheDir.listFiles().isNullOrEmpty())
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun blobDownloadBridge_streamsChunksAuthenticatesAndCleansUp() {
        val cacheDir = Files.createTempDirectory("pb-blob-bridge-test").toFile()
        try {
            val progress = mutableListOf<Pair<Long, Long>>()
            var completed: CompletedBlobDownload? = null
            var lastError: String? = null
            val bridge = BlobDownloadBridge(
                cacheDir = cacheDir,
                maxBytes = 32L,
                dispatch = { it() },
                onProgress = { w, t -> progress.add(w to t) },
                onComplete = { completed = it },
                onError = { lastError = it },
            )

            // Unsolicited callbacks are ignored.
            assertFalse(bridge.onStart("fake", "secret", 10L, "application/zip"))
            assertFalse(bridge.onChunk("fake", "secret", "QQ=="))
            bridge.onComplete("fake", "secret")
            bridge.onError("fake", "secret", "boom")
            assertNull(completed)
            assertNull(lastError)

            // Happy path across multiple chunks; blob MIME overrides generic octet-stream.
            val tok = bridge.begin(
                sourceUrl = "https://www.thingiverse.com/550e8400-e29b-41d4-a716-446655440000",
                pageUrl = "https://www.thingiverse.com/thing:12345",
                contentDisposition = """attachment; filename="../benchy.zip"""",
                mimeType = "application/octet-stream",
            )!!
            assertNull(bridge.begin("https://example.com/x", null, null, null))
            assertFalse(bridge.onStart(tok.id, "wrong-secret", 10L, "application/zip"))
            assertTrue(bridge.onStart(tok.id, tok.secret, 10L, "application/zip"))
            assertTrue(bridge.onChunk(tok.id, tok.secret, "PK\u0003\u00041".encodeUtf8().base64()))
            assertTrue(bridge.onChunk(tok.id, tok.secret, "23456".encodeUtf8().base64()))
            bridge.onComplete(tok.id, tok.secret)

            val done = completed!!
            assertEquals("benchy.zip", done.filename)
            assertEquals("application/zip", done.mimeType)
            assertEquals(10L, done.byteCount)
            assertEquals("https://www.thingiverse.com/thing:12345", done.downloadUrl)
            assertEquals("PK\u0003\u0004123456", done.file.readText(Charsets.UTF_8))
            assertTrue(progress.first() == 0L to 10L && progress.last() == 10L to 10L)

            val captured = CapturedWebDownload(
                downloadUrl = done.downloadUrl,
                pageUrl = done.pageUrl,
                filename = done.filename,
                mimeType = done.mimeType,
                contentLength = done.byteCount,
                cookieHeader = "top-secret-cookie",
                userAgent = null,
                localFile = done.file,
            )
            val repr = captured.toString()
            assertFalse("top-secret-cookie" in repr)
            assertFalse(done.file.name in repr)
            assertTrue("hasLocalFile=true" in repr)
            done.file.delete()

            // Initial non-generic MIME is preserved when blob MIME is octet-stream; UUID is not used as filename.
            completed = null
            val tokMime = bridge.begin(
                sourceUrl = "https://cdn.example.com/11111111-2222-3333-4444-555555555555",
                pageUrl = null,
                contentDisposition = null,
                mimeType = "application/zip",
            )!!
            assertTrue(bridge.onStart(tokMime.id, tokMime.secret, 2L, "application/octet-stream"))
            assertTrue(bridge.onChunk(tokMime.id, tokMime.secret, "PK".encodeUtf8().base64()))
            bridge.onComplete(tokMime.id, tokMime.secret)
            assertEquals("model.zip", completed!!.filename)
            completed!!.file.delete()

            // HTML MIME is rejected.
            lastError = null
            val tokHtml = bridge.begin("https://example.com/a", null, null, null)!!
            assertFalse(bridge.onStart(tokHtml.id, tokHtml.secret, 5L, "text/html; charset=utf-8"))
            assertNotNull(lastError)

            // Oversized totalBytes is rejected in onStart.
            lastError = null
            val tokBig = bridge.begin("https://example.com/a", null, null, null)!!
            assertFalse(bridge.onStart(tokBig.id, tokBig.secret, 100L, "application/zip"))
            assertNotNull(lastError)

            // Oversized cumulative chunk is rejected in onChunk and temp file is deleted.
            lastError = null
            val tokChunkBig = bridge.begin("https://example.com/a", null, null, null)!!
            assertTrue(bridge.onStart(tokChunkBig.id, tokChunkBig.secret, 10L, "application/zip"))
            assertFalse(bridge.onChunk(tokChunkBig.id, tokChunkBig.secret, "x".repeat(40).encodeUtf8().base64()))
            assertNotNull(lastError)

            // Malformed base64 cleans up temp file.
            lastError = null
            val tokBadB64 = bridge.begin("https://example.com/a", null, null, null)!!
            assertTrue(bridge.onStart(tokBadB64.id, tokBadB64.secret, 4L, "application/zip"))
            assertFalse(bridge.onChunk(tokBadB64.id, tokBadB64.secret, "not-valid-base64!!!"))
            assertNotNull(lastError)

            // cancel() deletes temp file silently and invalidates old token.
            lastError = null
            completed = null
            val tokCancel = bridge.begin("https://example.com/a", null, null, null)!!
            assertTrue(bridge.onStart(tokCancel.id, tokCancel.secret, 10L, "application/zip"))
            assertTrue(bridge.onChunk(tokCancel.id, tokCancel.secret, "hello".encodeUtf8().base64()))
            bridge.cancel()
            assertFalse(bridge.isActive())
            assertFalse(bridge.onChunk(tokCancel.id, tokCancel.secret, "world".encodeUtf8().base64()))
            bridge.onComplete(tokCancel.id, tokCancel.secret)
            assertNull(lastError)
            assertNull(completed)

            // onError cleans up temp file.
            lastError = null
            val tokErr = bridge.begin("https://example.com/a", null, null, null)!!
            assertTrue(bridge.onStart(tokErr.id, tokErr.secret, 4L, "application/zip"))
            bridge.onError(tokErr.id, tokErr.secret, "Network lost")
            assertEquals("Network lost", lastError)

            assertTrue("No temp files should remain after blob bridge tests", cacheDir.listFiles().isNullOrEmpty())

            // buildBlobReaderJs escapes quotes and newlines safely.
            val js = buildBlobReaderJs("blob:https://example.com/a'\"\\\n", "id-1", "sec-1", 1024)
            assertFalse("Raw newline must be escaped", '\n' in js)
            assertTrue(js.contains("blob:https://example.com/a'\\\"\\\\\\n"))
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    private data class MiniRequest(
        val method: String,
        val path: String,
        val query: String?,
        val headers: Map<String, String>,
        val body: ByteArray,
        val port: Int,
    )

    private data class MiniResponse(
        val status: Int,
        val body: String,
        val contentType: String = "application/json; charset=utf-8",
        val headers: Map<String, String> = emptyMap(),
    )

    private class MiniServer(private val handler: (MiniRequest) -> MiniResponse) : Closeable {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val baseUrl: String = "http://127.0.0.1:${socket.localPort}"
        private val worker = thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                try {
                    handle(client)
                } catch (_: Exception) {
                } finally {
                    runCatching { client.close() }
                }
            }
        }

        private fun handle(client: Socket) {
            val input = client.getInputStream()
            val reqLine = readLine(input) ?: return
            val parts = reqLine.split(' ')
            val method = parts.getOrElse(0) { "GET" }
            val target = parts.getOrElse(1) { "/" }
            val qIdx = target.indexOf('?')
            val path = if (qIdx >= 0) target.substring(0, qIdx) else target
            val query = if (qIdx >= 0) target.substring(qIdx + 1) else null
            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }
            val bodyBytes = when {
                headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> readChunked(input)
                headers["content-length"] != null -> readExact(input, headers["content-length"]!!.toIntOrNull() ?: 0)
                else -> ByteArray(0)
            }
            val resp = handler(MiniRequest(method, path, query, headers, bodyBytes, socket.localPort))
            val bytes = resp.body.toByteArray(Charsets.UTF_8)
            val head = buildString {
                append("HTTP/1.1 ").append(resp.status).append(" OK\r\n")
                append("Content-Type: ").append(resp.contentType).append("\r\n")
                append("Content-Length: ").append(bytes.size).append("\r\n")
                append("Connection: close\r\n")
                for ((k, v) in resp.headers) append(k).append(": ").append(v).append("\r\n")
                append("\r\n")
            }
            val out = client.getOutputStream()
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            if (method != "HEAD") out.write(bytes)
            out.flush()
        }

        private fun readLine(input: InputStream): String? {
            val out = ByteArrayOutputStream()
            var prev = -1
            var any = false
            while (true) {
                val b = input.read()
                if (b < 0) return if (any) out.toString("ISO-8859-1") else null
                any = true
                if (b == '\n'.code) {
                    val arr = out.toByteArray()
                    val len = if (prev == '\r'.code && arr.isNotEmpty()) arr.size - 1 else arr.size
                    return String(arr, 0, len, Charsets.ISO_8859_1)
                }
                out.write(b)
                prev = b
            }
        }

        private fun readExact(input: InputStream, count: Int): ByteArray {
            val buf = ByteArray(count)
            var off = 0
            while (off < count) {
                val n = input.read(buf, off, count - off)
                if (n < 0) break
                off += n
            }
            return if (off == count) buf else buf.copyOf(off)
        }

        private fun readChunked(input: InputStream): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val line = readLine(input) ?: break
                val size = line.substringBefore(';').trim().toIntOrNull(16) ?: break
                if (size <= 0) {
                    while (true) {
                        val trailer = readLine(input) ?: break
                        if (trailer.isEmpty()) break
                    }
                    break
                }
                out.write(readExact(input, size))
                readLine(input)
            }
            return out.toByteArray()
        }

        override fun close() {
            runCatching { socket.close() }
            worker.join(500)
        }
    }
}
