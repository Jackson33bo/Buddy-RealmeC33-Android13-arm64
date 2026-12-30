package app.buddy.assistant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Run with a plain JVM (see run.sh): which thing on the screen is meant. */
public final class SightTests {
    private static int failed;

    private static void is(String what, Object got, String want) {
        if (String.valueOf(got).equals(want)) return;
        failed++;
        System.out.println("FAIL " + what + ": " + got + " instead of " + want);
    }

    private static Sight.Thing t(String label, int x, int y, int w, int h) {
        return new Sight.Thing(label, x, y, w, h);
    }

    private static String named(List<Sight.Thing> all, String said) {
        Sight.Thing r = Sight.named(all, LiveOrder.names(LiveOrder.norm(said)), Sight.Want.of(said).nameless());
        return r == null ? "none" : r.toString();
    }

    private static String placed(List<Sight.Thing> all, List<Sight.Thing> list, String said, Sight.Colours c) {
        Sight.Thing r = Sight.placed(all, list, Sight.Want.of(said), 720, 1600, c);
        return r == null ? "none" : r.toString();
    }

    private static String want(String said) {
        Sight.Want w = Sight.Want.of(said);
        return w.name + "/" + w.nth + "/" + w.across + "/" + w.down + "/" + w.colour;
    }

    public static void main(String[] args) {
        // names, as the reader gives them on real pictures
        List<Sight.Thing> chat = Arrays.asList(t("Ana García", 156, 178, 160, 30), t("Vale, nos vemos Iuego", 156, 224, 280, 26),
                t("Tra bajo", 156, 478, 120, 30), t("Lu cía", 156, 928, 80, 30), t("Condicicnes y privacidad", 200, 1500, 300, 20),
                t("Casa_SG", 140, 276, 90, 24), t("WhatsAp", 32, 70, 180, 40));
        is("exact", named(chat, "Ana García"), "Ana García@236,193");
        is("a part", named(chat, "ana"), "Ana García@236,193");
        is("a word cut in two", named(chat, "trabajo"), "Tra bajo@216,493");
        is("an accent and a cut", named(chat, "el chat de Lucía"), "Lu cía@196,943");
        is("a letter misread", named(chat, "condiciones y privacidad"), "Condicicnes y privacidad@350,1510");
        is("a figure misread", named(chat, "casa 5G"), "Casa_SG@185,288");
        is("a letter missing", named(chat, "WhatsApp"), "WhatsAp@122,90");
        is("I for l", named(chat, "nos vemos luego"), "Vale, nos vemos Iuego@296,237");
        is("short names aren't guessed", named(chat, "Eva"), "none");
        is("a place isn't part of a text", named(Arrays.asList(t("Sé el primero en comentar", 0, 0, 300, 30)), "el primero"), "none");
        is("but can be a name", named(Arrays.asList(t("Primero", 0, 0, 300, 30)), "primero"), "Primero@150,15");
        is("a kind in a name", want("Video 3 de abajo"), "3/0/null/1/0");
        is("not there", named(chat, "Papá"), "none");
        // a button and its text are one; two buttons are two
        List<Sight.Thing> shop = Arrays.asList(t("Comprar", 40, 620, 290, 64), t("Comprar", 135, 638, 100, 26), t("Comprar", 390, 620, 290, 64),
                t("Comprar", 485, 638, 100, 26), t("Comprar", 40, 1180, 290, 64), t("Ver más", 60, 1360, 600, 90), t("Ver más", 300, 1390, 120, 28));
        is("button and text", named(shop, "ver más"), "Ver más@360,1405");
        is("several: none", named(shop, "comprar"), "none");
        is("the second of several", placed(shop, null, "el segundo comprar", null), "Comprar@535,652");
        is("the last", placed(shop, null, "el último comprar", null), "Comprar@185,1212");
        is("the lower one", placed(shop, null, "comprar de abajo", null), "Comprar@185,1212");
        is("the upper one: two as high", placed(shop, null, "comprar de arriba", null), "none");
        is("upper right", placed(shop, null, "el comprar de arriba a la derecha", null), "Comprar@535,652");
        is("the fourth of three", placed(shop, null, "el cuarto comprar", null), "none");
        // a list, corners
        List<Sight.Thing> rows = new ArrayList<>();
        for (int i = 0; i < 6; i++) rows.add(t("fila " + (i + 1), 0, 200 + 150 * i, 720, 150));
        List<Sight.Thing> all = new ArrayList<>(rows);
        all.addAll(Arrays.asList(t("", 640, 60, 60, 60), t("", 560, 60, 60, 60), t("Atrás", 10, 60, 60, 60), t("", 600, 1380, 100, 100)));
        is("the first of the list", placed(all, rows, "el primero", null), "fila 1@360,275");
        is("the third", placed(all, rows, "la tercera opción", null), "fila 3@360,575");
        is("last chat", placed(all, rows, "el último chat", null), "fila 6@360,1025");
        is("no list", placed(all, null, "el primero", null), "none");
        is("top right", placed(all, rows, "el icono de arriba a la derecha", null), "@670,90");
        is("top left", placed(all, rows, "el botón de arriba a la izquierda", null), "Atrás@40,90");
        is("bottom right", placed(all, rows, "bottom right button", null), "@650,1430");
        is("nothing there", placed(all, rows, "abajo a la izquierda", null), "none");
        // colours
        Sight.Colours c = (th, k) -> th.y == 1380 && k == Sight.GREEN || th.y == 500 && k == Sight.WHITE ? .8f : .05f;
        is("the green one", placed(all, rows, "el botón verde", c), "@650,1430");
        is("no red", placed(all, rows, "el rojo", c), "none");
        is("colour with no picture", placed(all, rows, "el botón verde", null), "none");
        is("who is called Rosa", want("Rosa"), "rosa/0/null/null/0");
        is("pink", want("el botón rosa"), "/0/null/null/7");
        is("name and colour", want("el botón de jugar verde"), "jugar/0/null/null/4");
        is("place words", want("el que está más arriba a la izquierda"), "/0/-1/-1/0");
        is("in the middle", want("el botón del medio"), "/0/0/0/0");
        is("just a name", want("el chat de ana"), "ana/0/null/null/0");
        int[][] seen = {{0xD63C3C, Sight.RED}, {0x2EA043, Sight.GREEN}, {0x286EDC, Sight.BLUE}, {0xFFE600, Sight.YELLOW}, {0xFF9500, Sight.ORANGE},
                {0x8E44AD, Sight.PURPLE}, {0xFF2D92, Sight.PINK}, {0xFFFFFF, Sight.WHITE}, {0x101418, Sight.BLACK}, {0x909090, Sight.GREY},
                {0x54DFFF, Sight.BLUE}, {0x00A884, Sight.GREEN}, {0xFFC0CB, Sight.PINK}};
        for (int[] s : seen) is("colour " + Integer.toHexString(s[0]), Sight.colour(s[0]), String.valueOf(s[1]));
        System.out.println("sight failures: " + failed);
        if (failed > 0) System.exit(1);
    }
}
