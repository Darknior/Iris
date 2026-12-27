package net.irisshaders.iris.pipeline;

import net.irisshaders.iris.backend.SharedResources;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMaps;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.irisshaders.iris.Iris;
import com.mojang.blaze3d.systems.RenderSystem;
import net.irisshaders.iris.gl.texture.TextureAccess;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.gl.texture.TextureWrapper;
import net.irisshaders.iris.pbr.texture.PBRTextureHolder;
import net.irisshaders.iris.pbr.texture.PBRTextureManager;
import net.irisshaders.iris.pbr.texture.PBRType;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.shaderpack.texture.CustomTextureData;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import net.irisshaders.iris.targets.backed.NativeImageBackedCustomTexture;
import net.irisshaders.iris.targets.backed.NativeImageBackedNoiseTexture;
import net.irisshaders.iris.targets.backed.NativeImageBackedTexture;
import net.irisshaders.iris.targets.backed.RawTexture;
import net.minecraft.IdentifierException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.apache.commons.io.FilenameUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public class CustomTextureManager {
	private final EnumMap<TextureStage, Object2ObjectMap<String, TextureAccess>> customTextureIdMap = new EnumMap<>(TextureStage.class);
	private final Object2ObjectMap<String, TextureAccess> irisCustomTextures = new Object2ObjectOpenHashMap<>();
	private final TextureAccess noise;

	private static final SharedResources<Integer, NativeImageBackedNoiseTexture> NOISE = new SharedResources<>("noise");
	private static final SharedResources<CustomTextureData.PngData, NativeImageBackedCustomTexture> PNG = new SharedResources<>("png");
	private final Object device = RenderSystem.getDevice();
	private final List<CustomTextureData.PngData> images = new ArrayList<>();
	private Integer noiseSize;
	private static final SharedResources<CustomTextureData.RawData, RawTexture> RAW = new SharedResources<>("raw");
	private final List<CustomTextureData.RawData> rawImages = new ArrayList<>();

	public CustomTextureManager(PackDirectives packDirectives,
		EnumMap<TextureStage, Object2ObjectMap<String, CustomTextureData>> customTextureDataMap,
		Object2ObjectMap<String, CustomTextureData> irisCustomTextureDataMap, CustomTextureData customNoiseTextureData) {
		try {
			customTextureDataMap.forEach((textureStage, customTextureStageDataMap) -> {
				Object2ObjectMap<String, TextureAccess> customTextureIds = new Object2ObjectOpenHashMap<>();
				customTextureStageDataMap.forEach((samplerName, textureData) -> {
					try {
						customTextureIds.put(samplerName, this.createCustomTexture(textureData));
					} catch (IOException | IdentifierException e) {
						Iris.logger.error(
							"Unable to parse the image data for the custom texture on stage " + textureStage + ", sampler " + samplerName,
							e);
					}
				});

				this.customTextureIdMap.put(textureStage, customTextureIds);
			});

			irisCustomTextureDataMap.forEach((name, texture) -> {
				try {
					this.irisCustomTextures.put(name, this.createCustomTexture(texture));
				} catch (IOException e) {
					Iris.logger.error("Unable to parse the image data for the custom texture on sampler " + name, e);
				}
			});

			if (customNoiseTextureData == null) {
				final int noiseTextureResolution = packDirectives.getNoiseTextureResolution();

				this.noise = NOISE.retain(device, noiseTextureResolution, NativeImageBackedNoiseTexture::new);
				noiseSize = noiseTextureResolution;
			} else {
				try {
					this.noise = this.createCustomTexture(customNoiseTextureData);
				} catch (IOException e) {
					throw new RuntimeException(e);
				}
			}
		} catch (RuntimeException | Error failure) {
			try {
				this.destroy();
			} catch (RuntimeException | Error suppressed) {
				failure.addSuppressed(suppressed);
			}

			throw failure;
		}
	}

	// One immutable descriptor per shader pack, reused by all of its views.
	private static RawTexture uploadRaw(CustomTextureData.RawData data) {
		return switch (data) {
			case CustomTextureData.RawData1D d -> upload(d, TextureType.TEXTURE_1D, d.getSizeX(), 0, 0);
			case CustomTextureData.RawDataRect d -> upload(d, TextureType.TEXTURE_RECTANGLE, d.getSizeX(), d.getSizeY(), 0);
			case CustomTextureData.RawData2D d -> upload(d, TextureType.TEXTURE_2D, d.getSizeX(), d.getSizeY(), 0);
			case CustomTextureData.RawData3D d -> upload(d, TextureType.TEXTURE_3D, d.getSizeX(), d.getSizeY(), d.getSizeZ());
			default -> throw new IllegalArgumentException("Unknown raw texture type");
		};
	}

	private static RawTexture upload(CustomTextureData.RawData data, TextureType type, int x, int y, int z) {
		return new RawTexture(type, x, y, z, data.getInternalFormat(), data.getPixelFormat(),
			data.getPixelType(), data.getContent(), data.getFilteringData());
	}

	private TextureAccess createCustomTexture(CustomTextureData textureData) throws IOException, IdentifierException {
		if (textureData instanceof CustomTextureData.PngData png) {
			var texture = PNG.retain(device, png, NativeImageBackedCustomTexture::new);
			images.add(png);
			return texture;
		} else if (textureData instanceof CustomTextureData.LightmapMarker) {

			return new TextureWrapper(() -> Minecraft.getInstance().gameRenderer.levelLightmap(), TextureType.TEXTURE_2D);
		} else if (textureData instanceof CustomTextureData.RawData raw) {
			var texture = RAW.retain(device, raw, CustomTextureManager::uploadRaw);
			rawImages.add(raw);
			return texture;
		} else if (textureData instanceof CustomTextureData.ResourceData resourceData) {
			String namespace = resourceData.getNamespace();
			String location = resourceData.getLocation();

			String withoutExtension;
			int extensionIndex = FilenameUtils.indexOfExtension(location);
			if (extensionIndex != -1) {
				withoutExtension = location.substring(0, extensionIndex);
			} else {
				withoutExtension = location;
			}
			PBRType pbrType = PBRType.fromFileLocation(withoutExtension);

			TextureManager textureManager = Minecraft.getInstance().getTextureManager();

			if (pbrType != null) {
				location = withoutExtension.substring(0, withoutExtension.length() - pbrType.getSuffix().length())
					+ (extensionIndex == -1 ? "" : location.substring(extensionIndex));
			}

			Identifier textureLocation = Identifier.fromNamespaceAndPath(namespace, location);
			textureManager.getTexture(textureLocation);
			return new TextureWrapper(() -> {
				TextureHandle texture = textureManager.getTexture(textureLocation);

				if (pbrType == null) {
					return texture.textureView();
				}

				PBRTextureHolder pbrHolder = PBRTextureManager.INSTANCE.getOrLoadHolder(texture.textureView().texture());
				TextureHandle pbrTexture = switch (pbrType) {
					case NORMAL -> pbrHolder.normalTexture();
					case SPECULAR -> pbrHolder.specularTexture();
				};

				return pbrTexture.textureView();
			}, TextureType.TEXTURE_2D);
		}
		throw new IllegalArgumentException("Don't know texture type!");
	}

	public EnumMap<TextureStage, Object2ObjectMap<String, TextureAccess>> getCustomTextureIdMap() {
		return customTextureIdMap;
	}

	public Object2ObjectMap<String, TextureAccess> getCustomTextureIdMap(TextureStage stage) {
		return customTextureIdMap.getOrDefault(stage, Object2ObjectMaps.emptyMap());
	}

	public Object2ObjectMap<String, TextureAccess> getIrisCustomTextures() {
		return irisCustomTextures;
	}

	public TextureAccess getNoiseTexture() {
		return noise;
	}

	public void destroy() {
		if (noiseSize != null) {
			NOISE.release(device, noiseSize, (size, value) -> value.close());
			noiseSize = null;
		}
		for (var png : images) PNG.release(device, png, (key, value) -> value.close());
		images.clear();
		for (var raw : rawImages) RAW.release(device, raw, (key, value) -> value.destroy());
		rawImages.clear();
	}
}
