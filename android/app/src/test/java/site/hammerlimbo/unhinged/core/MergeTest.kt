package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every row of the table in docs/specs/2026-11-23-sign-in-sync.md, the same cases as web/src/lib/merge.test.ts. */
class MergeTest {
    private fun rec(id: String, words: String, changedAt: String? = null) = CloudRecord(
        id,
        buildJsonObject {
            put("id", id)
            put("at", "2026-11-20T10:00:00.000Z")
            if (changedAt != null) put("changedAt", changedAt)
            put("words", words)
        },
    )

    private val fp = ::fingerprint

    @Test fun `in step, the same on both sides, whatever the base`() {
        val a = rec("a", "bench 4x8 @60")
        for (base in listOf(emptyMap(), mapOf("a" to fp(a)), mapOf("a" to "something else"))) {
            val m = merge(listOf(a), listOf(a), base)
            assertTrue(m.here.isEmpty && m.there.isEmpty)
            assertEquals(mapOf("a" to fp(a)), m.base)
        }
    }

    @Test fun `changed there, the account's record is taken here`() {
        val old = rec("a", "bench 4x8 @60")
        val changed = rec("a", "bench 4x8 @62.5", "2026-11-21T10:00:00.000Z")
        val m = merge(listOf(old), listOf(changed), mapOf("a" to fp(old)))
        assertEquals(listOf(changed), m.here.put)
        assertTrue(m.there.isEmpty)
        assertEquals(fp(changed), m.base["a"])
    }

    @Test fun `changed here, this phone's record is sent`() {
        val old = rec("a", "bench 4x8 @60")
        // Even when the account's copy looks later: the base says only this side changed.
        val changed = rec("a", "bench 4x8 @62.5", "2026-11-19T10:00:00.000Z")
        val m = merge(listOf(changed), listOf(old), mapOf("a" to fp(old)))
        assertEquals(listOf(changed), m.there.put)
        assertTrue(m.here.isEmpty)
        assertEquals(fp(changed), m.base["a"])
    }

    @Test fun `changed on both, the later change wins, either way round`() {
        val old = rec("a", "bench 4x8 @60")
        val mine = rec("a", "bench 4x8 @62.5", "2026-11-21T10:00:00.000Z")
        val theirs = rec("a", "bench 5x5 @65", "2026-11-21T11:00:00.000Z")
        val later = merge(listOf(mine), listOf(theirs), mapOf("a" to fp(old)))
        assertEquals(listOf(theirs), later.here.put)
        assertTrue(later.there.isEmpty)
        assertEquals(fp(theirs), later.base["a"])
        val earlier = merge(listOf(theirs), listOf(mine), mapOf("a" to fp(old)))
        assertEquals(listOf(theirs), earlier.there.put)
        assertTrue(earlier.here.isEmpty)
    }

    @Test fun `changed on both with no base, the later wins, and this phone's on a tie`() {
        val mine = rec("a", "bench 4x8 @62.5", "2026-11-21T10:00:00.000Z")
        val theirs = rec("a", "bench 5x5 @65", "2026-11-21T10:00:00.000Z")
        assertEquals(listOf(mine), merge(listOf(mine), listOf(theirs), emptyMap()).there.put)
        val later = rec("a", "bench 5x5 @65", "2026-11-21T12:00:00.000Z")
        assertEquals(listOf(later), merge(listOf(mine), listOf(later), emptyMap()).here.put)
    }

    @Test fun `a record from before changes were stamped is timed by when it was made`() {
        val made = rec("a", "bench 4x8 @60")
        val stamped = rec("a", "bench 4x8 @62.5", "2026-11-19T10:00:00.000Z")
        // 19 Nov is before the 20 Nov the unstamped one was made, so the unstamped one is later.
        assertEquals(listOf(made), merge(listOf(stamped), listOf(made), emptyMap()).here.put)
    }

    @Test fun `deleted there, deleted here`() {
        val a = rec("a", "bench 4x8 @60")
        val m = merge(listOf(a), emptyList(), mapOf("a" to fp(a)))
        assertEquals(listOf("a"), m.here.remove)
        assertTrue(m.there.isEmpty)
        assertEquals(emptyMap<String, String>(), m.base)
    }

    @Test fun `new here, sent`() {
        val a = rec("a", "bench 4x8 @60")
        val m = merge(listOf(a), emptyList(), emptyMap())
        assertEquals(listOf(a), m.there.put)
        assertTrue(m.here.isEmpty)
        assertEquals(fp(a), m.base["a"])
    }

    @Test fun `deleted here, deleted there`() {
        val a = rec("a", "bench 4x8 @60")
        val m = merge(emptyList(), listOf(a), mapOf("a" to fp(a)))
        assertEquals(listOf("a"), m.there.remove)
        assertTrue(m.here.isEmpty)
        assertEquals(emptyMap<String, String>(), m.base)
    }

    @Test fun `new there, added here`() {
        val a = rec("a", "bench 4x8 @60")
        val m = merge(emptyList(), listOf(a), emptyMap())
        assertEquals(listOf(a), m.here.put)
        assertTrue(m.there.isEmpty)
        assertEquals(fp(a), m.base["a"])
    }

    @Test fun `a base for a record gone from both sides is forgotten`() {
        assertEquals(emptyMap<String, String>(), merge(emptyList(), emptyList(), mapOf("a" to "x")).base)
    }

    @Test fun `a first sign-in with different logs on each side keeps the union`() {
        val phone = listOf(rec("p1", "ran 5k"), rec("p2", "bench 4x8 @60"), rec("both", "badminton 1 hr"))
        val web = listOf(rec("w1", "yoga 30 min"), rec("both", "badminton 1 hr"))
        val m = merge(phone, web, emptyMap())
        assertEquals(listOf("p1", "p2"), m.there.put.map { it.id })
        assertEquals(listOf("w1"), m.here.put.map { it.id })
        assertTrue(m.here.remove.isEmpty() && m.there.remove.isEmpty())
        assertEquals(setOf("both", "p1", "p2", "w1"), m.base.keys)
        // Applied on both sides, the two hold the same records, and a second merge has nothing to do.
        val here = phone + m.here.put
        val there = web + m.there.put
        assertEquals(here.map { it.id }.toSet(), there.map { it.id }.toSet())
        val again = merge(here, there, m.base)
        assertTrue(again.here.isEmpty && again.there.isEmpty)
    }

    @Test fun `settles, a second merge after applying the first has nothing to do`() {
        val phone = listOf(rec("p1", "ran 5k"), rec("gone", "old"))
        val web = listOf(rec("w1", "yoga 30 min"))
        val m = merge(phone, web, mapOf("gone" to fp(rec("gone", "old"))))
        assertEquals(listOf("gone"), m.here.remove)
        val here = phone.filter { it.id !in m.here.remove } + m.here.put
        val there = (web + m.there.put).filter { it.id !in m.there.remove }
        val again = merge(here, there, m.base)
        assertTrue(again.here.isEmpty && again.there.isEmpty)
    }
}
