package dev.axtell.kimaiwidget.api

import dev.axtell.kimaiwidget.Fixtures
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KimaiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: KimaiClient

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        client = KimaiClient(server.url("/kimai/"), "test-token")
    }

    @After fun tearDown() { server.shutdown() }

    @Test fun sendsBearerTokenAndParses() = runTest {
        server.enqueue(MockResponse().setBody(Fixtures.read("active.json")))
        val r = client.active()
        assertTrue(r is ApiResult.Ok)
        val req = server.takeRequest()
        assertEquals("Bearer test-token", req.getHeader("Authorization"))
        assertEquals("/kimai/api/timesheets/active", req.path)
    }

    @Test fun weekQueryUsesLocalDateTimes() = runTest {
        server.enqueue(MockResponse().setBody("[]"))
        client.timesheets("2026-12-14T00:00:00", "2026-12-21T00:00:00")
        val url = server.takeRequest().requestUrl!!
        assertEquals("2026-12-14T00:00:00", url.queryParameter("begin"))
        assertEquals("2026-12-21T00:00:00", url.queryParameter("end"))
        assertEquals("true", url.queryParameter("full"))
    }

    @Test fun startPostsProjectAndActivity() = runTest {
        server.enqueue(MockResponse().setBody("""{"id":9,"begin":"2026-12-20T01:47:00+0000","end":null,"project":1,"activity":2}"""))
        val r = client.start(1, 2)
        assertEquals(9, r.getOrNull()?.id)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("""{"project":1,"activity":2}""", req.body.readUtf8())
    }

    @Test fun stopPatches() = runTest {
        server.enqueue(MockResponse().setBody("""{"id":9,"begin":"2026-12-20T01:47:00+0000","end":"2026-12-20T02:47:00+0000","duration":3600}"""))
        client.stop(9)
        val req = server.takeRequest()
        assertEquals("PATCH", req.method)
        assertEquals("/kimai/api/timesheets/9/stop", req.path)
    }

    @Test fun mapsErrors() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(ApiResult.Failure(ApiError.Unauthorized), client.active())
        server.enqueue(MockResponse().setResponseCode(403))
        assertEquals(ApiResult.Failure(ApiError.Forbidden), client.active())
        server.enqueue(MockResponse().setResponseCode(400).setBody(Fixtures.read("error-400.json")))
        val rej = client.start(1, 0) as ApiResult.Failure
        assertTrue((rej.error as ApiError.Rejected).message.startsWith("An activity needs to be selected."))
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"code":503,"message":"Maintenance"}"""))
        assertEquals(ApiResult.Failure(ApiError.Server(503, "Maintenance")), client.active())
        server.enqueue(MockResponse().setBody("<html><body>Login</body></html>"))
        assertTrue((client.active() as ApiResult.Failure).error is ApiError.BadResponse)
    }

    @Test fun offlineWhenServerGone() = runTest {
        val url = server.url("/")
        server.shutdown()
        val r = KimaiClient(url, "t").active()
        assertTrue((r as ApiResult.Failure).error is ApiError.Offline)
    }

    @Test fun normalizesWhatPeopleType() {
        assertEquals("https://kimai.example.com/", KimaiClient.normalizeBaseUrl("kimai.example.com").toString())
        assertEquals("https://kimai.example.com/", KimaiClient.normalizeBaseUrl(" https://kimai.example.com/api/ ").toString())
        assertEquals("https://example.com/kimai", KimaiClient.normalizeBaseUrl("https://example.com/kimai/").toString())
        assertEquals("http://10.0.2.2:8001/", KimaiClient.normalizeBaseUrl("http://10.0.2.2:8001").toString())
        assertNull(KimaiClient.normalizeBaseUrl(""))
        assertNull(KimaiClient.normalizeBaseUrl("ftp://x"))
    }
}
