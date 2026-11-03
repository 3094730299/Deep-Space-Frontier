package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.ImpactDrillModule;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The radio's shell as a triangle mesh. It comes from a modelled prop rather than from boxes, so it
 * cannot live in a block model at all - it is read from the mod's own OBJ once and drawn by hand.
 *
 * <p>Only positions, uvs and triangles are read; a face normal is worked out while drawing, which
 * gives the flat shading a low-poly prop wants.
 */
public final class RadioTerminalMesh {

    public static final ResourceLocation FILE =
            ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "models/mesh/radio_terminal.obj");

    private static float[] positions;
    private static float[] uvs;
    private static int[] triangles;
    private static int[] triangleUvs;
    private static boolean loaded;

    private RadioTerminalMesh() {
    }

    public static boolean ready() {
        load();
        return triangles != null && triangles.length > 0;
    }

    public static float[] positions() {
        return positions;
    }

    public static float[] uvs() {
        return uvs;
    }

    public static int[] triangles() {
        return triangles;
    }

    public static int[] triangleUvs() {
        return triangleUvs;
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(FILE);
            if (resource.isEmpty()) {
                return;
            }
            List<float[]> positionList = new ArrayList<>();
            List<float[]> uvList = new ArrayList<>();
            List<int[]> cornerList = new ArrayList<>();
            List<int[]> cornerUvList = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("v ")) {
                        String[] parts = trimmed.substring(2).trim().split("\\s+");
                        positionList.add(new float[]{Float.parseFloat(parts[0]), Float.parseFloat(parts[1]),
                                Float.parseFloat(parts[2])});
                    } else if (trimmed.startsWith("vt ")) {
                        String[] parts = trimmed.substring(3).trim().split("\\s+");
                        // obj v runs bottom up, minecraft's runs top down: flip it here
                        uvList.add(new float[]{Float.parseFloat(parts[0]), 1.0f - Float.parseFloat(parts[1])});
                    } else if (trimmed.startsWith("f ")) {
                        String[] parts = trimmed.substring(2).trim().split("\\s+");
                        int[] corners = new int[parts.length];
                        int[] cornerUvs = new int[parts.length];
                        for (int i = 0; i < parts.length; i++) {
                            String[] bits = parts[i].split("/");
                            corners[i] = Integer.parseInt(bits[0]) - 1;
                            cornerUvs[i] = bits.length > 1 && !bits[1].isEmpty()
                                    ? Integer.parseInt(bits[1]) - 1 : corners[i];
                        }
                        // a fan turns any polygon into triangles, and this file is all triangles already
                        for (int i = 1; i + 1 < corners.length; i++) {
                            cornerList.add(new int[]{corners[0], corners[i], corners[i + 1]});
                            cornerUvList.add(new int[]{cornerUvs[0], cornerUvs[i], cornerUvs[i + 1]});
                        }
                    }
                }
            }
            positions = new float[positionList.size() * 3];
            for (int i = 0; i < positionList.size(); i++) {
                float[] p = positionList.get(i);
                positions[i * 3] = p[0];
                positions[i * 3 + 1] = p[1];
                positions[i * 3 + 2] = p[2];
            }
            uvs = new float[uvList.size() * 2];
            for (int i = 0; i < uvList.size(); i++) {
                float[] t = uvList.get(i);
                uvs[i * 2] = t[0];
                uvs[i * 2 + 1] = t[1];
            }
            triangles = new int[cornerList.size() * 3];
            triangleUvs = new int[cornerUvList.size() * 3];
            for (int i = 0; i < cornerList.size(); i++) {
                System.arraycopy(cornerList.get(i), 0, triangles, i * 3, 3);
                System.arraycopy(cornerUvList.get(i), 0, triangleUvs, i * 3, 3);
            }
            ImpactDrillModule.LOGGER2.info("[radio] terminal mesh loaded: {} vertices, {} triangles",
                    positionList.size(), cornerList.size());
        } catch (Throwable broken) {
            ImpactDrillModule.LOGGER2.warn("[radio] could not read the terminal mesh", broken);
        }
    }
}
