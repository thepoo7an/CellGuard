package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.core.security.HttpsEndpointPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpsEndpointPolicyTest {
  @Test
  fun acceptsOnlyWellFormedHttpsEndpoints() {
    assertTrue(HttpsEndpointPolicy.isAllowed("https://example.com/probe?size=1"))
    assertTrue(HttpsEndpointPolicy.isAllowed("  https://1.1.1.1/cdn-cgi/trace  "))

    assertFalse(HttpsEndpointPolicy.isAllowed("http://example.com/probe"))
    assertFalse(HttpsEndpointPolicy.isAllowed("ftp://example.com/file"))
    assertFalse(HttpsEndpointPolicy.isAllowed("https://user:secret@example.com/probe"))
    assertFalse(HttpsEndpointPolicy.isAllowed("example.com/probe"))
    assertFalse(HttpsEndpointPolicy.isAllowed("not a url"))
    assertFalse(HttpsEndpointPolicy.isAllowed(""))
  }

  @Test
  fun invalidOrCleartextSavedValueFallsBackToSecureDefault() {
    val default = "https://example.com/default"

    assertEquals(default, HttpsEndpointPolicy.allowedOrDefault("http://legacy.example/probe", default))
    assertEquals("https://example.com/custom", HttpsEndpointPolicy.allowedOrDefault(" https://example.com/custom ", default))
  }
}
