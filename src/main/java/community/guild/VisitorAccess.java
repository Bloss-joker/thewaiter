package community.guild;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.WebUtils;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;

/** A signed-in account takes precedence over the browser's separate visitor identity. */
@Component
class VisitorAccess implements WebMvcConfigurer, HandlerInterceptor {
    private static final String COOKIE = "guild_visitor";
    private final SecureRandom random = new SecureRandom();
    private final BoardStore store;
    private final AccountService accounts;
    private final RedisRateLimiter limiter;

    VisitorAccess(BoardStore store, AccountService accounts, RedisRateLimiter limiter) {
        this.store = store;
        this.accounts = accounts;
        this.limiter = limiter;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        response.setHeader("Cache-Control", "no-store");
        if (!request.getMethod().equals("GET") && !sameOrigin(request)) {
            throw new ResponseStatusException(FORBIDDEN, "请从本站发起操作");
        }

        Cookie session = WebUtils.getCookie(request, AccountService.SESSION);
        if (session != null) {
            Long member = accounts.lookup(session.getValue());
            if (member != null) {
                throttle(request, response);
                request.setAttribute("viewer", member);
                request.setAttribute("signedIn", true);
                return true;
            }
            response.addCookie(cookie(AccountService.SESSION, "", 0, request.isSecure()));
        }
        GuestAccess access = null;
        if (handler instanceof HandlerMethod method) {
            access = method.getMethodAnnotation(GuestAccess.class);
            if (access == null) access = method.getBeanType().getAnnotation(GuestAccess.class);
        }
        if (access == null) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "请先登录");
        }
        throttle(request, response);
        request.setAttribute("signedIn", false);
        if (!access.visitorIdentity()) {
            // Public feeds have no personal reactions or ownership flags, including for legacy visitors.
            request.setAttribute("viewer", 0L);
            return true;
        }
        Cookie cookie = WebUtils.getCookie(request, COOKIE);
        if (cookie != null && cookie.getValue().matches("[0-9a-f]{64}")) {
            byte[] token = HexFormat.of().parseHex(cookie.getValue());
            Long existing = store.lookup(digest(token));
            if (existing != null) {
                request.setAttribute("viewer", existing);
                return true;
            }
        }

        byte[] token = new byte[32];
        random.nextBytes(token);
        long id = store.addMember(digest(token), new Board.Profile("无业游民", 0));
        request.setAttribute("viewer", id);
        response.addCookie(cookie(COOKIE, HexFormat.of().formatHex(token), 365 * 24 * 3600, request.isSecure()));
        return true;
    }

    private void throttle(HttpServletRequest request, HttpServletResponse response) {
        if (!"POST".equals(request.getMethod())
                || !(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) instanceof String route)) {
            return;
        }
        long seconds = limiter.retryAfter(route, request.getRemoteAddr());
        if (seconds > 0) {
            response.setHeader("Retry-After", Long.toString(seconds));
            throw new ResponseStatusException(TOO_MANY_REQUESTS, "请求过于频繁，请在 " + seconds + " 秒后重试");
        }
    }

    static Cookie cookie(String name, String value, int lifetime, boolean secure) {
        Cookie issued = new Cookie(name, value);
        issued.setHttpOnly(true);
        issued.setSecure(secure);
        issued.setAttribute("SameSite", "Strict");
        issued.setPath("/api");
        issued.setMaxAge(lifetime);
        return issued;
    }

    static Cookie clearVisitor(boolean secure) {
        return cookie(COOKIE, "", 0, secure);
    }

    private static boolean sameOrigin(HttpServletRequest request) {
        String site = request.getHeader("Sec-Fetch-Site");
        if ("cross-site".equals(site) || "same-site".equals(site)) return false;
        String origin = request.getHeader("Origin");
        if (origin == null || "null".equals(origin)) return false;
        try {
            String host = java.net.URI.create(origin).getHost();
            String forwarded = request.getHeader("X-Forwarded-Host");
            String expected = (forwarded != null && !forwarded.isBlank())
                    ? forwarded : request.getHeader("Host");
            if (host == null || expected == null) return false;
            int colon = expected.lastIndexOf(':');
            String expectedHost = colon > expected.lastIndexOf(']')
                    ? expected.substring(0, colon) : expected;
            return host.equalsIgnoreCase(expectedHost);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }


    static byte[] digest(byte[] token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
