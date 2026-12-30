package net.donila.friend.mind;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.donila.friend.settings.Secrets;

public final class Llm {
    private static final int MAX_PENDING_REQUESTS = 8;
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final int CONNECT_MILLIS = 5000;
    /** In the newer form the limit also counts the model's hidden reasoning, a short one would leave no answer. */
    private static final int LEAST_NEWER_TOKENS = 2000;

    /**
     * Address, model, temperature and limit that were refused in the usual form and answered in the newer one, until
     * the game closes. With the two numbers, because a wrong one is refused too: once corrected, it is tried again.
     */
    private static final Set<String> NEWER_FORM = ConcurrentHashMap.newKeySet();

    private static final ExecutorService POOL = new ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAX_PENDING_REQUESTS),
        runnable -> {
            Thread thread = new Thread(runnable, "mcfriend-mind");
            thread.setDaemon(true);
            return thread;
        },
        new ThreadPoolExecutor.AbortPolicy()
    );

    private Llm() {
    }

    /** {@code earlier}: what was said before {@code user}, the oldest first; not changed after the call. */
    public static CompletableFuture<String> ask(Llm.Settings settings, String system, List<Llm.Exchange> earlier,
                                                String user) {
        return CompletableFuture.supplyAsync(() -> call(settings, system, earlier, user), POOL);
    }

    private static String call(Llm.Settings settings, String system, List<Llm.Exchange> earlier, String user) {
        // 1..600 с, как проверяет AiChecks: 0 ждал бы вечно, большое число переполнило бы миллисекунды
        int timeoutMillis = Math.max(1, Math.min(600, settings.timeoutSeconds())) * 1000;
        long started = System.nanoTime();
        String request = settings.url() + '\n' + settings.model() + '\n' + settings.temperature() + '\n'
            + settings.maxTokens();
        boolean newerForm = NEWER_FORM.contains(request);
        try {
            String body = buildBody(settings, system, earlier, user, newerForm);
            return extractText(send(settings, body, CONNECT_MILLIS, timeoutMillis));
        } catch (Llm.ParametersRefused refused) {
            int millisLeft = timeoutMillis - (int)((System.nanoTime() - started) / 1_000_000L);
            // Половина на соединение, а 0 мс значило бы ждать вечно
            if (newerForm || millisLeft < 2) throw refused;
            int connectMillis = Math.min(CONNECT_MILLIS, millisLeft / 2);
            String body = buildBody(settings, system, earlier, user, true);
            try {
                String response = send(settings, body, connectMillis, millisLeft - connectMillis);
                NEWER_FORM.add(request);
                return extractText(response);
            } catch (Llm.LlmUnavailable failedAgain) {
                failedAgain.addSuppressed(refused);
                throw failedAgain;
            }
        }
    }

    /** The response of the model as it came; anything but code 200 is an exception. */
    private static String send(Llm.Settings settings, String json, int connectMillis, int readMillis) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = null;

        try {
            connection = (HttpURLConnection)URI.create(settings.url()).toURL().openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setConnectTimeout(connectMillis);
            connection.setReadTimeout(readMillis);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            String apiKey = settings.apiKey();
            if (apiKey != null && !apiKey.isBlank()) {
                connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            connection.setFixedLengthStreamingMode(body.length);

            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }

            int code = connection.getResponseCode();
            if (code != 200) {
                String error = read(connection.getErrorStream());
                String message = "модель ответила кодом " + code + ": " + Secrets.redact(shorten(error));
                if (code == 400 && (error.contains("max_tokens") || error.contains("temperature"))) {
                    throw new Llm.ParametersRefused(message);
                }
                throw new Llm.LlmUnavailable(message);
            } else {
                return read(connection.getInputStream());
            }
        } catch (Llm.LlmUnavailable e) {
            throw e;
        } catch (Exception e) {
            throw new Llm.LlmUnavailable("не достучался до модели: " + Secrets.redact(e.getMessage()), e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }

        try (InputStream stream = in) {
            byte[] body = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
            if (body.length > MAX_RESPONSE_BYTES) {
                throw new Llm.LlmUnavailable("ответ модели больше " + MAX_RESPONSE_BYTES + " байт");
            }
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    /**
     * The OpenAI chat format, the same for every provider. Whole exchanges keep the roles alternating. The newer form
     * is for OpenAI's reasoning models, which refuse {@code max_tokens} and a temperature of one's own.
     */
    static String buildBody(Llm.Settings settings, String system, List<Llm.Exchange> earlier, String user,
                            boolean newerForm) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", system));
        for (Llm.Exchange exchange : earlier) {
            messages.add(message("user", exchange.question()));
            messages.add(message("assistant", exchange.answer()));
        }
        messages.add(message("user", user));
        JsonObject root = new JsonObject();
        root.addProperty("model", settings.model());
        if (newerForm) {
            root.addProperty("max_completion_tokens", Math.max(settings.maxTokens(), LEAST_NEWER_TOKENS));
        } else {
            root.addProperty("temperature", settings.temperature());
            root.addProperty("max_tokens", settings.maxTokens());
        }
        root.addProperty("stream", false);
        root.add("messages", messages);
        return root.toString();
    }

    private static JsonObject message(String role, String content) {
        JsonObject m = new JsonObject();
        m.addProperty("role", role);
        m.addProperty("content", content);
        return m;
    }

    private static String extractText(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices != null && !choices.isEmpty()) {
                String text = choices.get(0).getAsJsonObject().getAsJsonObject("message").get("content").getAsString();
                return tidy(text);
            } else {
                throw new Llm.LlmUnavailable("модель вернула пустой ответ");
            }
        } catch (Llm.LlmUnavailable e) {
            throw e;
        } catch (Exception e) {
            throw new Llm.LlmUnavailable("не разобрал ответ модели: " + Secrets.redact(shorten(json)), e);
        }
    }

    private static String tidy(String raw) {
        String text = raw.strip();

        while (text.length() > 1 && (
            text.startsWith("\"") && text.endsWith("\"")
                || text.startsWith("«") && text.endsWith("»")
                || text.startsWith("“") && text.endsWith("”")
        )) {
            text = text.substring(1, text.length() - 1).strip();
        }

        while (text.startsWith("—") || text.startsWith("–") || text.startsWith("-")) {
            text = text.substring(1).strip();
        }

        return text;
    }

    private static String shorten(String s) {
        return s == null ? "(пусто)" : (s.length() > 200 ? s.substring(0, 200) + "…" : s);
    }

    public static class LlmUnavailable extends RuntimeException {
        public LlmUnavailable(String message) {
            super(message);
        }

        public LlmUnavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Code 400 that names a parameter the newer form does without. */
    private static final class ParametersRefused extends LlmUnavailable {
        ParametersRefused(String message) {
            super(message);
        }
    }

    /** A question that was answered. */
    public record Exchange(String question, String answer) {
    }

    public record Settings(String url, String model, double temperature, int maxTokens, int timeoutSeconds, String apiKey) {
    }
}
