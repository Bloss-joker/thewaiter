package community.guild;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.Arrays;

@Component
@ConditionalOnProperty(name = "guild.seed", havingValue = "true")
class PositionDemoData {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;

    PositionDemoData(JdbcTemplate db, ObjectMapper mapper) {
        this.db = db;
        this.mapper = mapper;
    }

    private record Position(String title, String author, String contact, String experience,
                            String education, String duties, String requirements, String bonus) {}

    // Runs after all ApplicationRunners, including DemoData on the first startup.
    // Match only seed identities. Upgrading a populated database leaves real visitors' posts intact.
    @EventListener(ApplicationReadyEvent.class)
    @Transactional(rollbackFor = Exception.class)
    public void backfill() throws IOException {
        try (var input = new ClassPathResource("positions.json").getInputStream()) {
            var data = mapper.readValue(input, Position[].class);
            db.batchUpdate("""
                    INSERT INTO guild_positions
                      (job_id, contact, experience, education, duties, requirements, bonus)
                    SELECT j.id, ?, ?, ?, ?, ?, ?
                    FROM guild_jobs j JOIN guild_members m ON j.member_id = m.id
                    WHERE m.token_hash IS NULL AND j.title = ? AND m.nickname = ?
                    ON DUPLICATE KEY UPDATE job_id = guild_positions.job_id
                    """, Arrays.stream(data).map(p -> new Object[]{
                    p.contact(), p.experience(), p.education(), p.duties(), p.requirements(), p.bonus(),
                    p.title(), p.author()}).toList());
        }
    }
}
