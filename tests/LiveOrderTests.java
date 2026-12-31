package app.buddy.assistant;

import java.util.Arrays;
import java.util.List;

public final class LiveOrderTests {
    private static int failed;
    private static final List<String> APPS = Arrays.asList("WhatsApp", "YouTube", "Ajustes", "Cámara", "El País");

    private static void is(String what, Object got, String want) {
        boolean ok = String.valueOf(got).equals(want);
        System.out.println((ok ? "ok   " : "FAIL ") + what + " -> " + got);
        if (!ok) failed++;
    }

    /** All the orders found as the words come one by one, then a breath, a pause and the end. */
    private static String spoken(String said) {
        String[] w = LiveOrder.words(said);
        StringBuilder b = new StringBuilder();
        int from = 0;
        boolean typing = false;
        for (int k = 1; k <= w.length + 3; k++) {
            String so = String.join(" ", Arrays.copyOf(w, Math.min(k, w.length)));
            for (LiveOrder o; (o = LiveOrder.next(so, from, Math.max(0, k - w.length), APPS, typing)) != null; ) {
                b.append(b.length() > 0 ? "; " : "").append(o).append('@').append(Math.min(k, w.length + 3) - w.length);
                from = o.to;
                typing = o.kind == LiveOrder.Kind.TYPE;
            }
        }
        return b.toString();
    }

    public static void main(String[] args) {
        // @: words still to come when it was done (below 0), a breath (1), a pause (2), the end (3)
        is("one after another", spoken("abre WhatsApp entra en Ana escribe ya voy para casa"), "OPEN WhatsApp@-7; TAP ana@-4; TYPE ya voy para casa@2");
        is("a breath is enough", spoken("abre YouTube"), "OPEN YouTube@1");
        is("joined with and", spoken("abre la app de ajustes y luego entra en pantalla y baja un poco"), "OPEN Ajustes@-6; TAP pantalla@-2; SCROLL down@1");
        is("not an app: on the screen", spoken("abre el chat de mamá"), "TAP el chat de mama@1");
        is("name with accents", spoken("Abre la cámara, por favor."), "OPEN Cámara@1");
        is("app after the name", spoken("open the YouTube app"), "OPEN YouTube@1");
        is("this app, by its name", spoken("becsa abre esta aplicación WhatsApp"), "OPEN WhatsApp@1");
        is("as it is heard", spoken("abre whats app"), "OPEN WhatsApp@1");
        is("article in the name", spoken("abre el país"), "OPEN El País@1");
        is("volume isn't scrolling", spoken("baja el volumen"), "LOCAL baja el volumen@1");
        is("back and home", spoken("vuelve atrás"), "LOCAL vuelve atras@1");
        is("back, then open", spoken("vuelve abre YouTube"), "LOCAL atras@-1; OPEN YouTube@1");
        is("back with no verb", spoken("entra en Ana atrás baja"), "TAP ana@-1; LOCAL atras@0; SCROLL down@1");
        is("go back", spoken("tap notifications go back scroll down"), "TAP notifications@-2; LOCAL go back@-1; SCROLL down@1");
        is("here: at the pointer", spoken("pulsa aquí"), "TAP aqui@1");
        is("this: the model looks", spoken("entra en este"), "MODEL entra en este@3");
        is("two fingers", spoken("abre YouTube y agranda un poco gira a la izquierda aleja mucho"), "OPEN YouTube@-8; PINCH 1.2 0@-5; PINCH 1 -45@-1; PINCH 0.33 0@1");
        is("turned by so much", spoken("gira 90 grados"), "PINCH 1 90@2");
        is("larger, in other words", spoken("hazlo más grande"), "PINCH 1.6 0@1");
        is("something named goes to the model", spoken("agranda el título"), "MODEL agranda el título@3");
        is("by its place", spoken("pulsa el segundo y luego baja"), "TAP el segundo@0; SCROLL down@1");
        is("by its colour", spoken("dale al botón rojo de abajo"), "TAP boton rojo de abajo@1");
        is("a task for the model", spoken("manda un mensaje a Ana y dile que abra la puerta"), "MODEL manda un mensaje a Ana y dile que abra la puerta@3");
        is("open, then a task", spoken("abre WhatsApp y dile a Ana que llego tarde"), "OPEN WhatsApp@-5; MODEL dile a Ana que llego tarde@3");
        is("a question", spoken("qué tiempo hace en Madrid"), "MODEL qué tiempo hace en Madrid@3");
        is("the end", spoken("ya está"), "STOP@1");
        is("text keeps its words", spoken("escribe Abre la puerta, Ana"), "TYPE Abre la puerta, Ana@2");
        is("an unfinished one waits", LiveOrder.next("entra en la", 0, LiveOrder.BREATH, APPS, false), "null");
        is("more of the text", LiveOrder.next("escribe hola qué tal", 2, LiveOrder.PAUSE, APPS, true), "TYPE qué tal");
        is("an order after the text", LiveOrder.next("escribe hola pulsa enviar", 2, LiveOrder.BREATH, APPS, true), "TAP enviar");
        is("leftovers", LiveOrder.next("baja un poco", 1, LiveOrder.END, APPS, false), "null");
        is("names", LiveOrder.names("el chat de ana"), "[el chat de ana, chat de ana, ana]");
        System.out.println("live order failures: " + failed);
        if (failed > 0) System.exit(1);
    }
}
