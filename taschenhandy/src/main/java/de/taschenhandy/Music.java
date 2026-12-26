package de.taschenhandy;

import javazoom.jl.decoder.*;
import net.minecraft.client.Minecraft;
import com.google.gson.Gson;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import javax.sound.sampled.*;
import java.io.*;
import java.nio.file.*;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import java.util.Arrays;
import java.util.List;

/** Schallplatten ueber Minecraft, eigene MP3s ueber JLayer. Laeuft auch bei geschlossenem Handy. */
public final class Music {
    public static final String[] DISCS = {"13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal", "strad", "ward",
            "11", "wait", "otherside", "5", "pigstep", "relic", "creator", "creator_music_box", "precipice", "tears", "lava_chicken"};
    public static String playing = "";
    private static SoundInstance disc;
    private static volatile int song;
    private static volatile float volume = 1;
    private static class Saved {
        int level = 8;
    }
    private static Saved saved;

    private Music() {}

    private static Path config() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("taschenhandy-musik.json");
    }

    private static Saved saved() {
        if (saved != null) return saved;
        try {
            if (Files.exists(config())) saved = new Gson().fromJson(Files.readString(config()), Saved.class);
        } catch (IOException | RuntimeException e) {
            System.err.println("Taschenhandy: " + e);
        }
        if (saved == null) saved = new Saved();
        return saved;
    }

    private static void save() {
        try {
            Files.createDirectories(config().getParent());
            Files.writeString(config(), new Gson().toJson(saved()));
        } catch (IOException e) {
            System.err.println("Taschenhandy: " + e);
        }
    }

    public static int level() { return saved().level; }

    /** Handy-Lautstaerke 0 bis 10. */
    public static void changeLevel(int step) {
        saved().level = Math.max(0, Math.min(10, level() + step));
        save();
        Net.note = L.t("Lautstaerke ", "Volume ") + level() * 10 + "%";
    }

    private static boolean choosing;

    /** Dateiauswahl des Systems; die gewaehlten MP3s werden ins Handy kopiert. */
    public static void choose() {
        if (choosing) return;
        choosing = true;
        Net.note = L.t("Dateien waehlen...", "Choose files...");
        Thread thread = new Thread(() -> {
            String picked = null;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filter = stack.mallocPointer(1);
                filter.put(stack.UTF8("*.mp3")).flip();
                picked = TinyFileDialogs.tinyfd_openFileDialog("MP3", "", filter, "MP3", true);
            } catch (Throwable e) {
                System.err.println("Taschenhandy: " + e);
            }
            String result = picked;
            Minecraft.getInstance().execute(() -> {
                choosing = false;
                Net.note = "";
                if (result != null) add(Arrays.stream(result.split("\\|")).map(Path::of).toList());
            });
        }, "taschenhandy-dateien");
        thread.setDaemon(true);
        thread.start();
    }

    /** MP3 wieder vom Handy loeschen (nur die Kopie, nicht das Original). */
    public static void delete(Path file) {
        if (file.getFileName().toString().equals(playing)) stop();
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            Net.note = L.t("Loeschen ging nicht", "Could not delete");
        }
        refresh();
    }

    /** Schallplatte, deren Lautstaerke sich waehrend des Abspielens aendern laesst. */
    private static final class Disc extends AbstractTickableSoundInstance {
        Disc(SoundEvent sound) {
            super(sound, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = level() / 10f;
        }

        @Override
        public void tick() { volume = level() / 10f; }

        @Override
        public boolean canStartSilent() { return true; }
    }

    private static Path dir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("handy_musik");
    }

    private static List<Path> cached;

    /** Ordner nur neu lesen, wenn noetig: diese Liste wird in jedem Bild gebraucht. */
    public static void refresh() { cached = null; }

    public static List<Path> files() {
        if (cached == null) cached = scan();
        return cached;
    }

    private static List<Path> scan() {
        try (var s = Files.list(Files.createDirectories(dir()))) {
            return s.filter(p -> p.toString().toLowerCase().endsWith(".mp3")).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public static void add(List<Path> dropped) {
        int n = 0;
        for (Path p : dropped) {
            if (!p.toString().toLowerCase().endsWith(".mp3")) continue;
            try {
                Files.copy(p, Files.createDirectories(dir()).resolve(p.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                n++;
            } catch (IOException e) {
                System.err.println("Taschenhandy: " + e);
            }
        }
        refresh();
        Net.note = n + L.t(" MP3 hinzugefuegt", " MP3 added");
    }

    public static void stop() {
        song++;
        if (disc != null) Minecraft.getInstance().getSoundManager().stop(disc);
        disc = null;
        playing = "";
    }

    public static void disc(String name) {
        stop();
        Minecraft mc = Minecraft.getInstance();
        mc.getMusicManager().stopPlaying();
        var sound = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("minecraft", "music_disc." + name));
        disc = new Disc(sound);
        mc.getSoundManager().play(disc);
        playing = name;
    }

    public static void tick(Minecraft mc) {
        volume = mc.options.getSoundSourceVolume(SoundSource.MASTER) * mc.options.getSoundSourceVolume(SoundSource.RECORDS) * level() / 10f;
    }

    public static void mp3(Path file) {
        stop();
        Minecraft.getInstance().getMusicManager().stopPlaying();
        playing = file.getFileName().toString();
        int mine = song;
        Thread t = new Thread(() -> {
            SourceDataLine line = null;
            try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
                Bitstream stream = new Bitstream(in);
                Decoder decoder = new Decoder();
                Header header;
                while (mine == song && (header = stream.readFrame()) != null) {
                    SampleBuffer out = (SampleBuffer) decoder.decodeFrame(header, stream);
                    if (line == null) {
                        AudioFormat format = new AudioFormat(out.getSampleFrequency(), 16, out.getChannelCount(), true, false);
                        line = AudioSystem.getSourceDataLine(format);
                        line.open(format);
                        line.start();
                    }
                    byte[] pcm = new byte[out.getBufferLength() * 2];
                    for (int i = 0; i < out.getBufferLength(); i++) {
                        int v = (int) (out.getBuffer()[i] * volume);
                        pcm[2 * i] = (byte) v;
                        pcm[2 * i + 1] = (byte) (v >> 8);
                    }
                    line.write(pcm, 0, pcm.length);
                    stream.closeFrame();
                }
            } catch (Exception e) {
                System.err.println("Taschenhandy: MP3: " + e);
            } finally {
                if (line != null) line.close();
            }
        }, "handy-mp3");
        t.setDaemon(true);
        t.start();
    }
}
