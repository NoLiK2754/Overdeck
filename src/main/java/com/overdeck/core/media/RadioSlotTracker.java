package com.overdeck.core.media;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Thread-safe pure-Java tracker that bounds the number of simultaneously active radio slots.
 */
public final class RadioSlotTracker<K> {
    public static final int DEFAULT_MAX_SLOTS = 2;

    private final int maxSlots;
    private final Set<K> active = new HashSet<>();

    public RadioSlotTracker() {
        this(DEFAULT_MAX_SLOTS);
    }

    public RadioSlotTracker(int maxSlots) {
        if (maxSlots < 1) {
            throw new IllegalArgumentException("maxSlots must be >= 1");
        }
        this.maxSlots = maxSlots;
    }

    public synchronized boolean tryAcquire(K key) {
        if (key == null) {
            return false;
        }
        if (active.contains(key)) {
            return true;
        }
        if (active.size() >= maxSlots) {
            return false;
        }
        active.add(key);
        return true;
    }

    public synchronized void release(K key) {
        if (key != null) {
            active.remove(key);
        }
    }

    public synchronized void retainIf(Predicate<K> isValid) {
        if (isValid == null) {
            return;
        }
        active.removeIf(key -> !isValid.test(key));
    }

    public synchronized void clear() {
        active.clear();
    }

    public synchronized int size() {
        return active.size();
    }

    public synchronized boolean contains(K key) {
        return key != null && active.contains(key);
    }
}
