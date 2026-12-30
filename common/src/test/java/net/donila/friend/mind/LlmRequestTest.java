package net.donila.friend.mind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.donila.friend.settings.AiProvider;
import net.donila.friend.talk.ChatMemory;
import org.junit.jupiter.api.Test;

class LlmRequestTest {
    private static JsonArray messages(String url, List<Llm.Exchange> earlier, String user) {
        Llm.Settings settings = new Llm.Settings(url, "friend", 0.7, 120, 60, "");
        String json = Llm.buildBody(settings, "You are Borya", earlier, user, false);
        JsonObject body = JsonParser.parseString(json).getAsJsonObject();
        return body.getAsJsonArray("messages");
    }

    private static List<String> values(JsonArray messages, String key) {
        List<String> values = new ArrayList<>();
        messages.forEach(message -> values.add(message.getAsJsonObject().get(key).getAsString()));
        return values;
    }

    @Test
    void rolesAlternateForEveryProvider() {
        List<Llm.Exchange> earlier = List.of(new Llm.Exchange("Hungry?", "Always."), new Llm.Exchange("Fish?", "Yes!"));
        for (AiProvider provider : AiProvider.values()) {
            JsonArray messages = messages(provider.suggestedUrl(), earlier, "Which one?");
            assertEquals(List.of("system", "user", "assistant", "user", "assistant", "user"), values(messages, "role"),
                provider.id());
            assertEquals(List.of("You are Borya", "Hungry?", "Always.", "Fish?", "Yes!", "Which one?"),
                values(messages, "content"), provider.id());
        }
    }

    @Test
    void theFirstQuestionGoesAlone() {
        JsonArray messages = messages(AiProvider.OLLAMA.suggestedUrl(), List.of(), "Hungry?");
        assertEquals(List.of("system", "user"), values(messages, "role"));
    }

    @Test
    void noRememberedNameIsInTheRequest() {
        ChatMemory memory = new ChatMemory();
        var who = new ChatMemory.Between(new UUID(1L, 1L), new UUID(2L, 2L));
        var setting = new ChatMemory.Setting("http://localhost", "friend", "en_us");
        List<String> names = List.of("MARKED_Asker", "MARKED_Other");
        memory.remember(who, setting, memory.timesCleared(), new Llm.Exchange("I'm MARKED_Asker, where is marked_other?",
            "MARKED_Other sleeps, MARKED_Asker."), names, 0L);
        String messages = messages("http://localhost", memory.earlier(who, setting, names, 1L), "And now?").toString();
        assertFalse(messages.toLowerCase().contains("marked"), messages);
    }
}
