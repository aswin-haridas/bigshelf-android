package com.bigshelf.app

import com.bigshelf.app.ui.screens.tools.OrganizeKind
import com.bigshelf.app.ui.screens.tools.OrganizeQueue
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OrganizeQueueTest {
    @Test fun offersEveryKindBeforeRevisitingAnAvailableKind() {
        val queue = OrganizeQueue(Random(1))
        val first = queue.batches().last()
        assertEquals(OrganizeKind.entries.toSet(), first.toSet())
        assertNotEquals(OrganizeKind.entries, first)
        queue.consume(first, 0)
        for (index in 1 until first.size) {
            val pending = queue.batches().first()
            assertEquals(first[index], pending.first())
            queue.consume(pending, 0)
        }
        val refill = queue.batches().last()
        assertEquals(first.toSet(), refill.toSet())
        assertNotEquals(first, refill)
    }

    @Test fun fallsBackPastUnavailableKinds() {
        val queue = OrganizeQueue(Random(1))
        val order = queue.batches().last()
        queue.consume(order, 2)
        val (pending, fallback) = queue.batches()
        assertEquals(order.drop(3), pending)
        assertEquals(order.take(3).toSet(), fallback.toSet())
    }
}
