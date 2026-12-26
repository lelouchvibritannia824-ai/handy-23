package de.taschenhandy;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** Das grosse Handy in der Mitte, mit Mauszeiger bedienbar. */
public class PhoneScreen extends Screen {
    private EditBox text, code;
    private Phone.View built;
    private boolean builtLinked;
    private float scale = 1;
    private int left, top;

    public PhoneScreen() {
        super(Component.literal("Taschenhandy"));
    }

    @Override
    protected void init() {
        scale = Math.min(1.5f, (height - 60) / (float) (Phone.H + 8));
        left = Math.round((width - Phone.W * scale) / 2);
        top = 6;
        built = Phone.view;
        builtLinked = Net.linked();
        text = code = null;
        if (Phone.view == Phone.View.CHAT) {
            text = field(400, Phone.first_);
        } else if (Phone.view == Phone.View.CONTACTS && Net.linked()) {
            text = field(16, Phone.first_);
        } else if (Phone.view == Phone.View.SETTINGS && Net.linked()) {
            text = field(16, Phone.first_);
        } else if (Phone.view == Phone.View.CALC) {
            EditBox keys = field(16, "");
            keys.setResponder(value -> {
                if (value.isEmpty()) return;
                for (char c : value.toCharArray()) Calc.type(c);
                keys.setValue("");
            });
            text = keys;
        } else if (Phone.view == Phone.View.YOUTUBE) {
            EditBox keys = field(100, "");
            keys.setResponder(value -> {
                if (value.isEmpty()) return;
                TikTok.YT.type(value);
                keys.setValue("");
            });
            text = keys;
        } else if (Phone.view == Phone.View.LINK && !Net.linked()) {
            text = field(200, Phone.first_);
            code = field(72, Phone.second);
        }
    }

    /** Unsichtbar: nimmt nur die Tasten an, gezeichnet wird das Feld auf dem Handy. */
    private EditBox field(int max, String value) {
        EditBox box = new EditBox(font, -1000, -1000, 180, 16, Component.empty());
        box.setMaxLength(max);
        box.setValue(value);
        addWidget(box);
        return box;
    }

    public void focus(int n) {
        if (built != Phone.view) rebuildWidgets();
        setFocused(n == 2 ? code : text);
    }

    public void clear() {
        if (text != null) text.setValue("");
    }

    @Override
    public void onFilesDrop(java.util.List<java.nio.file.Path> files) {
        Music.add(files);
    }

    @Override
    public void removed() {
        Phone.focus = 0;
        super.removed();
    }

    /** Solange getippt wird, laeuft man nicht. */
    public boolean isTyping() {
        return text != null && text.isFocused() || code != null && code.isFocused();
    }

    private void sync() {
        if (text != null) Phone.first_ = text.getValue();
        if (code != null) Phone.second = code.getValue();
        Phone.focus = text != null && text.isFocused() ? 1 : code != null && code.isFocused() ? 2 : 0;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // beim Tippen bleibt die Taste ein normaler Buchstabe
        if (TaschenhandyClient.rotate.matches(event) && !isTyping()) {
            Handy.wide = !Handy.wide;
            return true;
        }
        if (Phone.view == Phone.View.YOUTUBE && !isTyping() && TaschenhandyClient.reload.matches(event)) {
            TikTok.YT.reload();
            return true;
        }
        if (TaschenhandyClient.back.matches(event) && (!isTyping() || Phone.view == Phone.View.CALC)) {
            if (Phone.view == Phone.View.HOME && Net.call == null) onClose(); // wieder klein
            else Phone.back();
            return true;
        }
        if (Phone.view == Phone.View.CALC) {
            String k = switch (event.key()) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "=";
                case GLFW.GLFW_KEY_BACKSPACE -> "<";
                case GLFW.GLFW_KEY_DELETE -> "C";
                default -> null;
            };
            if (k != null) {
                Calc.press(k);
                return true;
            }
            if (TaschenhandyClient.open.matches(event)) {
                Handy.cycle(minecraft);
                return true;
            }
        }
        if (Phone.view == Phone.View.YOUTUBE && isTyping()) {
            if (event.key() == GLFW.GLFW_KEY_ENTER) { TikTok.YT.press("Enter", 13); return true; }
            if (event.key() == GLFW.GLFW_KEY_BACKSPACE) { TikTok.YT.press("Backspace", 8); return true; }
        }
        if (isTyping() && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            sync();
            Phone.submit();
            if (Phone.view == Phone.View.CHAT || Phone.view == Phone.View.CONTACTS || Phone.view == Phone.View.SETTINGS) text.setValue("");
            return true;
        }
        if (!isTyping() && TaschenhandyClient.open.matches(event)) {
            Handy.cycle(minecraft);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            double x = (event.x() - left) / scale, y = (event.y() - top) / scale;
            if (x >= Phone.sw() + 5 && x < Phone.sw() + 15 && y >= 28 && y < 68) { // Tasten an der Seite
                Music.changeLevel(y < 48 ? 1 : -1);
                return true;
            }
            int[] v = Phone.videoBox();
            if ((Phone.view == Phone.View.TIKTOK || Phone.view == Phone.View.YOUTUBE) && Net.call == null
                    && x >= v[0] && x < v[0] + v[2] && y >= Math.max(14, v[1]) && y < v[1] + v[3]) {
                TikTok.current().click((x - v[0]) / v[2], (y - v[1]) / v[3]);
                if (Phone.view == Phone.View.YOUTUBE) setFocused(text);
                return true;
            }
            for (Phone.Hit h : Phone.hits()) {
                if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) {
                    setFocused(null);
                    h.action().run();
                    return true;
                }
            }
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        setFocused(null);
        return false;
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        double x = (mouseX - left) / scale, y = (mouseY - top) / scale;
        for (int i = 0; i < Phone.hits().size(); i++) {
            Phone.Hit h = Phone.hits().get(i);
            if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) Phone.selected = i;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && !Phone.scrollList(scrollY > 0 ? -1 : 1)) Phone.scroll(scrollY > 0 ? -1 : 1);
        return true;
    }

    @Override
    public void onClose() { // Esc: zurueck zum kleinen Handy
        Handy.mode = Handy.Mode.SMALL;
        super.onClose();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (built != Phone.view || builtLinked != Net.linked()) rebuildWidgets();
        int pw = Phone.sw(), ph = Phone.sh();
        left = Math.round((width - pw * scale) / 2);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);
        g.fill(-5, -5, pw + 5, ph + 5, 0xFF52525B);
        g.fill(-4, -4, pw + 4, ph + 4, 0xFF09090B);
        g.fill(pw + 5, 28, pw + 15, 47, 0xFF71717A);
        g.fill(pw + 5, 49, pw + 15, 68, 0xFF71717A);
        g.drawString(font, "+", pw + 8, 34, 0xFFFFFFFF, false);
        g.drawString(font, "-", pw + 8, 55, 0xFFFFFFFF, false);
        if (Phone.view == Phone.View.CALC && text != null && getFocused() != text) setFocused(text);
        sync();
        Phone.draw(new Canvas() {
            public void rect(int x, int y, int w, int h, int color) { g.fill(x, y, x + w, y + h, color); }
            public void text(String s, int x, int y, int color) { g.drawString(font, s, x, y, color, false); }
            public void image(Identifier id, int x, int y, int w, int h) {
                g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, w, h, w, h);
            }
        });
        g.pose().popMatrix();
        super.render(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
