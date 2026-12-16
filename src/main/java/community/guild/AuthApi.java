package community.guild;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.springframework.http.HttpStatus.*;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@GuestAccess(visitorIdentity = true)
@RequestMapping("/api/auth")
class AuthApi {
    private final EmailCodes codes;
    private final AccountService accounts;
    private final CodeMailer mailer;

    AuthApi(EmailCodes codes, AccountService accounts, CodeMailer mailer) {
        this.codes = codes;
        this.accounts = accounts;
        this.mailer = mailer;
    }

    record Status(boolean authenticated, String email, boolean configured) {}
    record CodeRequest(String email, String purpose) {}
    record Credentials(String email, String code, String nickname) {}

    @GetMapping("/status")
    Status status(@RequestAttribute long viewer, @RequestAttribute boolean signedIn) {
        return new Status(signedIn, signedIn ? accounts.maskedEmail(viewer) : null, mailer.configured());
    }

    private void requireGuest(boolean signedIn) {
        if (signedIn) throw new ResponseStatusException(CONFLICT, "请先退出当前账号");
    }

    @PostMapping(value="/code", consumes=APPLICATION_JSON_VALUE)
    Map<String, Integer> code(@RequestAttribute boolean signedIn, @RequestBody CodeRequest request,
                              HttpServletRequest http) {
        requireGuest(signedIn);
        codes.send(EmailCodes.normalize(request.email), request.purpose, http.getRemoteAddr());
        return Map.of("expiresIn", EmailCodes.LIFETIME, "retryAfter", EmailCodes.COOLDOWN);
    }

    @PostMapping(value="/{purpose:register|login}", consumes=APPLICATION_JSON_VALUE)
    Status verify(@PathVariable String purpose, @RequestBody Credentials credentials, @RequestAttribute long viewer,
                  @RequestAttribute boolean signedIn, HttpServletRequest http, HttpServletResponse response) {
        requireGuest(signedIn);
        String email = EmailCodes.normalize(credentials.email);
        boolean register = purpose.equals("register");
        String nickname = register && credentials.nickname != null ? credentials.nickname.strip() : "";
        if (nickname.length() > 20) throw new ResponseStatusException(BAD_REQUEST, "昵称最多 20 个字符");
        codes.consume(email, purpose, credentials.code);
        String token;
        try {
            token = register ? accounts.register(viewer, email, nickname.isEmpty() ? null : nickname) : accounts.login(email);
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "邮箱或当前身份已经注册，请切换到登录并重新获取验证码");
        }
        if (register) response.addCookie(VisitorAccess.clearVisitor(http.isSecure()));
        response.addCookie(VisitorAccess.cookie(AccountService.SESSION, token,
                AccountService.SESSION_SECONDS, http.isSecure()));
        return new Status(true, AccountService.mask(email), mailer.configured());
    }

    @PostMapping("/logout")
    @ResponseStatus(NO_CONTENT)
    void logout(@CookieValue(name=AccountService.SESSION,required=false) String token,
                HttpServletRequest http, HttpServletResponse response) {
        accounts.logout(token);
        response.addCookie(VisitorAccess.cookie(AccountService.SESSION, "", 0, http.isSecure()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> failure(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", ex.getReason()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(BAD_REQUEST)
    Map<String,String> badRequest() {
        return Map.of("message", "请检查输入格式");
    }
}
