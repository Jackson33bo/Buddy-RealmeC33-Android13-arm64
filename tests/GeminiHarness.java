package app.buddy.assistant;

import com.sun.net.httpserver.HttpServer;

import org.json.JSONObject;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The Gemini request and answer against a local server that stands in for Google (no key, no real model). */
public final class GeminiHarness {
    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) System.exit(1);
    }

    public static void main(String[] args) throws Exception {
        String[] seen = new String[3];
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            seen[0] = x.getRequestURI().getPath();
            seen[1] = x.getRequestHeaders().getFirst("x-goog-api-key");
            seen[2] = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean good = "good".equals(seen[1]);
            byte[] out = (good ? "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"hmm\",\"thought\":true},"
                    + "{\"text\":\"Un gato\"}]}}]}" : "{\"error\":{\"message\":\"API key not valid\"}}")
                    .getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(good ? 200 : 400, out.length);
            x.getResponseBody().write(out);
            x.close();
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta";

        check("Un gato".equals(GeminiCore.ask(base, "good", "", "AAAA", "Describe", false, 5000)), "text, thinking left out");
        check(seen[0].equals("/v1beta/models/" + GeminiCore.DEFAULT_MODEL + ":generateContent"), "address " + seen[0]);
        JSONObject part = new JSONObject(seen[2]).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
                .getJSONObject(0).getJSONObject("inline_data");
        check("image/jpeg".equals(part.getString("mime_type")) && "AAAA".equals(part.getString("data")), "picture sent");
        try {
            GeminiCore.ask(base, "bad", "models/x", "AAAA", "Describe", false, 5000);
            check(false, "bad key");
        } catch (Exception e) {
            check(e.getMessage().equals("HTTP 400: API key not valid"), "bad key: " + e.getMessage());
        }
        check(GeminiCore.model("../x?key=") == null, "model name kept out of the address");
        try {
            GeminiCore.text(new JSONObject("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}"));
            check(false, "blocked");
        } catch (Exception e) {
            check(e.getMessage().contains("SAFETY"), "blocked: " + e.getMessage());
        }
        List<int[]> boxes = GeminiCore.boxes("[{\"box_2d\":[100,200,300,400]}]", 1000, 2000);
        check(boxes.size() == 1 && boxes.get(0)[0] == 200 && boxes.get(0)[1] == 200 && boxes.get(0)[2] == 400
                && boxes.get(0)[3] == 600, "box in screen pixels");
        check(GeminiCore.boxes("no", 10, 10).isEmpty() && GeminiCore.boxes("[]", 10, 10).isEmpty(), "nothing found");
        server.stop(0);
    }
}
