package community.guild;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static community.guild.Messaging.*;
import static org.springframework.http.HttpStatus.*;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/api")
class ChatApi {
    private final ChatStore store;

    ChatApi(ChatStore store) {
        this.store = store;
    }

    @GetMapping("/resume")
    Resume resume(@RequestAttribute long viewer) {
        return store.resume(viewer);
    }

    @PutMapping(value = "/resume", consumes = APPLICATION_JSON_VALUE)
    Resume saveResume(@RequestAttribute long viewer, @RequestBody Resume resume) {
        return store.saveResume(viewer, resume.checked());
    }

    @GetMapping("/chats")
    List<Chat> chats(@RequestAttribute long viewer) {
        return store.chats(viewer);
    }

    @PostMapping(value = "/chats", consumes = APPLICATION_JSON_VALUE)
    Chat open(@RequestAttribute long viewer, @RequestBody Open request) {
        return store.open(viewer, request.jobId());
    }

    @PostMapping("/chats/{id}/offer")
    Offer invite(@RequestAttribute long viewer, @PathVariable long id) {
        return store.inviteToJob(viewer, id);
    }

    @PutMapping(value = "/chats/{id}/offer", consumes = APPLICATION_JSON_VALUE)
    Offer decide(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Decision decision) {
        return store.decide(viewer, id, decision);
    }

    @GetMapping("/jobs/{id}/employees")
    List<Employee> employees(@RequestAttribute long viewer, @PathVariable long id) {
        return store.employees(viewer, id);
    }

    @GetMapping("/chats/{id}/messages")
    List<Message> messages(@RequestAttribute long viewer, @PathVariable long id) {
        return store.messages(viewer, id);
    }

    @PostMapping(value = "/chats/{id}/messages", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Message send(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Send message) {
        return store.send(viewer, id, message);
    }

    @PutMapping(value = "/chats/{id}/read", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(NO_CONTENT)
    void read(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Read read) {
        store.read(viewer, id, read.lastId());
    }

    @PostMapping(value = "/chats/{id}/signals", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(NO_CONTENT)
    void signal(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Call call) {
        store.signal(viewer, id, call.checked());
    }

    @GetMapping("/inbox")
    Inbox inbox(@RequestAttribute long viewer) {
        return store.inbox(viewer);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> failure(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", ex.getReason()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(BAD_REQUEST)
    Map<String, String> unreadable() {
        return Map.of("message", "请检查输入内容的格式");
    }
}
