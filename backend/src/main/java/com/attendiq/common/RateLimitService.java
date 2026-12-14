package com.attendiq.common;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RateLimitService {
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public void checkLimit(String key, int maxRequests, long windowSeconds) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(windowSeconds);
        buckets.compute(key, (ignored, existing) -> {
            Bucket bucket = existing == null ? new Bucket() : existing;
            while (!bucket.timestamps.isEmpty() && !bucket.timestamps.getFirst().isAfter(cutoff)) {
                bucket.timestamps.removeFirst();
            }
            if (bucket.timestamps.size() >= maxRequests) {
                throw new BusinessException("Too many requests. Please wait and try again.", HttpStatus.TOO_MANY_REQUESTS);
            }
            bucket.timestamps.addLast(now);
            bucket.expiresAt = now.plusSeconds(windowSeconds);
            return bucket;
        });
    }

    @Scheduled(fixedDelay = 300_000)
    void expireIdleBuckets() {
        Instant now = Instant.now();
        for (String key : buckets.keySet()) {
            buckets.computeIfPresent(key, (ignored, bucket) -> bucket.expiresAt.isAfter(now) ? bucket : null);
        }
    }

    private static final class Bucket {
        private final Deque<Instant> timestamps = new ArrayDeque<>();
        private Instant expiresAt;
    }
}
