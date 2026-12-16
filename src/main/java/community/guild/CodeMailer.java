package community.guild;

import jakarta.mail.internet.InternetAddress;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;

import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

/** SMTP credentials and the one-time code must never be returned to the client or logged. */
@Component
class CodeMailer {
    private final JavaMailSenderImpl sender = new JavaMailSenderImpl();
    private final String from;
    private final boolean configured;

    CodeMailer(@Value("${SMTP_HOST:}") String host,
               @Value("${SMTP_PORT:465}") String port,
               @Value("${SMTP_USERNAME:}") String username,
               @Value("${SMTP_PASSWORD:}") String password,
               @Value("${SMTP_FROM:}") String address,
               @Value("${SMTP_SECURITY:ssl}") String security) {
        host = host.strip();
        username = username.strip();
        from = address.isBlank() ? username : address.strip();
        String mode = security.strip().toLowerCase(Locale.ROOT);
        int number;
        try {
            number = Integer.parseInt(port.strip());
        } catch (NumberFormatException ex) {
            number = -1;
        }
        boolean local = mode.equals("local");
        // A local SMTP test sink must be opted into explicitly, without any real credentials.
        boolean allowed = local
                ? host.equals("127.0.0.1") && username.isEmpty() && password.isEmpty()
                        && from.equals("guild@localhost.test")
                : (mode.equals("ssl") || mode.equals("starttls"))
                        && !username.isBlank() && !password.isBlank();
        configured = allowed && !host.isEmpty() && number >= 1 && number <= 65535 && validSender(from);
        if (!configured) return;

        sender.setHost(host);
        sender.setPort(number);
        Properties props = sender.getJavaMailProperties();
        props.setProperty("mail.smtp.connectiontimeout", "5000");
        props.setProperty("mail.smtp.timeout", "10000");
        props.setProperty("mail.smtp.writetimeout", "10000");
        props.setProperty("mail.smtp.auth", Boolean.toString(!local));
        if (!local) {
            sender.setUsername(username);
            sender.setPassword(password);
            props.setProperty("mail.smtp.ssl.checkserveridentity", "true");
            if (mode.equals("ssl")) {
                props.setProperty("mail.smtp.ssl.enable", "true");
            } else {
                props.setProperty("mail.smtp.starttls.enable", "true");
                props.setProperty("mail.smtp.starttls.required", "true");
            }
        }
    }

    private boolean validSender(String address) {
        if (address.contains("\r") || address.contains("\n")) return false;
        try {
            InternetAddress parsed = new InternetAddress(address, true);
            return !parsed.isGroup() && parsed.getAddress().equals(address);
        } catch (jakarta.mail.internet.AddressException ex) {
            return false;
        }
    }

    boolean configured() {
        return configured;
    }

    void send(String email, String code, String purpose) {
        if (!configured) throw new ResponseStatusException(SERVICE_UNAVAILABLE,
                "发信邮箱尚未配置完整，请联系公会管理员");
        String action = "register".equals(purpose) ? "注册" : "登录";
        try {
            sender.send(message -> {
                var mail = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
                mail.setFrom(from, "失业者公会");
                mail.setTo(email);
                mail.setSubject("【失业者公会】" + action + "验证码");
                mail.setText("""
                        你好，冒险者！

                        你正在%s失业者公会，验证码为

                        %s

                        验证码在 %d 分钟内有效，只能使用一次。请勿透露给任何人。
                        如果你没有发起这次操作，请忽略本邮件。

                        失业者公会
                        """.formatted(action, code, EmailCodes.LIFETIME / 60), false);
            });
        } catch (org.springframework.mail.MailException ex) {
            // Transport exceptions can contain server diagnostics and message details.
            throw new ResponseStatusException(SERVICE_UNAVAILABLE,
                    "验证码邮件发送失败，请稍后重试或联系公会管理员检查发信设置");
        }
    }
}
