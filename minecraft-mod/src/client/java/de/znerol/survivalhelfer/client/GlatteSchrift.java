package de.znerol.survivalhelfer.client;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import com.mojang.blaze3d.textures.GpuTextureView;

/** Merkt sich, welche Schrift-Bilder zur eigenen Schrift gehören. Nur die werden geglättet, Minecraft bleibt pixelig. */
public final class GlatteSchrift {
	private static final Set<GpuTextureView> BILDER = Collections.newSetFromMap(new WeakHashMap<>());

	private GlatteSchrift() {
	}

	public static void merken(GpuTextureView bild) {
		BILDER.add(bild);
	}

	public static boolean glatt(GpuTextureView bild) {
		return BILDER.contains(bild);
	}
}
