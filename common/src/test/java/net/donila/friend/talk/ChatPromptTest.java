package net.donila.friend.talk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ChatPromptTest {
    private static ChatPrompt.Now now(String task, Map<String, Integer> bag, Map<String, Integer> enemies) {
        return new ChatPrompt.Now(task, 0.3, 2.0, true, false, true, 5.0, true, "taiga",
            false, false, "clear", "Iron Axe", bag, Map.of(), enemies, 1);
    }

    @Test
    void tellsHisStateInWords() {
        String text = ChatPrompt.text(now("Fighting", Map.of("Bread", 3), Map.of("Zombie", 2)), "Russian (Russia)");
        assertTrue(text.contains("a talking tomcat"));
        assertTrue(text.contains("Always answer in this language: Russian (Russia)."));
        assertTrue(text.contains("- Doing: Fighting\n"));
        assertTrue(text.contains("- Health: very bad, badly hurt\n"));
        assertTrue(text.contains("- Belly: empty, very hungry\n"));
        assertTrue(text.contains("- Energy: tired, sleepy\n"));
        assertTrue(text.contains("- Mood: angry"));
        assertTrue(text.contains("- Place: taiga, under a roof or underground\n"));
        assertTrue(text.contains("- Time: night\n"));
        assertTrue(text.contains("- In your bag: 3 Bread\n"));
        assertTrue(text.contains("- Animals and villagers you see: none\n"));
        assertTrue(text.contains("- Enemies you see: 2 Zombie\n"));
    }

    @Test
    void earlierMessagesDoNotOverruleHisState() {
        String text = ChatPrompt.text(null, "English");
        assertTrue(text.contains("what they say about you may be out of date: only \"Right now\" counts."));
    }

    @Test
    void withoutHisStateTheCharacterStays() {
        assertTrue(ChatPrompt.text(null, "English").contains("a talking tomcat"));
    }

    @Test
    void theAnswerComesInTheLanguageOfMinecraft() {
        assertEquals("Russian (Russia)", ChatPrompt.language("ru_ru"));
        assertEquals("Portuguese (Brazil)", ChatPrompt.language("pt_br"));
        assertEquals("Japanese (Japan)", ChatPrompt.language("ja_jp"));
        assertTrue(ChatPrompt.language("uk_ua").startsWith("Ukrainian"));
        assertEquals("English", ChatPrompt.language(""));
        assertEquals("English", ChatPrompt.language(null));
        assertEquals("English", ChatPrompt.language("lol_us"));
        assertEquals("English", ChatPrompt.language("qqq_us"));
    }

    @Test
    void miningLinesAreTranslatedWhole() {
        for (String phase : List.of("Готовится к шахте", "Ищет вход в шахту", "В шахте", "Возвращается с вылазки")) {
            for (String goal : List.of("За разной рудой", "За углём и железом", "За алмазами")) {
                String line = Language.english(phase + " · " + goal);
                assertFalse(line.matches(".*\\p{IsCyrillic}.*"), line);
            }
        }
    }

    @Test
    void dayAndNightGoByTheClock() {
        assertTrue(ChatPrompt.day(6000L));
        assertTrue(ChatPrompt.day(24000L * 7 + 12000L));
        assertFalse(ChatPrompt.day(18000L));
        assertTrue(ChatPrompt.day(23500L));
    }

    @Test
    void playerNamesAreCutOut() {
        List<String> names = List.of("Otter_1", "Боб", "a.b");
        assertEquals("Follows … home", ChatPrompt.withoutNames("Follows Otter_1 home", names));
        assertEquals("Идёт за …", ChatPrompt.withoutNames("Идёт за боб", names));
        assertEquals("Бобёр acb", ChatPrompt.withoutNames("Бобёр acb", names));
    }

    @Test
    void aLatinNameIsFoundInsideOtherScripts() {
        List<String> names = List.of("Steve", "Otter_1");
        assertEquals("Скажи …у привет", ChatPrompt.withoutNames("Скажи Steveу привет", names));
        assertEquals("…はどこ？", ChatPrompt.withoutNames("otter_1はどこ？", names));
        assertEquals("Is … or … here, …?", ChatPrompt.withoutNames("Is STEVE or Otter_1 here, steve?", names));
        assertEquals("Steven, Otter_12", ChatPrompt.withoutNames("Steven, Otter_12", names));
    }

    @Test
    void anAccentedLetterContinuesAWord() {
        List<String> names = List.of("Gar", "Sch", "N");
        assertEquals("Un garçon, …!", ChatPrompt.withoutNames("Un garçon, Gar!", names));
        assertEquals("schön, … и …у", ChatPrompt.withoutNames("schön, Sch и Garу", names));
    }

    @Test
    void fullWidthLettersAfterANameAreNotPartOfIt() {
        assertEquals("…ｗｗｗ", ChatPrompt.withoutNames("Steveｗｗｗ", List.of("Steve")));
    }

    @Test
    void aGenitiveSGoesWithTheName() {
        List<String> names = List.of("Steve");
        assertEquals("… Haus, … base, …'s bed", ChatPrompt.withoutNames("Steves Haus, STEVES base, Steve's bed", names));
        assertEquals("Steven, Stevesson", ChatPrompt.withoutNames("Steven, Stevesson", names));
    }

    @Test
    void aBedrockNameIsFoundWithoutItsDot() {
        List<String> names = List.of(".Steve");
        assertEquals("… or …? Go to ….", ChatPrompt.withoutNames("Steve or .Steve? Go to steves.", names));
        assertEquals("Steven", ChatPrompt.withoutNames("Steven", names));
    }

    @Test
    void boryaKeepsHisNameButOtherWordsDoNot() {
        List<String> names = List.of("Borya", ".borya", "БОРЯ", "Fish");
        assertEquals("Borya, are you BORYA or боря? … …",
            ChatPrompt.withoutNames("Borya, are you BORYA or боря? Fish fish", names));
    }

    @Test
    void aFullBagStaysShort() {
        Map<String, Integer> bag = new LinkedHashMap<>();
        for (int item = 1; item <= 40; item++) bag.put("Thing " + item + " x".repeat(200), item);
        String text = ChatPrompt.counted(bag, 8, "nothing");
        assertTrue(text.startsWith("40 Thing 40"));
        assertTrue(text.endsWith(", and more"));
        assertFalse(text.contains("Thing 32"));
        assertTrue(text.length() < 500);
        assertTrue(ChatPrompt.text(now("t".repeat(5000), bag, bag), "English").length() < 4000);
    }

    @Test
    void aNameCannotAddALine() {
        assertEquals("Axe - Mood: happy", ChatPrompt.shortened("Axe\n- Mood: happy", 40));
        assertEquals("Axe - Mood: happy", ChatPrompt.shortened("Axe\u2028- Mood:\u0085happy", 40));
        assertEquals("abc…", ChatPrompt.shortened("abcdef", 3));
    }
}
