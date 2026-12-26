package de.taschenhandy;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Kurze Videos ohne Ton, gespeichert als MJPEG-AVI neben den Fotos. */
public final class Video {
    private static final int FPS = 10, MAX = 15 * FPS, W = 640, H = 344;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "taschenhandy-video");
        t.setDaemon(true);
        return t;
    });

    private static List<byte[]> frames; // nicht null = Aufnahme laeuft
    private static int ticks;

    private Video() {}

    public static boolean recording() { return frames != null; }

    public static boolean is(Path file) { return file.toString().endsWith(".avi"); }

    public static void toggle(Minecraft mc) {
        if (recording()) { finish(mc); return; }
        frames = new ArrayList<>();
        ticks = 0;
    }

    public static void tick(Minecraft mc) {
        if (!recording()) return;
        if (Handy.mode != Handy.Mode.CAMERA || ++ticks > MAX * 20 / FPS + 4) { finish(mc); return; }
        if (due) grab(mc); // Ersatz, falls der Haken im Renderer nicht greift
        due = ticks % (20 / FPS) == 0;
    }

    private static boolean due;

    /** Vom Mixin: die Welt ist gezeichnet, Rahmen, Haende und HUD noch nicht. */
    public static void grab(Minecraft mc) {
        if (!due || !recording()) return;
        due = false;
        List<byte[]> target = frames;
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> WORKER.execute(() -> {
            int[] f = Photos.frame(image.getWidth(), image.getHeight());
            try (image; NativeImage small = new NativeImage(W, H, false)) {
                image.resizeSubRectTo(f[0], f[1], f[2], f[3], small);
                BufferedImage picture = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < H; y++) {
                    for (int x = 0; x < W; x++) picture.setRGB(x, y, small.getPixel(x, y));
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(picture, "jpg", out);
                if (target.size() < MAX) target.add(out.toByteArray());
            } catch (IOException e) {
                System.err.println("Taschenhandy: " + e);
            }
        }));
    }

    private static void finish(Minecraft mc) {
        List<byte[]> done = frames;
        frames = null;
        due = false;
        String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")) + ".avi";
        Path file = Photos.file(name);
        WORKER.execute(() -> { // laeuft nach den noch offenen Bildern
            boolean ok = !done.isEmpty();
            try {
                if (ok) {
                    Files.createDirectories(file.getParent());
                    Files.write(file, avi(done));
                }
            } catch (IOException e) {
                ok = false;
                System.err.println("Taschenhandy: " + e);
            }
            String text = ok ? L.t("Video gespeichert", "Video saved") : L.t("Video nicht gespeichert", "Video not saved");
            mc.execute(() -> {
                Photos.changed();
                if (mc.player != null) mc.player.displayClientMessage(Component.literal(text), true);
            });
        });
    }

    private static void tag(ByteBuffer b, String s) { b.put(s.getBytes(StandardCharsets.US_ASCII)); }

    private static void ints(ByteBuffer b, int... values) { for (int v : values) b.putInt(v); }

    private static byte[] avi(List<byte[]> jpegs) {
        int movi = 4, largest = 0;
        for (byte[] j : jpegs) {
            movi += 8 + j.length + (j.length & 1);
            largest = Math.max(largest, j.length);
        }
        int n = jpegs.size(), total = 12 + 200 + 8 + movi + 8 + 16 * n;
        ByteBuffer b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        tag(b, "RIFF"); ints(b, total - 8); tag(b, "AVI ");
        tag(b, "LIST"); ints(b, 192); tag(b, "hdrl");
        tag(b, "avih"); ints(b, 56, 1_000_000 / FPS, largest * FPS, 0, 0x10, n, 0, 1, largest, W, H, 0, 0, 0, 0);
        tag(b, "LIST"); ints(b, 116); tag(b, "strl");
        tag(b, "strh"); ints(b, 56); tag(b, "vids"); tag(b, "MJPG");
        ints(b, 0, 0, 0, 1, FPS, 0, n, largest, -1, 0);
        b.putShort((short) 0).putShort((short) 0).putShort((short) W).putShort((short) H);
        tag(b, "strf"); ints(b, 40, 40, W, H);
        b.putShort((short) 1).putShort((short) 24);
        tag(b, "MJPG"); ints(b, W * H * 3, 0, 0, 0, 0);
        tag(b, "LIST"); ints(b, movi); tag(b, "movi");
        for (byte[] j : jpegs) {
            tag(b, "00dc"); ints(b, j.length);
            b.put(j);
            if ((j.length & 1) != 0) b.put((byte) 0);
        }
        tag(b, "idx1"); ints(b, 16 * n);
        int offset = 4;
        for (byte[] j : jpegs) {
            tag(b, "00dc"); ints(b, 0x10, offset, j.length);
            offset += 8 + j.length + (j.length & 1);
        }
        return b.array();
    }

    /** Liest die Einzelbilder einer selbst geschriebenen AVI. */
    private static List<byte[]> read(Path file, int limit) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        List<byte[]> list = new ArrayList<>();
        int at = 224; // erstes Bild hinter den Kopfdaten
        while (at + 8 <= b.capacity() && b.getInt(at) == 0x63643030 && list.size() < limit) { // "00dc"
            int size = b.getInt(at + 4);
            if (size < 0 || at + 8 + size > b.capacity()) break;
            byte[] jpeg = new byte[size];
            b.get(at + 8, jpeg);
            list.add(jpeg);
            at += 8 + size + (size & 1);
        }
        return list;
    }

    static NativeImage decode(byte[] jpeg) throws IOException {
        BufferedImage picture = ImageIO.read(new ByteArrayInputStream(jpeg));
        NativeImage image = new NativeImage(picture.getWidth(), picture.getHeight(), false);
        for (int y = 0; y < picture.getHeight(); y++) {
            for (int x = 0; x < picture.getWidth(); x++) image.setPixel(x, y, picture.getRGB(x, y) | 0xFF000000);
        }
        return image;
    }

    static NativeImage first(Path file) throws IOException {
        List<byte[]> list = read(file, 1);
        if (list.isEmpty()) throw new IOException("leeres Video");
        return decode(list.get(0));
    }

    private static final Identifier ID = Identifier.fromNamespaceAndPath("taschenhandy", "video");
    private static Path playing;
    private static List<byte[]> loaded = List.of();
    private static DynamicTexture texture;
    private static int shown;
    private static long started;

    private static final ExecutorService PLAYER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "taschenhandy-abspielen");
        t.setDaemon(true);
        return t;
    });
    private static boolean decoding;

    private static void upload(NativeImage image) {
        if (texture == null) {
            texture = new DynamicTexture(() -> "taschenhandy_video", image);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
        } else {
            texture.getPixels().copyFrom(image);
            image.close();
        }
        texture.upload();
    }

    /** Aktuelles Bild der Wiedergabe (Endlosschleife), null wenn nicht lesbar. */
    public static Identifier play(Path file) {
        try {
            if (!file.equals(playing)) {
                playing = file;
                loaded = List.of();
                loaded = read(file, MAX);
                shown = -1;
                started = System.currentTimeMillis();
            }
            if (loaded.isEmpty()) return null;
            int index = (int) ((System.currentTimeMillis() - started) * FPS / 1000 % loaded.size());
            if (index != shown && !decoding) { // JPEG im Hintergrund entpacken, sonst ruckelt das Spiel
                decoding = true;
                shown = index;
                byte[] jpeg = loaded.get(index);
                PLAYER.execute(() -> {
                    NativeImage image = null;
                    try {
                        image = decode(jpeg);
                    } catch (IOException | RuntimeException e) {
                        System.err.println("Taschenhandy: " + e);
                    }
                    NativeImage done = image;
                    Minecraft.getInstance().execute(() -> {
                        decoding = false;
                        if (done != null) upload(done);
                    });
                });
            }
            if (texture == null) return null;
            return ID;
        } catch (IOException e) {
            return null;
        }
    }
}
