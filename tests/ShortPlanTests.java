package app.buddy.assistant;

import java.util.List;
import java.util.Map;

/** Plans in few words (ShortPlan): each line is the step it says, and one that can't be read stops them all. */
public class ShortPlanTests {
    public static void main(String[] args) {
        List<Map<String, Object>> p = ShortPlan.read("open Reloj\n?tap No, gracias\n\ntap Alarma\r\nfill Etiqueta > Gimnasio\ntap \"Guardar\"");
        is(p.get(0), "{action=open_app, app=Reloj}");
        is(p.get(1), "{optional=true, action=tap, text=No, gracias}");
        is(p.get(2), "{action=tap, text=Alarma}");
        is(p.get(3), "{action=type, target=Etiqueta, text=Gimnasio}");
        is(p.get(4), "{action=tap, text=Guardar}");
        check(p.size() == 5, "a step a line");
        is(one("open YouTube > gatos graciosos"), "{action=open_app, app=YouTube, search=gatos graciosos}");
        is(one("settings bluetooth"), "{action=open_app, page=bluetooth}");
        is(one("if Ahora no: tap Ahora no"), "{if=Ahora no, action=tap, text=Ahora no}");
        is(one("unless Conectado: ?tap Conectar"), "{unless=Conectado, optional=true, action=tap, text=Conectar}");
        is(one("submit gatos"), "{action=type, text=gatos, submit=true}");
        is(one("scroll"), "{action=scroll, direction=down}");
        is(one("back"), "{action=press, button=back}");
        is(one("wait Enviado"), "{action=wait_for, text=Enviado}");
        is(one("url https://a.b/c?d=e"), "{action=open_url, url=https://a.b/c?d=e}");
        // what is typed stays as written
        is(one("type \"hola\" > if a: b"), "{action=type, text=\"hola\" > if a: b}");
        is(one("fill Nota > 3 > 2 \"sí\""), "{action=type, target=Nota, text=3 > 2 \"sí\"}");
        is(one("tap if it rains: go"), "{action=tap, text=if it rains: go}");
        is(one("tap \"a\" y \"b\""), "{action=tap, text=\"a\" y \"b\"}");
        for (String bad : new String[]{"", "\n ", "tap", "toca Alarma", "open Reloj\npagar ya", "fill Etiqueta Gimnasio", "scroll sideways", "if Skip tap Skip",
                "press power", "back to start", "open Reloj > ", "{\"action\":\"tap\"}"}) {
            try {
                ShortPlan.read(bad);
                check(false, "refused: " + bad);
            } catch (IllegalArgumentException e) {
                check(!bad.contains("pagar") || e.getMessage().startsWith("line 2 "), "says which line: " + e.getMessage());
            }
        }
        for (String s : new String[]{"open YouTube > gatos", "settings wifi", "?tap No, gracias", "fill Etiqueta > {value}", "submit {value}", "if Saltar: tap Saltar",
                "hold Foto", "press back", "scroll down", "find Batería", "wait Enviado", "url https://a.b"})
            check(s.equals(ShortPlan.line(one(s))), "written as it is read: " + s + " / " + ShortPlan.line(one(s)));
        check(ShortPlan.line(Map.of("action", "tap", "element", 4)) == null && ShortPlan.line(Map.of("action", "wait", "ms", 500)) == null
                && ShortPlan.line(Map.of("action", "tap", "text", "a\nb")) == null
                && ShortPlan.line(Map.of("action", "type", "target", "a > b", "text", "c")) == null, "what has no short form isn't given one");
        System.out.println("ShortPlanTests OK");
    }

    private static Map<String, Object> one(String line) {
        List<Map<String, Object>> p = ShortPlan.read(line);
        check(p.size() == 1, line);
        return p.get(0);
    }

    private static void is(Map<String, Object> got, String want) {
        check(got.toString().equals(want), got + " is not " + want);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
