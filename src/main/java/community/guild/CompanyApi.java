package community.guild;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static community.guild.CompanyStore.*;
import static org.springframework.http.HttpStatus.*;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/api")
class CompanyApi {
    private final CompanyStore store;

    CompanyApi(CompanyStore store) {
        this.store = store;
    }

    record Draft(String name, Integer icon, String description, String culture, List<Long> jobIds, List<Integer> assets) {
        Draft checked() {
            if (icon == null || icon < 0 || icon > 11) throw new ResponseStatusException(BAD_REQUEST, "请选择公司徽标");
            if (jobIds == null || jobIds.stream().anyMatch(id -> id == null || id <= 0)
                    || new HashSet<>(jobIds).size() != jobIds.size()) {
                throw new ResponseStatusException(BAD_REQUEST, "请选择有效的关联岗位");
            }
            List<Integer> items = assets == null ? List.of() : assets;
            if (items.size() > 3 || items.stream().anyMatch(id -> id == null || id < 0 || id > 11)) {
                throw new ResponseStatusException(BAD_REQUEST, "最多摆放三件有效藏品");
            }
            return new Draft(text(name, 32, true, "公司名称"), icon, text(description, 500, false, "公司简介"),
                    text(culture, 120, false, "企业文化"), jobIds.stream().sorted().toList(), items);
        }
    }

    record Note(String body) {}

    private static String text(String value, int max, boolean required, String label) {
        String result = value == null ? "" : value.strip();
        if ((required && result.isEmpty()) || result.length() > max) {
            throw new ResponseStatusException(BAD_REQUEST, label + "需填写 " + (required ? 1 : 0) + " 至 " + max + " 个字符");
        }
        return result;
    }

    @GuestAccess
    @GetMapping("/companies")
    List<Company> list(@RequestAttribute long viewer) {
        return store.list(viewer);
    }

    @GuestAccess
    @GetMapping("/companies/{id}")
    Detail detail(@RequestAttribute long viewer, @PathVariable long id) {
        return store.detail(viewer, id);
    }

    @GuestAccess
    @GetMapping("/jobs/{jobId}/company")
    ResponseEntity<Link> company(@PathVariable long jobId) {
        return store.link(jobId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping(value = "/companies", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Map<String, Long> create(@RequestAttribute long viewer, @RequestBody Draft draft) {
        return Map.of("id", store.create(viewer, draft.checked()));
    }

    @PutMapping(value = "/companies/{id}", consumes = APPLICATION_JSON_VALUE)
    Map<String, Long> edit(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Draft draft) {
        store.edit(viewer, id, draft.checked());
        return Map.of("id", id);
    }

    @PostMapping(value = "/companies/{id}/notices", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(NO_CONTENT)
    void announce(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Note note) {
        store.announce(viewer, id, text(note.body(), 600, true, "公告"));
    }

    @DeleteMapping("/companies/{id}/notices/{noticeId}")
    @ResponseStatus(NO_CONTENT)
    void removeNotice(@RequestAttribute long viewer, @PathVariable long id, @PathVariable long noticeId) {
        store.removeNotice(viewer, id, noticeId);
    }

    @PutMapping(value = "/companies/{id}/membership", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(NO_CONTENT)
    void membership(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Board.Toggle toggle) {
        store.membership(viewer, id, toggle.checked());
    }

    @GetMapping("/companies/{id}/messages")
    List<Message> messages(@RequestAttribute long viewer, @PathVariable long id) {
        return store.messages(viewer, id);
    }

    @PostMapping(value = "/companies/{id}/messages", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(NO_CONTENT)
    void send(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Note note) {
        store.send(viewer, id, text(note.body(), 500, true, "留言"));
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
