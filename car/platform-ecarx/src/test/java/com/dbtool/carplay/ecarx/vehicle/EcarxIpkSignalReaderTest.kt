package com.dbtool.carplay.ecarx.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EcarxIpkSignalReaderTest {
    private class FakeManager {
        var unregisteredCount = 0
        fun unregisterCallback(callback: Any) {
            unregisteredCount++
        }
    }

    @Test
    fun clearRemovesStaleValueSoSeedOrUpdateCanRecover() {
        val manager = FakeManager()
        val unregister = FakeManager::class.java.getMethod("unregisterCallback", Any::class.java)
        val subscription = EcarxIpkSignalReader.Subscription(manager, unregister)
        subscription.callback = Any()

        subscription.update(31538, 3)
        assertEquals(3, subscription.sample(31538))

        // Empty/error event clears cache instead of storing a permanent null wrapper.
        subscription.clear(31538)
        assertNull(subscription.sample(31538))

        // Fallback getter can seed a recovered value again.
        subscription.seed(31538, 3)
        assertEquals(3, subscription.sample(31538))

        // Seed must not overwrite an existing live value.
        subscription.update(31538, 0)
        subscription.seed(31538, 3)
        assertEquals(0, subscription.sample(31538))

        subscription.close()
        assertNull(subscription.sample(31538))
        assertEquals(1, manager.unregisteredCount)
    }
}
