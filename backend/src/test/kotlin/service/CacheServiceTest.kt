package service

import database.CacheDatabase
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals

class CacheServiceTest {
    @Test fun concurrentStoresKeepEachResponseAndReplaceDuplicateKeys() {
        val dir = Files.createTempDirectory("sudoku-cache").toFile()
        val pool = Executors.newFixedThreadPool(8)
        try {
            CacheDatabase.initialize(dir.resolve("test.db").path)
            val cache = CacheService()
            val endpoint = "/api/techniques/find"
            val writes = (1..64).map { i ->
                pool.submit {
                    cache.storeCachedResponse(endpoint, "request-$i", "response-$i")
                    cache.storeCachedResponse(endpoint, "shared", "value-$i")
                }
            }
            writes.forEach { it.get() }
            for (i in 1..64) assertEquals("response-$i", cache.getCachedResponse(endpoint, "request-$i"))
            cache.storeCachedResponse(endpoint, "shared", "last")
            assertEquals("last", cache.getCachedResponse(endpoint, "shared"))
            assertEquals(65L, cache.getCacheStats().totalEntries)
        } finally {
            pool.shutdownNow()
            dir.deleteRecursively()
        }
    }
}
