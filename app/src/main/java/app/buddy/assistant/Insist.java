package app.buddy.assistant;

import java.util.regex.Pattern;

/**
 * A chat's "insistent mode": the agent works on until the task is done, however long it takes. A turn that ends without
 * the agent saying it is done (it gave up, it stopped halfway to report, its service failed) is followed by another.
 * Only the user ends it: Stop, a card they denied or didn't answer, a new message, the switch; or the agent, when it is
 * done or can't go on without something only the user can give. No Android classes (tests/).
 */
final class Insist {
    /** What the agent ends its answer with; never shown (see ChatHub). */
    static final String DONE = "[TASK_DONE]", USER = "[NEEDS_USER]";

    /** Waits before the next turn when one did nothing or failed (ms): the last one from then on. */
    private static final long[] WAIT = {1_500, 10_000, 60_000, 5 * 60_000, 15 * 60_000, 30 * 60_000};

    private static final Pattern EXCUSE = Pattern.compile("\\b(no puedo|no podre|no he podido|no pude|no me es posible|"
            + "no es posible|no tengo (la )?(forma|manera|capacidad|posibilidad|acceso)|no soy capaz|no consigo|"
            + "no he conseguido|no logro|no he logrado|no se puede|i can'?t|i cannot|i am not able|i'?m not able|"
            + "i am unable|i'?m unable|i couldn'?t|i could not|unable to|not possible)\\b");

    private Insist() {}

    private static final String ENDS = "Vexa sends you back to work each time you end your turn, until your answer ends "
            + "with one of these two marks (Vexa hides them): " + DONE + " when all of the task is done and you have checked "
            + "it, or when there was nothing to do but answer; " + USER + " only when you can't go on without something "
            + "only the user can give (a password, a decision, a payment), or when it is unsafe: say what it is.";

    /** The rules, added to each message of a chat that has the mode on. */
    static final String RULES = "\n\n[Vexa, insistent mode (the user turned it on): work until this task is done, however "
            + "long it takes. Don't stop halfway to report or to ask whether to go on. In long work, keep a list of what is "
            + "done and what is left. When one way fails, try others: another screen or button, search inside the app, "
            + "Android settings, a direct link (open_url), another installed app, the web, a file or the Linux tools if you "
            + "have them. Look through all your tools first. Don't repeat a way that already failed. This doesn't change "
            + "approval cards or what you shouldn't do: if the user denied or didn't answer a card, or pressed Stop, stop "
            + "there. " + ENDS + "]";

    static final String FAILED = "[Vexa, insistent mode: that didn't work. Try a different way, not the same one "
            + "again.]";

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

    /** The mark in an answer, or "". */
    static String mark(String reply) {
        return reply == null ? "" : reply.contains(USER) ? USER : reply.contains(DONE) ? DONE : "";
    }

    /** The answer without the marks. */
    static String strip(String reply) {
        return reply.replace(DONE, "").replace(USER, "").trim();
    }

    /**
     * Does the agent go on after this turn? mark: how its answer ended. "Done" with a "can't" is sent back once
     * (doubted: it was already).
     */
    static boolean again(String reply, String mark, boolean refused, boolean doubted) {
        if (refused || USER.equals(mark)) return false;
        return !DONE.equals(mark) || excuse(reply) && !doubted;
    }

    /** How long to wait first (ms): idle is how many turns in a row did nothing or failed. */
    static long wait(int idle) {
        return WAIT[Math.max(0, Math.min(idle, WAIT.length - 1))];
    }

    static String next(boolean failed) {
        return "[Vexa, insistent mode: " + (failed ? "your last turn was cut off by an error. " : "the task isn't done yet. ")
                + "Look at how things stand now, don't redo what is done, and go on with what is left; where a way failed, "
                + "take one you haven't tried. " + ENDS + "]";
    }
}
