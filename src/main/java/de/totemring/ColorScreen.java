package de.totemring;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

public class ColorScreen extends Screen {
    private static final float MIN_SIZE = 0.5f, MAX_SIZE = 6f;
    private double hue, light;
    private EditBox hex;
    private boolean updating;
    private boolean boltTab;

    public ColorScreen() {
        super(Component.literal("Totem Ring"));
        readColor(current());
    }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        int y = height / 2 - 75;

        addRenderableWidget(Button.builder(
                Component.literal(boltTab ? "Blitz  ➜ zum Ring" : "Ring  ➜ zum Blitz"), b -> {
                    boltTab = !boltTab;
                    readColor(current());
                    rebuildWidgets();
                }).bounds(x, y - 24, 200, 18).build());

        hex = new EditBox(font, x + 130, y, 70, 18, Component.literal("Hex"));
        hex.setMaxLength(7);
        setHex();
        hex.setResponder(text -> {
            String t = text.replace("#", "");
            if (!updating && t.matches("[0-9a-fA-F]{6}")) {
                setCurrent(Integer.parseInt(t, 16));
                readColor(current());
            }
        });
        addRenderableWidget(hex);

        // Regenbogen-Leiste
        addRenderableWidget(new Bar(x, y + 28, p -> hueColor(p), () -> hue,
                p -> { hue = p; applyColor(); }));
        // Schwarz -> Farbe -> Weiss
        addRenderableWidget(new Bar(x, y + 52, p -> shade(hue, p), () -> light,
                p -> { light = p; applyColor(); }));
        if (boltTab) {
            addToggle(x, y + 76, "Blitz", () -> TotemRing.boltEnabled,
                    () -> TotemRing.boltEnabled = !TotemRing.boltEnabled);
            addToggle(x, y + 100, "Donner-Sound", () -> TotemRing.thunderEnabled,
                    () -> TotemRing.thunderEnabled = !TotemRing.thunderEnabled);
            // Dauer: 0,3 bis 5 Sekunden
            addRenderableWidget(new Bar(x, y + 138, p -> mix(0x333344, TotemRing.boltColor, p),
                    () -> (TotemRing.boltSeconds - 0.3) / 4.7,
                    p -> TotemRing.boltSeconds = Math.round((0.3 + p * 4.7) * 10) / 10f));
        } else addRenderableWidget(new Bar(x, y + 100, p -> mix(0x333344, TotemRing.color, p),
                () -> (TotemRing.size - MIN_SIZE) / (MAX_SIZE - MIN_SIZE),
                p -> TotemRing.size = Math.round((MIN_SIZE + p * (MAX_SIZE - MIN_SIZE)) * 10) / 10f));

        addRenderableWidget(Button.builder(Component.literal("✔ Fertig"), b -> onClose())
                .bounds(x + 50, y + 162, 100, 20).build());
    }

    private void addToggle(int x, int y, String name, BooleanSupplier on, Runnable flip) {
        addRenderableWidget(Button.builder(label(name, on.getAsBoolean()), b -> {
            flip.run();
            b.setMessage(label(name, on.getAsBoolean()));
        }).bounds(x, y, 200, 20).build());
    }

    private static Component label(String name, boolean on) {
        return Component.literal(name + ": " + (on ? "§aAN" : "§cAUS"));
    }

    private int current() {
        return boltTab ? TotemRing.boltColor : TotemRing.color;
    }

    private void setCurrent(int c) {
        if (boltTab) TotemRing.boltColor = c;
        else TotemRing.color = c;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int x = width / 2 - 100;
        int y = height / 2 - 75;

        // Panel mit farbiger Oberkante
        g.fill(x - 12, y - 46, x + 212, y + 190, 0xD02A1830);
        g.fill(x - 12, y - 46, x + 212, y - 44, 0xFF000000 | current());
        g.centeredText(font, title, width / 2, y - 38, 0xFFFFFFFF);

        g.text(font, "Farbe", x, y + 5, 0xFFFFFFFF);
        g.fill(x + 105, y - 1, x + 125, y + 19, 0xFFFFFFFF);
        g.fill(x + 106, y, x + 124, y + 18, 0xFF000000 | current());
        if (!boltTab) g.text(font, String.format(Locale.GERMANY, "Durchmesser: %.1f Blöcke", TotemRing.size),
                x, y + 84, 0xFFFFFFFF);

        if (boltTab) g.text(font, String.format(Locale.GERMANY, "Blitz-Dauer: %.1f Sekunden", TotemRing.boltSeconds),
                x, y + 124, 0xFFFFFFFF);

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        TotemRing.save();
        super.onClose();
    }

    private void applyColor() {
        setCurrent(shade(hue, light));
        setHex();
    }

    private void setHex() {
        updating = true;
        hex.setValue(String.format("#%06X", current()));
        updating = false;
    }

    private void readColor(int c) {
        double r = ((c >> 16) & 255) / 255.0, g = ((c >> 8) & 255) / 255.0, b = (c & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        double d = max - min;
        if (d > 0) {
            double h = max == r ? (g - b) / d : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
            hue = ((h / 6) + 1) % 1;
        }
        light = (max + min) / 2;
    }

    private static int hueColor(double h) {
        int r = channel(h * 6, 5), g = channel(h * 6, 3), b = channel(h * 6, 1);
        return (r << 16) | (g << 8) | b;
    }

    private static int channel(double h, int n) {
        double k = (n + h) % 6;
        return (int) Math.round(255 * (1 - Math.max(0, Math.min(1, Math.min(k, 4 - k)))));
    }

    private static int shade(double h, double l) {
        return l < 0.5 ? mix(0x000000, hueColor(h), l * 2) : mix(hueColor(h), 0xFFFFFF, l * 2 - 1);
    }

    private static int mix(int a, int b, double t) {
        int result = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int x = (a >> shift) & 255, y = (b >> shift) & 255;
            result |= (int) Math.round(x + (y - x) * t) << shift;
        }
        return result;
    }

    // Eigene Leiste mit Farbverlauf und weissem Griff
    private static class Bar extends AbstractWidget {
        private final DoubleFunction<Integer> colors;
        private final DoubleSupplier get;
        private final DoubleConsumer set;

        Bar(int x, int y, DoubleFunction<Integer> colors, DoubleSupplier get, DoubleConsumer set) {
            super(x, y, 200, 14, Component.empty());
            this.colors = colors;
            this.get = get;
            this.set = set;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY();
            g.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xFF8A7A90);
            for (int i = 0; i < width; i++) {
                g.fill(x + i, y, x + i + 1, y + height, 0xFF000000 | colors.apply(i / (width - 1.0)));
            }
            int knob = x + (int) Math.round(get.getAsDouble() * (width - 1));
            g.fill(knob - 3, y - 4, knob + 3, y + height + 4, 0xFF222222);
            g.fill(knob - 2, y - 3, knob + 2, y + height + 3, 0xFFFFFFFF);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            update(event.x());
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dx, double dy) {
            update(event.x());
        }

        private void update(double mouseX) {
            set.accept(Math.max(0, Math.min(1, (mouseX - getX()) / (width - 1.0))));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }
}
