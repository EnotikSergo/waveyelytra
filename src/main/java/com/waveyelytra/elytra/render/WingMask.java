package com.waveyelytra.elytra.render;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntBinaryOperator;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Util;

import com.waveyelytra.elytra.mixin.TextureManagerAccessor;

public final class WingMask {
	public static final int TEX_W = 64;
	public static final int TEX_H = 32;
	public static final int MAX_RES = 8;
	private static final int ALPHA_CUTOFF = 26;
	private static final long RETRY_MS = 1000L;
	private static final Identifier VANILLA = Identifier.withDefaultNamespace("textures/entity/equipment/wings/elytra.png");
	private static final Logger LOGGER = LoggerFactory.getLogger("waveyelytra");

	private static final Map<Identifier, Entry> CACHE = new HashMap<>();
	private static final Set<Identifier> REPORTED = new HashSet<>();
	private static WingMask fallback;

	public final int res;
	public final int width;
	public final int height;
	private final boolean[] opaque;
	final Int2ObjectOpenHashMap<float[][]> templates = new Int2ObjectOpenHashMap<>();

	private static final class Entry {
		WingMask mask;
		AbstractTexture source;
		boolean fromResource;
		boolean pending;
		long retryAt;
	}

	private WingMask(int res) {
		this.res = res;
		this.width = TEX_W * res;
		this.height = TEX_H * res;
		this.opaque = new boolean[width * height];
	}

	public boolean opaque(int u, int v) {
		return u >= 0 && u < width && v >= 0 && v < height && opaque[v * width + u];
	}

	public static WingMask forTexture(Identifier texture) {
		Entry entry = CACHE.computeIfAbsent(texture, k -> new Entry());
		if (entry.fromResource) {
			return entry.mask;
		}
		boolean current = entry.mask != null && entry.source == registered(texture);
		if (!current && !entry.pending && Util.getMillis() >= entry.retryAt) {
			resolve(texture, entry);
		}
		return entry.mask != null ? entry.mask : fallback();
	}

	private static AbstractTexture registered(Identifier texture) {
		return ((TextureManagerAccessor) Minecraft.getInstance().getTextureManager()).waveyelytra$getByPath().get(texture);
	}

	private static void resolve(Identifier texture, Entry entry) {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
		if (resource.isPresent()) {
			entry.fromResource = true;
			entry.mask = orFallback(readResource(texture, resource.get()));
			return;
		}
		AbstractTexture loaded = registered(texture);
		if (loaded == null || loaded instanceof ReloadableTexture) {
			entry.retryAt = Util.getMillis() + RETRY_MS;
			return;
		}
		if (loaded instanceof DynamicTexture dynamic && dynamic.getPixels() != null && !dynamic.getPixels().isClosed()) {
			NativeImage pixels = dynamic.getPixels();
			entry.mask = orFallback(fromPixels(pixels.getWidth(), pixels.getHeight(), (x, y) -> pixels.getPixel(x, y) >>> 24));
			entry.source = loaded;
			return;
		}
		if (!readBack(texture, loaded, entry)) {
			entry.retryAt = Util.getMillis() + RETRY_MS;
			if (REPORTED.add(texture)) {
				LOGGER.warn("Could not read wing texture {} ({}), using the vanilla wing shape", texture,
						loaded.getClass().getName());
			}
		}
	}

	private static boolean readBack(Identifier texture, AbstractTexture loaded, Entry entry) {
		GpuTexture gpu;
		try {
			gpu = loaded.getTexture();
		} catch (IllegalStateException e) {
			return false;
		}
		if (gpu == null || gpu.isClosed() || (gpu.usage() & GpuTexture.USAGE_COPY_SRC) == 0
				|| gpu.getFormat() != GpuFormat.RGBA8_UNORM) {
			return false;
		}
		int w = gpu.getWidth(0);
		int h = gpu.getHeight(0);
		int stride = gpu.getFormat().blockSize();
		GpuDevice device = RenderSystem.getDevice();
		GpuBuffer buffer = device.createBuffer(() -> "WaveyElytra wing mask " + texture,
				GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) w * h * stride);
		entry.pending = true;
		device.createCommandEncoder().copyTextureToBuffer(gpu, buffer, 0L, () -> {
			try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
				ByteBuffer data = view.data();
				entry.mask = orFallback(fromPixels(w, h, (x, y) -> data.get((y * w + x) * stride + 3) & 0xFF));
				entry.source = loaded;
			} catch (Exception e) {
				LOGGER.warn("Could not read back wing texture {}", texture, e);
				entry.retryAt = Util.getMillis() + RETRY_MS;
			} finally {
				entry.pending = false;
				buffer.close();
			}
		}, 0);
		return true;
	}

	private static WingMask orFallback(WingMask mask) {
		return mask != null ? mask : fallback();
	}

	private static WingMask fallback() {
		if (fallback == null) {
			Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(VANILLA);
			fallback = resource.map(r -> readResource(VANILLA, r)).orElse(null);
			if (fallback == null) {
				fallback = new WingMask(1);
				for (int v = 2; v < 22; v++) {
					for (int u = 36; u < 46; u++) {
						fallback.opaque[v * TEX_W + u] = true;
					}
				}
			}
		}
		return fallback;
	}

	private static WingMask readResource(Identifier texture, Resource resource) {
		try (InputStream stream = resource.open(); NativeImage image = NativeImage.read(stream)) {
			return fromPixels(image.getWidth(), image.getHeight(), (x, y) -> image.getPixel(x, y) >>> 24);
		} catch (Exception e) {
			LOGGER.warn("Could not read wing mask from {}", texture, e);
			return null;
		}
	}

	private static WingMask fromPixels(int imageWidth, int imageHeight, IntBinaryOperator alpha) {
		int res = Math.max(1, Math.min(MAX_RES, Math.round(imageWidth / (float) TEX_W)));
		WingMask mask = new WingMask(res);
		float scaleX = imageWidth / (float) mask.width;
		float scaleY = imageHeight / (float) mask.height;
		boolean any = false;
		for (int v = 0; v < 22 * res; v++) {
			for (int u = 22 * res; u < 46 * res; u++) {
				int x = Math.min(imageWidth - 1, (int) ((u + 0.5F) * scaleX));
				int y = Math.min(imageHeight - 1, (int) ((v + 0.5F) * scaleY));
				boolean solid = alpha.applyAsInt(x, y) >= ALPHA_CUTOFF;
				mask.opaque[v * mask.width + u] = solid;
				any |= solid;
			}
		}
		return any ? mask : null;
	}

	public static void clear() {
		CACHE.clear();
		REPORTED.clear();
		fallback = null;
	}
}
