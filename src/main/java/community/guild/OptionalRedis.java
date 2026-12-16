package community.guild;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.function.Function;

@Component
class OptionalRedis {
    private static final Logger log = LoggerFactory.getLogger(OptionalRedis.class);
    private final StringRedisTemplate redis;
    private final boolean enabled;
    private volatile long retryAfterMillis;

    OptionalRedis(StringRedisTemplate redis, @Value("${guild.redis.enabled}") boolean enabled) {
        this.redis = redis;
        this.enabled = enabled;
    }

    boolean enabled() {
        return enabled;
    }

    // A null return lets callers continue with their existing MySQL or in-memory path.
    <T> T execute(Function<StringRedisTemplate, T> operation) {
        if (!enabled || System.currentTimeMillis() < retryAfterMillis) return null;
        try {
            return operation.apply(redis);
        } catch (DataAccessException ex) {
            pause();
            return null;
        }
    }

    private synchronized void pause() {
        long now = System.currentTimeMillis();
        if (now < retryAfterMillis) return;
        retryAfterMillis = now + TimeUnit.SECONDS.toMillis(5);
        log.warn("Redis is unavailable; using MySQL and local limits for 5 seconds");
    }
}
