package de.taschenhandy;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

public final class Hud {
    private Hud() {}

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (Handy.mode == Handy.Mode.CAMERA) {
            // In F5 gibt es kein 3D-Gehaeuse: Bildausschnitt als Rahmen anzeigen
            if (!mc.options.getCameraType().isFirstPerson()) {
                int[] f = Photos.frame(w, h);
                g.fill(f[0] - 2, f[1] - 2, f[0] + f[2] + 2, f[1], 0xFFFFFFFF);
                g.fill(f[0] - 2, f[1] + f[3], f[0] + f[2] + 2, f[1] + f[3] + 2, 0xFFFFFFFF);
                g.fill(f[0] - 2, f[1], f[0], f[1] + f[3], 0xFFFFFFFF);
                g.fill(f[0] + f[2], f[1], f[0] + f[2] + 2, f[1] + f[3], 0xFFFFFFFF);
            }
            // Sucherecken
            for (int x : new int[]{20, w - 50}) g.fill(x, 20, x + 30, 22, 0xFFFFFFFF);
            for (int x : new int[]{20, w - 50}) g.fill(x, h - 52, x + 30, h - 50, 0xFFFFFFFF);
            for (int x : new int[]{20, w - 22}) g.fill(x, 20, x + 2, 50, 0xFFFFFFFF);
            for (int x : new int[]{20, w - 22}) g.fill(x, h - 80, x + 2, h - 50, 0xFFFFFFFF);
            String shot = TaschenhandyClient.photo.isUnbound() ? L.t("Mitte", "Middle")
                    : TaschenhandyClient.photo.getTranslatedKeyMessage().getString();
            g.drawCenteredString(mc.font, shot + L.t(": Ausloesen  Linksklick: Foto/Video  Rad: Zoom  F5  Z: zurueck  ",
                    ": shoot  Left click: photo/video  Wheel: zoom  F5  Z: back  ")
                    + String.format(Locale.GERMANY, "%.1fx", Handy.zoom), w / 2, 8, 0xFFFFFFFF);
            g.drawCenteredString(mc.font, L.t("FOTO", "PHOTO"), w / 2 - 30, h - 62, Handy.videoMode ? 0xFFA1A1AA : 0xFFFDE047);
            g.drawCenteredString(mc.font, "VIDEO", w / 2 + 30, h - 62, Handy.videoMode ? 0xFFFDE047 : 0xFFA1A1AA);
            if (Video.recording()) g.drawCenteredString(mc.font, "REC", w / 2, 22, 0xFFEF4444);
        } else if (Handy.mode == Handy.Mode.CLOSED && Net.call != null && Net.call.incoming()) {
            g.drawCenteredString(mc.font, L.t("Anruf von ", "Call from ") + Net.call.name() + L.t(" - Z druecken", " - press Z"), w / 2, 12, 0xFFFDE047);
        }
    }
}
