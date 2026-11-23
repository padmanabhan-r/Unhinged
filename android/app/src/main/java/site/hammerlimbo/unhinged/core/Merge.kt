package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Keeping the log on this phone and the log in the person's account in step, both ways. Each phone keeps the
// fingerprint of every record as it last saw both sides agree (the base). Comparing each side with that tells
// which side changed, so a record deleted on one device is deleted on the other, and a record changed on both is
// settled by the later change. There is no Firebase in this file. Kept in step with web/src/lib/merge.ts.

/** What to put and what to remove on one side. */
data class Sides(val put: List<CloudRecord> = emptyList(), val remove: List<String> = emptyList()) {
    val isEmpty get() = put.isEmpty() && remove.isEmpty()
}

data class Merged(
    /** What to write on this phone. */
    val here: Sides,
    /** What to send to the account. */
    val there: Sides,
    /** The fingerprints both sides hold once those are done. */
    val base: Map<String, String>,
)

/** When a record was last changed, or made, for records from before changes were stamped. */
private fun CloudRecord.changed(): String =
    (json["changedAt"] as? JsonPrimitive)?.contentOrNull ?: (json["at"] as? JsonPrimitive)?.contentOrNull ?: ""

/**
 * Works out what each side needs so both hold the same records. [local] are this phone's records in the form
 * kept in the account (fingerprints compare those forms); [remote] are the account's; [base] is the fingerprint
 * of each record as both sides last held it.
 */
fun merge(local: List<CloudRecord>, remote: List<CloudRecord>, base: Map<String, String>): Merged {
    val herePut = mutableListOf<CloudRecord>()
    val hereRemove = mutableListOf<String>()
    val therePut = mutableListOf<CloudRecord>()
    val thereRemove = mutableListOf<String>()
    val next = linkedMapOf<String, String>()
    val mine = local.associateBy { it.id }
    val theirs = remote.associateBy { it.id }

    for (id in LinkedHashSet(mine.keys + theirs.keys)) {
        val l = mine[id]
        val r = theirs[id]
        val was = base[id]
        if (l != null && r != null) {
            val fl = fingerprint(l)
            val fr = fingerprint(r)
            if (fl == fr) next[id] = fl
            else if (was == fl || (was != fr && r.changed() > l.changed())) {
                // Changed only in the account, or changed on both and the account's change is the later one.
                herePut += r
                next[id] = fr
            } else {
                therePut += l
                next[id] = fl
            }
        } else if (l != null) {
            // Gone from the account after both had it: it was deleted on another device.
            if (was != null) hereRemove += id
            else {
                therePut += l
                next[id] = fingerprint(l)
            }
        } else if (r != null) {
            // Gone from here after both had it: it was deleted on this phone.
            if (was != null) thereRemove += id
            else {
                herePut += r
                next[id] = fingerprint(r)
            }
        }
    }
    return Merged(Sides(herePut, hereRemove), Sides(therePut, thereRemove), next)
}
