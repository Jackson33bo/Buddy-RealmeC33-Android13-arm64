package app.buddy.assistant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which of the things on the screen the user means: by its name, also as a picture reader misreads it ("lnicio",
 * "Tra bajo"), by its place ("el segundo", "arriba a la derecha"), its colour ("el botón rojo"), or by both ("el
 * segundo comprar"). When more than one thing fits, none is given. No Android classes (tests/SightTests).
 */
final class Sight {
    static final class Thing {
        final String label;
        final int x, y, w, h;

        Thing(String label, int x, int y, int w, int h) {
            this.label = label == null ? "" : label;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        int cx() {
            return x + w / 2;
        }

        int cy() {
            return y + h / 2;
        }

        boolean in(Thing o) {
            return cx() >= o.x && cx() < o.x + o.w && cy() >= o.y && cy() < o.y + o.h;
        }

        @Override
        public String toString() {
            return label + "@" + cx() + "," + cy();
        }
    }

    /** How much of a thing (0 to 1) has a colour. */
    interface Colours {
        float share(Thing t, int colour);
    }

    static final int RED = 1, ORANGE = 2, YELLOW = 3, GREEN = 4, BLUE = 5, PURPLE = 6, PINK = 7, WHITE = 8, BLACK = 9, GREY = 10;

    private static final Map<String, Integer> ORDINALS = new HashMap<>(), COLOURS = new HashMap<>();
    private static final Set<String> KINDS = set("boton icono opcion elemento cosa foto imagen video chat conversacion mensaje enlace "
            + "resultado fila cuadro button icon option item thing one photo picture video message link result row"),
            GLUE = set("de del la el los las lo en a al que esta hay y con mas todo color parte lado esquina pantalla the of in on at "
                    + "with and most color colour side corner screen");

    static {
        String[] n = {"primer primero primera first", "segundo segunda second", "tercer tercero tercera third", "cuarto cuarta fourth",
                "quinto quinta fifth", "sexto sexta sixth", "septimo septima seventh", "octavo octava eighth"};
        for (int i = 0; i < n.length; i++) for (String w : n[i].split(" ")) ORDINALS.put(w, i + 1);
        for (String w : "ultimo ultima last".split(" ")) ORDINALS.put(w, -1);
        for (String w : "penultimo penultima".split(" ")) ORDINALS.put(w, -2);
        String[] c = {"", "rojo roja red", "naranja orange", "amarillo amarilla yellow", "verde green", "azul celeste blue",
                "morado morada violeta lila purple", "rosa pink", "blanco blanca white", "negro negra black", "gris grey gray"};
        for (int i = 1; i < c.length; i++) for (String w : c[i].split(" ")) COLOURS.put(w, i);
    }

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    /** What was said, taken apart: "el segundo comprar" is the name "comprar" and the second. */
    static final class Want {
        /** What it says; "": anything. */
        String name = "";
        /** 1: the first…, -1: the last; 0: not said. */
        int nth;
        /** -1 left or up, 1 right or down, 0 the middle; null: not said. */
        Integer across, down;
        /** RED…; 0: not said. */
        int colour;

        /** Only a place or a colour: "el primero" isn't "Sé el primero en comentar". */
        boolean nameless() {
            return placed() && name.isEmpty();
        }

        /** Is there more to go by than a name? */
        boolean placed() {
            return nth != 0 || across != null || down != null || colour != 0;
        }

        static Want of(String said) {
            Want w = new Want();
            List<String> name = new ArrayList<>();
            String[] all = LiveOrder.norm(said).split(" ");
            for (int i = 0; i < all.length; i++) {
                String t = all[i];
                if (ORDINALS.containsKey(t) && w.nth == 0) w.nth = ORDINALS.get(t);
                else if ((t.equals("arriba") || t.equals("top")) && w.down == null) w.down = -1;
                else if ((t.equals("abajo") || t.equals("bottom")) && w.down == null) w.down = 1;
                else if ((t.equals("izquierda") || t.equals("left")) && w.across == null) w.across = -1;
                else if ((t.equals("derecha") || t.equals("right")) && w.across == null) w.across = 1;
                else if ((t.equals("medio") || t.equals("centro") || t.equals("middle") || t.equals("center")) && w.down == null) w.down = 0;
                // (a person or a shop can be called Rosa or Blanca: a colour comes after something)
                else if (COLOURS.containsKey(t) && w.colour == 0 && i > 0) w.colour = COLOURS.get(t);
                else if (!KINDS.contains(t) || !GLUE.containsAll(name)) name.add(t); // (a "button" says nothing, a "Video 3" does)
            }
            while (!name.isEmpty() && GLUE.contains(name.get(0))) name.remove(0);
            while (!name.isEmpty() && GLUE.contains(name.get(name.size() - 1))) name.remove(name.size() - 1);
            w.name = String.join(" ", name);
            if (w.down != null && w.down == 0 && w.across == null) w.across = 0;
            return w;
        }
    }

    /** Letters a picture reader takes for one another are one letter here; no spaces, which it adds and loses. */
    static String shape(String s) {
        return LiveOrder.loose(s).replace("rn", "m").replace("vv", "w").replace('l', 'i').replace('1', 'i').replace('0', 'o')
                .replace('5', 's').replace('8', 'b').replace(" ", "");
    }

    /** How well a label says a name: 3 just that, 2 among other words, 1 but for a letter or two, 0 not. */
    static int says(String label, String name) {
        String l = LiveOrder.loose(label), n = LiveOrder.loose(name);
        if (l.isEmpty() || n.isEmpty()) return 0;
        String a = shape(label), b = shape(name);
        if (l.equals(n) || a.equals(b)) return 3;
        if (label.length() <= 80 && ((" " + l + " ").contains(" " + n + " ") || b.length() >= 5 && a.contains(b))) return 2;
        int off = b.length() >= 10 ? 2 : b.length() >= 6 ? 1 : 0;
        return off > 0 && Math.abs(a.length() - b.length()) <= off && distance(a, b) <= off ? 1 : 0;
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int corner = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int was = row[j];
                row[j] = Math.min(Math.min(row[j], row[j - 1]) + 1, corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                corner = was;
            }
        }
        return row[b.length()];
    }

    /** The one thing that says one of the names, likeliest first (see LiveOrder.names; exact: and nothing else); null: none, or several. */
    static Thing named(List<Thing> all, List<String> names, boolean exact) {
        for (int how = 3; how >= (exact ? 3 : 1); how--) {
            for (String n : names) {
                List<Thing> f = saying(all, n, how);
                if (!f.isEmpty()) return f.size() == 1 ? f.get(0) : null;
            }
        }
        return null;
    }

    private static List<Thing> saying(List<Thing> all, String name, int how) {
        List<Thing> out = new ArrayList<>();
        for (Thing t : all) if (says(t.label, name) == how) out.add(t);
        return apart(out);
    }

    /** A button and the text in it are one thing: the inner one is left out. */
    private static List<Thing> apart(List<Thing> all) {
        List<Thing> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Thing t = all.get(i);
            boolean inside = false;
            for (int k = 0; k < all.size() && !inside; k++) {
                Thing o = all.get(k);
                long mine = (long) t.w * t.h, its = (long) o.w * o.h;
                inside = k != i && t.in(o) && (its > mine || its == mine && k < i);
            }
            if (!inside) out.add(t);
        }
        return out;
    }

    /**
     * The one thing meant by a place or a colour, and a name if one was said. list: the items of the screen's list, for
     * "the second" with no name (null or empty: there's none); c: null when there's no picture to tell colours by.
     */
    static Thing placed(List<Thing> all, List<Thing> list, Want w, int width, int height, Colours c) {
        if (!w.placed() || w.colour != 0 && c == null) return null;
        List<Thing> in = new ArrayList<>();
        if (!w.name.isEmpty()) for (int how = 3; how >= 1 && in.isEmpty(); how--) in = saying(all, w.name, how);
        else if (w.nth != 0 && w.colour == 0) in = list == null ? in : new ArrayList<>(list);
        else in = new ArrayList<>(all);
        if (w.colour != 0) {
            List<Thing> of = new ArrayList<>();
            for (Thing t : in) if (c.share(t, w.colour) >= .3f) of.add(t);
            in = apart(of);
        }
        if (in.isEmpty()) return null;
        if (w.nth != 0) {
            if (w.across != null || w.down != null) { // ("the first one at the bottom": two places, no telling which counts)
                return null;
            }
            reading(in);
            int i = w.nth > 0 ? w.nth - 1 : in.size() + w.nth;
            return i >= 0 && i < in.size() ? in.get(i) : null;
        }
        if (w.across == null && w.down == null) return in.size() == 1 ? in.get(0) : null;
        return nearest(in, w, width, height);
    }

    /** The one nearest the side or corner said, if it is on that side and no other is about as near. */
    private static Thing nearest(List<Thing> in, Want w, int width, int height) {
        boolean one = !w.name.isEmpty() || w.colour != 0; // (the upper of two "Buy": wherever they are)
        Thing best = null;
        double d1 = 9, d2 = 9;
        for (Thing t : in) {
            double x = (double) t.cx() / width, y = (double) t.cy() / height, dx = 0, dy = 0;
            if (w.across != null) dx = w.across < 0 ? x : w.across > 0 ? 1 - x : Math.abs(x - .5);
            if (w.down != null) dy = w.down < 0 ? y : w.down > 0 ? 1 - y : Math.abs(y - .5);
            if (!one && (dx > .34 || dy > .34)) continue;
            double d = dx + dy;
            if (d < d1) {
                d2 = d1;
                d1 = d;
                best = t;
            } else d2 = Math.min(d2, d);
        }
        return d2 - d1 < .03 ? null : best;
    }

    /** As one reads: rows from the top, each from the left. */
    static void reading(List<Thing> l) {
        Collections.sort(l, (a, b) -> a.cy() != b.cy() ? a.cy() - b.cy() : a.cx() - b.cx());
        for (int from = 0; from < l.size(); ) {
            int to = from + 1;
            while (to < l.size() && l.get(to).cy() - l.get(from).cy() <= Math.min(l.get(to).h, l.get(from).h) / 2) to++;
            Collections.sort(l.subList(from, to), (a, b) -> a.cx() - b.cx());
            from = to;
        }
    }

    /** The colour a person would call it (RED…). */
    static int colour(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        int d = max - min;
        if (max < 50) return BLACK;
        if (d < 30 || d < max * .14f) return max > 228 ? WHITE : max < 70 ? BLACK : GREY;
        float hue = max == r ? 60f * (g - b) / d : max == g ? 120 + 60f * (b - r) / d : 240 + 60f * (r - g) / d;
        if (hue < 0) hue += 360;
        boolean pale = d < max * .55f && max > 190;
        if (hue < 14 || hue >= 345) return pale ? PINK : RED;
        return hue < 42 ? ORANGE : hue < 68 ? YELLOW : hue < 168 ? GREEN : hue < 255 ? BLUE : hue < 295 ? PURPLE : PINK;
    }
}
