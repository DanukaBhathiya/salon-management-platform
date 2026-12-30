package io.github.danukabhathiya.salon.authentication;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.danukabhathiya.salon.common.ApiException;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Counts attempts in this process only. Move to a shared store before running a second instance. */
@Component
class AttemptLimiter {

    private final Cache<String, Integer> attempts =
            Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(15)).maximumSize(100_000).build();

    void check(String key, int limit) {
        var count = attempts.getIfPresent(key);
        if (count != null && count >= limit) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many attempts. Please wait 15 minutes and try again.");
        }
    }

    void record(String key) {
        attempts.asMap().merge(key, 1, Integer::sum);
    }

    void reset(String key) {
        attempts.invalidate(key);
    }
}
