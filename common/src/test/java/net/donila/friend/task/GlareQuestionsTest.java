package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class GlareQuestionsTest {
    private static final BlockPos CORNER = new BlockPos(100, 64, -200);

    @Test
    void waitsTwoMinutesBetweenQuestions() {
        GlareQuestions questions = new GlareQuestions();
        assertTrue(questions.may(0L, 0L, CORNER));
        questions.asked(0L, 0L, CORNER);
        assertFalse(questions.may(GlareQuestions.PAUSE - 1L, 0L, CORNER.east(20)));
        assertTrue(questions.may(GlareQuestions.PAUSE, 0L, CORNER.east(20)));
    }

    @Test
    void asksAboutOneCornerOnceADay() {
        GlareQuestions questions = new GlareQuestions();
        questions.asked(0L, 5L, CORNER);
        assertFalse(questions.may(10_000L, 5L, CORNER));
        // The glare picks a random dark cell: the next one in the same corner is no reason to ask again.
        assertFalse(questions.may(10_000L, 5L, CORNER.south(2)));
        assertTrue(questions.may(10_000L, 5L, CORNER.south(10)));
        assertTrue(questions.may(10_000L, 6L, CORNER));
    }

    @Test
    void asksThreeTimesADay() {
        GlareQuestions questions = new GlareQuestions();
        for (int asked = 0; asked < GlareQuestions.PER_DAY; asked++) {
            long time = asked * GlareQuestions.PAUSE;
            BlockPos spot = CORNER.east(asked * 10);
            assertTrue(questions.may(time, 7L, spot));
            questions.asked(time, 7L, spot);
        }

        assertFalse(questions.may(20_000L, 7L, CORNER.west(50)));
        assertTrue(questions.may(20_000L, 8L, CORNER.west(50)));
        questions.asked(20_000L, 8L, CORNER.west(50));
        assertTrue(questions.may(30_000L, 8L, CORNER), "yesterday's corners are forgotten");
    }

    @Test
    void thePauseOutlivesMidnight() {
        GlareQuestions questions = new GlareQuestions();
        questions.asked(1_000L, 1L, CORNER);
        assertFalse(questions.may(1_100L, 2L, CORNER));
    }
}
