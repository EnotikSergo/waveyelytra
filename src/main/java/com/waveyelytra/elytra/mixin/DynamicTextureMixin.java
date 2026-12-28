package com.waveyelytra.elytra.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.client.renderer.texture.DynamicTexture;

@Mixin(DynamicTexture.class)
public abstract class DynamicTextureMixin {
	@ModifyArg(method = "createTexture(Ljava/util/function/Supplier;)V", at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/api/device/GpuDevice;createTexture(Ljava/util/function/Supplier;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;"),
			index = 1)
	private int waveyelytra$readableFromSupplier(int usage) {
		return usage | GpuTexture.USAGE_COPY_SRC;
	}

	@ModifyArg(method = "createTexture(Ljava/lang/String;)V", at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/api/device/GpuDevice;createTexture(Ljava/lang/String;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;"),
			index = 1)
	private int waveyelytra$readableFromLabel(int usage) {
		return usage | GpuTexture.USAGE_COPY_SRC;
	}
}
