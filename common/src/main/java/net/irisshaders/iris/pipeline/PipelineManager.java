package net.irisshaders.iris.pipeline;

import net.irisshaders.iris.Iris;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

public class PipelineManager {
	private final Function<NamespacedId, WorldRenderingPipeline> pipelineFactory;
	private final Map<Integer, Map<NamespacedId, WorldRenderingPipeline>> views = new HashMap<>();
	private final Map<Integer, WorldRenderingPipeline> last = new HashMap<>();
	private final Map<Integer, CapturedRenderingState> states = new HashMap<>();
	private int slot;
	private NamespacedId primaryDimension;

	public static void prepareGuest() {
		prepareGuestStep(true);
	}

	public static boolean prepareGuestStep(boolean build) {
		PipelineManager pm = Iris.getPipelineManager();
		var pack = Iris.getCurrentPack();
		if (pm.slot == 0 || pm.primaryDimension == null || pack.isEmpty()) return false;
		if (!build) {
			pack.get().getProgramSet(pm.primaryDimension);
			return true;
		}
		var target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		if (target == null || target.getDepthTexture() == null) return false;
		long start = System.nanoTime();
		pm.preparePipeline(pm.primaryDimension);
		if (Boolean.getBoolean("couchcraft.traceJoins")) Iris.logger.info("Prepared view {} in {} ms", pm.slot, (System.nanoTime() - start) / 1_000_000);
		return true;
	}

	// Minecraft changes the active player on the render thread, including nested scopes.
	public static void selectView(int slot) {
		PipelineManager pm = Iris.getPipelineManager();
		if (slot == pm.slot) return;
		pm.states.put(pm.slot, CapturedRenderingState.INSTANCE);
		pm.last.put(pm.slot, pm.pipeline);
		pm.slot = slot;
		CapturedRenderingState.INSTANCE = pm.states.computeIfAbsent(slot, k -> new CapturedRenderingState());
		// Constructing a second vanilla pipeline would reset Sodium’s shared vertex format.
		pm.pipeline = pm.last.getOrDefault(slot, pm.idle);
	}

	public static void releaseView(int slot) {
		PipelineManager pm = Iris.getPipelineManager();
		if (slot == 0) return;
		if (pm.slot == slot) selectView(0);
		pm.last.remove(slot);
		pm.states.remove(slot);
		var removed = pm.views.remove(slot);
		if (removed != null) removed.values().forEach(value -> {
			Iris.getRenderBackend().resetBindings();
			value.destroy();
		});
	}
	private final WorldRenderingPipeline idle = new VanillaRenderingPipeline();
	private WorldRenderingPipeline pipeline = idle;
	private int versionCounterForSodiumShaderReload = 0;

	public PipelineManager(Function<NamespacedId, WorldRenderingPipeline> pipelineFactory) {
		this.pipelineFactory = pipelineFactory;
	}

	public WorldRenderingPipeline preparePipeline(NamespacedId currentDimension) {
		if (slot == 0) primaryDimension = currentDimension;
		var pipelinesPerDimension = views.computeIfAbsent(slot, ignored -> new HashMap<>());
		WorldRenderingPipeline cached = pipelinesPerDimension.get(currentDimension);
		if (cached == null) {
			SystemTimeUniforms.COUNTER.reset();
			SystemTimeUniforms.TIMER.reset();

			Iris.logger.info("Creating pipeline for dimension {}", currentDimension);
			pipeline = pipelineFactory.apply(currentDimension);
			pipelinesPerDimension.put(currentDimension, pipeline);
			Iris.logger.info("[Lab] view={} dimension={} pipeline={} state={}", slot, currentDimension,
				System.identityHashCode(pipeline), System.identityHashCode(CapturedRenderingState.INSTANCE));

			if (WorldRenderingSettings.INSTANCE.isReloadRequired()) {
				if (Minecraft.getInstance().levelExtractor != null) {
					Minecraft.getInstance().levelExtractor.allChanged();
				}

				WorldRenderingSettings.INSTANCE.clearReloadRequired();
			}
		} else {
			pipeline = cached;
		}

		DHCompat.checkFrame();
		return pipeline;
	}

	@Nullable
	public WorldRenderingPipeline getPipelineNullable() {
		return pipeline;
	}

	public Optional<WorldRenderingPipeline> getPipeline() {
		return Optional.ofNullable(pipeline);
	}

	/**
	 * In IrisChunkProgramOverrides#getProgramOverride,
	 * it uses version counter to check whether to reload sodium shaders.
	 * This fixes a compat issue with Immersive Portals(#1188).
	 * Immersive Portals may load multiple client dimensions at the same time,
	 * and every dimension corresponds to a IrisChunkProgramOverrides object.
	 * Multiple dimensions (mod dimensions that fallback to overworld shaders) may use the same pipeline.
	 * This ensures that the sodium shader for each dimension will get properly reloaded.
	 */
	public int getVersionCounterForSodiumShaderReload() {
		return versionCounterForSodiumShaderReload;
	}

	/**
	 * Destroys all the current pipelines.
	 *
	 * <p>This method is <b>EXTREMELY DANGEROUS!</b> It is a huge potential source of hard-to-trace inconsistencies
	 * in program state. You must make sure that you <i>immediately</i> re-prepare the pipeline after destroying
	 * it to prevent the program from falling into an inconsistent state.</p>
	 *
	 * <p>In particular, </p>
	 *
	 * @see <a href="https://github.com/IrisShaders/Iris/issues/1330">this GitHub issue</a>
	 */
	public void destroyPipeline() {
		views.values().forEach(view -> view.forEach((dimensionId, pipeline) -> {
			Iris.logger.info("Destroying pipeline {}", dimensionId);
			Iris.getRenderBackend().resetBindings();
			pipeline.destroy();
		}));

		views.clear();
		primaryDimension = null;
		last.clear();
		pipeline = null;
		versionCounterForSodiumShaderReload++;
	}

}
