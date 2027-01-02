package com.chatmiao.lottery.mixin;

import com.chatmiao.lottery.client.ui.UiRuntime;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Resets Lottery's AtomLib GuiTextureLayer cursor at the start of each rendered frame (Fabric 26.3). */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "render()V", at = @At("HEAD"))
    private void lottery$beginRenderFrame(CallbackInfo info) {
        UiRuntime.beginRenderFrame();
    }
}
