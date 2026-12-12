package de.totemring;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class TotemRing implements ClientModInitializer {
    private static final long DURATION_MS = 1200; // Dauer der Animation
    public static float size = 2.0f; // Durchmesser in Bloecken
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("totemring.txt");
    private static final List<Ring> RINGS = new ArrayList<>();
    public static int color = 0xFF33CC;
    public static int boltColor = 0x66CCFF;
    public static boolean boltEnabled = true;
    public static boolean thunderEnabled = true;
    public static float boltSeconds = 1.2f;
    private static final List<Bolt> BOLTS = new ArrayList<>();

    private record Ring(Vec3 pos, long start) {}
    private record Bolt(Vec3 pos, long start, Vec3[] points) {}

    public static void strike(Vec3 pos) {
        if (boltEnabled) {
            // gezackter Weg von oben (30 Bloecke) bis zum Boden
            Vec3[] points = new Vec3[16];
            for (int i = 0; i < points.length; i++) {
                double h = i / (points.length - 1.0);
                double spread = i == 0 ? 0 : 1.6;
                points[i] = new Vec3((Math.random() - 0.5) * spread, h * 30, (Math.random() - 0.5) * spread);
            }
            BOLTS.add(new Bolt(pos, System.currentTimeMillis(), points));
        }
        Minecraft client = Minecraft.getInstance();
        if (thunderEnabled && client.level != null) {
            client.level.playLocalSound(pos.x, pos.y, pos.z, SoundEvents.LIGHTNING_BOLT_THUNDER,
                    SoundSource.MASTER, 10000f, 0.8f + (float) Math.random() * 0.2f, false);
            client.level.playLocalSound(pos.x, pos.y, pos.z, SoundEvents.LIGHTNING_BOLT_IMPACT,
                    SoundSource.MASTER, 2f, 0.5f + (float) Math.random() * 0.2f, false);
        }
    }

    public static void spawn(Vec3 pos) {
        RINGS.add(new Ring(pos, System.currentTimeMillis()));
    }

    public static void save() {
        try { Files.writeString(CONFIG, color + " " + size + " " + boltColor + " " + boltEnabled + " " + thunderEnabled + " " + boltSeconds); }
        catch (IOException e) { e.printStackTrace(); }
    }

    @Override
    public void onInitializeClient() {
        try {
            if (Files.exists(CONFIG)) {
                String[] parts = Files.readString(CONFIG).trim().split(" ");
                color = Integer.parseInt(parts[0]);
                if (parts.length > 1) size = Float.parseFloat(parts[1]);
                if (parts.length > 4) {
                    boltColor = Integer.parseInt(parts[2]);
                    boltEnabled = Boolean.parseBoolean(parts[3]);
                    thunderEnabled = Boolean.parseBoolean(parts[4]);
                }
                if (parts.length > 5) boltSeconds = Float.parseFloat(parts[5]);
            }
        } catch (IOException | NumberFormatException e) { e.printStackTrace(); }

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("totemring", "main"));
        KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.totemring.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) client.setScreenAndShow(new ColorScreen());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { RINGS.clear(); BOLTS.clear(); });
        LevelRenderEvents.COLLECT_SUBMITS.register(TotemRing::render);
    }

    private static void render(LevelRenderContext ctx) {
        long now = System.currentTimeMillis();
        RINGS.removeIf(r -> now - r.start() >= DURATION_MS);
        BOLTS.removeIf(b -> now - b.start() >= (long) (boltSeconds * 1000));
        if (RINGS.isEmpty() && BOLTS.isEmpty()) return;

        Vec3 cam = ctx.levelState().cameraRenderState.pos;
        PoseStack poseStack = ctx.poseStack();

        for (Bolt bolt : BOLTS) {
            float t = (now - bolt.start()) / (boltSeconds * 1000);
            float flicker = (now / 60) % 3 == 0 ? 0.5f : 1f;
            float alpha = (1 - t) * flicker;
            Vec3 base = bolt.pos().subtract(cam);
            ctx.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
                Matrix4f m = pose.pose();
                for (int i = 0; i < bolt.points().length - 1; i++) {
                    Vec3 a = base.add(bolt.points()[i]);
                    Vec3 b = base.add(bolt.points()[i + 1]);
                    beam(buffer, m, a, b, 0.25f, boltColor, alpha * 0.35f); // Schein
                    beam(buffer, m, a, b, 0.07f, boltColor, alpha);         // Kern
                }
            });
        }

        for (Ring ring : RINGS) {
            float t = (now - ring.start()) / (float) DURATION_MS;
            float radius = size / 2 * (1 - (1 - t) * (1 - t) * (1 - t)); // weiches Auslaufen
            float alpha = t < 0.5f ? 1f : (1 - t) * 2; // ab der Haelfte verblassen
            float x = (float) (ring.pos().x - cam.x);
            float y = (float) (ring.pos().y - cam.y) + 0.03f;
            float z = (float) (ring.pos().z - cam.z);

            // lightning = additiv leuchtend
            ctx.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
                Matrix4f m = pose.pose();
                band(buffer, m, x, y, z, radius - 0.15f, radius - 0.03f, 0, alpha * 0.6f);
                band(buffer, m, x, y, z, radius - 0.03f, radius + 0.03f, alpha, alpha);
                band(buffer, m, x, y, z, radius + 0.03f, radius + 0.15f, alpha * 0.6f, 0);
            });
        }
    }

    // zwei gekreuzte Flaechen, damit der Blitz von allen Seiten sichtbar ist
    private static void beam(VertexConsumer buf, Matrix4f m, Vec3 a, Vec3 b, float w, int rgb, float alpha) {
        for (Vec3 side : new Vec3[] { new Vec3(w, 0, 0), new Vec3(0, 0, w) }) {
            Vec3[] q = { a.subtract(side), a.add(side), b.add(side), b.subtract(side) };
            for (int k = 0; k < 4; k++) point(buf, m, q[k], rgb, alpha);
            for (int k = 3; k >= 0; k--) point(buf, m, q[k], rgb, alpha);
        }
    }

    private static void point(VertexConsumer buf, Matrix4f m, Vec3 p, int rgb, float alpha) {
        buf.addVertex(m, (float) p.x, (float) p.y, (float) p.z)
           .setColor((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, (int) (alpha * 255));
    }

    private static void band(VertexConsumer b, Matrix4f m, float x, float y, float z,
                             float inner, float outer, float innerA, float outerA) {
        inner = Math.max(inner, 0);
        outer = Math.max(outer, 0);
        int segments = 64;
        for (int i = 0; i < segments; i++) {
            double a1 = Math.PI * 2 * i / segments;
            double a2 = Math.PI * 2 * (i + 1) / segments;
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float c2 = (float) Math.cos(a2), s2 = (float) Math.sin(a2);
            float[][] v = {
                    {x + c1 * inner, z + s1 * inner, innerA},
                    {x + c1 * outer, z + s1 * outer, outerA},
                    {x + c2 * outer, z + s2 * outer, outerA},
                    {x + c2 * inner, z + s2 * inner, innerA}};
            // beide Seiten zeichnen, damit man den Ring von oben und unten sieht
            for (int k = 0; k < 4; k++) vertex(b, m, v[k], y);
            for (int k = 3; k >= 0; k--) vertex(b, m, v[k], y);
        }
    }

    private static void vertex(VertexConsumer b, Matrix4f m, float[] v, float y) {
        b.addVertex(m, v[0], y, v[1])
         .setColor((color >> 16) & 255, (color >> 8) & 255, color & 255, (int) (v[2] * 255));
    }
}
