package net.donila.friend.talk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.donila.friend.mind.Llm;
import org.junit.jupiter.api.Test;

class ChatMemoryTest {
    private static final UUID ALEX = new UUID(1L, 1L);
    private static final UUID SAM = new UUID(2L, 2L);
    private static final UUID BORYA = new UUID(3L, 3L);
    private static final UUID SECOND_BORYA = new UUID(4L, 4L);
    private static final ChatMemory.Between ALEX_BORYA = new ChatMemory.Between(ALEX, BORYA);
    private static final ChatMemory.Setting LOCAL = new ChatMemory.Setting("http://localhost", "friend", "en_us");
    private static final List<String> NOBODY = List.of();
    // System.nanoTime can be negative.
    private static final long START = -5_000L;

    private final ChatMemory memory = new ChatMemory();

    private static Llm.Exchange said(String question, String answer) {
        return new Llm.Exchange(question, answer);
    }

    private void remember(ChatMemory.Between who, String question, long now) {
        this.memory.remember(who, LOCAL, this.memory.timesCleared(), said(question, "Meow"), NOBODY, now);
    }

    private List<String> questions(ChatMemory.Between who, ChatMemory.Setting setting, long now) {
        return this.memory.earlier(who, setting, NOBODY, now).stream().map(Llm.Exchange::question).toList();
    }

    @Test
    void theLastFourExchangesStayInOrder() {
        assertEquals(List.of(), questions(ALEX_BORYA, LOCAL, START));
        for (int i = 1; i <= 6; i++) remember(ALEX_BORYA, "Question " + i, START + i);
        assertEquals(List.of("Question 3", "Question 4", "Question 5", "Question 6"),
            questions(ALEX_BORYA, LOCAL, START + 7));
    }

    @Test
    void tooMuchTextDropsWholeOldExchanges() {
        String longest = "q".repeat(256);
        for (int i = 1; i <= 3; i++) {
            this.memory.remember(ALEX_BORYA, LOCAL, this.memory.timesCleared(),
                said(i + longest.substring(1), "a".repeat(340)), NOBODY, START);
        }
        List<Llm.Exchange> earlier = this.memory.earlier(ALEX_BORYA, LOCAL, NOBODY, START);
        assertEquals(2, earlier.size());
        assertTrue(earlier.get(0).question().startsWith("2"));
        assertEquals(340, earlier.get(0).answer().length());
    }

    @Test
    void theLongestAnswerAlwaysFits() {
        this.memory.remember(ALEX_BORYA, LOCAL, this.memory.timesCleared(),
            said("q".repeat(256), "a".repeat(361)), NOBODY, START);
        assertEquals(1, this.memory.earlier(ALEX_BORYA, LOCAL, NOBODY, START).size());
    }

    @Test
    void anExchangeOverTheLimitIsLeftOut() {
        this.memory.remember(ALEX_BORYA, LOCAL, this.memory.timesCleared(),
            said("Hi", "a".repeat(ChatMemory.MOST_CHARACTERS)), NOBODY, START);
        assertEquals(List.of(), questions(ALEX_BORYA, LOCAL, START));
    }

    @Test
    void everyExchangeIsForgottenAfterTenMinutes() {
        remember(ALEX_BORYA, "Old", START);
        remember(ALEX_BORYA, "New", START + 1);
        assertEquals(List.of("Old", "New"), questions(ALEX_BORYA, LOCAL, START + ChatMemory.NANOS - 1));
        assertEquals(List.of("New"), questions(ALEX_BORYA, LOCAL, START + ChatMemory.NANOS));
        assertEquals(List.of(), questions(ALEX_BORYA, LOCAL, START + ChatMemory.NANOS + 1));
    }

    @Test
    void aQuestionWithoutAnAnswerDoesNotStay() {
        remember(ALEX_BORYA, "Answered", START);
        // Asked, then a failure or an empty answer: the next question sees only what was answered.
        questions(ALEX_BORYA, LOCAL, START);
        this.memory.remember(ALEX_BORYA, LOCAL, this.memory.timesCleared(), said("Not answered", " "), NOBODY, START);
        assertEquals(List.of("Answered"), questions(ALEX_BORYA, LOCAL, START));
    }

    @Test
    void theWaitingQuestionSeesTheFirstAnswer() {
        List<Llm.Exchange> first = this.memory.earlier(ALEX_BORYA, LOCAL, NOBODY, START);
        remember(ALEX_BORYA, "First", START + 1);
        assertEquals(List.of("First"), questions(ALEX_BORYA, LOCAL, START + 2));
        assertEquals(List.of(), first, "a request on its way doesn't change");
        assertThrows(UnsupportedOperationException.class, () -> first.add(said("a", "b")));
    }

    @Test
    void playersAndBoryasAreSeparate() {
        ChatMemory.Between samBorya = new ChatMemory.Between(SAM, BORYA);
        ChatMemory.Between alexSecond = new ChatMemory.Between(ALEX, SECOND_BORYA);
        remember(ALEX_BORYA, "Alex's secret", START);
        assertEquals(List.of(), questions(samBorya, LOCAL, START));
        assertEquals(List.of(), questions(alexSecond, LOCAL, START));
        remember(samBorya, "Sam's secret", START);
        assertEquals(List.of("Alex's secret"), questions(ALEX_BORYA, LOCAL, START));
    }

    @Test
    void leavingForgetsOnlyThatPlayer() {
        ChatMemory.Between samBorya = new ChatMemory.Between(SAM, BORYA);
        remember(ALEX_BORYA, "Alex", START);
        remember(new ChatMemory.Between(ALEX, SECOND_BORYA), "Alex again", START);
        remember(samBorya, "Sam", START);
        this.memory.forget(ALEX);
        assertEquals(List.of(), questions(ALEX_BORYA, LOCAL, START));
        assertEquals(List.of(), questions(new ChatMemory.Between(ALEX, SECOND_BORYA), LOCAL, START));
        assertEquals(List.of("Sam"), questions(samBorya, LOCAL, START));
    }

    @Test
    void anotherLanguageAddressOrModelStartsAnew() {
        for (ChatMemory.Setting changed : List.of(
                new ChatMemory.Setting("http://localhost", "friend", "ru_ru"),
                new ChatMemory.Setting("https://api.openai.com", "friend", "en_us"),
                new ChatMemory.Setting("http://localhost", "other", "en_us"))) {
            remember(ALEX_BORYA, "Before", START);
            assertEquals(List.of(), questions(ALEX_BORYA, changed, START));
            assertEquals(List.of(), questions(ALEX_BORYA, LOCAL, START), "gone for good");
        }
    }

    @Test
    void anAnswerInAnotherSettingReplacesTheOldTalk() {
        ChatMemory.Setting russian = new ChatMemory.Setting("http://localhost", "friend", "ru_ru");
        remember(ALEX_BORYA, "Before", START);
        this.memory.remember(ALEX_BORYA, russian, this.memory.timesCleared(), said("После", "Мяу"), NOBODY, START);
        assertEquals(List.of("После"), questions(ALEX_BORYA, russian, START));
    }

    @Test
    void switchingOffOrClosingTheWorldForgetsEveryone() {
        remember(ALEX_BORYA, "Alex", START);
        this.memory.forgetAll();
        assertEquals(List.of(), questions(ALEX_BORYA, LOCAL, START));
    }

    @Test
    void anAnswerFromBeforeSwitchingOffIsNotStored() {
        int clearedWhenAsked = this.memory.timesCleared();
        this.memory.forgetAll();
        this.memory.remember(ALEX_BORYA, LOCAL, clearedWhenAsked, said("Before", "Late"), NOBODY, START);
        assertEquals(List.of(), questions(ALEX_BORYA, LOCAL, START));
        remember(ALEX_BORYA, "After", START);
        assertEquals(List.of("After"), questions(ALEX_BORYA, LOCAL, START));
    }

    @Test
    void namesAreCutWhenStoredAndWhenSent() {
        this.memory.remember(ALEX_BORYA, LOCAL, this.memory.timesCleared(),
            said("Is MARKED_One with MARKED_Two?", "marked_one hides"),
            List.of("MARKED_One"), START);
        assertEquals(List.of(said("Is … with MARKED_Two?", "… hides")),
            this.memory.earlier(ALEX_BORYA, LOCAL, NOBODY, START));
        // MARKED_Two joined only after it was stored.
        assertEquals(List.of(said("Is … with …?", "… hides")),
            this.memory.earlier(ALEX_BORYA, LOCAL, List.of("MARKED_Two"), START));
    }
}
