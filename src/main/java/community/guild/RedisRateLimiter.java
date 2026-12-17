package community.guild;

import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class RedisRateLimiter {
    private static final String WINDOW_SECONDS = "60";
    private static final RedisScript<Long> CHECK = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[2]) end
            if count <= tonumber(ARGV[1]) then return 0 end
            return math.max(1, math.ceil(redis.call('PTTL', KEYS[1]) / 1000))
            """, Long.class);

    private final OptionalRedis redis;

    RedisRateLimiter(OptionalRedis redis) {
        this.redis = redis;
    }

    long retryAfter(String route, String address) {
        if (!redis.enabled()) return 0;
        int limit = switch (route) {
            case "/api/auth/code" -> 12;
            case "/api/jobs" -> 30;
            case "/api/life/generate" -> 30;
            default -> 0;
        };
        if (limit == 0) return 0;
        String key = "guild:v1:rate:POST:" + route + ":" + address;
        Long seconds = redis.execute(client -> client.execute(CHECK, List.of(key), String.valueOf(limit), WINDOW_SECONDS));
        return seconds == null ? 0 : seconds;
    }
}
