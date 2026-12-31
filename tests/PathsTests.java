package app.buddy.assistant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** What is learned from a run, which order it is done for, and the tools in few words. */
public final class PathsTests {
    private static int bad;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    private static List<JSONObject> steps(String... s) {
        List<JSONObject> out = new ArrayList<>();
        for (String x : s) out.add(new JSONObject(x));
        return out;
    }

    static final String YT = "{\"action\":\"open_app\",\"app\":\"com.yt\"}", TAP = "{\"action\":\"tap\",\"text\":\"Buscar\",\"app\":\"com.yt\"}";

    private static String typed(String t) {
        return "{\"action\":\"type\",\"text\":\"{value}\",\"submit\":true,\"_\":{\"typed\":\"" + t + "\"}}";
    }

    private static JSONObject learn(String said, String app, String... s) {
        return Paths.learn(said, steps(s), "com.launcher", "com.end", app);
    }

    private static String does(JSONObject p, String said) {
        Object[] m = Paths.match(said, new ArrayList<>(Arrays.asList(p)));
        if (m == null) return null;
        StringBuilder b = new StringBuilder();
        JSONArray a = (JSONArray) m[1];
        for (int i = 0; i < a.length(); i++) b.append(i > 0 ? "|" : "").append(a.getJSONObject(i).optString("text"));
        return b.toString();
    }

    public static void main(String[] args) {
        JSONObject p = learn("Busca gatos en YouTube", "YouTube", YT, TAP, typed("gatos"), "{\"action\":\"tap\",\"text\":\"Gatos\"}");
        check(p != null && "|Buscar|gatos|gatos".equals(does(p, "busca gatos en youtube")), "the same order again");
        check(!p.toString().contains("typed"), "what was typed isn't kept apart");
        check("|Buscar|perros pequeños|perros pequeños".equals(does(p, "Oye Jarvis, busca perros pequeños en YouTube, por favor")), "with other words in the same place: " + does(p, "Oye Jarvis, busca perros pequeños en YouTube, por favor"));
        check("|Buscar|la casa azul|la casa azul".equals(does(p, "busca la casa azul en youtube")), "the value keeps its small words: " + does(p, "busca la casa azul en youtube"));
        check(does(p, "busca gatos y luego pon música en youtube") == null, "a second order in the middle isn't a value");
        check(does(p, "busca gatos en google") == null, "another app is another order");
        check(does(p, "busca gatos en youtube y pon el primero") == null, "more than was learned goes to the model");
        check(does(p, "busca el último vídeo de Ibai en youtube") == null, "what changes with time goes to the model");
        check(does(p, "¿busca gatos en youtube?") == null, "a question goes to the model");
        p = learn("busca gatos", "YouTube", YT, TAP, typed("gatos"));
        check(p != null && does(p, "busca gatos") != null && does(p, "busca perros") == null, "without the app's name only the very same words count");
        p = learn("escribe a Marta hola guapa en Notas", "Notas", YT, typed("Marta"), typed("hola guapa"));
        check(p != null && does(p, "escribe a Marta hola guapa en notas") != null && does(p, "escribe a Ana buenos días en notas") == null, "two values side by side: only as they were");
        check(learn("abre la configuración del wifi", "Ajustes", YT, "{\"action\":\"tap\",\"text\":\"Wi-Fi\"}") != null, "an order with nothing typed");
        check(does(learn("entra en Conexiones", "", "{\"action\":\"tap\",\"text\":\"Conexiones\"}"), "Entra en conexiones.") != null, "from the app that is in front");
        for (String no : new String[]{"dime qué hora es", "abre el último correo", "ponme el siguiente", "ábrelo ahora", "mándasela a Juan", "hazlo otra vez",
                "sube", "lee mis mensajes", "abre este vídeo", "borra todos los correos", "read my messages", "open the first video", "¿puedes abrir ajustes?"})
            check(learn(no, "YouTube", YT, TAP) == null, "not learned: " + no);
        check(learn("abre ajustes de pantalla", "", YT, "{\"action\":\"tap\",\"text\":\"Enviar\",\"_\":{\"stop\":true}}") == null, "nothing that sends, pays or deletes");
        check(learn("busca algo bonito en YouTube", "YouTube", YT, TAP, typed("paisajes")) == null, "nothing with words the model thought of");
        check(learn("abre el mapa grande", "", YT, "{\"action\":\"tap\",\"x\":3,\"y\":4}") == null, "nothing by a mere place on the screen");
        p = learn("abre el modo oscuro", "", YT, "{\"action\":\"tap\",\"text\":\"Sonido\"}", "{\"action\":\"press\",\"button\":\"back\"}",
                "{\"action\":\"tap\",\"text\":\"Nada\",\"_\":{\"idle\":true}}", "{\"action\":\"tap\",\"text\":\"Pantalla\"}", "{\"action\":\"scroll\"}");
        check(p.getJSONArray("steps").length() == 2 && "|Pantalla".equals(does(p, "abre modo oscuro")), "detours and what did nothing are left out");
        p = learn("abre el modo oscuro", "", YT, "{\"action\":\"tap\",\"text\":\"Sonido\"}", YT, "{\"action\":\"tap\",\"text\":\"Pantalla\"}");
        check(p.getJSONArray("steps").length() == 2 && "|Pantalla".equals(does(p, "abre el modo oscuro")), "a task begun anew is learned from there");
        String lost = "{\"action\":\"tap\",\"text\":\"Buscar\",\"_\":{\"idle\":true,\"failed\":\"type\"}}";
        check(learn("busca wifi en YouTube", "YouTube", YT, lost) == null && learn("busca wifi en YouTube", "YouTube", YT, lost, TAP) == null, "not learned when the text was never typed");
        p = learn("busca wifi en YouTube", "YouTube", YT, lost, TAP, typed("wifi"));
        check(p != null && p.getJSONArray("steps").length() == 3 && !p.toString().contains("failed"), "learned when it was typed after all");
        check(learn("abre el modo oscuro", "", YT, "{\"action\":\"tap\",\"text\":\"Pantalla\",\"_\":{\"failed\":\"tap\"}}") == null, "not learned when the last tap failed");
        p = learn("activa el wifi", "", YT, "{\"action\":\"tap\",\"text\":\"Wi-Fi\",\"_\":{\"was\":false}}", "{\"action\":\"press\",\"button\":\"back\"}", "{\"action\":\"press\",\"button\":\"home\"}");
        check(p.getJSONArray("steps").length() == 4 && p.toString().contains("\"was\":false"), "a switch stays, with how it was");
        check(Paths.wrong("No, eso no") && Paths.wrong("mal hecho") && !Paths.wrong("nota nueva") && !Paths.wrong("normal"), "the user says it was wrong");
        check(Paths.wentWell("Listo, está abierto") && !Paths.wentWell("No he podido abrirlo") && !Paths.wentWell("No veo Conexiones") && !Paths.wentWell("I couldn't open it") && !Paths.wentWell("Lo abrí, pero falta algo") && Paths.wentWell("Done, notes are open") && !Paths.wentWell("¿Cuál quieres?") && !Paths.wentWell(""), "the model says it went well");
        List<JSONObject> all = new ArrayList<>();
        for (int i = 0; i < Paths.KEEP + 5; i++) Paths.add(all, learn("abre pantalla p" + i, "", YT).put("used", i == 0 ? 9 : 0));
        Paths.add(all, learn("abre pantalla p64", "", YT));
        check(all.size() == Paths.KEEP && all.get(0).optString("said").endsWith("p0"), "a full list keeps what is used");
        // a long order costs nothing to compare
        long t = System.nanoTime();
        for (int i = 0; i < 1000; i++) Paths.match("busca gatos en youtube p" + i, all);
        check((System.nanoTime() - t) / 1_000_000 < 3000, "a thousand looks take " + (System.nanoTime() - t) / 1_000_000 + " ms");

        JSONArray tools = new JSONArray("[{\"name\":\"confirm\",\"description\":\"" + "long ".repeat(50) + "\",\"inputSchema\":{\"type\":\"object\",\"properties\":{\"summary\":{\"type\":\"string\",\"description\":\"x\"}},\"required\":[\"summary\"]}},"
                + "{\"name\":\"odd\",\"description\":\"as it is\"},{\"name\":\"type_text\",\"description\":\"d\",\"inputSchema\":{\"properties\":{\"submit\":{\"type\":\"boolean\",\"description\":\"zzz\"}}}}]");
        JSONArray few = Brief.of(tools);
        check(few.length() == 3 && few.getJSONObject(0).getString("description").contains("REQUIRED before sending") && few.getJSONObject(1).getString("description").equals("as it is")
                && !few.getJSONObject(0).getJSONObject("inputSchema").toString().contains("description") && few.toString().contains("Press enter/send after")
                && tools.toString().contains("zzz") && few.getJSONObject(0).getJSONObject("inputSchema").has("required"), "the tools in few words");
        System.out.println("path failures: " + bad);
        if (bad > 0) System.exit(1);
    }
}
