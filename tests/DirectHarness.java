package app.buddy.assistant;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/** The direct engine against a local server that stands in for the service, and a phone that only notes what it's told. */
public final class DirectHarness {
    interface Answer {
        void to(HttpExchange x, OutputStream o, JSONObject asked) throws Exception;
    }

    private static final List<Answer> script = new ArrayList<>();
    private static final List<JSONObject> asked = Collections.synchronizedList(new ArrayList<>());
    private static String base;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) System.exit(1);
    }

    static class Fake implements DirectCore.Phone {
        final List<String> did = Collections.synchronizedList(new ArrayList<>()), said = new ArrayList<>();
        final List<Long> at = new ArrayList<>();
        String fail = "";
        String picture;
        volatile boolean stop;
        /** Thinks the next step out ahead; each action takes slow ms and brings the next of these screens. */
        boolean ahead, news;
        long slow;
        final List<String> screens = new ArrayList<>();

        public boolean ahead() {
            return ahead;
        }
        /** Held as an answer prepared ahead is, until go counts down. */
        java.util.concurrent.CountDownLatch go;
        final List<String> first = new ArrayList<>();

        public boolean ready(String name) {
            first.add(name);
            try {
                if (go != null) go.await();
            } catch (InterruptedException e) {
                return false;
            }
            return !stop;
        }

        public JSONArray tools() {
            return new JSONArray("[{\"name\":\"tap\",\"description\":\"d\",\"inputSchema\":{\"type\":\"object\",\"properties\":{}}}]");
        }

        public DirectCore.Result call(String name, JSONObject args) {
            did.add(name + args);
            at.add(System.nanoTime());
            DirectCore.Result r = new DirectCore.Result();
            r.failed = name.equals(fail);
            r.text = "did " + name;
            r.news = news;
            try {
                Thread.sleep(slow);
            } catch (InterruptedException ignored) {
            }
            if (!screens.isEmpty()) r.text += "\nThe screen now (no need to call read_screen):\n" + screens.remove(0);
            r.picture = "screenshot".equals(name) ? "data:image/jpeg;base64,AA" : null;
            return r;
        }

        public void say(String t) {
            said.add(t);
        }

        public boolean stopped() {
            return stop;
        }

        public void answered(int code, Map<String, List<String>> h) {
        }

        /** What the user says while it works. */
        volatile String added;

        public String added() {
            String a = added;
            added = null;
            return a;
        }
    }

    private static void sse(HttpExchange x, OutputStream o, String... deltas) throws Exception {
        for (String d : deltas) {
            o.write(("data: {\"choices\":[{\"index\":0,\"delta\":" + d + "}]}\n\n").getBytes(StandardCharsets.UTF_8));
            o.flush();
        }
    }

    private static Answer stream(String... deltas) {
        return (x, o, a) -> {
            sse(x, o, deltas);
            o.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
        };
    }

    private static String call(int i, String id, String name, String args) {
        return "{\"tool_calls\":[{\"index\":" + i + ",\"id\":\"" + id + "\",\"type\":\"function\",\"function\":{\"name\":\"phone_" + name
                + "\",\"arguments\":" + JSONObject.quote(args) + "}}]}";
    }

    private static String more(int i, String args) {
        return "{\"tool_calls\":[{\"index\":" + i + ",\"function\":{\"arguments\":" + JSONObject.quote(args) + "}}]}";
    }

    private static Answer status(int code, String body) {
        return (x, o, a) -> {
            throw new Status(code, body);
        };
    }

    static final class Status extends Exception {
        final int code;

        Status(int code, String body) {
            super(body);
            this.code = code;
        }
    }

    private static Fake run(String effort, Fake f, Answer... answers) throws Exception {
        asked.clear();
        script.clear();
        Collections.addAll(script, answers);
        new DirectCore(base, "k", "m", effort, f).run("sys", "hola");
        return f;
    }

    private static DirectCore fast(String effort, Fake f, Answer... answers) throws Exception {
        asked.clear();
        script.clear();
        Collections.addAll(script, answers);
        DirectCore c = new DirectCore(base, "k", "m", effort, f);
        c.fast = true;
        c.run("sys", "pulsa eso");
        return c;
    }

    private static final String LIST = "App: Settings\n[0] FrameLayout @360,800 {scroll}\n  [1] LinearLayout @360,300 {click}\n    [2] TextView \"Pantalla\" @200,300\n"
            + "  [3] LinearLayout @360,400 {click}\n    [4] TextView \"Modo oscuro\" @200,400\n    [5] Switch @650,400 {click unchecked}\n"
            + "  [6] Button \"Enviar\" @360,500 {click}\n  [7] Button \"Vale\" @360,600 {click}\n  [8] ImageButton desc=\"Buscar\" @650,60 {click}\n"
            + "  [9] TextView \"Doble\" @1,1 {click}\n  [10] TextView \"Doble\" @1,9 {click}\n  [11] TextView \"Tapado\" @1,1 {click} (covered by X)\n";

    private static String step(String action, String key, String value) {
        return "{\"action\":\"" + action + "\",\"" + key + "\":\"" + value + "\"}";
    }

    private static String steps(String... s) {
        return "{\"steps\":[" + String.join(",", s) + "]}";
    }

    private static String fits(String name, String args) {
        Object[] o = DirectCore.fits(name, new JSONObject(args), "Opened\nThe screen now (x):\n" + LIST);
        return o == null ? "no" : o[0] + "" + o[1];
    }

    /** Answers by what it is asked, not in turn: a guess and the usual request cross. ms: the thinking time. */
    private static Fake ahead(boolean on, String guess, long ms, long slow, String screen, List<Integer> kinds) throws Exception {
        Fake f = new Fake();
        f.ahead = on;
        f.slow = slow;
        f.screens.add(screen);
        f.screens.add("App: Pantalla\n[0] TextView \"Brillo\" @1,1 {click}\n");
        Answer a = (x, o, q) -> {
            JSONArray m = q.getJSONArray("messages");
            String last = m.getJSONObject(m.length() - 1).optString("content");
            int tools = 0;
            for (int i = 0; i < m.length(); i++) if ("tool".equals(m.getJSONObject(i).optString("role"))) tools++;
            boolean g = last.startsWith("(From Vexa: this is being done");
            kinds.add(g ? -tools : tools);
            Thread.sleep(ms);
            stream(tools == 0 ? call(0, "a", "open_app", "{\"app\":\"Ajustes\"}") : g ? tools == 1 ? guess : "{\"content\":\"?\"}"
                    : tools == 1 ? call(0, "b", "tap", "{\"element\":1}") : "{\"content\":\"Listo\"}").to(x, o, q);
        };
        return run("", f, a, a, a, a, a, a, a, a);
    }

    private static JSONObject last(int back) {
        JSONArray m = asked.get(asked.size() - 1).getJSONArray("messages");
        return m.getJSONObject(m.length() - 1 - back);
    }

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", x -> {
            JSONObject a = new JSONObject(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            a.put("_auth", String.valueOf(x.getRequestHeaders().getFirst("Authorization"))).put("_path", x.getRequestURI().getPath());
            Answer next;
            synchronized (script) {
                asked.add(a);
                next = script.remove(0);
            }
            OutputStream[] o = {null};
            OutputStream lazy = new OutputStream() {
                private void open() throws java.io.IOException {
                    if (o[0] != null) return;
                    x.getResponseHeaders().set("Content-Type", "text/event-stream");
                    x.sendResponseHeaders(200, 0);
                    o[0] = x.getResponseBody();
                }

                public void write(int b) throws java.io.IOException {
                    open();
                    o[0].write(b);
                }

                public void write(byte[] b, int s, int n) throws java.io.IOException {
                    open();
                    o[0].write(b, s, n);
                }

                public void flush() throws java.io.IOException {
                    o[0].flush();
                }
            };
            try {
                next.to(x, lazy, a);
            } catch (Status s) {
                byte[] b = s.getMessage().getBytes(StandardCharsets.UTF_8);
                x.sendResponseHeaders(s.code, b.length);
                x.getResponseBody().write(b);
            } catch (Exception e) { // cut off
            }
            x.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/";

        Fake f = run("", new Fake(), stream("{\"content\":\"Ho\"}", "{\"content\":\"la\"}"));
        check(f.said.equals(List.of("Hola")) && f.did.isEmpty(), "an answer in words, whole");
        check("/v1/chat/completions".equals(asked.get(0).getString("_path")) && "Bearer k".equals(asked.get(0).getString("_auth")), "address and key");
        check("phone_tap".equals(asked.get(0).getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name")), "tools listed");

        // the first action is done while the model is still writing the rest
        long[] end = {0};
        f = run("", new Fake(), (x, o, a) -> {
            sse(x, o, "{\"content\":\"Voy\"}", call(0, "a", "open_app", ""), more(0, "{\"app\":\"You"), more(0, "Tube {x\"}"));
            Thread.sleep(700);
            sse(x, o, call(1, "b", "wait_for", "{}"));
            end[0] = System.nanoTime();
            o.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
        }, stream("{\"content\":\"Listo\"}"));
        check(f.did.equals(List.of("open_app{\"app\":\"YouTube {x\"}", "wait_for{}")), "pieces put together: " + f.did);
        check((end[0] - f.at.get(0)) / 1_000_000 > 500, "acts before the answer ends (" + (end[0] - f.at.get(0)) / 1_000_000 + " ms earlier)");
        check(f.said.equals(List.of("Voy", "Listo")), "its words, in order");
        check("did wait_for".equals(last(0).getString("content")) && "b".equals(last(0).getString("tool_call_id"))
                && last(2).getJSONArray("tool_calls").length() == 2, "results go back");

        f = run("", new Fake(), stream(call(0, "a", "tap", "{\"element\":3}"), call(1, "b", "tap", "{\"element\":4}"),
                call(2, "c", "press", "{\"button\":\"home\"}")), stream("{\"content\":\"x\"}"));
        check(f.did.size() == 1 && last(1).getString("content").startsWith("Not done"), "ids of an earlier screen aren't used");
        f = run("", new Fake(), stream(call(0, "a", "confirm", "{\"text\":\"Enviar\"}"), call(1, "b", "press", "{\"button\":\"back\"}")),
                stream("{\"content\":\"x\"}"));
        check(f.did.size() == 1, "nothing written before the user's answer is done after it");
        Fake no = new Fake();
        no.fail = "open_app";
        f = run("", no, stream(call(0, "a", "open_app", "{}"), call(1, "b", "press", "{\"button\":\"back\"}")), stream("{\"content\":\"x\"}"));
        check(f.did.size() == 1, "a step that failed stops the ones behind it");

        // Gemini: every call index 0, a signature that must go back
        f = run("low", new Fake(), stream(
                "{\"tool_calls\":[{\"index\":0,\"id\":\"\",\"extra_content\":{\"google\":{\"thought_signature\":\"S\"}},\"function\":{\"name\":\"phone_open_app\",\"arguments\":\"{}\"}}]}",
                "{\"tool_calls\":[{\"index\":0,\"id\":\"\",\"function\":{\"name\":\"phone_media\",\"arguments\":\"{\\\"action\\\":\\\"play\\\"}\"}}]}"),
                stream("{\"content\":\"x\"}"));
        check(f.did.equals(List.of("open_app{}", "media{\"action\":\"play\"}")), "calls that share an index: " + f.did);
        JSONArray sent = last(2).getJSONArray("tool_calls");
        check("S".equals(sent.getJSONObject(0).getJSONObject("extra_content").getJSONObject("google").getString("thought_signature"))
                && !sent.getJSONObject(0).getString("id").equals(sent.getJSONObject(1).getString("id")), "signature and ids go back");
        check("low".equals(asked.get(1).getString("reasoning_effort")), "effort sent");

        f = run("low", new Fake(), status(400, "{\"error\":{\"message\":\"no reasoning_effort\"}}"), stream("{\"content\":\"x\"}"));
        check(!asked.get(1).has("reasoning_effort") && f.said.size() == 1, "a model without that setting is asked without it");
        f = run("", new Fake(), stream(call(0, "a", "screenshot", "{}")), status(400, "{}"), stream("{\"content\":\"x\"}"));
        check(asked.get(1).toString().contains("base64,AA") && !asked.get(2).toString().contains("base64,AA"), "pictures sent, and left out where they can't be read");
        f = run("", new Fake(), status(503, ""), stream("{\"content\":\"x\"}"));
        check(f.said.size() == 1, "a busy service is asked once more");
        String why = "";
        try {
            run("", new Fake(), status(401, "[{\"error\":{\"message\":\"API key not valid\"}}]"));
        } catch (DirectCore.Refused e) {
            why = e.getMessage();
        }
        check("HTTP 401: API key not valid".equals(why), "the service's reason: " + why);

        // cut off after it acted: not asked again from the start, the action isn't done twice
        f = run("", new Fake(), (x, o, a) -> {
            sse(x, o, call(0, "a", "open_app", "{}"), call(1, "b", "type_text", "{\"text\":\"ha"));
            Thread.sleep(200);
            throw new java.io.IOException();
        }, stream("{\"content\":\"x\"}"));
        check(f.did.equals(List.of("open_app{}")) && f.said.size() == 1, "a dropped connection: done once, half-written calls aren't done " + f.did);

        Fake s = new Fake();
        DirectCore core = new DirectCore(base, "k", "m", "", s);
        script.clear();
        script.add((x, o, a) -> {
            sse(x, o, call(0, "a", "open_app", "{}"));
            Thread.sleep(1500);
            sse(x, o, call(1, "b", "media", "{}"));
        });
        new Thread(() -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException ignored) {
            }
            s.stop = true;
            core.cancel();
        }).start();
        core.run("sys", "hola");
        // (how soon the connection lets go is the platform's: Android's closes at once, the JDK's when more comes)
        check(s.did.size() == 1 && s.said.isEmpty(), "nothing more is done or said after Stop");

        // corrected while it thinks: what it was about to do isn't done, and it is asked again with what was said
        asked.clear();
        script.clear();
        script.add((x, o, a) -> {
            sse(x, o, "{\"reasoning_content\":\"hm\"}");
            Thread.sleep(1200);
            sse(x, o, call(0, "a", "tap", "{\"element\":1}"));
        });
        script.add(stream("{\"content\":\"Vale, en Ana\"}"));
        Fake u = new Fake();
        DirectCore told = new DirectCore(base, "k", "m", "", u);
        new Thread(() -> {
            try {
                Thread.sleep(400);
            } catch (InterruptedException ignored) {
            }
            u.added = "no, en Ana";
            told.recall();
        }).start();
        told.run("sys", "entra en Luis");
        check(u.did.isEmpty() && u.said.equals(List.of("Vale, en Ana")) && last(0).getString("content").equals("no, en Ana"), "a correction while it thinks goes first");
        // while a step is being done: the step's answer brings it
        asked.clear();
        script.clear();
        script.add(stream(call(0, "a", "tap", "{\"element\":1}")));
        script.add(stream("{\"content\":\"Hecho\"}"));
        Fake w = new Fake();
        w.slow = 500;
        DirectCore mid = new DirectCore(base, "k", "m", "", w);
        new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException ignored) {
            }
            mid.recall();
        }).start();
        mid.run("sys", "entra en Luis");
        check(w.did.size() == 1 && w.said.equals(List.of("Hecho")), "a correction during a step doesn't lose the step");

        // prepared ahead: asked at once, nothing done or said until its message is sent; dropped, nothing ever is
        for (boolean wanted : new boolean[]{true, false}) {
            asked.clear();
            script.clear();
            Collections.addAll(script, stream("{\"content\":\"Voy\"}", call(0, "a", "open_app", "{}")), stream("{\"content\":\"Listo\"}"));
            Fake held = new Fake();
            held.go = new java.util.concurrent.CountDownLatch(1);
            Thread run = new Thread(() -> {
                try {
                    new DirectCore(base, "k", "m", "", held).run("sys", "hola");
                } catch (Exception e) {
                    held.said.add("error " + e);
                }
            });
            run.start();
            Thread.sleep(500);
            check(asked.size() == 1 && held.did.isEmpty() && held.said.isEmpty() && held.first.equals(List.of("open_app")), "an answer prepared ahead is held");
            held.stop = !wanted;
            held.go.countDown();
            run.join(5000);
            check(wanted ? held.did.size() == 1 && held.said.equals(List.of("Voy", "Listo")) : held.did.isEmpty() && held.said.isEmpty()
                    && asked.size() == 1, wanted ? "then it goes on as usual" : "one not wanted does and says nothing");
        }

        // the next step, thought out while the phone does this one
        for (String t : new String[]{"pantalla", "Modo oscuro", "Enviar", "Buscar"}) {
            String one = steps(step("tap", "text", t));
            check(("do_steps" + new JSONObject(one)).equals(fits("do_steps", one)), "a guess taps what is there: " + t);
        }
        check(("do_steps" + new JSONObject(steps(step("tap", "text", "Pantalla")))).equals(fits("do_steps", steps(step("scroll", "direction", "down"),
                step("tap", "text", "Pantalla")))), "no scrolling past it");
        check("scroll{\"direction\":\"down\"}".equals(fits("do_steps", steps(step("scroll", "direction", "down"), step("tap", "text", "Sistema")))), "scrolls towards what isn't there yet");
        check("press{\"button\":\"back\"}".equals(fits("press", "{\"button\":\"back\"}")) && !"no".equals(fits("open_app", "{\"app\":\"X\"}")), "goes back, opens an app");
        for (String t : new String[]{"Doble", "Tapado", "Sistema"})
            check("no".equals(fits("do_steps", steps(step("tap", "text", t)))), "can't be told or isn't there: " + t);
        String field = "{\"steps\":[{\"action\":\"type\",\"target\":\"Mensaje\",\"text\":\"hola\",\"submit\":true}]}";
        check("no".equals(fits("do_steps", field)) && "no".equals(fits("type_text", "{\"text\":\"hola\"}")), "no typing where there is no field");
        String chat = "Tapped\nThe screen now (x):\n[0] EditText (hint) hint=\"Mensaje\" @1,1 {click edit focused}\n";
        check(DirectCore.fits("do_steps", new JSONObject(field), chat) != null && DirectCore.fits("type_text", new JSONObject("{\"text\":\"hola\"}"), chat) != null, "types and sends ahead where there is one");
        check("no".equals(fits("tap", "{\"element\":2}")) && "no".equals(fits("confirm", "{\"text\":\"Pantalla\"}")), "nor ids of a screen that wasn't there, nor questions to the user");

        String brief = new JSONObject().put("plan", "scroll down\ntap Pantalla\ntap Brillo").toString();
        JSONObject read = DirectCore.whole("do_steps", new JSONObject(brief));
        check(new JSONObject(steps(step("scroll", "direction", "down"), step("tap", "text", "Pantalla"), step("tap", "text", "Brillo"))).similar(read),
                "a plan in lines is its steps");
        check("scroll down\ntap Pantalla\ntap Brillo".equals(DirectCore.inShort(read.getJSONArray("steps"))), "and steps can be said in lines");
        check(DirectCore.whole("type_text", new JSONObject(brief)).has("plan"), "only for do_steps");
        String right = call(0, "g", "do_steps", steps(step("tap", "text", "Pantalla"), step("tap", "text", "Brillo")));
        List<Integer> kinds = Collections.synchronizedList(new ArrayList<>());
        long t0 = System.nanoTime();
        f = ahead(false, right, 600, 500, LIST, kinds);
        long usual = (System.nanoTime() - t0) / 1_000_000;
        check(kinds.equals(List.of(0, 1, 2)) && f.did.size() == 2, "switched off: nothing is asked ahead " + kinds);
        kinds.clear();
        t0 = System.nanoTime();
        f = ahead(true, right, 600, 500, LIST, kinds);
        long quick = (System.nanoTime() - t0) / 1_000_000;
        check(f.did.equals(List.of("open_app{\"app\":\"Ajustes\"}", "do_steps" + new JSONObject(steps(step("tap", "text", "Pantalla"), step("tap", "text", "Brillo"))))) && f.said.equals(List.of("Listo")), "a right guess is done, once: " + f.did);
        check(last(1).toString().contains("Brillo") && last(0).getString("content").startsWith("did do_steps"), "and told as it was");
        check(quick < usual - 300, "quicker: " + usual + " ms, thinking ahead " + quick + " ms");
        kinds.clear();
        t0 = System.nanoTime();
        f = ahead(true, right, 600, 500, "App: Aviso\n[0] TextView \"Otra cosa\" @1,1 {click}\n", kinds);
        long wrong = (System.nanoTime() - t0) / 1_000_000;
        check(f.did.equals(List.of("open_app{\"app\":\"Ajustes\"}", "tap{\"element\":1}")) && f.said.equals(List.of("Listo")), "a wrong one isn't, and it goes on as usual: " + f.did);
        check(wrong < usual + 250, "at no cost in time: " + wrong + " ms");
        kinds.clear();
        f = ahead(true, right, 400, 700, LIST, kinds);
        check(f.did.size() == 2 && !kinds.contains(1), "a guess that is ready in time spares the usual request " + kinds);
        for (String talk : new String[]{"{\"content\":\"Listo, ya está\"}", call(0, "g", "type_text", "{\"text\":\"x\"}")}) {
            f = ahead(true, talk, 100, 200, LIST, kinds);
            check(f.said.equals(List.of("Listo")) && f.did.size() == 2 && f.did.get(1).startsWith("tap"), "neither words nor typing without a field come from a guess");
        }

        // the fast mode: no thinking, unless something went wrong
        String nope = "{\"error\":{\"message\":\"reasoning_effort: unsupported value\"}}";
        List<Integer> found = new ArrayList<>();
        Fake q = new Fake() {
            int n;

            public DirectCore.Result call(String name, JSONObject a) {
                DirectCore.Result r = super.call(name, a);
                if (n++ == 0) r.text = "Tapped. NOTHING CHANGED: the screen reads the same.";
                return r;
            }

            public void levelFound(int level) {
                found.add(level);
            }
        };
        DirectCore ran = fast("low", q, status(400, nope), status(400, nope), stream(call(0, "a", "tap", "{\"element\":1}")), stream(call(0, "b", "tap", "{\"element\":2}")),
                stream(call(0, "c", "tap", "{\"element\":3}")), stream("{\"content\":\"Listo\"}"));
        StringBuilder levels = new StringBuilder();
        for (JSONObject a : asked) levels.append(a.optString("reasoning_effort", "-")).append(' ');
        check(levels.toString().equals("none minimal low low low low "), "the least thinking the model takes is found: " + levels);
        check(found.equals(List.of(2)) && ran.quickSteps == 3 && q.said.equals(List.of("Listo")), "found once, and used: " + found + " " + ran.quickSteps);
        asked.clear();
        q = new Fake() {
            int n;

            public DirectCore.Result call(String name, JSONObject a) {
                DirectCore.Result r = super.call(name, a);
                if (n++ < 1) r.text = "Tapped. NOTHING CHANGED: the screen reads the same.";
                return r;
            }
        };
        fast("high", q, stream(call(0, "a", "tap", "{\"element\":1}")), stream(call(0, "b", "tap", "{\"element\":2}")), stream("{\"content\":\"Listo\"}"));
        levels.setLength(0);
        for (JSONObject a : asked) levels.append(a.optString("reasoning_effort", "-")).append(' ');
        check(levels.toString().equals("none high none "), "after a step that did nothing it thinks, then not: " + levels);
        q = new Fake();
        q.picture = "x";
        fast("", q, stream(call(0, "a", "screenshot", "{}")), status(400, "{\"error\":{\"message\":\"image input is not supported\"}}"), stream("{\"content\":\"ok\"}"));
        check(asked.get(2).optString("reasoning_effort").equals("none") && !asked.get(2).toString().contains("base64"), "a model that can't see pictures isn't taken for one that must think");
        q = new Fake();
        q.fail = "tap";
        Answer again = stream(call(0, "a", "tap", "{\"element\":1}"));
        fast("", q, again, again, again, again, stream("{\"content\":\"no\"}"));
        levels.setLength(0);
        for (JSONObject a : asked) levels.append(a.optString("reasoning_effort", "-")).append(' ');
        check(levels.toString().equals("none - - - - "), "a task that keeps failing is thought through to its end: " + levels);

        // a service that gets stuck is asked again, and only one of both answers counts
        Answer stuck = (x, o, a) -> Thread.sleep(4000);
        for (int turn = 0; turn < 3; turn++) {
            asked.clear();
            script.clear();
            final int late = turn;
            Answer tap = stream(call(0, "a", "tap", "{\"element\":1}"));
            Answer slow = (x, o, a) -> {
                Thread.sleep(700);
                tap.to(x, o, a);
            };
            Collections.addAll(script, late == 0 ? stuck : slow, late == 0 ? tap : late == 1 ? stuck : slow, stream("{\"content\":\"Listo\"}"));
            q = new Fake();
            DirectCore c2 = new DirectCore(base, "k", "m", "", q);
            c2.fast = c2.second = true;
            c2.patience = late == 2 ? 640 : 300;
            t0 = System.nanoTime();
            c2.run("sys", "pulsa eso");
            long took = (System.nanoTime() - t0) / 1_000_000;
            check(q.did.size() == 1 && q.said.equals(List.of("Listo")) && c2.seconds == 1 && took < 2500 && (late != 0 || c2.secondsFirst == 1) && (late != 1 || c2.secondsFirst == 0),
                    (late == 0 ? "stuck: the second answer is used" : late == 1 ? "only slow: the first is" : "both at once: one of them") + ", once, in " + took + " ms " + q.did + q.said);
        }
        asked.clear();
        script.clear();
        Collections.addAll(script, stuck, stream("{\"content\":\"Hola\"}"));
        q = new Fake();
        DirectCore c3 = new DirectCore(base, "k", "m", "", q);
        c3.fast = c3.second = true;
        c3.patience = 200;
        c3.run("sys", "pulsa eso");
        check(q.said.equals(List.of("Hola")) && q.did.isEmpty(), "words of the second answer, said once: " + q.said);
        q = new Fake();
        asked.clear();
        script.clear();
        Collections.addAll(script, (x, o, a) -> {
            Thread.sleep(600);
            stream("{\"content\":\"Hola\"}").to(x, o, a);
        }, status(500, "{}"));
        c3 = new DirectCore(base, "k", "m", "", q);
        c3.fast = c3.second = true;
        c3.patience = 200;
        c3.run("sys", "pulsa eso");
        check(q.said.equals(List.of("Hola")), "a second request that is refused does no harm");
        check(DirectCore.patience(List.of()) == 4000 && DirectCore.patience(List.of(300L, 400L, 500L)) == 1500 && DirectCore.patience(List.of(3000L, 3000L, 9000L, 9000L)) == 8000, "how long is too long");

        JSONArray long0 = new JSONArray();
        for (int i = 0; i < 20; i++) long0.put(new JSONObject().put("role", "tool").put("content", "Tapped" + "y".repeat(5000)));
        DirectCore.trim(long0);
        check(long0.toString().length() < 25_000 && long0.getJSONObject(19).getString("content").length() > 5000
                && long0.getJSONObject(0).getString("content").startsWith("Tapped"), "earlier screens are left out of a long task");
        check(DirectCore.acts("pulsa el botón azul") && DirectCore.acts("Escríbele a Ana: hola") && DirectCore.acts("baja más")
                && !DirectCore.acts("¿cuánto es 2 más 2?") && !DirectCore.acts("hola"), "when the screen goes along");
        System.out.println("direct engine: all good");
        System.exit(0);
    }
}
