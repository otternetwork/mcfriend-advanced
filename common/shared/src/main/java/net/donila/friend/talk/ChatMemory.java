package net.donila.friend.talk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.mind.Llm;

/**
 * The last questions and answers of the AI chat ({@link BoryaChat}), separate for every player and Borya. In memory
 * only. Whole exchanges go in and out, so a question never stays without its answer. Player names are cut out when an
 * exchange is stored and again when it is sent. Times are {@link System#nanoTime} values.
 */
public final class ChatMemory {
    static final int MOST_EXCHANGES = 4;
    static final int MOST_CHARACTERS = 1200;
    static final long NANOS = 10L * 60L * 1_000_000_000L;

    private final Map<Between, Talk> talks = new HashMap<>();
    private int timesCleared;

    /** Who talks with whom, by UUID. */
    public record Between(UUID player, UUID borya) {
    }

    /** A talk held with another model or in another language is not carried on. */
    public record Setting(String url, String model, String language) {
    }

    private record Remembered(Llm.Exchange exchange, long at) {
    }

    private record Talk(Setting setting, Deque<Remembered> exchanges) {
    }

    /** What goes to the model before the new question, the oldest first. The list is the caller's own. */
    public synchronized List<Llm.Exchange> earlier(Between who, Setting setting, Collection<String> names, long now) {
        forgetOld(now);
        Talk talk = this.talks.get(who);
        if (talk == null) return List.of();
        if (!talk.setting().equals(setting)) {
            this.talks.remove(who);
            return List.of();
        }

        List<Llm.Exchange> fitting = new ArrayList<>();
        int characters = 0;
        for (Iterator<Remembered> newestFirst = talk.exchanges().descendingIterator(); newestFirst.hasNext(); ) {
            Llm.Exchange exchange = withoutNames(newestFirst.next().exchange(), names);
            characters += exchange.question().length() + exchange.answer().length();
            if (characters > MOST_CHARACTERS) break;
            fitting.add(exchange);
        }
        Collections.reverse(fitting);
        return List.copyOf(fitting);
    }

    /** To be read before asking and given to {@link #remember} with the answer. */
    public synchronized int timesCleared() {
        return this.timesCleared;
    }

    /** Only for an answer the player got to see. Asked before the last {@link #forgetAll}, it is not stored. */
    public synchronized void remember(Between who, Setting setting, int clearedWhenAsked, Llm.Exchange exchange,
                                      Collection<String> names, long now) {
        if (clearedWhenAsked != this.timesCleared) return;
        if (exchange.question().isBlank() || exchange.answer().isBlank()) return;
        forgetOld(now);
        Talk talk = this.talks.get(who);
        if (talk == null || !talk.setting().equals(setting)) {
            talk = new Talk(setting, new ArrayDeque<>());
            this.talks.put(who, talk);
        }
        talk.exchanges().addLast(new Remembered(withoutNames(exchange, names), now));
        if (talk.exchanges().size() > MOST_EXCHANGES) talk.exchanges().removeFirst();
    }

    /** The player left. */
    public synchronized void forget(UUID player) {
        this.talks.keySet().removeIf(who -> who.player().equals(player));
    }

    public synchronized void forgetAll() {
        this.timesCleared++;
        this.talks.clear();
    }

    private void forgetOld(long now) {
        for (Talk talk : this.talks.values()) {
            talk.exchanges().removeIf(remembered -> now - remembered.at() >= NANOS);
        }
        this.talks.values().removeIf(talk -> talk.exchanges().isEmpty());
    }

    private static Llm.Exchange withoutNames(Llm.Exchange exchange, Collection<String> names) {
        return new Llm.Exchange(ChatPrompt.withoutNames(exchange.question(), names),
            ChatPrompt.withoutNames(exchange.answer(), names));
    }
}
