package community.guild;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static community.guild.InterviewStore.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/api/chats/{id}/interview")
class InterviewApi {
    private final InterviewStore store;

    InterviewApi(InterviewStore store) {
        this.store = store;
    }

    record Input(String body, Boolean accept) {
        String text(int max) {
            String value = body == null ? "" : body.strip();
            if (value.isEmpty() || value.length() > max) {
                throw new ResponseStatusException(BAD_REQUEST, "请填写 1 至 " + max + " 个字符");
            }
            return value;
        }
    }

    @GetMapping
    Interview get(@RequestAttribute long viewer, @PathVariable long id) {
        return store.read(viewer, id);
    }

    @PostMapping(value = "/questions", consumes = APPLICATION_JSON_VALUE)
    Interview ask(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Input input) {
        return store.ask(viewer, id, input.text(240));
    }

    @PutMapping(value = "/questions/{qid}", consumes = APPLICATION_JSON_VALUE)
    Interview answer(@RequestAttribute long viewer, @PathVariable long id, @PathVariable long qid,
                     @RequestBody Input input) {
        return store.answer(viewer, id, qid, input.text(500));
    }

    @PostMapping(value = "/decision", consumes = APPLICATION_JSON_VALUE)
    Interview decide(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Input input) {
        if (input.accept() == null) throw new ResponseStatusException(BAD_REQUEST, "请选择通过或婉拒");
        return store.decide(viewer, id, new Verdict(input.accept(), input.text(500)));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> failure(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", ex.getReason()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(BAD_REQUEST)
    Map<String, String> invalid() {
        return Map.of("message", "请检查输入内容的格式");
    }
}
