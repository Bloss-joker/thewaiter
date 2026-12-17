package community.guild;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class LifeGeneratorTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void unknownTextAndAlternativeVersionsStillReferToTheOriginal() {
        var generator = new LifeGenerator(mapper, "", "", "");
        var card = generator.generate("和影子猜拳", 2, false);
        assertThat(card.description()).contains("和影子猜拳");
        assertThat(generator.generate("和影子猜拳", 3, false)).isNotEqualTo(card);
        assertThat(new LifeGenerator(mapper, "not a URL", "model", "test").aiAvailable()).isFalse();
    }

    @Test
    void configuredProviderOnlyReceivesOptedInRequestsAndBadOutputFallsBack() throws Exception {
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/complete", exchange -> {
            try (exchange) {
                var json = mapper.readTree(exchange.getRequestBody());
                String body = json.at("/messages/1/content").asText();
                String answer = calls.incrementAndGet() == 1 ? mapper.writeValueAsString(Map.of(
                        "unit", "星际猫舍", "title", "文明联络员", "duration", "片刻", "description", body,
                        "review", "猫咪好评", "achievement", "友谊勋章")) : "{}";
                byte[] data = mapper.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content", answer)))));
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
            }
        });
        server.start();
        try {
            var generator = new LifeGenerator(mapper, "http://127.0.0.1:" + server.getAddress().getPort() + "/complete",
                    "test-model", "test-key");
            var local = generator.generate("摸猫", 0, false);
            assertThat(calls.get()).isZero();
            var card = generator.generate("摸猫", 0, true);
            assertThat(card.ai()).isTrue();
            assertThat(card.description()).isEqualTo("摸猫");
            assertThat(generator.generate("摸猫", 0, true)).isEqualTo(local);
            assertThat(calls.get()).isEqualTo(2);
        } finally {
            server.stop(0);
        }
    }
}
