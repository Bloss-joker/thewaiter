package community.guild;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;

@Component
@ConditionalOnProperty(name = "guild.seed", havingValue = "true")
class ChannelDemoData implements ApplicationRunner {
    record ThreadSeed(int number, String kind, String author, int avatar, String body, int minutesAgo, int likes,
                      List<ReplySeed> replies) {}
    record ReplySeed(String author, int avatar, String body, int minutesAgo) {}

    private final JdbcTemplate db;
    private final ObjectMapper mapper;

    ChannelDemoData(JdbcTemplate db, ObjectMapper mapper) {
        this.db = db;
        this.mapper = mapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) throws IOException {
        var existing = new HashSet<>(db.queryForList(
                "SELECT demo_number FROM guild_channel_posts WHERE demo_number IS NOT NULL", Integer.class));
        long now = System.currentTimeMillis();
        try (var input = new ClassPathResource("channel.json").getInputStream()) {
            for (ThreadSeed thread : mapper.readValue(input, ThreadSeed[].class)) {
                if (!existing.add(thread.number())) continue;
                db.update("""
                        INSERT INTO guild_channel_posts
                        (demo_number, kind, demo_author, demo_avatar, body, created_ms, demo_likes)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, thread.number(), thread.kind(), thread.author(), thread.avatar(), thread.body(),
                        now - thread.minutesAgo() * 60_000L, thread.likes());
                long postId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                for (ReplySeed reply : thread.replies()) {
                    db.update("""
                            INSERT INTO guild_channel_replies
                            (post_id, demo_author, demo_avatar, body, created_ms) VALUES (?, ?, ?, ?, ?)
                            """, postId, reply.author(), reply.avatar(), reply.body(), now - reply.minutesAgo() * 60_000L);
                }
            }
        }
    }
}
