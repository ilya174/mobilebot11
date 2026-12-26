package ru.ilya174.mobilebot11.core

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLlamaGatewaySecurityTest {
    @Test
    fun acceptsOnlyLoopbackBaseUrls() {
        assertEquals(
            "http://127.0.0.1:8080",
            LocalLlamaGatewaySecurity.validateBaseUrl("http://127.0.0.1:8080/")
        )
        assertEquals(
            "http://localhost:8080",
            LocalLlamaGatewaySecurity.validateBaseUrl("http://localhost:8080")
        )
        assertEquals(
            "http://[::1]:8080",
            LocalLlamaGatewaySecurity.validateBaseUrl("http://[::1]:8080")
        )
    }

    @Test
    fun rejectsRemoteHostsAndNonHttpSchemes() {
        listOf(
            "https://127.0.0.1:8080",
            "http://example.com:8080",
            "http://localhost.attacker.example:8080",
            "http://127.0.0.1.attacker.example:8080",
            "ftp://127.0.0.1:8080",
            "http://0.0.0.0:8080",
            "127.0.0.1:8080"
        ).forEach { address ->
            assertThrows(IllegalArgumentException::class.java) {
                LocalLlamaGatewaySecurity.validateBaseUrl(address)
            }
        }
    }

    @Test
    fun rejectsCredentialsQueryAndArbitraryBasePaths() {
        listOf(
            "http://user@127.0.0.1:8080",
            "http://127.0.0.1:8080/path",
            "http://127.0.0.1:8080?target=example.com",
            "http://127.0.0.1:8080#fragment"
        ).forEach { address ->
            assertThrows(IllegalArgumentException::class.java) {
                LocalLlamaGatewaySecurity.validateBaseUrl(address)
            }
        }
    }

    @Test
    fun allowsOnlyExpectedMethodsAndEndpoints() {
        assertTrue(LocalLlamaGatewaySecurity.isAllowedRequest("/v1/models", "GET"))
        assertTrue(LocalLlamaGatewaySecurity.isAllowedRequest("/v1/chat/completions", "POST"))
        assertFalse(LocalLlamaGatewaySecurity.isAllowedRequest("/v1/models", "POST"))
        assertFalse(LocalLlamaGatewaySecurity.isAllowedRequest("/v1/chat/completions", "GET"))
        assertFalse(LocalLlamaGatewaySecurity.isAllowedRequest("/admin", "GET"))
    }

    @Test
    fun validatesRequestBodySizeBoundary() {
        LocalLlamaGatewaySecurity.validateRequestSize(LocalLlamaGatewaySecurity.MAX_REQUEST_BYTES)
        assertThrows(IllegalArgumentException::class.java) {
            LocalLlamaGatewaySecurity.validateRequestSize(LocalLlamaGatewaySecurity.MAX_REQUEST_BYTES + 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LocalLlamaGatewaySecurity.validateRequestSize(-1)
        }
    }

    @Test
    fun readsUpToLimitAndRejectsLimitPlusOne() {
        assertArrayEquals(
            byteArrayOf(1, 2, 3),
            LocalLlamaGatewaySecurity.readLimited(ByteArrayInputStream(byteArrayOf(1, 2, 3)), 3)
        )
        assertThrows(IllegalStateException::class.java) {
            LocalLlamaGatewaySecurity.readLimited(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), 3)
        }
    }

    @Test
    fun rejectsNegativeReadLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            LocalLlamaGatewaySecurity.readLimited(ByteArrayInputStream(byteArrayOf(1)), -1)
        }
    }
}
