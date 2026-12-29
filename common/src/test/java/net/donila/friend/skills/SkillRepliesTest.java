package net.donila.friend.skills;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SkillRepliesTest {
    private final SkillReplies replies = new SkillReplies();

    @Test
    void snapshotsWithoutRequestsAreShown() {
        assertTrue(this.replies.accept(0, 0L));
        assertTrue(this.replies.accept(0, 1000L));
    }

    @Test
    void lateOldSnapshotDoesNotUndoThePurchase() {
        this.replies.requestSent(1000L);
        assertFalse(this.replies.accept(0, 1100L));
        assertFalse(this.replies.accept(0, 6000L));
        assertTrue(this.replies.accept(1, 6100L));
        assertTrue(this.replies.accept(1, 7000L));
    }

    @Test
    void everyRequestNeedsItsAnswer() {
        this.replies.requestSent(1000L);
        this.replies.requestSent(1010L);
        assertFalse(this.replies.accept(1, 1100L));
        assertTrue(this.replies.accept(2, 1200L));
    }

    @Test
    void lostReplyBlocksOnlyForALimitedTime() {
        this.replies.requestSent(0L);
        assertFalse(this.replies.accept(0, SkillReplies.LOST_AFTER_MS - 1L));
        assertTrue(this.replies.accept(0, SkillReplies.LOST_AFTER_MS));
        assertTrue(this.replies.accept(0, SkillReplies.LOST_AFTER_MS + 1L));
    }

    @Test
    void newRequestsDoNotProlongTheWaitForALostReply() {
        this.replies.requestSent(0L);
        this.replies.requestSent(20000L);
        assertFalse(this.replies.accept(1, 20100L));
        assertTrue(this.replies.accept(1, SkillReplies.LOST_AFTER_MS));
    }

    @Test
    void purchasesAreProtectedAgainAfterALostReply() {
        long later = SkillReplies.LOST_AFTER_MS;
        this.replies.requestSent(0L);
        assertTrue(this.replies.accept(0, later));

        this.replies.requestSent(later + 10L);
        assertFalse(this.replies.accept(0, later + 5000L));
        assertTrue(this.replies.accept(1, later + 5100L));
    }

    @Test
    void newConnectionStartsFromZero() {
        this.replies.requestSent(0L);
        this.replies.reset();
        assertTrue(this.replies.accept(0, 10L));
        this.replies.requestSent(20L);
        assertFalse(this.replies.accept(0, 30L));
        assertTrue(this.replies.accept(1, 40L));
    }
}
