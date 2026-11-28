package com.rupeek.hotelbooking.infrastructure.concurrency;

import com.rupeek.hotelbooking.domain.port.InventoryLockManager;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Striped lock manager serializing operations per (propertyId, roomTypeId) without global contention.
 */
public class StripedInventoryLockManager implements InventoryLockManager {

    private static final int STRIPE_COUNT = 1024;
    private final ReentrantLock[] stripes;

    public StripedInventoryLockManager() {
        this.stripes = new ReentrantLock[STRIPE_COUNT];
        for (int i = 0; i < STRIPE_COUNT; i++) {
            stripes[i] = new ReentrantLock();
        }
    }

    @Override
    public <T> T executeWithLock(String propertyId, String roomTypeId, Supplier<T> action) {
        ReentrantLock lock = lockFor(propertyId, roomTypeId);
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }

    private ReentrantLock lockFor(String propertyId, String roomTypeId) {
        String key = propertyId + "::" + roomTypeId;
        int index = (key.hashCode() & Integer.MAX_VALUE) % STRIPE_COUNT;
        return stripes[index];
    }
}
