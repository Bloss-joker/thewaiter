package community.guild;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static community.guild.Board.*;

@Component
@ConditionalOnProperty(name = "guild.seed", havingValue = "true")
class DemoData implements ApplicationRunner {
    private final BoardStore store;
    private final JdbcTemplate db;
    private final ObjectMapper mapper;

    DemoData(BoardStore store, JdbcTemplate db, ObjectMapper mapper) {
        this.store = store;
        this.db = db;
        this.mapper = mapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) throws IOException {
        if (!db.queryForList("SELECT id FROM guild_members LIMIT 1").isEmpty()) return;
        Map<Profile, Long> authors = new HashMap<>();
        long now = System.currentTimeMillis();
        try (var input = new ClassPathResource("seed.json").getInputStream()) {
            for (JsonNode post : mapper.readTree(input)) {
                Draft draft = mapper.treeToValue(post, Draft.class).checked();
                long id = store.insertJob(author(post, authors), draft,
                        createdAt(post, now), post.required("likes").asInt());
                for (JsonNode comment : post.required("comments")) {
                    String body = new Reply(comment.required("body").asText()).checked();
                    store.insertComment(author(comment, authors), id, body, createdAt(comment, now));
                }
            }
        }
    }

    // Demo members have no login token. A visitor cannot claim their content by reusing a nickname.
    private long author(JsonNode row, Map<Profile, Long> authors) {
        Profile profile = new Profile(row.required("author").asText(), row.required("avatar").asInt()).checked();
        return authors.computeIfAbsent(profile, member -> store.addMember(null, member));
    }

    private static long createdAt(JsonNode row, long now) {
        return now - row.required("minutesAgo").asLong() * 60_000;
    }
}
