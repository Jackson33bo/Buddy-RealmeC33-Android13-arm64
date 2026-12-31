package app.buddy.assistant;

/** What two readings of the screen (Tools.screenPrint) say of a page on its way. No Android classes (tests/PlacesTests). */
final class ScreenPrint {
    private ScreenPrint() {
    }

    /** Hardly more than a title and a back arrow. */
    private static final int BARE = 4;

    /** The same screen, but for the focus? */
    static boolean same(String a, String b) {
        return a.equals(b) || a.replaceAll("(?m)^([-\\d,]+(?: c)?(?: s)?) f", "$1").equals(b.replaceAll("(?m)^([-\\d,]+(?: c)?(?: s)?) f", "$1"));
    }

    /** A page full of things gave way to one with next to nothing on it, in the same window or another (not a card over it). */
    static boolean bare(String before, String now) {
        return texts(before) > 2 * BARE && texts(now) < BARE;
    }

    /** How many places say something. */
    static int texts(String print) {
        int n = 0;
        for (String l : print.split("\n")) {
            int sp = l.indexOf(' ');
            if (l.startsWith("window ") || sp < 0) continue;
            String[] p = l.substring(sp + 1).split("\\|", -1);
            if (p.length > 1 && !(p[0].replaceFirst("^(?:[csfd] )*", "").equals("null") || p[0].isEmpty()) || p.length > 1 && !p[1].equals("null") && !p[1].isEmpty()) n++;
        }
        return n;
    }
}
