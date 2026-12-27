package app.buddy.assistant;

import java.util.regex.Pattern;

/**
 * A chat's "insistent mode": a task that fails is tried in other ways before Buddy says it can't. It never goes past a
 * card the user denied or didn't answer, or a Stop. No Android classes (tests/).
 */
final class Insist {
    /** Times Buddy is sent back after answering that it can't. */
    static final int TRIES = 5;
    /** Phone tool calls for one message, after which it is told to stop and report. */
    static final int STEPS = 40;

    private static final Pattern EXCUSE = Pattern.compile("\\b(no puedo|no podre|no he podido|no pude|no me es posible|"
            + "no es posible|no tengo (la )?(forma|manera|capacidad|posibilidad|acceso)|no soy capaz|no consigo|"
            + "no he conseguido|no logro|no he logrado|no se puede|i can'?t|i cannot|i am not able|i'?m not able|"
            + "i am unable|i'?m unable|i couldn'?t|i could not|unable to|not possible)\\b");

    private Insist() {}

    /** The rules, added to each message of a chat that has the mode on. */
    static final String RULES = "\n\n[Buddy, insistent mode (the user turned it on): get this task done. When one way "
            + "fails, try others before answering that you can't: at least five different ones, such as another screen or "
            + "button, search inside the app, Android settings, a direct link (open_url), another installed app, the web, "
            + "a file or the Linux tools if you have them. Look through all your tools first. Don't repeat a way that "
            + "already failed. This doesn't change approval cards or what you shouldn't do: if the user denied or didn't "
            + "answer a card, or pressed Stop, stop there, and if something is unsafe say so. If every way fails, list "
            + "what you tried and what happened.]";

    static final String FAILED = "[Buddy, insistent mode: that didn't work. Try a different way, not the same one "
            + "again.]";
    static final String ENOUGH = "[Buddy, insistent mode: this task reached its limit of steps. Stop using the phone "
            + "now and tell the user what you tried and what happened.]";

    static boolean excuse(String reply) {
        if (reply == null) return false;
        String start = Memory.plain(reply.replace('’', '\''));
        return EXCUSE.matcher(start.substring(0, Math.min(300, start.length()))).find();
    }

    /** The user's own word ended it: not something to go around. */
    static boolean refused(String result) {
        return result != null && (result.startsWith("DENIED") || result.startsWith("STOPPED")
                || result.startsWith("NOT ANSWERED"));
    }

    static boolean again(String reply, int tried, int steps, boolean refused) {
        return !refused && tried < TRIES && steps < STEPS && excuse(reply);
    }

    static String next(int tried) {
        return "[Buddy, insistent mode, try " + tried + " of " + TRIES + ": you answered that you can't. Try a way you "
                + "haven't tried yet and do the task. If it is something you shouldn't do, say that plainly instead.]";
    }
}
