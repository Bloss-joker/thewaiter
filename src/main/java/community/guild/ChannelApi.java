package community.guild;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.springframework.http.HttpStatus.*;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/api/channel")
class ChannelApi {
    private static final Set<String> PUBLIC_KINDS = Set.of("吐槽", "闲聊", "脑洞", "求助");
    private final ChannelStore store;

    ChannelApi(ChannelStore store) {
        this.store = store;
    }

    record NewPost(String kind, String body) {}
    record NewReply(String body) {}
    record Reply(long id, String author, int avatar, String body, Instant createdAt, boolean mine) {}
    record Post(long id, String kind, String author, int avatar, String body, Instant createdAt,
                long likes, boolean liked, boolean mine, List<Reply> replies) {}

    @GuestAccess
    @GetMapping
    List<Post> list(@RequestAttribute long viewer) {
        return store.list(viewer);
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Post publish(@RequestAttribute long viewer, @RequestBody NewPost post) {
        if (post.kind() == null || !PUBLIC_KINDS.contains(post.kind())) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择吐槽、闲聊、脑洞或求助");
        }
        return store.publish(viewer, post.kind(), checked(post.body(), 1500, "发言"));
    }

    @PostMapping(value = "/{id}/replies", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Post reply(@RequestAttribute long viewer, @PathVariable long id, @RequestBody NewReply reply) {
        return store.reply(viewer, id, checked(reply.body(), 600, "回复"));
    }

    @PutMapping(value = "/{id}/like", consumes = APPLICATION_JSON_VALUE)
    Post like(@RequestAttribute long viewer, @PathVariable long id, @RequestBody Board.Toggle toggle) {
        return store.like(viewer, id, toggle.checked());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(NO_CONTENT)
    void remove(@RequestAttribute long viewer, @PathVariable long id) {
        store.remove(viewer, id);
    }

    @DeleteMapping("/replies/{replyId}")
    @ResponseStatus(NO_CONTENT)
    void removeReply(@RequestAttribute long viewer, @PathVariable long replyId) {
        store.removeReply(viewer, replyId);
    }

    private static String checked(String value, int limit, String label) {
        String body = value == null ? "" : value.strip();
        if (body.isEmpty() || body.length() > limit) {
            throw new ResponseStatusException(BAD_REQUEST, label + "需填写 1 至 " + limit + " 个字符");
        }
        return body;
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
