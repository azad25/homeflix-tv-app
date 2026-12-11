package com.homeflix.tv.util

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ServerDiscoveryTest {
    private val reply = """{"service":"homeflix","name":"Living room","port":8252,"api_path":"/api"}"""

    @Test
    fun buildsTheAddressFromWhereTheReplyCameFrom() {
        val found = ServerDiscovery.parseReply(reply, "192.168.0.109")
        assertEquals(ServerDiscovery.Found("Living room", "http://192.168.0.109:8252/api"), found)
    }

    @Test
    fun usesTheServersPort() {
        val found = ServerDiscovery.parseReply(reply.replace("8252", "9000"), "/10.0.0.7")
        assertEquals("http://10.0.0.7:9000/api", found?.apiBase)
    }

    @Test
    fun fallsBackToTheAddressWhenTheServerHasNoName() {
        val found = ServerDiscovery.parseReply("""{"service":"homeflix","port":8252}""", "10.0.0.7")
        assertEquals("10.0.0.7", found?.name)
    }

    @Test
    fun ignoresAnythingThatIsNotAHomeFlixAnswer() {
        assertNull(ServerDiscovery.parseReply("hello", "10.0.0.7"))
        assertNull(ServerDiscovery.parseReply("""{"service":"jellyfin","port":8096}""", "10.0.0.7"))
        assertNull(ServerDiscovery.parseReply("""{"service":"homeflix"}""", "10.0.0.7"))
        assertNull(ServerDiscovery.parseReply("""{"service":"homeflix","port":0}""", "10.0.0.7"))
        assertNull(ServerDiscovery.parseReply("""{"service":"homeflix","port":70000}""", "10.0.0.7"))
        assertNull(ServerDiscovery.parseReply("""{"service":"homeflix","port":"abc"}""", "10.0.0.7"))
        assertNull(ServerDiscovery.parseReply(reply, ""))
    }
}
