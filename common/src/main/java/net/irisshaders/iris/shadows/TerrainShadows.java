package net.irisshaders.iris.shadows;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.util.IdentityHashMap;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Vector3d;

public final class TerrainShadows {
	private static final IdentityHashMap<WorldRenderingPipeline, TerrainShadows> views = new IdentityHashMap<>();
	private static final double LIMIT = 12 * 12;
	private static int frame, slot, groups, copies, samples;
	private static TerrainShadows active;
	private final ShadowRenderer renderer;
	private final Vector3d position = new Vector3d();
	private final Matrix4f matrix = new Matrix4f();
	private GpuTexture[] textures;
	private int seen = -2, published = -2;
	private boolean wanted;
	private float angle;
	TerrainShadows source;

	private TerrainShadows(ShadowRenderer renderer) { this.renderer = renderer; }

	static void register(WorldRenderingPipeline pipeline, ShadowRenderer renderer) {
		views.put(pipeline, new TerrainShadows(renderer));
	}

	static void remove(WorldRenderingPipeline pipeline) {
		var old = views.remove(pipeline);
		if (old != null && old.textures != null) {
			for (var t : old.textures) if (t != null) t.close();
		}
		active = null;
	}

	public static void beginView() {
		active = null;
		var pm = Iris.getPipelineManager();
		slot = pm == null ? -1 : pm.currentSlot();
		if (slot == 0) {
			if (frame % 120 == 0 && samples > 0) {
				Iris.logger.info("SHARE maps={} views={} reused={} frame={}", groups, samples, copies, frame);
			}
			groups = samples = 0;
			frame++;
		}
	}

	static TerrainShadows select(Vector3d camera, float angle) {
		if (slot < 0 || frame == 0) return null;
		var mc = Minecraft.getInstance();
		if (mc.level == null || mc.level.dimension() != Level.OVERWORLD || mc.getSingleplayerServer() == null) return null;
		var v = views.get(Iris.getPipelineManager().getPipelineNullable());
		if (v == null) return null;
		if (v.seen == frame) return v.source;
		if (v.seen < 0) Iris.logger.info("SHARE eligible={} slot={} pack={}", v.renderer.shareable(), slot, Iris.getCurrentPackName());
		v.seen = frame;
		v.position.set(camera);
		v.angle = angle;
		v.source = null;
		v.wanted = false;
		if (!v.renderer.shareable() || !"ComplementaryUnbound_r5.10.1.zip".equals(Iris.getCurrentPackName())) return null;
		active = v;
		double best = LIMIT;
		for (var other : views.values()) {
			if (other == v || !other.renderer.shareable()) continue;
			double distance = other.position.distanceSquared(camera);
			if (other.seen == frame - 1 && distance < LIMIT) v.wanted = true;
			if (other.published == frame && distance < best && Math.abs(angle - other.angle) < 0.00005f
					&& v.renderer.compatible(other.renderer)) {
				v.source = other;
				best = distance;
			}
		}
		samples++;
		if (v.source == null) groups++;
		else copies++;
		return v.source;
	}

	static TerrainShadows current(ShadowRenderer renderer) {
		return active != null && active.renderer == renderer ? active : null;
	}

	boolean producer() { return wanted && source == null; }

	PoseStack relativeTo(Vector3d camera) {
		var stack = new PoseStack();
		stack.last().pose().set(matrix).translate((float)(camera.x - position.x),
				(float)(camera.y - position.y), (float)(camera.z - position.z));
		return stack;
	}

	void publish(ShadowRenderTargets targets, Matrix4f transform) {
		matrix.set(transform);
		copy(targets, true);
		published = frame;
	}

	// Snapshot before cutouts, callbacks, entities, block entities and translucent terrain.
	void copy(ShadowRenderTargets targets, boolean save) {
		var device = RenderSystem.getDevice();
		var encoder = device.createCommandEncoder();
		if (textures == null) textures = new GpuTexture[targets.getNumColorTextures() + 1];
		for (int i = 0; i < textures.length; i++) {
			if (i > 0 && targets.get(i - 1) == null) continue;
			var t = i == 0 ? targets.getDepthTexture() :
					targets.get(i - 1).getTextureView(targets.isFlipped(i - 1), false).texture();
			int w = t.getWidth(0), h = t.getHeight(0);
			if (textures[i] == null) textures[i] = device.createTexture("Shared terrain",
					GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
					t.getFormat(), w, h, 1, 1);
			encoder.copyTextureToTexture(save ? t : textures[i], save ? textures[i] : t, 0, 0, 0, 0, 0, w, h);
		}
	}
}
