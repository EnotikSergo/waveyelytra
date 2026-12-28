package com.waveyelytra.elytra.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.client.renderer.texture.TextureResources;

@Mixin(TextureResources.class)
public abstract class DynamicTextureMixin {
	@ModifyArg(method = "from2dImage(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/platform/NativeImage;Lcom/mojang/renderpearl/api/textures/GpuSampler;)Lnet/minecraft/client/renderer/texture/TextureResources;", at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/api/device/GpuDevice;createTexture(Ljava/util/function/Supplier;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;"),
			index = 1)
	private static int waveyelytra$readable(int usage) {
		return usage | GpuTexture.USAGE_COPY_SRC;
	}
}
