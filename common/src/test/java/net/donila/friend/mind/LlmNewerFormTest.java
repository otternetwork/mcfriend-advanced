package net.donila.friend.mind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Against a server of our own on 127.0.0.1. Its port is new for every test, so nothing is remembered between them. */
class LlmNewerFormTest {
    private static final String REFUSED_TOKENS = "{\"error\":{\"message\":\"Unsupported parameter: 'max_tokens' is not "
        + "supported with this model. Use 'max_completion_tokens' instead.\"}}";
    private static final String REFUSED_TEMPERATURE = "{\"error\":{\"message\":\"Unsupported value: 'temperature'\"}}";
    private static final String MEOW = "{\"choices\":[{\"message\":{\"content\":\"Meow\"}}]}";
    private static final String MESSAGES = "\"stream\":false,\"messages\":[{\"role\":\"system\",\"content\":\"Cat\"},"
        + "{\"role\":\"user\",\"content\":\"Hungry?\"}]}";
    private static final String USUAL = "{\"model\":\"m\",\"temperature\":0.7,\"max_tokens\":120," + MESSAGES;
    private static final String NEWER = "{\"model\":\"m\",\"max_completion_tokens\":2000," + MESSAGES;

    private record Reply(int code, String body, long afterMillis) {
        Reply(int code, String body) {
            this(code, body, 0L);
        }
    }

    private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
    private final List<String> received = new CopyOnWriteArrayList<>();
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        this.server.setExecutor(this.threads);
        this.server.createContext("/", exchange -> {
            this.received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Reply reply = this.replies.remove();
            try {
                Thread.sleep(reply.afterMillis());
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.code(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        this.server.start();
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
        this.threads.shutdownNow();
    }

    private String ask(int maxTokens, int timeoutSeconds) {
        String url = "http://127.0.0.1:" + this.server.getAddress().getPort() + "/v1/chat/completions";
        return Llm.ask(new Llm.Settings(url, "m", 0.7, maxTokens, timeoutSeconds, ""), "Cat", List.of(), "Hungry?").join();
    }

    private Throwable failure(int timeoutSeconds) {
        return assertThrows(CompletionException.class, () -> ask(120, timeoutSeconds)).getCause();
    }

    @Test
    void aProviderThatAcceptsTheUsualFormGetsTheSameBytesAsBefore() {
        this.replies.add(new Reply(200, MEOW));
        assertEquals("Meow", ask(120, 10));
        assertEquals(List.of(USUAL), this.received);
    }

    @Test
    void refusedOnceThenStraightToTheNewerForm() {
        this.replies.addAll(List.of(new Reply(400, REFUSED_TOKENS), new Reply(200, MEOW), new Reply(200, MEOW)));
        assertEquals("Meow", ask(120, 10));
        assertEquals("Meow", ask(120, 10));
        assertEquals(List.of(USUAL, NEWER, NEWER), this.received);
    }

    @Test
    void aChangedSettingIsTriedInTheUsualFormAgain() {
        this.replies.addAll(List.of(new Reply(400, REFUSED_TOKENS), new Reply(200, MEOW), new Reply(200, MEOW)));
        assertEquals("Meow", ask(5000, 10));
        assertEquals("Meow", ask(120, 10));
        assertEquals(USUAL, this.received.get(2));
    }

    @Test
    void aRefusedTemperatureCountsTooAndABiggerLimitStays() {
        this.replies.addAll(List.of(new Reply(400, REFUSED_TEMPERATURE), new Reply(200, MEOW)));
        assertEquals("Meow", ask(5000, 10));
        assertTrue(this.received.get(1).contains("\"max_completion_tokens\":5000"), this.received.get(1));
    }

    @Test
    void anotherReasonOrCodeIsNotTriedAgain() {
        this.replies.addAll(List.of(new Reply(400, "{\"error\":\"no such model\"}"), new Reply(429, REFUSED_TOKENS)));
        assertEquals("модель ответила кодом 400: {\"error\":\"no such model\"}", failure(10).getMessage());
        assertTrue(failure(10).getMessage().startsWith("модель ответила кодом 429: "));
        assertEquals(List.of(USUAL, USUAL), this.received);
    }

    @Test
    void onlyOneSecondTryAndOnlySuccessIsRemembered() {
        this.replies.addAll(List.of(new Reply(400, REFUSED_TOKENS), new Reply(400, REFUSED_TEMPERATURE),
            new Reply(200, MEOW)));
        Throwable second = assertInstanceOf(Llm.LlmUnavailable.class, failure(10));
        assertTrue(second.getMessage().contains("temperature"), second.getMessage());
        assertEquals(1, second.getSuppressed().length);
        assertTrue(second.getSuppressed()[0].getMessage().contains("max_tokens"));
        assertEquals(List.of(USUAL, NEWER), this.received);
        assertEquals("Meow", ask(120, 10));
        assertEquals(USUAL, this.received.get(2));
    }

    @Test
    void bothTriesTogetherStayWithinTheTimeout() {
        this.replies.addAll(List.of(new Reply(400, REFUSED_TOKENS, 1200L), new Reply(200, MEOW, 5000L)));
        long started = System.nanoTime();
        assertInstanceOf(Llm.LlmUnavailable.class, failure(2));
        long millis = (System.nanoTime() - started) / 1_000_000L;
        assertEquals(List.of(USUAL, NEWER), this.received);
        assertTrue(millis < 2700L, "took " + millis + " ms");
    }
}
