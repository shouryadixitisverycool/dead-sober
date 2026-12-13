package dev.deadsober.core.data

import dev.deadsober.core.data.osm.OverpassClient
import dev.deadsober.core.model.GeoBoundingBox
import dev.deadsober.core.model.PoiCategory
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.URLDecoder

class OverpassClientTest {
    private val box = GeoBoundingBox(
        minLat = 40.70,
        maxLat = 40.75,
        minLon = -74.00,
        maxLon = -73.95,
    )

    @Test
    fun defaultMirrorsAreTheThreePublicEndpoints() {
        assertEquals(
            listOf(
                "https://overpass-api.de/api/interpreter",
                "https://overpass.kumi.systems/api/interpreter",
                "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
            ),
            OverpassClient.DEFAULT_MIRRORS,
        )
    }

    @Test
    fun parsesNodesWaysBitmasksAndDropsIncompleteElements() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody(SAMPLE_BODY))
            val client = OverpassClient(mirrors = listOf(server.url("/api/interpreter").toString()))
            val pois = client.fetchPois(box)
            assertEquals(2, pois.size)

            val tap = pois.first { it.name == "Tap & Kettle" }
            assertEquals(101L, tap.id)
            assertEquals(PoiCategory.BAR_PUB.bitmask or PoiCategory.BREWERY.bitmask, tap.categoryBitmask)
            assertEquals(40.73, tap.latitude, 0.000001)
            assertEquals(-73.99, tap.longitude, 0.000001)
            assertEquals("10 Main St, New York", tap.address)
            assertEquals("Mo-Su 12:00-23:00", tap.openingHoursRaw)
            assertEquals("+1-212-555-0100", tap.phone)
            assertEquals("https://tap.example", tap.website)
            assertEquals(false, tap.isSeedData)

            val wine = pois.first { it.name == "Way Wine" }
            assertEquals(-202L, wine.id)
            assertEquals(PoiCategory.WINE_SHOP.bitmask, wine.categoryBitmask)
            assertEquals(40.731, wine.latitude, 0.000001)

            val recorded = server.takeRequest()
            assertEquals(OverpassClient.USER_AGENT, recorded.getHeader("User-Agent"))
            val decoded = URLDecoder.decode(recorded.body.readUtf8(), Charsets.UTF_8)
            assertTrue(decoded.contains("[out:json][timeout:20]"))
            assertTrue(decoded.contains("out center tags;"))
            assertTrue(decoded.contains("node[\"shop\"=\"alcohol\"]"))
            assertTrue(decoded.contains("way[\"amenity\"=\"pub\"]"))
            assertTrue(decoded.contains("way[\"craft\"=\"brewery\"]"))
            assertTrue(decoded.contains("node[\"amenity\"=\"fast_food\"]"))
            assertTrue(decoded.contains("node[\"shop\"=\"convenience\"]"))
            assertTrue(decoded.contains("node[\"amenity\"=\"cafe\"]"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failsOverWhenEarlierMirrorsReturn429And500() = runBlocking {
        val first = MockWebServer()
        val second = MockWebServer()
        val third = MockWebServer()
        listOf(first, second, third).forEach { it.start() }
        try {
            first.enqueue(MockResponse().setResponseCode(500).setBody("busy"))
            second.enqueue(MockResponse().setResponseCode(429).setBody("slow down"))
            third.enqueue(MockResponse().setResponseCode(200).setBody(SAMPLE_BODY))
            val client = OverpassClient(
                mirrors = listOf(
                    first.url("/api/interpreter").toString(),
                    second.url("/api/interpreter").toString(),
                    third.url("/api/interpreter").toString(),
                ),
            )
            val pois = client.fetchPois(box)
            assertEquals(2, pois.size)
            assertEquals(1, first.requestCount)
            assertEquals(1, second.requestCount)
            assertEquals(1, third.requestCount)
            assertEquals(OverpassClient.USER_AGENT, third.takeRequest().getHeader("User-Agent"))
        } finally {
            listOf(first, second, third).forEach { it.shutdown() }
        }
    }

    @Test
    fun http200RuntimeRemarkFailsOverToTheNextMirror() = runBlocking {
        val first = MockWebServer()
        val second = MockWebServer()
        first.start()
        second.start()
        try {
            first.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"remark":"runtime error: Query timed out"}"""),
            )
            second.enqueue(MockResponse().setResponseCode(200).setBody(SAMPLE_BODY))
            val client = OverpassClient(
                mirrors = listOf(
                    first.url("/api/interpreter").toString(),
                    second.url("/api/interpreter").toString(),
                ),
            )
            val pois = client.fetchPois(box)
            assertEquals(2, pois.size)
            assertEquals(1, first.requestCount)
            assertEquals(1, second.requestCount)
        } finally {
            first.shutdown()
            second.shutdown()
        }
    }

    @Test
    fun clientErrorDoesNotContinueToTheNextMirror() = runBlocking {
        val first = MockWebServer()
        val second = MockWebServer()
        first.start()
        second.start()
        try {
            first.enqueue(MockResponse().setResponseCode(400).setBody("bad query"))
            second.enqueue(MockResponse().setResponseCode(200).setBody(SAMPLE_BODY))
            val client = OverpassClient(
                mirrors = listOf(
                    first.url("/api/interpreter").toString(),
                    second.url("/api/interpreter").toString(),
                ),
            )
            try {
                client.fetchPois(box)
                fail("expected the 400 to fail the request")
            } catch (error: IOException) {
                assertTrue(error.message.orEmpty().contains("400"))
            }
            assertEquals(0, second.requestCount)
        } finally {
            first.shutdown()
            second.shutdown()
        }
    }

    private companion object {
        val SAMPLE_BODY = """
            {
              "elements": [
                {
                  "type": "node",
                  "id": 101,
                  "lat": 40.73,
                  "lon": -73.99,
                  "tags": {
                    "name": "Tap & Kettle",
                    "amenity": "pub",
                    "craft": "brewery",
                    "opening_hours": "Mo-Su 12:00-23:00",
                    "addr:housenumber": "10",
                    "addr:street": "Main St",
                    "addr:city": "New York",
                    "phone": "+1-212-555-0100",
                    "website": "https://tap.example"
                  }
                },
                {
                  "type": "node",
                  "id": 101,
                  "lat": 40.73,
                  "lon": -73.99,
                  "tags": {
                    "name": "Tap & Kettle",
                    "amenity": "pub",
                    "craft": "brewery"
                  }
                },
                {
                  "type": "way",
                  "id": 202,
                  "center": {"lat": 40.731, "lon": -73.989},
                  "tags": {"name": "Way Wine", "shop": "wine"}
                },
                {
                  "type": "node",
                  "id": 303,
                  "lat": 40.732,
                  "lon": -73.988,
                  "tags": {"amenity": "cafe"}
                },
                {
                  "type": "way",
                  "id": 404,
                  "tags": {"name": "No Center", "shop": "alcohol"}
                }
              ]
            }
        """.trimIndent()
    }
}
