package community.guild;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Component
class JobFeedCache {
    private static final List<String> KEY = List.of("guild:v1:jobs:public");
    private static final String LOADING = "loading:";
    private static final String TTL_SECONDS = "30";
    private static final RedisScript<String> GET_OR_RESERVE = RedisScript.of("""
            local value = redis.call('GET', KEYS[1])
            if value then return value end
            redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
            return ARGV[1]
            """, String.class);
    private static final RedisScript<Long> FILL = RedisScript.of("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[1], ARGV[2], 'EX', ARGV[3])
            return 1
            """, Long.class);

    private final OptionalRedis redis;
    private final ObjectMapper mapper;
    private final ObjectReader reader;
    private volatile boolean invalidationPending;

    JobFeedCache(OptionalRedis redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
        this.reader = mapper.readerForListOf(Board.Job.class);
    }

    List<Board.Job> get(Supplier<List<Board.Job>> load) {
        if (!redis.enabled() || (invalidationPending && !clearPending())) return load.get();
        String reservation = LOADING + UUID.randomUUID();
        String value = redis.execute(client -> client.execute(GET_OR_RESERVE, KEY, reservation, TTL_SECONDS));
        if (value == null) return load.get();
        if (!value.startsWith(LOADING)) {
            try {
                return reader.readValue(value);
            } catch (JsonProcessingException ex) {
                invalidate();
                return load.get();
            }
        }
        List<Board.Job> jobs = load.get();
        try {
            String json = mapper.writeValueAsString(jobs);
            // A committed write can delete the reservation while this reader is loading from MySQL.
            redis.execute(client -> client.execute(FILL, KEY, value, json, TTL_SECONDS));
        } catch (JsonProcessingException ex) {
            invalidate();
        }
        return jobs;
    }

    void invalidateAfterCommit() {
        if (!redis.enabled()) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidate();
                }
            });
        } else {
            invalidate();
        }
    }

    private synchronized void invalidate() {
        invalidationPending = true;
        clearPending();
    }

    private synchronized boolean clearPending() {
        if (!invalidationPending) return true;
        if (redis.execute(client -> client.delete(KEY.getFirst())) == null) return false;
        invalidationPending = false;
        return true;
    }
}
