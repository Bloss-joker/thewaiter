package community.guild;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static community.guild.Board.*;
import static org.springframework.http.HttpStatus.*;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/api")
class BoardApi {
    private final BoardStore store;

    BoardApi(BoardStore store) {
        this.store = store;
    }

    @GuestAccess(visitorIdentity = true)
    @GetMapping("/me")
    Profile profile(@RequestAttribute long viewer) {
        return store.profile(viewer);
    }

    @PutMapping(value = "/me", consumes = APPLICATION_JSON_VALUE)
    Profile setProfile(@RequestAttribute long viewer, @RequestBody Profile profile) {
        return store.setProfile(viewer, profile.checked());
    }

    @GuestAccess
    @GetMapping("/jobs")
    List<Job> list(@RequestAttribute long viewer) {
        return store.list(viewer);
    }

    @GuestAccess
    @GetMapping("/jobs/{id}")
    Job detail(@RequestAttribute long viewer, @PathVariable long id) {
        return store.detail(viewer, id);
    }

    @PostMapping(value = "/jobs", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Job create(@RequestAttribute long viewer, @RequestBody Draft draft) {
        return store.create(viewer, draft.checked());
    }

    @PutMapping(value = "/jobs/{id}", consumes = APPLICATION_JSON_VALUE)
    Job edit(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Draft draft) {
        return store.edit(viewer, id, draft.checked());
    }

    @DeleteMapping("/jobs/{id}")
    @ResponseStatus(NO_CONTENT)
    void deleteJob(@RequestAttribute long viewer, @PathVariable long id) {
        store.deleteJob(viewer, id);
    }

    @PutMapping(value = "/jobs/{id}/{kind:like|save}", consumes = APPLICATION_JSON_VALUE)
    Job react(@RequestAttribute long viewer, @PathVariable long id, @PathVariable String kind,
              @RequestBody Toggle toggle) {
        return store.react(viewer, id, kind, toggle.checked());
    }

    @PostMapping(value = "/jobs/{id}/comments", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Comment comment(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Reply reply) {
        return store.comment(viewer, id, reply.checked());
    }

    @DeleteMapping("/comments/{id}")
    @ResponseStatus(NO_CONTENT)
    void deleteComment(@RequestAttribute long viewer, @PathVariable long id) {
        store.deleteComment(viewer, id);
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
