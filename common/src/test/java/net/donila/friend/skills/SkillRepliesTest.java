package net.donila.friend.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SkillRepliesTest {
    private static final long LIMIT = SkillReplies.LOST_AFTER_MS;

    private final SkillReplies<String> replies = new SkillReplies<>();

    @Test
    void snapshotsWithoutRequestsAreShown() {
        assertTrue(this.replies.accept("first", 0, 0L));
        assertTrue(this.replies.accept("second", 0, 1000L));
    }

    @Test
    void lateOldSnapshotDoesNotUndoThePurchase() {
        this.replies.requestSent(1000L);
        assertFalse(this.replies.accept("old", 0, 1100L));
        assertFalse(this.replies.accept("old", 0, 6000L));
        assertTrue(this.replies.accept("bought", 1, 6100L));
        assertTrue(this.replies.accept("later", 1, 7000L));
    }

    @Test
    void everyRequestNeedsItsAnswer() {
        this.replies.requestSent(1000L);
        this.replies.requestSent(1010L);
        assertFalse(this.replies.accept("one answered", 1, 1100L));
        assertTrue(this.replies.accept("both answered", 2, 1200L));
    }

    @Test
    void lostReplyBlocksOnlyForALimitedTime() {
        this.replies.requestSent(0L);
        assertFalse(this.replies.accept("old", 0, LIMIT - 1L));
        assertTrue(this.replies.accept("new", 0, LIMIT));
        assertTrue(this.replies.accept("newer", 0, LIMIT + 1L));
    }

    @Test
    void newRequestsDoNotProlongTheWaitForALostReply() {
        this.replies.requestSent(0L);
        this.replies.requestSent(20000L);
        assertFalse(this.replies.accept("old", 1, 20100L));
        assertTrue(this.replies.accept("new", 1, LIMIT));
    }

    @Test
    void lastRejectedSnapshotIsShownOnceWhenTheWaitIsOver() {
        this.replies.requestSent(0L);
        assertFalse(this.replies.accept("first", 0, 100L));
        assertFalse(this.replies.accept("last", 0, 200L));
        assertNull(this.replies.takeOverdue(LIMIT - 1L));
        assertEquals("last", this.replies.takeOverdue(LIMIT));
        assertNull(this.replies.takeOverdue(LIMIT + 1L));
    }

    @Test
    void rejectedSnapshotIsForgottenWhenANewerOneIsShown() {
        this.replies.requestSent(0L);
        assertFalse(this.replies.accept("old", 0, 100L));
        assertTrue(this.replies.accept("bought", 1, 200L));
        assertNull(this.replies.takeOverdue(LIMIT));

        this.replies.requestSent(LIMIT);
        assertNull(this.replies.takeOverdue(2L * LIMIT));
    }

    @Test
    void purchasesAreProtectedAgainAfterALostReply() {
        this.replies.requestSent(0L);
        assertFalse(this.replies.accept("old", 0, 100L));
        assertEquals("old", this.replies.takeOverdue(LIMIT));

        this.replies.requestSent(LIMIT + 10L);
        assertFalse(this.replies.accept("old", 0, LIMIT + 5000L));
        assertTrue(this.replies.accept("bought", 1, LIMIT + 5100L));
    }

    @Test
    void newConnectionStartsFromZero() {
        this.replies.requestSent(0L);
        assertFalse(this.replies.accept("old server", 0, 5L));
        this.replies.reset();
        assertNull(this.replies.takeOverdue(LIMIT));
        assertTrue(this.replies.accept("new server", 0, LIMIT));
        this.replies.requestSent(LIMIT + 20L);
        assertFalse(this.replies.accept("old", 0, LIMIT + 30L));
        assertTrue(this.replies.accept("bought", 1, LIMIT + 40L));
    }
}
