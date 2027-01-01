package app.buddy.assistant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The screen as the agents read it (ScreenRows). */
final class ScreenRowsTests {
    static int n;

    static ScreenRows.Row row(int depth, String type, String text, String desc, String flags) {
        ScreenRows.Row r = new ScreenRows.Row();
        r.id = n++;
        r.depth = depth;
        r.type = type;
        r.text = text;
        r.desc = desc;
        r.flags = flags;
        r.x = 1;
        r.y = 2;
        return r;
    }

    static void is(String what, String want, ScreenRows.Row... rows) {
        n = 0;
        String got = ScreenRows.write(new ArrayList<>(Arrays.asList(rows)));
        if (!got.equals(want)) throw new AssertionError(what + "\nwant:\n" + want + "got:\n" + got);
    }

    public static void main(String[] a) {
        is("a row and its texts are one line", "[1] View \"Wi-Fi\" \"Conectado\" @1,2 {click}\n[3] Button \"Ok\" @1,2 {click}\n",
                row(0, "LinearLayout", "", "", "click"), row(1, "TextView", "Wi-Fi", "", ""), row(1, "TextView", "Conectado", "", ""),
                row(0, "Button", "Ok", "", "click"));
        is("a switch in the row keeps every line", "[0] View @1,2 {click}\n  [1] TextView \"Modo oscuro\" @1,2\n  [2] Switch @1,2 {click unchecked}\n",
                row(0, "LinearLayout", "", "", "click"), row(1, "TextView", "Modo oscuro", "", ""), row(1, "Switch", "", "", "click unchecked"));
        n = 0;
        ScreenRows.Row bubble = row(0, "ViewGroup", "", "", "click longclick"), mine = row(1, "TextView", "Hola", "", "");
        mine.x = 600;
        if (!ScreenRows.write(Arrays.asList(bubble, mine)).equals("[1] View \"Hola\" @600,2 {click longclick}\n"))
            throw new AssertionError("a chat's message keeps the place of its text");
        n = 0;
        ScreenRows.Row buy = row(0, "LinearLayout", "", "", "click"), price = row(1, "TextView", "3,50 €", "", ""), pay = row(1, "TextView", "Pagar", "", "");
        pay.keep = true;
        if (!ScreenRows.write(Arrays.asList(buy, price, pay)).contains("  [2] TextView \"Pagar\" @1,2\n")) throw new AssertionError("what the user is asked about stays apart");
        n = 0;
        is("said twice, told once", "[0] Button \"Enviar\" @1,2 {click}\n",
                row(0, "Button", "Enviar", "", "click"), row(1, "TextView", "Enviar", "", ""));
        is("a layout that isn't tapped keeps its rows", "[0] View desc=\"Lista\" @1,2 {scroll}\n  [2] View \"Ana\" \"Foto\" @1,2 {click}\n",
                row(0, "FrameLayout", "", "Lista", "scroll"), row(1, "RelativeLayout", "", "", "click"),
                row(2, "TextView", "Ana", "", ""), row(2, "ImageView", "", "Foto", ""));
        ScreenRows.Row error = row(1, "TextView", "Correo", "", "");
        error.more = " error=\"Falta\"";
        if (!ScreenRows.write(Arrays.asList(row(0, "LinearLayout", "", "", "click"), error)).contains("\"Correo\" error=\"Falta\" @1,2\n"))
            throw new AssertionError("an error is never lost");
        n = 0;
        ScreenRows.Row under = row(1, "TextView", "Pagar", "", ""), top = row(0, "View", "", "", "click");
        under.covered = "the keyboard";
        String got = ScreenRows.write(Arrays.asList(top, under));
        if (!got.contains("\"Pagar\" @1,2 (covered by the keyboard)")) throw new AssertionError(got);
        List<ScreenRows.Row> page = new ArrayList<>();
        page.add(row(0, "View", "", "", "click"));
        for (int i = 0; i < 6; i++) page.add(row(1, "TextView", "Línea " + i, "", ""));
        if (ScreenRows.write(page).split("\n").length != 7) throw new AssertionError("a whole page became one line");
        n = 0;
        ScreenRows.Row off = row(0, "LinearLayout", "", "", "click disabled");
        if (!ScreenRows.write(Arrays.asList(off, row(1, "TextView", "Borrar", "", "disabled"))).equals("[1] View \"Borrar\" @1,2 {click disabled}\n"))
            throw new AssertionError("a row that is off");
        System.out.println("ScreenRows tests passed");
    }
}
