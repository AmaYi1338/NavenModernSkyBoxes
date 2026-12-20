package com.heypixel.heypixelmod.obsoverlay.modules.impl.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Lightweight OptiFine sky.properties reader and six-face skybox renderer. */
public final class SkyBoxRenderer {
   private static final Logger LOGGER = LogManager.getLogger("Naven/SkyBoxes");
   private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();
   private static ResourceManager cachedManager;
   private static long lastWarning;
   private static final java.util.Set<String> WARNED_MISSING = new java.util.HashSet<>();

   private SkyBoxRenderer() { }

   public static void render(PoseStack poseStack, float partialTick, SkyBoxes module) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level == null || minecraft.player == null) return;
      String dimension = minecraft.level.dimension().location().getPath();
      if (dimension.equals("the_nether")) return;
      ResourceManager manager = minecraft.getResourceManager();
      if (manager != cachedManager) {
         clearCache();
         cachedManager = manager;
      }

      String worldFolder = dimension.equals("the_end") ? "world1" : "world0";
      String directory = "optifine/sky/" + worldFolder;
      List<ResourceLocation> configs = new ArrayList<>();
      manager.listResources(directory, id -> id.getPath().endsWith(".properties") && id.getNamespace().equals("minecraft"))
         .keySet().stream().sorted(Comparator.comparingInt(SkyBoxRenderer::layerNumber)
            .thenComparing(ResourceLocation::getPath)).forEach(configs::add);
      if (configs.isEmpty()) return;

      float worldTime = (minecraft.level.getDayTime() + partialTick) % 24000L;
      if (worldTime < 0.0F) worldTime += 24000.0F;
      float scale = module.skyScale.getCurrentValue();
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableBlend();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionTexShader);
      try {
         for (ResourceLocation config : configs) {
            Layer layer = readLayer(manager, config);
            if (layer == null) continue;
            float alpha = layer.alphaAt(worldTime);
            if (alpha <= 0.001F) continue;
            ResourceLocation texture = loadTexture(manager, layer.source);
            if (texture == null) continue;
            setBlend(layer.blend);
            if ("replace".equals(layer.blend)) alpha = 1.0F;
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
            RenderSystem.setShaderTexture(0, texture);

            PoseStack local = new PoseStack();
            local.last().pose().set(poseStack.last().pose());
            if (module.rotate.getCurrentValue() && layer.rotate) {
               float angle = (minecraft.level.getGameTime() + partialTick) * ((float)(Math.PI * 2.0) / 24000.0F)
                  * layer.speed * module.rotationSpeed.getCurrentValue();
               Vector3f axis = new Vector3f(layer.axisX, layer.axisY, layer.axisZ);
               if (axis.lengthSquared() < 0.0001F) axis.set(0.0F, 1.0F, 0.0F);
               axis.normalize();
               local.mulPose(new org.joml.Quaternionf().rotationAxis(angle, axis.x, axis.y, axis.z));
            }
            drawSmoothSkySphere(local.last().pose(), scale);
         }
      } catch (Throwable error) {
         if (System.currentTimeMillis() - lastWarning > 5000L) {
            LOGGER.warn("Could not render OptiFine skybox layer", error);
            lastWarning = System.currentTimeMillis();
         }
      } finally {
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
         RenderSystem.defaultBlendFunc();
         RenderSystem.enableCull();
         RenderSystem.depthMask(true);
         RenderSystem.enableDepthTest();
      }
   }

   public static void clearCache() {
      Minecraft minecraft = Minecraft.getInstance();
      for (ResourceLocation texture : TEXTURES.values()) {
         minecraft.getTextureManager().release(texture);
      }
      TEXTURES.clear();
      WARNED_MISSING.clear();
   }

   private static Layer readLayer(ResourceManager manager, ResourceLocation config) {
      try {
         Resource resource = manager.getResource(config).orElse(null);
         if (resource == null) return null;
         Properties properties = new Properties();
         try (InputStream input = resource.open()) { properties.load(input); }
         String base = config.getPath().substring(0, config.getPath().lastIndexOf('/') + 1);
         String defaultName = config.getPath().substring(config.getPath().lastIndexOf('/') + 1,
            config.getPath().lastIndexOf('.')) + ".png";
         String source = properties.getProperty("source", "./" + defaultName).trim();
         ResourceLocation sourceLocation;
         if (source.startsWith("~/")) {
            sourceLocation = new ResourceLocation("minecraft", "optifine/" + source.substring(2));
         } else if (source.startsWith("./")) {
            sourceLocation = new ResourceLocation("minecraft", base + source.substring(2));
         } else if (source.contains(":")) {
            sourceLocation = ResourceLocation.tryParse(source);
            if (sourceLocation == null) return null;
         } else {
            sourceLocation = new ResourceLocation("minecraft", source.startsWith("/") ? source.substring(1) : source);
         }
         Layer layer = new Layer();
         layer.source = sourceLocation;
         layer.blend = properties.getProperty("blend", "add").trim().toLowerCase(Locale.ROOT);
         layer.rotate = Boolean.parseBoolean(properties.getProperty("rotate", "true"));
         layer.speed = Float.parseFloat(properties.getProperty("speed", "1.0"));
         String[] axis = properties.getProperty("axis", "0 0 1").trim().split("\\s+");
         if (axis.length >= 3) {
            layer.axisX = Float.parseFloat(axis[0]);
            layer.axisY = Float.parseFloat(axis[1]);
            layer.axisZ = Float.parseFloat(axis[2]);
         }
         String startFadeIn = properties.getProperty("startFadeIn");
         String endFadeIn = properties.getProperty("endFadeIn");
         String endFadeOut = properties.getProperty("endFadeOut");
         layer.hasFade = startFadeIn != null || endFadeIn != null || endFadeOut != null;
         layer.startFadeIn = parseTime(startFadeIn, 0.0F);
         layer.endFadeIn = parseTime(endFadeIn, layer.startFadeIn);
         layer.startFadeOut = parseTime(properties.getProperty("startFadeOut"), layer.endFadeIn);
         layer.endFadeOut = parseTime(endFadeOut, 0.0F);
         return layer;
      } catch (Exception exception) {
         LOGGER.debug("Skipping invalid skybox config {}", config, exception);
         return null;
      }
   }

   private static int layerNumber(ResourceLocation location) {
      String file = location.getPath().substring(location.getPath().lastIndexOf('/') + 1);
      java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("sky(\\d+)\\.properties").matcher(file);
      return matcher.matches() ? Integer.parseInt(matcher.group(1)) : Integer.MAX_VALUE;
   }

   private static float parseTime(String value, float fallback) {
      if (value == null || value.isBlank()) return fallback;
      String[] parts = value.trim().split(":");
      if (parts.length != 2) return fallback;
      int hour = Integer.parseInt(parts[0]);
      int minute = Integer.parseInt(parts[1]);
      // OptiFine clock time is offset from Minecraft's world-time counter:
      // 06:00 maps to tick 0, 12:00 to 6000, and 00:00 to 18000.
      return (((hour - 6 + 24) % 24) * 1000.0F + minute * (1000.0F / 60.0F)) % 24000.0F;
   }

   private static ResourceLocation loadTexture(ResourceManager manager, ResourceLocation source) {
      String key = source.toString();
      ResourceLocation cached = TEXTURES.get(key);
      if (cached != null) return cached;
      try {
         Resource resource = manager.getResource(source).orElse(null);
         if (resource == null) {
            if (WARNED_MISSING.add(source.toString())) LOGGER.warn("SkyBoxes: missing texture {} (the layer will be skipped)", source);
            return null;
         }
         NativeImage image;
         try (InputStream input = resource.open()) { image = NativeImage.read(input); }
         if (image.getWidth() % 3 != 0 || image.getHeight() % 2 != 0 || image.getWidth() / 3 != image.getHeight() / 2) {
            LOGGER.warn("Skybox texture {} must use a 3x2 six-face layout (found {}x{})", source, image.getWidth(), image.getHeight());
            image.close();
            return null;
         }
         DynamicTexture dynamicTexture = new DynamicTexture(image);
         ResourceLocation textureId = new ResourceLocation("naven", "skyboxes/" + Integer.toHexString(key.hashCode()));
         Minecraft.getInstance().getTextureManager().register(textureId, dynamicTexture);
         TEXTURES.put(key, textureId);
         return textureId;
      } catch (Exception exception) {
         LOGGER.debug("Missing or unreadable skybox texture {}", source, exception);
         return null;
      }
   }

   private static void setBlend(String blend) {
      switch (blend) {
         case "add" -> RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
            com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
         case "screen" -> RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
            com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
         case "burn" -> RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR,
            com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
         default -> RenderSystem.defaultBlendFunc();
      }
   }

   /**
    * Draws the six OptiFine cube-map faces as a subdivided cube-sphere.
    * Each grid vertex is projected onto a sphere, removing the flat, box-like
    * silhouette while preserving the original 3x2 atlas layout and face UVs.
    */
   private static void drawSmoothSkySphere(Matrix4f matrix, float size) {
      final int segments = 32;
      final float tileU = 1.0F / 3.0F;
      final float tileV = 1.0F / 2.0F;
      BufferBuilder buffer = Tesselator.getInstance().getBuilder();
      buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);

      // West, north, east, south, up, down. The local coordinates and UV
      // orientation match the original six-face renderer.
      for (int face = 0; face < 6; face++) {
         // OptiFine 3x2 atlas: top row = down, up, south;
         // bottom row = west, north, east.
         int column = switch (face) {
            case 0, 5 -> 0; // west, down
            case 1, 4 -> 1; // north, up
            default -> 2;   // east, south
         };
         int row = face < 3 ? 1 : 0;
         float u0 = column * tileU;
         float v0 = row * tileV;

         for (int y = 0; y < segments; y++) {
            float t0 = -1.0F + 2.0F * y / segments;
            float t1 = -1.0F + 2.0F * (y + 1) / segments;
            for (int x = 0; x < segments; x++) {
               float s0 = -1.0F + 2.0F * x / segments;
               float s1 = -1.0F + 2.0F * (x + 1) / segments;

               emitSphereVertex(buffer, matrix, size, face, s0, t0, u0, v0, tileU, tileV);
               emitSphereVertex(buffer, matrix, size, face, s1, t0, u0, v0, tileU, tileV);
               emitSphereVertex(buffer, matrix, size, face, s1, t1, u0, v0, tileU, tileV);
               emitSphereVertex(buffer, matrix, size, face, s0, t1, u0, v0, tileU, tileV);
            }
         }
      }
      BufferUploader.drawWithShader(buffer.end());
   }

   private static void emitSphereVertex(BufferBuilder buffer, Matrix4f matrix, float size,
      int face, float s, float t, float tileU, float tileV, float du, float dv) {
      float x;
      float y;
      float z;
      float localU = (s + 1.0F) * 0.5F;
      float localV;
      switch (face) {
         case 0 -> { x = -1.0F; y = t; z = s; localV = (1.0F - t) * 0.5F; }
         case 1 -> { x = s; y = t; z = -1.0F; localV = (1.0F - t) * 0.5F; }
         case 2 -> { x = 1.0F; y = t; z = -s; localV = (1.0F - t) * 0.5F; }
         case 3 -> { x = s; y = t; z = 1.0F; localV = (1.0F - t) * 0.5F; }
         case 4 -> { x = s; y = 1.0F; z = t; localV = (1.0F - t) * 0.5F; }
         default -> { x = s; y = -1.0F; z = t; localV = (1.0F + t) * 0.5F; }
      }

      float inverseLength = (float) Mth.fastInvSqrt(x * x + y * y + z * z);
      float px = x * inverseLength * size;
      float py = y * inverseLength * size;
      float pz = z * inverseLength * size;
      // The OptiFine net is viewed from inside the cube.
      // West, east and south need a horizontal mirror; no face needs
      // a vertical mirror. Keeping V unchanged preserves the image upright.
      float atlasU = (face == 0 || face == 2 || face == 3)
         ? 1.0F - localU
         : localU;
      float atlasV = localV;

      float u = tileU + atlasU * du;
      float v = tileV + atlasV * dv;
      buffer.vertex(matrix, px, py, pz).uv(u, v).endVertex();
   }

   private static final class Layer {
      ResourceLocation source;
      String blend = "add";
      boolean rotate;
      float axisX, axisY = 1.0F, axisZ;
      float startFadeIn, endFadeIn, startFadeOut, endFadeOut;
      float speed = 1.0F;
      boolean hasFade;

      float alphaAt(float time) {
         if (!hasFade) return 1.0F;
         // A sky layer is active from startFadeIn through endFadeOut; both
         // intervals may cross midnight (the 24000 -> 0 boundary).
         if (!isBetween(time, startFadeIn, endFadeOut)) return 0.0F;
         float fadeIn = 1.0F;
         if (startFadeIn != endFadeIn && isBetween(time, startFadeIn, endFadeIn)) {
            fadeIn = intervalProgress(time, startFadeIn, endFadeIn);
         }
         float fadeOut = 1.0F;
         if (startFadeOut != endFadeOut && isBetween(time, startFadeOut, endFadeOut)) {
            fadeOut = 1.0F - intervalProgress(time, startFadeOut, endFadeOut);
         }
         return Mth.clamp(Math.min(fadeIn, fadeOut), 0.0F, 1.0F);
      }
      private static float intervalProgress(float t, float start, float end) {
         float length = (end - start + 24000.0F) % 24000.0F;
         if (length < 0.001F) return 1.0F;
         float elapsed = (t - start + 24000.0F) % 24000.0F;
         return Mth.clamp(elapsed / length, 0.0F, 1.0F);
      }
      private static boolean isBetween(float t, float start, float end) {
         if (start <= end) return t >= start && t <= end;
         return t >= start || t <= end;
      }
   }
}
