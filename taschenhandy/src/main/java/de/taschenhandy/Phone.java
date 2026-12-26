package de.taschenhandy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.world.level.Level;

import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Apps und Layout. Kleines und grosses Handy zeigen genau dasselbe. */
public final class Phone {
    public enum View { HOME, CONTACTS, CHATS, CHAT, PLACE, GALLERY, PHOTO, LINK, SETTINGS, SEND, MUSIC, CALC, PICK, TIKTOK, YOUTUBE, INSTA }

    public record Hit(int x, int y, int w, int h, Runnable action) {}
    private record Row(String label, int color, Runnable action) {}

    public static final int W = 100, H = 176;
    private static final int GRAY = 0xFF334155, GREEN = 0xFF16A34A, RED = 0xFFDC2626, BLUE = 0xFF2563EB, SPOTIFY = 0xFF1DB954;
    private static final String[] APPS_DE = {"Kontakte", "Chats", "Kamera", "Galerie", "Ort", "Konto", "Einstellungen", "Musik", "Rechner", "TikTok", "YouTube", "Instagram"};
    private static final String[] APPS_EN = {"Contacts", "Chats", "Camera", "Gallery", "Place", "Account", "Settings", "Music", "Calculator", "TikTok", "YouTube", "Instagram"};
    static final int[] APP_COLORS = {0xFF2563EB, 0xFF16A34A, 0xFF52525B, 0xFFD97706, 0xFFE11D48, 0xFF4F46E5, 0xFF64748B, 0xFF1DB954, 0xFFF97316, 0xFF000000, 0xFFFF0000, 0xFFC13584};

    /** Eingaben im grossen Handy, gezeichnet direkt auf dem Bildschirm. */
    public static String first_ = "", second = "";
    public static int focus;

    public static View view = View.HOME;
    public static int selected;
    private static int followed = -1; // letzte Auswahl, der die Musikliste gefolgt ist

    /** Mausrad im grossen Handy: die Liste selbst verschieben. false = keine Liste offen. */
    public static boolean scrollList(int step) {
        if (view != View.MUSIC || Net.call != null) return false;
        first += step; // Grenzen setzt music()
        return true;
    }
    private static int first;
    private static String peer = "";
    private static Path photo;
    private static View photoBack = View.GALLERY;
    private static int nav;
    private static final List<Hit> PICS = new ArrayList<>();
    private static final String WEB = "https://lelouchvibritannia824-ai.github.io/handy-/";
    private static final List<Hit> HITS = new ArrayList<>();

    private Phone() {}

    public static List<Hit> hits() { return HITS; }
    public static boolean typing() { return view == View.CHAT || view == View.LINK || view == View.CONTACTS || view == View.SETTINGS; }

    public static void open(View next) {
        view = next;
        if (next == View.MUSIC) Music.refresh();
        followed = -1;
        selected = 0;
        first = 0;
        first_ = next == View.LINK ? Net.url() : "";
        second = "";
        focus = 0;
        Net.note = "";
    }

    public static void scroll(int step) {
        if ((view == View.TIKTOK || view == View.YOUTUBE) && Net.call == null) TikTok.current().scroll(step);
        else selected = Math.max(0, Math.min(nav - 1, selected + step));
    }

    public static void click() {
        if (selected >= 0 && selected < HITS.size()) HITS.get(selected).action().run();
    }

    public static void submit() {
        if (view == View.CHAT && !first_.isBlank()) Net.send(peer, first_.trim());
        if (view == View.CONTACTS) addFriend();
        if (view == View.SETTINGS) saveSkin();
        if (view == View.LINK && !first_.isBlank() && !second.isBlank()) Net.link(first_, second);
    }

    private static void addFriend() {
        if (first_.isBlank()) return;
        Net.addFriend(first_);
        first_ = "";
        if (Minecraft.getInstance().screen instanceof PhoneScreen s) s.clear();
    }

    private static void saveSkin() {
        if (first_.isBlank()) return;
        Net.setSkin(first_.trim());
        first_ = "";
        if (Minecraft.getInstance().screen instanceof PhoneScreen s) s.clear();
    }

    /** Eingabefeld antippen: grosses Handy oeffnen und Feld aktivieren. */
    private static void focusField(int n) {
        Minecraft mc = Minecraft.getInstance();
        if (Handy.mode == Handy.Mode.SMALL) Handy.openBig(mc);
        if (mc.screen instanceof PhoneScreen s) s.focus(n);
    }

    private static Row field(int n, String value, String hint) {
        var font = Minecraft.getInstance().font;
        String text = focus == n ? value + "_" : value.isEmpty() ? hint : value;
        while (font.width(text) > W - 14) text = text.substring(1); // Ende zeigen
        return new Row(text, 0xFF020617, () -> focusField(n));
    }

    private static void sendLocation(String to) {
        Minecraft mc = Minecraft.getInstance();
        var p = mc.player.blockPosition();
        var dim = mc.level.dimension();
        String world = dim == Level.NETHER ? "Nether" : dim == Level.END ? "End" : L.t("Oberwelt", "Overworld");
        peer = to;
        Net.send(to, L.t("Ich bin bei ", "I am at ") + p.getX() + " " + p.getY() + " " + p.getZ() + " (" + world + ")");
        open(View.CHAT);
    }

    private static void openCall(String url) {
        if (url.startsWith("https://discord.com/channels/")) {
            Minecraft mc = Minecraft.getInstance();
            ConfirmLinkScreen.confirmLinkNow(mc.screen, url);
        }
    }

    private static List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        switch (view) {
            case CONTACTS, CHATS, PLACE, SEND -> {
                if (view == View.CONTACTS) {
                    rows.add(field(1, first_, L.t("Name zum Adden...", "Name to add...")));
                    rows.add(new Row(L.t("Adden", "Add"), GREEN, Phone::addFriend));
                    for (String n : Net.asks)
                        rows.add(new Row("+ " + n, BLUE, () -> Net.addFriend(n)));
                }
                for (Net.Contact c : Net.contacts) {
                    if (view == View.CHATS && Net.history(c.id()).isEmpty()) continue;
                    String label = (Net.unread(c.id()) ? "* " : "") + c.name();
                    rows.add(new Row(label, GRAY, () -> {
                        if (view == View.PLACE) sendLocation(c.id());
                        else if (view == View.SEND) { peer = c.id(); Net.sendImage(peer, photo); open(View.CHAT); Net.note = L.t("Foto wird gesendet", "Sending photo"); }
                        else { peer = c.id(); open(View.CHAT); }
                    }));
                }
            }
            case CHAT -> {
                rows.add(field(1, first_, L.t("Nachricht...", "Message...")));
                rows.add(new Row("#send", GREEN, () -> {
                    submit();
                    first_ = "";
                    if (Minecraft.getInstance().screen instanceof PhoneScreen s) s.clear();
                }));
                rows.add(new Row("#call", BLUE, () -> Net.startCall(peer)));
                rows.add(new Row("#photo", 0xFFD97706, () -> open(View.PICK)));
            }
            case SETTINGS -> {
                rows.add(new Row((Net.english() ? "" : "> ") + "Deutsch", GRAY, () -> Net.setEnglish(false)));
                rows.add(new Row((Net.english() ? "> " : "") + "English", GRAY, () -> Net.setEnglish(true)));
                rows.add(new Row(L.t("Website oeffnen", "Open website"), BLUE,
                        () -> ConfirmLinkScreen.confirmLinkNow(Minecraft.getInstance().screen, WEB)));
                if (Net.linked()) {
                    rows.add(field(1, first_, L.t("Minecraft-Name...", "Minecraft name...")));
                    rows.add(new Row(L.t("Profilbild speichern", "Save picture"), GREEN, Phone::saveSkin));
                }
            }
            case PICK -> {
                for (Path p : Photos.list()) if (!Video.is(p)) rows.add(new Row("", GRAY, () -> {
                    Net.sendImage(peer, p);
                    open(View.CHAT);
                    Net.note = L.t("Foto wird gesendet", "Sending photo");
                }));
            }
            case GALLERY -> {
                for (Path p : Photos.list()) rows.add(new Row("", GRAY, () -> { photo = p; photoBack = View.GALLERY; open(View.PHOTO); }));
            }
            case MUSIC -> {
                rows.add(new Row(L.t("+ MP3 hinzufuegen", "+ Add MP3"), SPOTIFY, Music::choose));
                for (Path p : Music.files())
                    rows.add(new Row(p.getFileName().toString(), BLUE, () -> Music.mp3(p)));
                for (String n : Music.DISCS)
                    rows.add(new Row(n, GRAY, () -> Music.disc(n)));
                rows.add(new Row("#stop", SPOTIFY, Music::stop));
            }
            case PHOTO -> {
                if (!Video.is(photo)) {
                    rows.add(new Row(L.t("Senden", "Send"), GREEN, () -> open(View.SEND)));
                    rows.add(new Row(L.t("Kopieren", "Copy"), BLUE, () -> Clip.copy(photo)));
                }
                rows.add(new Row(L.t("Loeschen", "Delete"), RED, () -> {
                    Photos.delete(photo);
                    open(View.GALLERY);
                }));
            }
            case LINK -> {
                if (Net.linked()) rows.add(new Row(L.t("Trennen", "Disconnect"), RED, Net::unlink));
                else {
                    rows.add(field(1, first_, L.t("E-Mail...", "Email...")));
                    rows.add(field(2, "*".repeat(second.length()), L.t("Passwort...", "Password...")));
                    rows.add(new Row(L.t("Verbinden", "Connect"), GREEN, Phone::submit));
                }
            }
            default -> {}
        }
        return rows;
    }

    private static String fit(String s, int max) {
        var font = Minecraft.getInstance().font;
        return font.width(s) <= max ? s : font.plainSubstrByWidth(s, max - 6) + "..";
    }

    private static void center(Canvas c, String s, int y, int color) {
        s = fit(s, W - 8);
        c.text(s, (W - Minecraft.getInstance().font.width(s)) / 2, y, color);
    }

    private static void button(Canvas c, Row row, int x, int y, int w) {
        if (HITS.size() == selected) c.rect(x - 1, y - 1, w + 2, 15, 0xFFFFFFFF);
        c.rect(x, y, w, 13, row.color());
        int white = 0xFFFFFFFF, m = x + w / 2;
        boolean person = (view == View.CONTACTS || view == View.CHATS || view == View.PLACE || view == View.SEND)
                && row.color() == GRAY && Net.call == null;
        switch (row.label()) {
            case "#photo" -> { // Bild
                c.rect(m - 6, y + 2, 12, 9, white);
                c.rect(m - 4, y + 7, 8, 3, row.color());
                c.rect(m + 2, y + 3, 2, 2, row.color());
            }
            case "#send" -> { // Papierflieger
                for (int i = 0; i < 5; i++) c.rect(m - 5 + i * 2, y + 2 + i, 2, 9 - i * 2, white);
            }
            case "#call" -> { // Hoerer
                c.rect(m - 5, y + 2, 4, 4, white);
                c.rect(m - 3, y + 5, 3, 3, white);
                c.rect(m - 1, y + 7, 3, 3, white);
                c.rect(m + 1, y + 8, 4, 4, white);
            }
            default -> {
                if (person) {
                    String initial = row.label().replace("* ", "");
                    c.rect(x + 1, y + 1, 11, 11, row.label().startsWith("* ") ? 0xFFEF4444 : 0xFF6366F1);
                    var face = Skins.face(initial);
                    if (face != null) c.image(face, x + 2, y + 2, 9, 9);
                    else if (!initial.isEmpty()) c.text(initial.substring(0, 1).toUpperCase(), x + 4, y + 3, white);
                    c.text(fit(initial, w - 18), x + 15, y + 3, white);
                } else c.text(fit(row.label(), w - 6), x + 3, y + 3, white);
            }
        }
        HITS.add(new Hit(x, y, w, 13, row.action()));
    }

    public static void draw(Canvas c) {
        HITS.clear();
        PICS.clear();
        nav = -1;
        if (wide()) c.rect(0, 0, sw(), sh(), 0xFF000000);
        else for (int i = 0; i < 11; i++) c.rect(0, i * 16, W, 16, 0xFF0F172A + i * 0x030207);
        if (!full()) c.rect(0, 0, sw(), 14, 0xFF312E81);
        boolean arrow = view != View.HOME && Net.call == null;
        if (!arrow) c.rect(34, 2, 32, 8, 0xFF000000);
        if (!full()) c.text(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), arrow ? 40 : 3, 3, 0xFFFFFFFF);
        if (!full()) c.rect(84, 4, 12, 6, Net.linked() ? 0xFF4ADE80 : 0xFF71717A);

        if (wide() && view == View.PHOTO) { // quer: nur das Bild
            c.rect(0, 0, sw(), sh(), 0xFF000000);
            var moving = Video.is(photo) ? Video.play(photo) : null;
            if (moving != null) c.image(moving, 0, 3, 176, 94);
            else picture(c, photo, 0, 0, 176, 100);
            backArrow(c);
            nav = HITS.size();
            selected = 0;
            return;
        }
        Net.Call call = Net.call;
        if (call != null) {
            center(c, call.incoming() ? L.t("Anruf von", "Call from") : call.accepted() ? L.t("Im Gespraech", "In call") : L.t("Rufe an...", "Calling..."), 40, 0xFFA5B4FC);
            center(c, call.name(), 54, 0xFFFFFFFF);
            if (call.incoming()) {
                button(c, new Row(L.t("Annehmen", "Accept"), GREEN, () -> { Net.answer(true); openCall(call.url()); }), 14, 100, 72);
                button(c, new Row(L.t("Ablehnen", "Decline"), RED, () -> Net.answer(false)), 14, 120, 72);
            } else {
                button(c, new Row(L.t("Beitreten", "Join"), BLUE, () -> openCall(call.url())), 14, 100, 72);
                button(c, new Row(L.t("Auflegen", "Hang up"), RED, () -> Net.answer(false)), 14, 120, 72);
                if (call.accepted()) button(c, new Row(L.t("Ausblenden", "Hide"), GRAY, () -> Net.call = null), 14, 140, 72);
            }
        } else if (view == View.HOME) {
            var font = Minecraft.getInstance().font;
            for (int i = 0; i < APP_COLORS.length; i++) {
                int x = 5 + (i % 3) * 32, y = 20 + (i / 3) * 34, app = i;
                String label = Net.english() ? APPS_EN[i] : APPS_DE[i];
                if (HITS.size() == selected) c.rect(x - 2, y - 2, 30, 30, 0xFFFFFFFF);
                c.rect(x, y, 26, 26, APP_COLORS[i]);
                symbol(c, i, x, y);
                if (HITS.size() == selected) center(c, label, 158, 0xFFFFFFFF);
                if (i == 0 && !Net.asks.isEmpty() || i == 1 && Net.anyUnread()) c.rect(x + 21, y - 2, 7, 7, 0xFFEF4444);
                HITS.add(new Hit(x, y, 26, 26, () -> openApp(app)));
            }
        } else {
            body(c);
            backArrow(c);
        }
        nav = HITS.size();
        HITS.addAll(PICS); // nur mit der Maus anklickbar
        if (selected >= HITS.size()) selected = Math.max(0, HITS.size() - 1);
    }

    /** Eine Ebene zurueck (Pfeil oder Zurueck-Taste). */
    public static void back() {
        if (full()) { TikTok.full = false; return; }
        if (view == View.HOME) return;
        open(view == View.CHAT ? View.CHATS : view == View.PHOTO ? photoBack : view == View.SEND ? View.PHOTO
                : view == View.PICK ? View.CHAT : View.HOME);
    }

    /** Pfeil oben links. */
    private static void backArrow(Canvas c) {
        if (HITS.size() == selected) c.rect(1, 1, 16, 12, 0xFF6366F1);
        for (int i = 0; i < 4; i++) c.rect(4 + i, 6 - i, 1, 1 + 2 * i, 0xFFFFFFFF);
        c.rect(8, 6, 6, 1, 0xFFFFFFFF);
        HITS.add(new Hit(1, 1, 16, 12, Phone::back));
    }

    private static void openApp(int app) {
        if (app == 2) Handy.startCamera(Minecraft.getInstance());
        else if (!Net.linked() && (app == 0 || app == 1 || app == 4)) open(View.LINK);
        else open(new View[]{View.CONTACTS, View.CHATS, View.HOME, View.GALLERY, View.PLACE, View.LINK, View.SETTINGS, View.MUSIC, View.CALC, View.TIKTOK, View.YOUTUBE, View.INSTA}[app]);
    }

    private static void body(Canvas c) {
        if (view == View.MUSIC) { music(c); return; }
        if (view == View.CALC) { calculator(c); return; }
        if (view == View.TIKTOK || view == View.YOUTUBE) { tiktok(c); return; }
        if (view == View.INSTA) {
            c.rect(0, 14, W, H - 14, 0xFF000000);
            c.text("Instagram", 24, 18, 0xFFFFFFFF);
            return;
        }
        String title = switch (view) {
            case CONTACTS -> L.t("Kontakte", "Contacts");
            case CHATS -> "Chats";
            case PLACE -> L.t("Ort senden an", "Send place to");
            case GALLERY -> L.t("Galerie", "Gallery");
            case SEND -> L.t("Foto senden an", "Send photo to");
            case PHOTO -> L.t("Foto", "Photo");
            case SETTINGS -> L.t("Einstellungen", "Settings");
            case PICK -> L.t("Foto waehlen", "Pick a photo");
            case LINK -> L.t("Konto", "Account");
            default -> Net.name(peer);
        };
        int titleX = 4;
        var face = view == View.CHAT ? Skins.face(title) : null;
        if (face != null) { c.image(face, 4, 17, 10, 10); titleX = 17; }
        c.text(fit(title, W - titleX - 4), titleX, 18, 0xFFFFFFFF);
        List<Row> rows = rows();
        int visible = view == View.CHAT ? 4 : 7;
        int top = view == View.CHAT ? 104 : view == View.PHOTO ? 120 : view == View.LINK ? 96 : 30;

        if (view == View.CHAT) {
            Net.markRead(peer);
            messages(c);
        } else if (view == View.PHOTO) {
            var moving = Video.is(photo) ? Video.play(photo) : null;
            if (moving != null) c.image(moving, 4, 49, 92, 50);
            else picture(c, photo, 4, 32, 92, 84);
        } else if (view == View.LINK) {
            String[] lines = Net.linked()
                    ? new String[]{L.t("Verbunden als", "Connected as"), Net.ownName()}
                    : new String[]{L.t("Anmelden mit", "Sign in with"), L.t("deinem Konto", "your account"), L.t("von der Website", "from the website")};
            for (int i = 0; i < lines.length; i++) center(c, lines[i], 40 + i * 12, 0xFFA5B4FC);
        }

        if (view == View.SETTINGS && Net.linked()) {
            var own = Skins.face(Net.ownName());
            if (own != null) c.image(own, 38, 122, 24, 24);
        }

        if (view == View.CHAT && rows.size() == 4) {
            button(c, rows.get(0), 4, 112, W - 8);
            for (int i = 1; i < 4; i++) button(c, rows.get(i), 4 + (i - 1) * 32, 130, 28);
        } else if (view == View.GALLERY || view == View.PICK) {
            gallery(c, rows);
        } else {
            // Ausschnitt nur verschieben, wenn die Auswahl ihn verlaesst
            first = Math.min(first, selected);
            first = Math.max(first, selected - visible + 1);
            first = Math.max(0, Math.min(first, rows.size() - visible));
            for (int i = 0; i < first; i++) HITS.add(new Hit(0, 0, 0, 0, rows.get(i).action()));
            for (int i = first; i < Math.min(rows.size(), first + visible); i++) {
                button(c, rows.get(i), 4, top + (i - first) * 16, W - 8);
            }
            for (int i = first + visible; i < rows.size(); i++) HITS.add(new Hit(0, 0, 0, 0, rows.get(i).action()));
        }
        if (!Net.note.isEmpty()) c.text(fit(Net.note, W - 6), 3, H - 9, 0xFFFDE047);
    }

    /** Lage des Bildes {x, y, Breite, Hoehe}: ganz sichtbar, Seitenverhaeltnis bleibt. */
    /** Quer nur bei Fotos, Videos, TikTok und YouTube. */
    static boolean wide() {
        return Handy.wide && Net.call == null && (view == View.PHOTO || view == View.TIKTOK || view == View.YOUTUBE) || full();
    }
    static boolean full() { return TikTok.full && view == View.YOUTUBE && Net.call == null; }
    public static int sw() { return wide() ? H : W; }
    public static int sh() { return wide() ? W : H; }

    static int[] videoBox() {
        var app = TikTok.current();
        int areaW = sw(), top = full() ? 0 : 14, areaH = sh() - top, w = areaW, h = Math.max(1, areaW * app.height() / app.width());
        if (h > areaH) { h = areaH; w = Math.max(1, areaH * app.width() / app.height()); }
        return new int[]{(areaW - w) / 2, top + (areaH - h) / 2, w, h};
    }

    private static void tiktok(Canvas c) {
        if (!full()) c.rect(0, 14, sw(), sh() - 14, 0xFF000000);
        var image = TikTok.current().image();
        int[] v = videoBox();
        if (image != null) c.image(image, v[0], v[1], v[2], v[3]);
        else center(c, TikTok.current().status, sh() / 2, 0xFFFFFFFF);
        // im kleinen Handy: mittlere Maustaste = Pause
        if (!full()) HITS.add(new Hit(v[0], v[1], v[2], v[3], () -> TikTok.current().click(0.5, 0.5)));
        if (view == View.YOUTUBE) {
            key(c, "[ ]", 19, 2, 16, 10, 0xFF4F46E5, () -> TikTok.full = !TikTok.full);
            if (!full()) key(c, "R", 68, 2, 12, 10, 0xFF4F46E5, TikTok.YT::reload);
        }
    }

    private static void key(Canvas c, String label, int x, int y, int w, int h, int color, Runnable action) {
        if (HITS.size() == selected) c.rect(x - 1, y - 1, w + 2, h + 2, 0xFFFFFFFF);
        c.rect(x, y, w, h, color);
        c.text(label, x + (w - Minecraft.getInstance().font.width(label)) / 2, y + (h - 7) / 2, 0xFFFFFFFF);
        HITS.add(new Hit(x, y, w, h, action));
    }

    private static void calculator(Canvas c) {
        var font = Minecraft.getInstance().font;
        c.rect(0, 14, W, H - 14, 0xFF000000);
        c.text(Calc.pending(), W - 5 - font.width(Calc.pending()), 20, 0xFF9CA3AF);
        c.text(Calc.shown, W - 5 - font.width(Calc.shown), 34, 0xFFFFFFFF);
        String[] keys = {"C", "<", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "-", "1", "2", "3", "+", "+/-", "0", ".", "="};
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            int color = i % 4 == 3 ? 0xFFF97316 : i < 3 ? 0xFF6B7280 : 0xFF374151;
            key(c, k, 3 + (i % 4) * 24, 47 + (i / 4) * 21, 22, 19, color, () -> Calc.press(k));
        }
    }

    /** Musik-App im Stil von Spotify: Bibliothek mit Covern und Leiste "laeuft gerade". */
    private static void music(Canvas c) {
        List<Row> rows = rows(); // Hinzufuegen, Titel..., Stopp
        List<Path> files = Music.files();
        int count = rows.size() - 2;
        c.rect(0, 14, W, H - 14, 0xFF121212);
        c.text(L.t("Deine Bibliothek", "Your Library"), 4, 18, 0xFFFFFFFF);
        key(c, rows.get(0).label(), 3, 29, W - 6, 13, SPOTIFY, rows.get(0).action());

        int visible = 4, at = selected - 1;
        if (selected != followed && at >= 0 && at < count) { // Auswahl geaendert: sichtbar halten
            first = Math.min(first, at);
            first = Math.max(first, at - visible + 1);
        }
        followed = selected;
        first = Math.max(0, Math.min(first, count - visible));
        for (int i = 0; i < count; i++) {
            Row row = rows.get(i + 1);
            if (i < first || i >= first + visible) {
                HITS.add(new Hit(0, 0, 0, 0, row.action()));
                continue;
            }
            int y = 45 + (i - first) * 22;
            boolean active = row.label().equals(Music.playing);
            if (HITS.size() == selected) c.rect(2, y - 1, W - 4, 22, 0xFF2A2A2A);
            c.rect(4, y + 1, 18, 18, row.color());
            c.rect(9, y + 13, 5, 4, 0xFFFFFFFF); // Note
            c.rect(13, y + 5, 2, 9, 0xFFFFFFFF);
            c.rect(15, y + 5, 3, 3, 0xFFFFFFFF);
            String name = row.label().replace(".mp3", "").replace('_', ' ');
            c.text(fit(name, 62), 26, y + 2, active ? SPOTIFY : 0xFFFFFFFF);
            c.text(row.color() == BLUE ? "MP3" : "Disc", 26, y + 11, 0xFFB3B3B3);
            if (i < files.size()) { // eigene MP3s stehen vorne
                Path file = files.get(i);
                c.text("x", 90, y + 7, 0xFFB3B3B3);
                PICS.add(new Hit(88, y + 3, 10, 14, () -> Music.delete(file)));
            }
            HITS.add(new Hit(4, y, 82, 20, row.action()));
        }
        c.rect(0, 134, W, 17, 0xFF282828);
        boolean on = !Music.playing.isEmpty();
        c.rect(0, 134, W, 1, on ? SPOTIFY : 0xFF535353);
        String now = on ? Music.playing.replace(".mp3", "").replace('_', ' ') : L.t("Nichts laeuft", "Nothing playing");
        c.text(fit(now, 74), 4, 139, on ? 0xFFFFFFFF : 0xFFB3B3B3);
        if (HITS.size() == selected) c.rect(82, 136, 15, 14, 0xFFFFFFFF);
        c.rect(83, 137, 13, 12, SPOTIFY);
        c.rect(87, 140, 5, 6, 0xFF000000); // Stopp
        HITS.add(new Hit(83, 137, 13, 12, rows.get(count + 1).action()));
        if (!Net.note.isEmpty()) c.text(fit(Net.note, W - 6), 3, H - 9, 0xFFFDE047);
    }

    private static void picture(Canvas c, Path file, int x, int y, int w, int h) {
        var t = Photos.texture(file);
        if (t == null) { c.rect(x, y, w, h, GRAY); return; }
        int pw = w, ph = Math.max(1, w * t.height() / t.width());
        if (ph > h) { ph = h; pw = Math.max(1, h * t.width() / t.height()); }
        c.image(t.id(), x + (w - pw) / 2, y + (h - ph) / 2, pw, ph);
    }

    /** Vorschaubilder in drei Spalten. */
    private static void gallery(Canvas c, List<Row> rows) {
        List<Path> shownFiles = Photos.list().stream().filter(p -> view != View.PICK || !Video.is(p)).toList();
        int count = rows.size(), row = Math.min(selected, Math.max(0, count - 1)) / 3;
        first = Math.max(Math.min(first, row), row - 3);
        for (int i = 0; i < count; i++) {
            int x = 4 + (i % 3) * 31, y = 30 + (i / 3 - first) * 30;
            boolean seen = i / 3 >= first && i / 3 < first + 4;
            if (seen) {
                if (HITS.size() == selected) c.rect(x - 1, y - 1, 32, 30, 0xFFFFFFFF);
                c.rect(x, y, 30, 28, 0xFF020617);
                picture(c, shownFiles.get(i), x, y, 30, 28);
                if (Video.is(shownFiles.get(i))) { // Abspiel-Dreieck
                    for (int t = 0; t < 4; t++) c.rect(x + 13 + t, y + 10 + t, 1, 7 - 2 * t, 0xFFFFFFFF);
                }
            }
            HITS.add(seen ? new Hit(x, y, 30, 28, rows.get(i).action()) : new Hit(0, 0, 0, 0, rows.get(i).action()));
        }
    }

    /** Sprechblasen von unten nach oben, eigene rechts. */
    private static void messages(Canvas c) {
        var font = Minecraft.getInstance().font;
        List<Net.Msg> history = Net.history(peer);
        int y = 109;
        for (int i = history.size() - 1; i >= 0; i--) {
            Net.Msg m = history.get(i);
            List<String> lines = new ArrayList<>();
            String rest = m.text().replace('\n', ' ');
            while (!rest.isEmpty() && lines.size() < 4) {
                String part = font.plainSubstrByWidth(rest, 74);
                if (part.isEmpty()) break;
                int space = part.lastIndexOf(' ');
                if (part.length() < rest.length() && space > 0) part = part.substring(0, space);
                lines.add(part);
                rest = rest.substring(part.length()).stripLeading();
            }
            if (m.image() != null) {
                y -= 36;
                if (y < 28) return;
                int px = m.mine() ? W - 50 : 4;
                Path file = Photos.file(m.image());
                c.rect(px, y, 46, 34, m.mine() ? GREEN : GRAY);
                picture(c, file, px + 2, y + 2, 42, 30);
                PICS.add(new Hit(px, y, 46, 34, () -> { photo = file; photoBack = View.CHAT; open(View.PHOTO); }));
                continue;
            }
            int h = lines.size() * 9 + 3;
            y -= h + 2;
            if (y < 28) return;
            int w = lines.stream().mapToInt(font::width).max().orElse(0) + 6;
            int x = m.mine() ? W - 4 - w : 4;
            c.rect(x, y, w, h, m.mine() ? GREEN : GRAY);
            for (int l = 0; l < lines.size(); l++) c.text(lines.get(l), x + 3, y + 2 + l * 9, 0xFFFFFFFF);
        }
    }

    private static void symbol(Canvas c, int app, int x, int y) {
        int w = 0xFFFFFFFF, b = APP_COLORS[app];
        switch (app) {
            case 0 -> { c.rect(x + 9, y + 5, 8, 8, w); c.rect(x + 6, y + 15, 14, 7, w); }
            case 1 -> { c.rect(x + 5, y + 6, 16, 11, w); c.rect(x + 8, y + 17, 3, 3, w); }
            case 2 -> { c.rect(x + 4, y + 8, 18, 13, w); c.rect(x + 8, y + 5, 6, 3, w); c.rect(x + 9, y + 11, 8, 8, b); }
            case 3 -> { c.rect(x + 5, y + 5, 16, 16, w); c.rect(x + 7, y + 13, 12, 5, b); c.rect(x + 15, y + 7, 3, 3, b); }
            case 4 -> { c.rect(x + 8, y + 4, 10, 10, w); c.rect(x + 11, y + 14, 4, 7, w); c.rect(x + 11, y + 7, 4, 4, b); }
            case 5 -> { c.rect(x + 6, y + 8, 14, 10, w); c.rect(x + 8, y + 11, 3, 3, b); c.rect(x + 15, y + 11, 3, 3, b); }
            case 7 -> { c.rect(x + 5, y + 7, 16, 2, 0xFF000000); c.rect(x + 6, y + 12, 14, 2, 0xFF000000); c.rect(x + 7, y + 17, 12, 2, 0xFF000000); }
            case 9 -> { // Note mit farbigem Schatten
                int[][] shade = {{-1, 0, 0xFF25F4EE}, {1, 1, 0xFFFE2C55}, {0, 0, w}};
                for (int[] s : shade) {
                    c.rect(x + 13 + s[0], y + 5 + s[1], 3, 13, s[2]);
                    c.rect(x + 16 + s[0], y + 7 + s[1], 4, 3, s[2]);
                    c.rect(x + 8 + s[0], y + 15 + s[1], 6, 6, s[2]);
                }
            }
            case 10 -> {
                c.rect(x + 4, y + 7, 18, 12, w);
                for (int i = 0; i < 4; i++) c.rect(x + 11 + i, y + 10 + i, 1, 7 - 2 * i, b);
            }
            case 11 -> { // Kamera-Umriss wie bei Instagram
                c.rect(x + 5, y + 5, 16, 16, w); c.rect(x + 7, y + 7, 12, 12, b);
                c.rect(x + 10, y + 10, 6, 6, w); c.rect(x + 12, y + 12, 2, 2, b); c.rect(x + 16, y + 8, 2, 2, w);
            }
            case 8 -> {
                c.rect(x + 6, y + 4, 14, 18, w);
                c.rect(x + 8, y + 6, 10, 4, b);
                for (int i = 0; i < 6; i++) c.rect(x + 8 + (i % 3) * 4, y + 12 + (i / 3) * 4, 2, 2, b);
            }
            default -> { c.rect(x + 7, y + 7, 12, 12, w); c.rect(x + 11, y + 4, 4, 18, w); c.rect(x + 4, y + 11, 18, 4, w); c.rect(x + 11, y + 11, 4, 4, b); }
        }
    }
}
