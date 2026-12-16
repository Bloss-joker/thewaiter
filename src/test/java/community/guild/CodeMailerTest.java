package community.guild;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

class CodeMailerTest {
    private static final String LOOPBACK = "127.0.0.1";
    private static final String SENDER = "guild@localhost.test";

    @Test
    void validatesConfigurationAndReservesPlaintextForLocalTests() {
        assertThat(new CodeMailer("smtp.example.test", "465", SENDER, "test", "", "ssl").configured()).isTrue();
        assertThat(new CodeMailer("smtp.example.test", "587", SENDER, "test", "", "starttls").configured()).isTrue();
        assertThat(new CodeMailer("smtp.example.test", "25", SENDER, "test", "", "plain").configured()).isFalse();
        assertThat(new CodeMailer("smtp.example.test", "25", "", "", SENDER, "local").configured()).isFalse();
        assertThat(new CodeMailer(LOOPBACK, "25", SENDER, "test", SENDER, "local").configured()).isFalse();
        assertThat(new CodeMailer(LOOPBACK, "25", "", "", "", "local").configured()).isFalse();
        assertThat(new CodeMailer(LOOPBACK, "bad", "", "", SENDER, "local").configured()).isFalse();
        var unavailable = new CodeMailer("", "465", "", "", "", "ssl");
        assertThatThrownBy(() -> unavailable.send(SENDER, "000000", "login"))
                .isInstanceOfSatisfying(ResponseStatusException.class, e ->
                        assertThat(e.getStatusCode()).isEqualTo(SERVICE_UNAVAILABLE));
    }

    @Test
    void sendsUtf8MessageOnlyToLoopback() throws Exception {
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName(LOOPBACK));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var captured = executor.submit(() -> receive(listener));
            var mailer = new CodeMailer(LOOPBACK, "" + listener.getLocalPort(), "", "", SENDER, "local");
            mailer.send("member@example.test", "001234", "register");
            var message = new MimeMessage(Session.getInstance(new Properties()),
                    new ByteArrayInputStream(captured.get().getBytes(StandardCharsets.UTF_8)));
            assertThat(message.getSubject()).contains("失业者公会", "注册").doesNotContain("001234");
            assertThat(message.isMimeType("text/plain")).isTrue();
            assertThat(message.getContent().toString()).contains("001234", "5 分钟");
        }
    }

    @Test
    void refusesToAuthenticateWhenStartTlsUnavailable() throws Exception {
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName(LOOPBACK));
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var captured = executor.submit(() -> receive(listener));
            var mailer = new CodeMailer(LOOPBACK, "" + listener.getLocalPort(), SENDER, "test", "", "starttls");
            assertThatThrownBy(() -> mailer.send("member@example.test", "000000", "login"))
                    .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                        assertThat(e.getStatusCode()).isEqualTo(SERVICE_UNAVAILABLE);
                        assertThat(e.getCause()).isNull();
                    });
            assertThat(captured.get()).isEmpty();
        }
    }

    private static String receive(ServerSocket listener) throws Exception {
        listener.setSoTimeout(8000);
        try (var socket = listener.accept();
             var input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var output = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8)) {
            socket.setSoTimeout(5000);
            var body = new StringBuilder();
            output.println("220 localhost");
            String line;
            while ((line = input.readLine()) != null) {
                String verb = line.split(" ", 2)[0];
                switch (verb) {
                    case "EHLO" -> output.println("250-localhost\r\n250 AUTH PLAIN LOGIN");
                    case "MAIL", "RCPT" -> output.println("250 OK");
                    case "DATA" -> {
                        output.println("354 Continue");
                        while ((line = input.readLine()) != null && !line.equals(".")) body.append(line).append("\r\n");
                        output.println("250 OK");
                    }
                    case "QUIT" -> {
                        output.println("221 Bye");
                        return body.toString();
                    }
                    default -> throw new AssertionError("Unexpected SMTP command");
                }
            }
            return body.toString();
        }
    }
}
