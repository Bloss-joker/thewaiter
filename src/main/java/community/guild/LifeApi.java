package community.guild;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/api/life")
class LifeApi {
    record Request(String body, Integer variant, Boolean ai) {}

    private final LifeGenerator generator;

    LifeApi(LifeGenerator generator) {
        this.generator = generator;
    }

    @GetMapping("/config")
    Map<String, Boolean> config() {
        return Map.of("aiAvailable", generator.aiAvailable());
    }

    @PostMapping(value = "/generate", consumes = APPLICATION_JSON_VALUE)
    LifeGenerator.Card generate(@RequestBody Request request) {
        String text = request.body() == null ? "" : request.body().strip();
        if (text.isBlank() || text.length() > 200) {
            throw new ResponseStatusException(BAD_REQUEST, "请用 1 至 200 个字符写下生活小事");
        }
        int variant = request.variant() == null ? 0 : request.variant();
        if (variant < 0 || variant > 9) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择有效的改写版本");
        }
        return generator.generate(text, variant, Boolean.TRUE.equals(request.ai()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> failure(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", ex.getReason()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(BAD_REQUEST)
    Map<String, String> unreadable() {
        return Map.of("message", "请检查输入内容的格式");
    }
}
