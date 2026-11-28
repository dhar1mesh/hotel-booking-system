package com.rupeek.hotelbooking.domain.port;

import java.util.function.Supplier;

/**
 * Abstraction for mutually exclusive execution on shared room inventory.
 * Can be backed by in-memory striped locks or distributed locks in production.
 */
public interface InventoryLockManager {

    <T> T executeWithLock(String propertyId, String roomTypeId, Supplier<T> action);

    default void runWithLock(String propertyId, String roomTypeId, Runnable action) {
        executeWithLock(propertyId, roomTypeId, () -> {
            action.run();
            return null;
        });
    }
}
