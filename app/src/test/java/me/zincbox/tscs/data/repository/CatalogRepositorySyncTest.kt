package me.zincbox.tscs.data.repository

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.Json
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.log.LogEngine
import me.zincbox.tscs.data.cache.CatalogSnapshotCache
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.CatalogResponse
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class CatalogRepositorySyncTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private lateinit var cacheDir: File
    private lateinit var cache: CatalogSnapshotCache
    private lateinit var server: MockWebServer
    private lateinit var repository: CatalogRepository

    private val oldCatalog = CatalogResponse(
        protocolVersion = "2.2",
        packages = listOf(
            CatalogPackageDto(identifier = "old", uploader = "old@example.com", nameLo = "Old"),
        ),
    )
    private val newCatalog = CatalogResponse(
        protocolVersion = "2.2",
        packages = listOf(
            CatalogPackageDto(identifier = "new", uploader = "new@example.com", nameLo = "New"),
        ),
    )

    @Before
    fun setUp() {
        AppLog.replaceEngine(LogEngine(emptyList()))
        cacheDir = tempFolder.newFolder("catalog-cache")
        cache = CatalogSnapshotCache(cacheDir, json)
        server = MockWebServer()
        server.start()
        repository = CatalogRepository(OkHttpClient(), cache, json)
        repository.updateFromDiscovery(
            SourceDiscoveryResult(
                activeSource = ActiveSource(apiUrl = server.url("/").toString().trimEnd('/')),
                endpoints = ServiceEndpoints(),
                protocolVersion = "2.2",
            )
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        AppLog.replaceEngine(null)
    }

    private fun catalogJson(catalog: CatalogResponse): String =
        json.encodeToString(CatalogResponse.serializer(), catalog)

    private fun snapshotFile() = File(cacheDir, "catalog_snapshot.json")

    @Test
    fun `304 with a snapshot that vanishes recovers with one unconditional retry`() = runBlocking {
        cache.writeSnapshot(oldCatalog, "\"v1\"")
        val attempts = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (attempts.getAndIncrement()) {
                    0 -> {
                        snapshotFile().writeText("{broken")
                        MockResponse().setResponseCode(304).setHeader("ETag", "\"v1\"")
                    }
                    else -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("ETag", "\"v2\"")
                        .setBody(catalogJson(newCatalog))
                }
            }
        }

        val result = repository.syncCatalog()

        assertTrue(result is CatalogRepository.SyncResult.Fresh)
        assertEquals(2, attempts.get())
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-None-Match"))
        assertNull(server.takeRequest().getHeader("If-None-Match"))
        assertEquals("new", cache.readSnapshot()?.packages?.single()?.identifier)
        assertEquals("\"v2\"", cache.readEtag())
    }

    @Test
    fun `304 with no cached snapshot never sends a conditional request in the first place`() = runBlocking {
        cache.writeSnapshot(oldCatalog, "\"v1\"")
        assertTrue(snapshotFile().delete())
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("ETag", "\"v2\"")
                .setBody(catalogJson(newCatalog))
        )

        val result = repository.syncCatalog()

        assertTrue(result is CatalogRepository.SyncResult.Fresh)
        assertNull(server.takeRequest().getHeader("If-None-Match"))
        assertEquals("\"v2\"", cache.readEtag())
    }

    @Test
    fun `a second 304 ends with an error instead of looping`() = runBlocking {
        cache.writeSnapshot(oldCatalog, "\"v1\"")
        val attempts = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                attempts.incrementAndGet()
                snapshotFile().writeText("{broken")
                return MockResponse().setResponseCode(304)
            }
        }

        val result = repository.syncCatalog()

        assertTrue(result is CatalogRepository.SyncResult.Error)
        assertEquals(2, attempts.get())
        assertNull(cache.readEtag())
        assertNull(cache.readSnapshot())
    }

    @Test
    fun `a fresh response without an ETag clears the previous validator`() = runBlocking {
        cache.writeSnapshot(oldCatalog, "\"old\"")
        server.enqueue(MockResponse().setResponseCode(200).setBody(catalogJson(newCatalog)))

        val result = repository.syncCatalog()

        assertTrue(result is CatalogRepository.SyncResult.Fresh)
        assertEquals("\"old\"", server.takeRequest().getHeader("If-None-Match"))
        assertNull(cache.readEtag())
        assertEquals("new", cache.readSnapshot()?.packages?.single()?.identifier)
    }

    @Test
    fun `concurrent sync requests are serialized and finish with a matching cache pair`() = runBlocking {
        val active = AtomicInteger(0)
        val maxActive = AtomicInteger(0)
        val sequence = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                maxActive.accumulateAndGet(active.incrementAndGet()) { a, b -> maxOf(a, b) }
                try {
                    Thread.sleep(100)
                    val seq = sequence.incrementAndGet()
                    val catalog = if (seq == 1) oldCatalog else newCatalog
                    return MockResponse()
                        .setResponseCode(200)
                        .setHeader("ETag", "\"seq-$seq\"")
                        .setBody(catalogJson(catalog))
                } finally {
                    active.decrementAndGet()
                }
            }
        }

        val results = listOf(
            async { repository.syncCatalog() },
            async { repository.syncCatalog() },
        ).awaitAll()

        assertTrue(results.all { it is CatalogRepository.SyncResult.Fresh })
        assertEquals(1, maxActive.get())
        assertEquals(2, sequence.get())
        assertEquals("new", cache.readSnapshot()?.packages?.single()?.identifier)
        assertEquals("\"seq-2\"", cache.readEtag())
        assertTrue(cacheDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }
}
