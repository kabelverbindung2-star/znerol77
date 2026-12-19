package de.znerol.survivalhelfer.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Welche Blöcke bei X-Ray sichtbar bleiben: alle Erze, antiker Schrott und Spawner. */
public final class Xray {
	private static final Map<Block, Boolean> CACHE = new ConcurrentHashMap<>();

	private Xray() {
	}

	/** Erze bleiben, Lava auch (damit du nicht hineinläufst). Alles andere wird ausgeblendet. */
	public static boolean bleibtImChunk(BlockState state) {
		return sichtbar(state) || state.getFluidState().is(FluidTags.LAVA);
	}

	public static boolean sichtbar(BlockState state) {
		return CACHE.computeIfAbsent(state.getBlock(), block -> {
			String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
			return name.endsWith("_ore")
					|| name.equals("ancient_debris")
					|| name.equals("spawner")
					|| name.equals("trial_spawner");
		});
	}
}
