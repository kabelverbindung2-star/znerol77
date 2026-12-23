package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

/**
 * Bot-Sicht: Während du in der Freecam bist und der Hol-Bot arbeitet, zeigt ein kleines Fenster unten rechts, was deine
 * Figur gerade sieht. Dafür wird die Welt ein zweites Mal gezeichnet – klein, nur die nahen Chunks und nur ein paar Mal
 * in der Sekunde, damit es wenig FPS kostet. Es werden nur Chunks genommen, die das Spiel für das große Bild schon
 * vorbereitet hat; die Chunk-Verwaltung vom Spiel bleibt unberührt.
 */
public final class BotSicht {
	private static final int CHUNKS = 5;
	private static final float[] GROESSEN = {0.24F, 0.32F, 0.42F};
	private static boolean laeuft;
	private static boolean kaputt;
	private static RenderTarget bild;
	private static boolean da;
	private static long zuletzt;
	private static int nebel = 0xFF000000;

	private static final boolean SODIUM = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium");

	private BotSicht() {
	}

	/** Wird gerade das kleine Bild gezeichnet? Dann gilt die Sicht der Figur statt der Freecam. */
	public static boolean laeuft() {
		return laeuft;
	}

	private static boolean an(Minecraft mc) {
		return !kaputt && Einstellungen.BOT_SICHT.wert() > 0 && Freecam.aktiv() && HolBot.aktiv() && mc.player != null && mc.level != null;
	}

	/** Vor dem großen Bild: wenn es Zeit ist, das kleine Bild neu zeichnen. */
	public static void vorDemBild(GameRenderer gr, DeltaTracker zeit) {
		Minecraft mc = Minecraft.getInstance();
		if (!an(mc)) {
			da = false;
			return;
		}
		long jetzt = System.nanoTime();
		if (jetzt - zuletzt < 1_000_000_000L / Einstellungen.BOT_SICHT_FPS.wert()) {
			return;
		}
		zuletzt = jetzt;
		RenderTarget gross = gr.mainRenderTarget;
		LevelRenderer lr = mc.levelRenderer;
		List<RenderSection> vorher = new ArrayList<>(lr.visibleSections());
		Camera kamera = gr.mainCamera();
		SkyRenderer himmel = lr.skyRenderer(); // merkt sich, wohin er zeichnet
		laeuft = true;
		try {
			float anteil = GROESSEN[Einstellungen.BOT_SICHT.wert() - 1];
			int b = Math.max(64, Math.round(gross.width * anteil)), h = Math.max(36, Math.round(gross.height * anteil));
			if (bild == null) {
				bild = new TextureTarget("Bot-Sicht", b, h, true, GpuFormat.RGBA8_UNORM);
			} else if (bild.width != b || bild.height != h) {
				bild.resize(b, h);
			}
			gr.mainRenderTarget = bild;
			if (himmel != null) {
				himmel.renderTarget = bild;
			}
			zeichnen(mc, gr, lr, kamera, zeit);
			da = true;
		} catch (RuntimeException e) {
			kaputt = true; // lieber kein Fenster als ein Absturz
			da = false;
			org.slf4j.LoggerFactory.getLogger("survivalhelfer").error("Bot-Sicht geht hier nicht, wird ausgeschaltet", e);
		} finally {
			gr.mainRenderTarget = gross;
			if (himmel != null) {
				himmel.renderTarget = gross;
			}
			laeuft = false;
			lr.visibleSections().clear();
			lr.visibleSections().addAll(vorher);
			kamera.update(zeit);
		}
	}

	private static void zeichnen(Minecraft mc, GameRenderer gr, LevelRenderer lr, Camera kamera, DeltaTracker zeit) {
		kamera.update(zeit);
		float teil = zeit.getGameTimeDeltaPartialTick(false);
		float kameraTeil = kamera.getCameraEntityPartialTicks(zeit);
		gr.extractCamera(zeit, teil, kameraTeil);
		GameRenderState zustand = gr.gameRenderState();
		LevelRenderState welt = zustand.levelRenderState;
		LevelExtractor le = mc.levelExtractor;
		Vec3 ort = kamera.position();
		Frustum sicht = kamera.getCullFrustum();
		if (SODIUM) {
			sodium(gr, kamera, sicht);
		} else {
			sichtbare(lr, sicht, ort);
		}
		welt.reset();
		welt.gameTime = mc.level.getGameTime();
		welt.cloudColor = 0;
		lr.blockEntityRenderDispatcher().prepare(ort);
		lr.entityRenderDispatcher().prepare(kamera, mc.crosshairPickEntity);
		le.extractVisibleEntities(kamera, sicht, zeit, welt);
		le.extractVisibleBlockEntities(kamera, teil, welt);
		le.extractBlockDestroyAnimation(kamera, welt);
		if (lr.skyRenderer() != null) {
			lr.skyRenderer().extractRenderState(mc.level, teil, kamera, welt.skyRenderState);
		}
		welt.shouldShowEntityOutlines = false;
		welt.render3dCrosshair = false;
		welt.playerCompiledSectionCallback = null;
		Vector4f himmel = new Vector4f(welt.cameraRenderState.fogData.color);
		himmel.w = 1;
		nebel = 0xFF000000 | (int) (himmel.x * 255) << 16 | (int) (himmel.y * 255) << 8 | (int) (himmel.z * 255);
		RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(bild.getColorTexture(), himmel, bild.getDepthTexture(), 0);
		werte(mc, gr, zustand, zeit, bild.width, bild.height);
		gr.renderLevel(zeit);
		gr.fogRenderer.endFrame(); // eigene Nebel-Werte für das große Bild
	}

	private static void werte(Minecraft mc, GameRenderer gr, GameRenderState z, DeltaTracker zeit, int b, int h) {
		gr.globalSettingsUniform.update(b, h, z.optionsRenderState.glintStrength, mc.level.getGameTime(), zeit,
				z.optionsRenderState.menuBackgroundBlurriness, z.levelRenderState.cameraRenderState.pos,
				z.optionsRenderState.textureFiltering == TextureFilteringMethod.RGSS);
	}

	/**
	 * Sodium verwaltet seine Chunks selbst: ihm die Sicht der Figur geben. Für das große Bild macht es das danach von
	 * allein wieder. Über Reflection, damit die Mod auch ohne Sodium läuft.
	 */
	private static void sodium(GameRenderer gr, Camera kamera, Frustum sicht) {
		try {
			Class<?> sw = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
			Object welt = sw.getMethod("instanceNullable").invoke(null);
			Object fenster = Frustum.class.getMethod("sodium$createViewport").invoke(sicht);
			Object nebelWerte = GameRenderer.class.getMethod("sodium$getFogParameters").invoke(gr);
			Object matrix = Frustum.class.getMethod("sodium$getMatrix").invoke(sicht);
			for (java.lang.reflect.Method m : sw.getMethods()) {
				if (m.getName().equals("setupTerrain") && m.getParameterCount() == 6) {
					m.invoke(welt, kamera, fenster, nebelWerte, false, false, matrix);
					return;
				}
			}
			throw new IllegalStateException("setupTerrain fehlt");
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("andere Sodium-Version", e);
		}
	}

	/** Die nahen, fertigen Chunk-Abschnitte im Blickfeld der Figur (das große Bild hat oft ganz andere). */
	private static void sichtbare(LevelRenderer lr, Frustum sicht, Vec3 ort) {
		List<RenderSection> liste = new ArrayList<>();
		ViewArea gebiet = lr.viewArea();
		if (gebiet != null) {
			SectionPos mitte = SectionPos.of(ort);
			for (int x = -CHUNKS; x <= CHUNKS; x++) {
				for (int z = -CHUNKS; z <= CHUNKS; z++) {
					for (int y = -CHUNKS; y <= CHUNKS; y++) {
						RenderSection s = gebiet.getRenderSection(SectionPos.asLong(mitte.x() + x, mitte.y() + y, mitte.z() + z));
						if (s != null && s.getSectionMesh().hasRenderableLayers() && sicht.isVisible(s.getBoundingBox())) {
							liste.add(s);
						}
					}
				}
			}
			liste.sort(Comparator.comparingDouble(s -> s.getBoundingBox().getCenter().distanceToSqr(ort)));
		}
		lr.visibleSections().clear();
		lr.visibleSections().addAll(liste);
	}

	/** Ist das Fenster zu sehen? Dann steht dort, was der Bot macht, und die große Meldung oben fällt weg. */
	static boolean sichtbar(Minecraft mc) {
		return da && an(mc);
	}

	/** Das Fenster unten rechts mit Rahmen, Leben und dem, was der Bot gerade macht. */
	static void fenster(GuiGraphicsExtractor g, Minecraft mc) {
		if (!an(mc) || !da || bild == null) {
			return;
		}
		int b = Math.round(g.guiWidth() * GROESSEN[Einstellungen.BOT_SICHT.wert() - 1]);
		int h = Math.round(b * (float) bild.height / bild.width);
		int x2 = g.guiWidth() - 8, y2 = g.guiHeight() - 8;
		if (x2 - b - 4 < g.guiWidth() / 2 + 95) {
			y2 -= 38; // Hotbar, Leben und Hunger nicht verdecken
		}
		int x1 = x2 - b, y1 = y2 - h;
		Stil.schatten(g, x1 - 4, y1 - 18, x2 + 4, y2 + 4, 6, 0x80000000);
		Stil.rund(g, x1 - 4, y1 - 18, x2 + 4, y2 + 4, 5, 0xF0101014);
		g.fill(x1, y1, x2, y2, nebel); // der leere Himmel ist im Bild durchsichtig
		g.blit(bild.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), x1, y1, x2, y2, 0, 1, 1, 0);
		int mx = (x1 + x2) / 2, my = (y1 + y2) / 2;
		g.fill(mx - 2, my, mx + 3, my + 1, 0xC0FFFFFF);
		g.fill(mx, my - 2, mx + 1, my + 3, 0xC0FFFFFF);
		String leben = (int) Math.ceil(mc.player.getHealth()) / 2.0 + " ♥";
		float lb = Stil.breite(leben, 8F, true);
		Stil.text(g, leben, x2 - lb, y1 - 11, 8F, true, mc.player.getHealth() <= 8 ? 0xFFFF5555 : 0xFFFF8A8A);
		Stil.text(g, Stil.kurz(HolBot.wasMachtEr(), b - lb - 8, 8F, true), x1, y1 - 11, 8F, true, 0xFFFFFFFF);
		HelferHud.besetzt(x1 - 4, y1 - 18, x2 + 4, y2 + 4);
	}
}
