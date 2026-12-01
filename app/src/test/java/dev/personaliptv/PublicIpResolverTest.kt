package dev.personaliptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublicIpResolverTest {
    @Test fun acceptsIpv4AndIpv6() {
        assertEquals("203.0.113.42", PublicIpResolver.parse("203.0.113.42\n"))
        assertEquals("2001:db8::1", PublicIpResolver.parse("2001:db8::1"))
    }

    @Test fun rejectsNonAddresses() {
        assertNull(PublicIpResolver.parse("provider.example.com"))
        assertNull(PublicIpResolver.parse("1.2.3.999"))
        assertNull(PublicIpResolver.parse("1.2.3.4?token=secret"))
    }
}
