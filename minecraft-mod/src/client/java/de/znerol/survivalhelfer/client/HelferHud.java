package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/** Alles, was die Mod auf den Bildschirm zeichnet. */
public final class HelferHud {
	private static final int MAX_TRUHEN = 60;

	private record Truhe(BlockPos pos, int farbe, String name) {
	}

	private static List<Truhe> truhen = List.of();

	private HelferHud() {
	}

	// ---------------------------------------------------------------- Truhen suchen

	/** Sucht alle Truhen, Fässer, Shulker- und Endertruhen in der Nähe (alle halbe Sekunde). */
	public static void truhenSuchen(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (!HelferState.truhenEsp || level == null || player == null) {
			truhen = List.of();
			return;
		}
		List<Truhe> gefunden = new ArrayList<>();
		int weite = Einstellungen.TRUHEN_WEITE.wert();
		int cx = player.blockPosition().getX() >> 4;
		int cz = player.blockPosition().getZ() >> 4;
		for (int x = cx - weite; x <= cx + weite; x++) {
			for (int z = cz - weite; z <= cz + weite; z++) {
				LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					Truhe t = alsTruhe(be);
					if (t != null) {
						gefunden.add(t);
					}
				}
			}
		}
		Vec3 auge = player.getEyePosition();
		gefunden.sort(Comparator.comparingDouble(t -> Vec3.atCenterOf(t.pos()).distanceToSqr(auge)));
		truhen = gefunden.size() > MAX_TRUHEN ? List.copyOf(gefunden.subList(0, MAX_TRUHEN)) : gefunden;
	}

	private static Truhe alsTruhe(BlockEntity be) {
		if (be instanceof ShulkerBoxBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFFF77DD, "Shulker");
		}
		if (be instanceof EnderChestBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFAA55FF, "Endertruhe");
		}
		if (be instanceof BarrelBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFCC8844, "Fass");
		}
		if (be instanceof ChestBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFFFAA00, "Truhe");
		}
		return null;
	}

	// ---------------------------------------------------------------- Zeichnen

	public static void zeichnen(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || !Erlaubt.hier(mc)) {
			return;
		}
		Font font = mc.font;
		Freecam.zeichnen(g, mc, font);
		BaseEsp.zeichnen(g, mc, font);

		if (HelferState.truhenEsp) {
			for (Truhe t : truhen) {
				markierung(g, mc, font, Vec3.atCenterOf(t.pos()), t.farbe(), t.name(), 48);
			}
		}

		Extras.zeichnen(g, mc, font, player);
		Anzeigen.zeichnen(g, mc, font, player);

		String dimension = mc.level.dimension().identifier().toString();
		for (Waypoints.Punkt p : Waypoints.alle()) {
			if (p.aktiv && dimension.equals(p.dimension)) {
				markierung(g, mc, font, new Vec3(p.x + 0.5, p.y + 1.0, p.z + 0.5), 0xFF55FFFF, p.name, Integer.MAX_VALUE);
			}
		}

		// Im HUD-Editor zeichnet der Editor die Anzeigen selbst.
		if (!(mc.gui.screen() instanceof HudEditor)) {
			if (HelferState.infoAnzeige) {
				float[] pos = Einstellungen.infoPos();
				block(g, font, infoZeilen(player, dimension), pos[0], pos[1], 0xFFFFFF55);
			}
			MobRadar.zeichnen(g, font, player);
			HolBot.zeichnen(g, mc);
			List<String> liste = listeZeilen();
			if (Einstellungen.hilfenListe() && !liste.isEmpty()) {
				float[] pos = Einstellungen.listePos();
				block(g, font, liste, pos[0], pos[1], 0xFF55FFFF);
			}
		}

		if (HelferState.lebenWarnung && player.getHealth() <= Einstellungen.LEBEN_AB.wert() * 2 && player.isAlive()
				&& (player.tickCount / 10) % 2 == 0) {
			g.centeredText(font, "WENIG LEBEN!", g.guiWidth() / 2, g.guiHeight() / 2 - 30, 0xFFFF3333);
		}
	}

	/** Eigenes Fadenkreuz. Gibt false zurück, wenn das normale gezeichnet werden soll. */
	public static boolean fadenkreuz(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		int stil = Einstellungen.fadenkreuz();
		if (stil == 0 || !Erlaubt.hier(mc)
				|| !mc.options.getCameraType().isFirstPerson()) {
			return false;
		}
		int farbe = Einstellungen.farbe();
		int cx = g.guiWidth() / 2;
		int cy = g.guiHeight() / 2;
		switch (stil) {
			case 1 -> { // Kreuz
				g.fill(cx - 5, cy, cx + 6, cy + 1, farbe);
				g.fill(cx, cy - 5, cx + 1, cy + 6, farbe);
			}
			case 2 -> // Punkt
				g.fill(cx - 1, cy - 1, cx + 2, cy + 2, farbe);
			case 3 -> { // Kreuz mit Lücke
				g.fill(cx - 6, cy, cx - 2, cy + 1, farbe);
				g.fill(cx + 3, cy, cx + 7, cy + 1, farbe);
				g.fill(cx, cy - 6, cx + 1, cy - 2, farbe);
				g.fill(cx, cy + 3, cx + 1, cy + 7, farbe);
				g.fill(cx, cy, cx + 1, cy + 1, farbe);
			}
			default -> { // Kreis
				g.outline(cx - 4, cy - 4, 9, 9, farbe);
				g.fill(cx, cy, cx + 1, cy + 1, farbe);
			}
		}
		return true;
	}

	/** Die Zeilen der Koordinaten-Anzeige. */
	public static List<String> infoZeilen(LocalPlayer player, String dimension) {
		List<String> zeilen = new ArrayList<>();
		BlockPos pos = player.blockPosition();
		zeilen.add("X " + pos.getX() + "  Y " + pos.getY() + "  Z " + pos.getZ());
		zeilen.add("Richtung: " + richtung(player.getYRot()));
		for (Waypoints.Punkt p : Waypoints.alle()) {
			if (p.aktiv && dimension.equals(p.dimension)) {
				double dx = p.x + 0.5 - player.getX();
				double dz = p.z + 0.5 - player.getZ();
				int meter = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
				zeilen.add(p.name + ": " + meter + " m, " + seite(player.getYRot(), dx, dz));
			}
		}
		return zeilen;
	}

	/** Die Namen der Hilfen, die gerade an sind. */
	public static List<String> listeZeilen() {
		List<String> zeilen = new ArrayList<>();
		for (Hacks.Hack hack : Hacks.ALLE) {
			if (hack.istAn() && !hack.id().equals("info")) {
				zeilen.add(hack.name());
			}
		}
		return zeilen;
	}

	/** Breite und Höhe eines Blocks aus Zeilen. */
	public static int[] groesse(Font font, List<String> zeilen) {
		int breite = 0;
		for (String zeile : zeilen) {
			breite = Math.max(breite, font.width(zeile));
		}
		return new int[] {breite + 4, zeilen.size() * 12};
	}

	/** Linke obere Ecke eines Blocks. fx und fy gehen von 0 (links/oben) bis 1 (rechts/unten). */
	public static int[] ecke(int bildBreite, int bildHoehe, int[] groesse, float fx, float fy) {
		int x = 2 + Math.round(fx * Math.max(0, bildBreite - 4 - groesse[0]));
		int y = 2 + Math.round(fy * Math.max(0, bildHoehe - 4 - groesse[1]));
		return new int[] {x, y};
	}

	/**
	 * Zeichnet Zeilen mit dunklem Hintergrund. Steht der Block rechts,
	 * werden die Zeilen rechtsbündig. Gibt {x, y, breite, höhe} zurück.
	 */
	public static int[] block(GuiGraphicsExtractor g, Font font, List<String> zeilen, float fx, float fy, int farbe) {
		int[] groesse = groesse(font, zeilen);
		int[] ecke = ecke(g.guiWidth(), g.guiHeight(), groesse, fx, fy);
		boolean rechts = fx > 0.5F;
		int y = ecke[1];
		for (String zeile : zeilen) {
			int breite = font.width(zeile);
			int x = rechts ? ecke[0] + groesse[0] - 2 - breite : ecke[0] + 2;
			g.fill(x - 2, y, x + breite + 2, y + 12, 0x80000000);
			g.text(font, zeile, x, y + 2, farbe);
			y += 12;
		}
		return new int[] {ecke[0], ecke[1], groesse[0], groesse[1]};
	}

	/** Himmelsrichtung als Wort (auch für Skripte). */
	public static String richtungName(float yaw) {
		return richtung(yaw);
	}

	private static String richtung(float yaw) {
		int i = Math.floorMod(Math.round(yaw / 45.0F), 8);
		return switch (i) {
			case 0 -> "Süden";
			case 1 -> "Südwesten";
			case 2 -> "Westen";
			case 3 -> "Nordwesten";
			case 4 -> "Norden";
			case 5 -> "Nordosten";
			case 6 -> "Osten";
			default -> "Südosten";
		};
	}

	/** Wo liegt ein Ziel, von dir aus gesehen? */
	static String seite(float yaw, double dx, double dz) {
		float zielYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float rel = Mth.wrapDegrees(zielYaw - yaw);
		float abs = Math.abs(rel);
		if (abs < 20) return "geradeaus";
		if (abs > 150) return "hinter dir";
		String s = rel > 0 ? "rechts" : "links";
		return abs < 60 ? "leicht " + s : s;
	}

	/** Wo ein Punkt der Welt auf dem Bildschirm liegt: {x, y, tiefe, skala}, oder null (hinter dir / weit draußen). */
	static double[] projizieren(GuiGraphicsExtractor g, Minecraft mc, Vec3 ziel) {
		Camera kamera = mc.gameRenderer.mainCamera();
		Vec3 cam = kamera.position();
		double vx = ziel.x - cam.x;
		double vy = ziel.y - cam.y;
		double vz = ziel.z - cam.z;
		double yaw = Math.toRadians(kamera.yRot());
		double pitch = Math.toRadians(kamera.xRot());
		double fx = -Math.sin(yaw) * Math.cos(pitch);
		double fy = -Math.sin(pitch);
		double fz = Math.cos(yaw) * Math.cos(pitch);
		double rx = -Math.cos(yaw);
		double rz = -Math.sin(yaw);
		// oben = rechts x vorne
		double ux = -rz * fy;
		double uy = rz * fx - rx * fz;
		double uz = rx * fy;
		double tiefe = vx * fx + vy * fy + vz * fz;
		if (tiefe < 0.3) {
			return null;
		}
		double sx = vx * rx + vz * rz;
		double sy = vx * ux + vy * uy + vz * uz;
		double halbeHoehe = g.guiHeight() / 2.0;
		double skala = halbeHoehe / Math.tan(Math.toRadians(kamera.getFov()) / 2.0);
		double px = g.guiWidth() / 2.0 + sx / tiefe * skala;
		double py = halbeHoehe - sy / tiefe * skala;
		if (px < -50 || py < -50 || px > g.guiWidth() + 50 || py > g.guiHeight() + 50) {
			return null;
		}
		return new double[] {px, py, tiefe, skala};
	}

	/**
	 * Zeichnet eine Markierung an die Stelle auf dem Bildschirm, wo ein Punkt der Welt liegt.
	 * Weil sie über die Welt gemalt wird, sieht man sie auch durch Wände.
	 */
	static void markierung(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ziel, int farbe,
			String name, int maxEntfernungFuerText) {
		double[] b = projizieren(g, mc, ziel);
		if (b == null) {
			return;
		}
		int px = (int) Math.round(b[0]);
		int py = (int) Math.round(b[1]);
		double tiefe = b[2];
		double skala = b[3];
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		double vx = ziel.x - cam.x;
		double vy = ziel.y - cam.y;
		double vz = ziel.z - cam.z;
		int groesse = Mth.clamp((int) Math.round(skala / tiefe * 0.5), 3, 24);
		g.outline(px - groesse, py - groesse, groesse * 2, groesse * 2, farbe);
		g.fill(px - 1, py - 1, px + 1, py + 1, farbe);

		int entfernung = (int) Math.round(Math.sqrt(vx * vx + vy * vy + vz * vz));
		if (entfernung <= maxEntfernungFuerText) {
			String text = name + " " + entfernung + " m";
			g.centeredText(font, text, px, py + groesse + 2, farbe);
		}
	}
}
