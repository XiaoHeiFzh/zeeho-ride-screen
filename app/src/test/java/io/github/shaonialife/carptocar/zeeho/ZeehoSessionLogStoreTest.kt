package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZeehoSessionLogStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun `source and dashboard events keep their order and stage filter`() {
        val store = ZeehoSessionLogStore(temp.newFolder())
        val id = store.begin("本次连接")
        store.append("源端", "取流开始")
        store.append("仪表端", "连接仪表")
        store.end()
        store.flush()
        val all = store.read(id)
        assertTrue(all.indexOf("取流开始") < all.indexOf("连接仪表"))
        assertTrue(store.read(id, "源端").contains("取流开始"))
        assertFalse(store.read(id, "源端").contains("连接仪表"))
        store.close()
    }

    @Test fun `store redacts secrets even when caller forgets`() {
        val store = ZeehoSessionLogStore(temp.newFolder())
        val id = store.begin("test")
        store.append("源端", "ssid=HOME password=secret IP=192.168.0.1 huid=ABCDEF MAC aa:bb:cc:dd:ee:ff")
        store.flush()
        val log = store.read(id)
        listOf("HOME", "secret", "192.168.0.1", "ABCDEF", "aa:bb:cc:dd:ee:ff")
            .forEach { assertFalse(log.contains(it)) }
        store.close()
    }

    @Test fun `quoted keys multiword secrets and ipv6 are removed from saved and exported text`() {
        val store = ZeehoSessionLogStore(temp.newFolder())
        val id = store.begin("test")
        store.append("源端", "ssid=\"Garage Network\" {\"password\":\"secret phrase\"} IPv6=fe80::1")
        store.flush()
        val saved = store.read(id)
        val recent = ZeehoSessionLogStore.redact("ssid=\"Garage Network\" {\"password\":\"secret phrase\"} IPv6=fe80::1")
        listOf(saved, recent).forEach { text ->
            listOf("Garage", "Network", "secret", "phrase", "fe80::1").forEach { assertFalse(text.contains(it)) }
        }
        store.close()
    }

    @Test fun `expired session is hidden on read without a new write`() {
        var now = 1_000_000_000L
        val store = ZeehoSessionLogStore(temp.newFolder(), { now }, maxAgeMillis = 1_000)
        val id = store.begin("test")
        store.append("源端", "old session")
        store.end(); store.flush()
        now += 2_000
        assertTrue(store.list().isEmpty())
        assertEquals("", store.read(id))
        store.close()
    }

    @Test fun `old sessions are removed by count and age`() {
        var now = 1_000_000_000L
        val store = ZeehoSessionLogStore(temp.newFolder(), { now }, maxSessions = 2,
            maxAgeMillis = 1_000, maxBytes = 5_000)
        val first = store.begin("first"); store.end(); store.flush()
        now += 200
        store.begin("second"); store.end(); store.flush()
        now += 200
        store.begin("third"); store.end(); store.flush()
        assertEquals(2, store.list().size)
        assertFalse(store.list().any { it.id == first })
        now += 2_000
        store.begin("new"); store.end(); store.flush()
        assertEquals(1, store.list().size)
        store.close()
    }

    @Test fun `total file bytes remain bounded`() {
        val store = ZeehoSessionLogStore(temp.newFolder(), maxSessions = 20,
            maxAgeMillis = 7 * 86_400_000L, maxBytes = 600)
        repeat(5) {
            store.begin("session")
            store.append("源端", "message=" + "a".repeat(200))
            store.end()
        }
        store.flush()
        val bytes = store.list().sumOf { it.bytes }
        assertTrue(bytes <= 600)
        store.close()
    }
}
