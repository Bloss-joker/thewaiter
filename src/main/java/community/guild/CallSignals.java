package community.guild;

import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static community.guild.Messaging.Signal;

/** One-shot WebRTC signaling for this single-node server. No audio or SDP goes to MySQL. */
@Component
@EnableScheduling
class CallSignals {
    private record Pending(Signal signal, long expiresAt) {}
    private final Map<Long, ArrayDeque<Pending>> queues = new HashMap<>();

    synchronized void offer(long recipient, Signal signal) {
        var queue = queues.computeIfAbsent(recipient, key -> new ArrayDeque<>());
        if (queue.size() >= 20) queue.removeFirst();
        queue.addLast(new Pending(signal, System.currentTimeMillis() + 40_000));
    }

    synchronized List<Signal> take(long recipient) {
        var queue = queues.remove(recipient);
        if (queue == null) return List.of();
        long now = System.currentTimeMillis();
        return queue.stream().filter(p -> p.expiresAt() > now).map(Pending::signal).toList();
    }

    @Scheduled(fixedDelay = 5_000)
    synchronized void expire() {
        long now = System.currentTimeMillis();
        queues.values().removeIf(queue -> {
            while (!queue.isEmpty() && queue.getFirst().expiresAt() <= now) queue.removeFirst();
            return queue.isEmpty();
        });
    }
}
