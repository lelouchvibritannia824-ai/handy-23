package de.taschenhandy;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TikTok ueber den installierten Edge/Chrome: Das Fenster liegt ausserhalb des Bildschirms,
 * sein Bild kommt ueber die DevTools-Schnittstelle ins Handy, der Ton direkt vom Browser.
 */
public final class TikTok {
    private int W = 600, H = 900; // breit genug, damit TikTok nichts abschneidet
    private final Identifier ID;
    private final String name, url;
    public static final TikTok TT = new TikTok("tiktok", "https://www.tiktok.com/foryou"),
            YT = new TikTok("youtube", "https://www.youtube.com/");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private final AtomicBoolean DRAWING = new AtomicBoolean();

    private volatile int session; // zaehlt hoch, alte Verbindungen werden dann ignoriert
    private volatile WebSocket socket;
    private volatile Process browser;
    private CompletableFuture<?> queue = CompletableFuture.completedFuture(null);
    private DynamicTexture texture;
    private boolean running, hooked, frame;
    private int ticks, nextId;
    public volatile String status = "";

    private TikTok(String name, String url) {
        this.name = name;
        this.url = url;
        ID = Identifier.fromNamespaceAndPath("taschenhandy", "web_" + name);
    }

    /** YouTube-Vollbild: nur der Player, quer ueber das ganze Handy. */
    public static boolean full;

    public static TikTok current() { return Phone.view == Phone.View.YOUTUBE ? YT : TT; }

    private int width = 2, height = 3;

    public Identifier image() { return frame ? ID : null; }
    public int width() { return width; }
    public int height() { return height; }

    public void tick(Minecraft mc) {
        boolean wanted = Phone.view == (this == YT ? Phone.View.YOUTUBE : Phone.View.TIKTOK) && Handy.mode != Handy.Mode.CLOSED && Handy.mode != Handy.Mode.CAMERA;
        if (wanted && !running) start(mc);
        else if (!wanted && running) pause();
        else if (!wanted && socket != null && ++ticks % 40 == 0) silence(); // bleibt still im Hintergrund
        // Lautstaerke der Seitentasten auf das Video uebertragen
        else if (running && ++ticks % 10 == 0) {
            sound(false);
            resize();
        }
    }

    /** Jedes startende Video ist erst stumm und wird dann auf die Handy-Lautstaerke gesetzt. */
    private static final String HOOK = "if(!window.thHook){window.thHook=true;"
            + "window.thArea=v=>{const r=v.getBoundingClientRect();"
            + "return Math.max(0,Math.min(r.right,innerWidth)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,innerHeight)-Math.max(r.top,0))};"
            // Ton bekommt das groesste sichtbare Video, egal wo es auf der Seite sitzt
            + "window.thSet=v=>{if(window.thVol===undefined){v.muted=true;return}v.volume=window.thVol;"
            + "const best=[...document.querySelectorAll('video')].sort((a,b)=>thArea(b)-thArea(a))[0];"
            + "v.muted=!(window.thOn&&v===best&&thArea(v)>0)};"
            + "for(const n of ['loadstart','play'])document.addEventListener(n,e=>{e.target.muted=true;thSet(e.target)},true);"
            + "document.addEventListener('playing',e=>thSet(e.target),true);"
            + "document.addEventListener('volumechange',e=>{const v=e.target;"
            + "if(window.thVol!==undefined&&v.volume>window.thVol+0.001)v.volume=window.thVol},true)}";

    private void sound(boolean play) {
        evaluate(HOOK + "window.thOn=true;window.thVol=" + Music.level() / 10.0 + ";"
                + "document.querySelectorAll('video').forEach(v=>{thSet(v);" + (play ? "if(!v.muted)v.play()" : "") + "})");
    }

    private void resize() {
        if (this == YT) style();
        boolean big = this == YT && full;
        int w = big ? 960 : Handy.wide ? 900 : 600, h = big ? 540 : Handy.wide ? 600 : 900;
        if (W == w && H == h) return;
        W = w;
        H = h;
        metrics();
        send("Page.stopScreencast", new JsonObject());
        cast();
    }

    /** Vollbild per CSS, denn echtes Browser-Vollbild wuerde das versteckte Fenster auf den Monitor holen. */
    private void style() {
        evaluate("(()=>{let s=document.getElementById('th-full');if(!" + full + "){if(s){s.remove();dispatchEvent(new Event('resize'))}return}"
                + "if(s)return;s=document.createElement('style');s.id='th-full';s.textContent="
                + "'#movie_player{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;z-index:99999!important}"
                + "#movie_player video{width:100%!important;height:100%!important;left:0!important;top:0!important;object-fit:contain!important}"
                + "#masthead-container{display:none!important}';document.head.appendChild(s);dispatchEvent(new Event('resize'))})()");
    }

    public void reload() {
        send("Page.reload", new JsonObject());
    }

    private void metrics() {
        JsonObject size = new JsonObject();
        size.addProperty("width", W);
        size.addProperty("height", H);
        size.addProperty("deviceScaleFactor", 1);
        size.addProperty("mobile", false);
        send("Emulation.setDeviceMetricsOverride", size);
    }

    private static Path findBrowser() {
        for (String variable : List.of("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA")) {
            String root = System.getenv(variable);
            if (root == null) continue;
            for (String exe : List.of("Microsoft/Edge/Application/msedge.exe", "Google/Chrome/Application/chrome.exe")) {
                Path path = Path.of(root, exe);
                if (Files.isRegularFile(path)) return path;
            }
        }
        return null;
    }

    private void start(Minecraft mc) {
        running = true;
        Music.stop();
        WebSocket open = socket;
        if (open != null && !open.isOutputClosed()) { // Fenster laeuft noch: weiterbenutzen
            cast();
            sound(true);
            return;
        }
        close();
        frame = false;
        int mine = ++session;
        Path exe = findBrowser();
        if (exe == null) {
            status = L.t("Edge/Chrome fehlt", "Edge/Chrome missing");
            return;
        }
        status = L.t("Laedt...", "Loading...");
        if (!hooked) {
            hooked = true;
            Runtime.getRuntime().addShutdownHook(new Thread(this::stop));
        }
        Path profile = mc.gameDirectory.toPath().resolve("config").resolve("taschenhandy-" + name).toAbsolutePath();
        Thread thread = new Thread(() -> {
            try {
                Path portFile = profile.resolve("DevToolsActivePort");
                Files.createDirectories(profile);
                Files.deleteIfExists(portFile);
                Process p = new ProcessBuilder(exe.toString(), "--remote-debugging-port=0", "--user-data-dir=" + profile,
                        "--no-first-run", "--no-default-browser-check", "--window-position=-32000,-32000",
                        "--window-size=" + W + "," + H, "--autoplay-policy=no-user-gesture-required",
                        "--disable-backgrounding-occluded-windows", "--disable-renderer-backgrounding",
                        "--disable-background-timer-throttling", "--disable-features=CalculateNativeWinOcclusion",
                        "--app=" + url)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
                if (mine != session) { p.destroy(); return; }
                browser = p;
                String page = null;
                for (int i = 0; i < 60 && page == null && mine == session; i++) {
                    Thread.sleep(250);
                    if (Files.exists(portFile)) page = findPage(Files.readAllLines(portFile).get(0).trim());
                }
                if (mine != session) return;
                if (page == null) throw new IllegalStateException("keine Verbindung zum Browser");
                WebSocket ws = HTTP.newWebSocketBuilder().buildAsync(URI.create(page), new Frames(mine)).get(10, TimeUnit.SECONDS);
                if (mine != session) { ws.abort(); return; }
                socket = ws;
                metrics();
                send("Page.enable", new JsonObject());
                JsonObject hook = new JsonObject(); // gilt schon beim Laden neuer Seiten
                hook.addProperty("source", HOOK);
                send("Page.addScriptToEvaluateOnNewDocument", hook);
                cast();
            } catch (Exception e) {
                System.err.println("Taschenhandy TikTok: " + e);
                if (mine == session) status = L.t("TikTok startet nicht", "TikTok failed to start");
            }
        }, "taschenhandy-tiktok");
        thread.setDaemon(true);
        thread.start();
    }

    private String findPage(String port) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/json/list")).build();
        String body = HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body();
        for (JsonElement e : JsonParser.parseString(body).getAsJsonArray()) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("type").getAsString().equals("page") && o.get("url").getAsString().contains(name + ".com"))
                return o.get("webSocketDebuggerUrl").getAsString();
        }
        return null;
    }

    private void cast() {
        JsonObject cast = new JsonObject();
        cast.addProperty("format", "jpeg");
        cast.addProperty("quality", 60);
        cast.addProperty("maxWidth", W * 2 / 3);
        cast.addProperty("maxHeight", H * 2 / 3);
        cast.addProperty("everyNthFrame", 3);
        send("Page.startScreencast", cast);
    }

    private void evaluate(String script) {
        JsonObject p = new JsonObject();
        p.addProperty("expression", script);
        send("Runtime.evaluate", p);
    }

    private void silence() {
        evaluate("window.thOn=false;document.querySelectorAll('video').forEach(v=>{v.muted=true;v.pause()})");
    }

    /** App verlassen: anhalten, das Fenster bleibt fuer das naechste Mal offen. */
    public void pause() {
        if (!running) return;
        running = false;
        if (this == YT) full = false;
        silence();
        send("Page.stopScreencast", new JsonObject());
    }

    /** Browser wirklich schliessen (Spiel wird beendet). */
    public void stop() {
        running = false;
        close();
    }

    private void close() {
        send("Browser.close", new JsonObject());
        session++;
        socket = null;
        Process p = browser;
        browser = null;
        if (p != null) {
            try {
                if (!p.waitFor(1, TimeUnit.SECONDS)) p.destroyForcibly();
            } catch (InterruptedException e) {
                p.destroyForcibly();
            }
        }
        frame = false;
        status = "";
    }

    /** WebSocket erlaubt nur eine Sendung zur Zeit, daher nacheinander. */
    private synchronized int send(String method, JsonObject params) {
        WebSocket ws = socket;
        if (ws == null) return -1;
        JsonObject message = new JsonObject();
        message.addProperty("id", ++nextId);
        message.addProperty("method", method);
        message.add("params", params);
        queue = queue.handle((a, b) -> null).thenCompose(x -> ws.sendText(message.toString(), true));
        return nextId;
    }

    /** Mausrad: naechstes oder vorheriges Video (Pfeiltasten der Website). */
    public void scroll(int step) {
        if (this == YT) { // YouTube: Seite scrollen
            evaluate("window.scrollBy(0," + step * 300 + ")");
            return;
        }
        String key = step > 0 ? "ArrowDown" : "ArrowUp";
        for (String type : List.of("keyDown", "keyUp")) {
            JsonObject p = new JsonObject();
            p.addProperty("type", type);
            p.addProperty("key", key);
            p.addProperty("code", key);
            p.addProperty("windowsVirtualKeyCode", step > 0 ? 40 : 38);
            send("Input.dispatchKeyEvent", p);
        }
    }

    /** Tippen im grossen Handy (YouTube-Suche). */
    public void type(String chars) {
        JsonObject p = new JsonObject();
        p.addProperty("text", chars);
        send("Input.insertText", p);
    }

    public void press(String key, int code) {
        for (String type : List.of("keyDown", "keyUp")) {
            JsonObject p = new JsonObject();
            p.addProperty("type", type);
            p.addProperty("key", key);
            p.addProperty("windowsVirtualKeyCode", code);
            if (code == 13 && type.equals("keyDown")) p.addProperty("text", "\r");
            send("Input.dispatchKeyEvent", p);
        }
    }

    /** Klick an die Stelle (0..1), damit sich auch Hinweisfenster schliessen lassen. */
    public void click(double x, double y) {
        for (String type : List.of("mousePressed", "mouseReleased")) {
            JsonObject p = new JsonObject();
            p.addProperty("type", type);
            p.addProperty("x", x * W);
            p.addProperty("y", y * H);
            p.addProperty("button", "left");
            p.addProperty("clickCount", 1);
            send("Input.dispatchMouseEvent", p);
        }
    }

    private final class Frames implements WebSocket.Listener {
        private final StringBuilder text = new StringBuilder();
        private final int mine;

        Frames(int mine) { this.mine = mine; }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                String message = text.toString();
                text.setLength(0);
                try {
                    handle(message);
                } catch (Exception e) {
                    System.err.println("Taschenhandy TikTok: " + e);
                }
            }
            ws.request(1);
            return null;
        }

        private void handle(String message) throws Exception {
            JsonObject o = JsonParser.parseString(message).getAsJsonObject();
            if (mine != session) return;
            if (!o.has("method") || !o.get("method").getAsString().equals("Page.screencastFrame")) return;
            JsonObject params = o.getAsJsonObject("params");
            JsonObject ack = new JsonObject();
            ack.add("sessionId", params.get("sessionId"));
            send("Page.screencastFrameAck", ack);
            if (!DRAWING.compareAndSet(false, true)) return; // Spiel ist noch beim letzten Bild
            BufferedImage picture = null;
            try {
                picture = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(params.get("data").getAsString())));
            } finally {
                if (picture == null) DRAWING.set(false);
            }
            if (picture == null) return;
            int w = picture.getWidth(), h = picture.getHeight();
            NativeImage image = new NativeImage(w, h, false); // Pixel im Hintergrund umfuellen
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) image.setPixel(x, y, picture.getRGB(x, y) | 0xFF000000);
            }
            Minecraft.getInstance().execute(() -> {
                try {
                    if (mine == session) show(image);
                    else image.close();
                } finally {
                    DRAWING.set(false);
                }
            });
        }
    }

    private void show(NativeImage image) {
        int w = image.getWidth(), h = image.getHeight();
        if (texture == null || texture.getPixels().getWidth() != w || texture.getPixels().getHeight() != h) {
            texture = new DynamicTexture(() -> "taschenhandy_web", image);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
        } else {
            texture.getPixels().copyFrom(image);
            image.close();
        }
        texture.upload();
        width = w;
        height = h;
        frame = true;
        status = "";
    }
}
