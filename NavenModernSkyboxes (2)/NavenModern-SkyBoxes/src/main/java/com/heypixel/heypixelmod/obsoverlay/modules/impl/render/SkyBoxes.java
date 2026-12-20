package com.heypixel.heypixelmod.obsoverlay.modules.impl.render;

import com.heypixel.heypixelmod.obsoverlay.modules.Category;
import com.heypixel.heypixelmod.obsoverlay.modules.Module;
import com.heypixel.heypixelmod.obsoverlay.modules.ModuleInfo;
import com.heypixel.heypixelmod.obsoverlay.values.ValueBuilder;
import com.heypixel.heypixelmod.obsoverlay.values.impl.BooleanValue;
import com.heypixel.heypixelmod.obsoverlay.values.impl.FloatValue;

@ModuleInfo(
   name = "SkyBoxes",
   description = "Render OptiFine-style skyboxes from the active resource pack",
   category = Category.RENDER
)
public class SkyBoxes extends Module {
   public final BooleanValue rotate = ValueBuilder.create(this, "Rotate")
      .setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue rotationSpeed = ValueBuilder.create(this, "Rotation Speed")
      .setDefaultFloatValue(1.0F).setMinFloatValue(0.0F).setMaxFloatValue(10.0F)
      .setFloatStep(0.1F).build().getFloatValue();
   public final FloatValue skyScale = ValueBuilder.create(this, "Sky Scale")
      .setDefaultFloatValue(100.0F).setMinFloatValue(20.0F).setMaxFloatValue(300.0F)
      .setFloatStep(5.0F).build().getFloatValue();

   @Override
   public void onDisable() {
      SkyBoxRenderer.clearCache();
   }
}
