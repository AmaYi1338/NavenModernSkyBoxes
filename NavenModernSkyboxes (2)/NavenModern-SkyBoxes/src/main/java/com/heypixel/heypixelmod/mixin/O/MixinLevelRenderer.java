package com.heypixel.heypixelmod.mixin.O;

import com.heypixel.heypixelmod.obsoverlay.Naven;
import com.heypixel.heypixelmod.obsoverlay.modules.impl.render.SkyBoxRenderer;
import com.heypixel.heypixelmod.obsoverlay.modules.impl.render.SkyBoxes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class MixinLevelRenderer {
   @Inject(method = "onResourceManagerReload", at = @At("TAIL"))
   private void naven$clearSkyboxCache(ResourceManager resourceManager, CallbackInfo ci) {
      SkyBoxRenderer.clearCache();
   }

   @Inject(method = "renderSky", at = @At("TAIL"))
   private void naven$renderOptiFineSky(PoseStack poseStack, Matrix4f projectionMatrix, float partialTick,
      Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci) {
      if (Naven.getInstance() == null || Naven.getInstance().getModuleManager() == null) return;
      SkyBoxes module = (SkyBoxes) Naven.getInstance().getModuleManager().getModule(SkyBoxes.class);
      if (module.isEnabled()) SkyBoxRenderer.render(poseStack, partialTick, module);
   }
}
