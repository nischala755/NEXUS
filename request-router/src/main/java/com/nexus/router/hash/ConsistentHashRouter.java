package com.nexus.router.hash;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.springframework.stereotype.Component;

@Component
public class ConsistentHashRouter {

    public static final int VIRTUAL_NODES = 150;

    private final TreeMap<Long, WorkerInfo> ring = new TreeMap<>();
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public void addWorker(WorkerInfo worker) {
        lock.writeLock().lock();
        try {
            for (int i = 0; i < VIRTUAL_NODES; i++) {
                ring.put(hash(worker.workerId() + "-" + i), worker);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void removeWorker(String workerId) {
        lock.writeLock().lock();
        try {
            for (int i = 0; i < VIRTUAL_NODES; i++) {
                ring.remove(hash(workerId + "-" + i));
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void replaceWorkers(Collection<WorkerInfo> workers) {
        lock.writeLock().lock();
        try {
            ring.clear();
            for (WorkerInfo worker : workers) {
                for (int i = 0; i < VIRTUAL_NODES; i++) {
                    ring.put(hash(worker.workerId() + "-" + i), worker);
                }
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public WorkerInfo getWorker(String modelId) {
        lock.readLock().lock();
        try {
            List<Map.Entry<Long, WorkerInfo>> matchingEntries = ring.entrySet().stream()
                    .filter(entry -> entry.getValue().modelId().equals(modelId))
                    .sorted(Comparator.comparingLong(Map.Entry::getKey))
                    .toList();

            if (matchingEntries.isEmpty()) {
                matchingEntries = ring.entrySet().stream()
                        .sorted(Comparator.comparingLong(Map.Entry::getKey))
                        .toList();
                if (matchingEntries.isEmpty()) {
                    return null;
                }
            }

            long requestHash = hash(modelId);
            for (Map.Entry<Long, WorkerInfo> entry : matchingEntries) {
                if (entry.getKey() >= requestHash) {
                    return entry.getValue();
                }
            }
            return matchingEntries.get(0).getValue();
        } finally {
            lock.readLock().unlock();
        }
    }

    public List<WorkerInfo> snapshotWorkers() {
        lock.readLock().lock();
        try {
            return new ArrayList<>(ring.values().stream().distinct().toList());
        } finally {
            lock.readLock().unlock();
        }
    }

    public static long hash(String key) {
        byte[] data = key.getBytes(StandardCharsets.UTF_8);
        int length = data.length;
        int seed = 0;
        int c1 = 0xcc9e2d51;
        int c2 = 0x1b873593;
        int h1 = seed;
        int roundedEnd = length & 0xfffffffc;

        for (int i = 0; i < roundedEnd; i += 4) {
            int k1 = (data[i] & 0xff)
                    | ((data[i + 1] & 0xff) << 8)
                    | ((data[i + 2] & 0xff) << 16)
                    | (data[i + 3] << 24);
            k1 *= c1;
            k1 = Integer.rotateLeft(k1, 15);
            k1 *= c2;

            h1 ^= k1;
            h1 = Integer.rotateLeft(h1, 13);
            h1 = h1 * 5 + 0xe6546b64;
        }

        int k1 = 0;
        switch (length & 0x03) {
            case 3:
                k1 = (data[roundedEnd + 2] & 0xff) << 16;
            case 2:
                k1 |= (data[roundedEnd + 1] & 0xff) << 8;
            case 1:
                k1 |= (data[roundedEnd] & 0xff);
                k1 *= c1;
                k1 = Integer.rotateLeft(k1, 15);
                k1 *= c2;
                h1 ^= k1;
                break;
            default:
                break;
        }

        h1 ^= length;
        h1 ^= h1 >>> 16;
        h1 *= 0x85ebca6b;
        h1 ^= h1 >>> 13;
        h1 *= 0xc2b2ae35;
        h1 ^= h1 >>> 16;

        return Integer.toUnsignedLong(h1);
    }

    public NavigableMap<Long, WorkerInfo> snapshotRing() {
        lock.readLock().lock();
        try {
            return new TreeMap<>(ring);
        } finally {
            lock.readLock().unlock();
        }
    }
}
