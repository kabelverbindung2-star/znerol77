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
	private static final int TRUHEN_RADIUS_CHUNKS = 4;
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
		int cx = player.blockPosition().getX() >> 4;
		int cz = player.blockPosition().getZ() >> 4;
		for (int x = cx - TRUHEN_RADIUS_CHUNKS; x <= cx + TRUHEN_RADIUS_CHUNKS; x++) {
			for (int z = cz - TRUHEN_RADIUS_CHUNKS; z <= cz + TRUHEN_RADIUS_CHUNKS; z++) {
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
		if (player == null || mc.level == null || mc.getSingleplayerServer() == null) {
			return;
		}
		Font font = mc.font;

		if (HelferState.truhenEsp) {
			for (Truhe t : truhen) {
				markierung(g, mc, font, Vec3.atCenterOf(t.pos()), t.farbe(), t.name(), 48);
			}
		}

		String dimension = mc.level.dimension().identifier().toString();
		for (Waypoints.Punkt p : Waypoints.alle()) {
			if (p.aktiv && dimension.equals(p.dimension)) {
				markierung(g, mc, font, new Vec3(p.x + 0.5, p.y + 1.0, p.z + 0.5), 0xFF55FFFF, p.name, Integer.MAX_VALUE);
			}
		}

		if (HelferState.infoAnzeige) {
			infoTafel(g, mc, font, player, dimension);
		}

		if (HelferState.lebenWarnung && player.getHealth() <= 6.0F && player.isAlive()
				&& (player.tickCount / 10) % 2 == 0) {
			g.centeredText(font, "WENIG LEBEN!", g.guiWidth() / 2, g.guiHeight() / 2 - 30, 0xFFFF3333);
		}
	}

	/** Eigenes Fadenkreuz. Gibt false zurück, wenn das normale gezeichnet werden soll. */
	public static boolean fadenkreuz(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		int stil = Einstellungen.fadenkreuz();
		if (stil == 0 || mc.getSingleplayerServer() == null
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

	private static void infoTafel(GuiGraphicsExtractor g, Minecraft mc, Font font, LocalPlayer player, String dimension) {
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

		int y = 4;
		for (String zeile : zeilen) {
			g.fill(2, y - 2, 6 + font.width(zeile), y + 10, 0x80000000);
			g.text(font, zeile, 4, y, 0xFFFFFF55);
			y += 12;
		}

		// Liste der aktiven Hacks oben rechts
		int ry = 4;
		for (Hacks.Hack hack : Hacks.ALLE) {
			if (hack.istAn() && !hack.id().equals("info")) {
				int breite = font.width(hack.name());
				int x = g.guiWidth() - breite - 4;
				g.fill(x - 2, ry - 2, g.guiWidth() - 2, ry + 10, 0x80000000);
				g.text(font, hack.name(), x, ry, 0xFF55FFFF);
				ry += 12;
			}
		}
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
	private static String seite(float yaw, double dx, double dz) {
		float zielYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float rel = Mth.wrapDegrees(zielYaw - yaw);
		float abs = Math.abs(rel);
		if (abs < 20) return "geradeaus";
		if (abs > 150) return "hinter dir";
		String s = rel > 0 ? "rechts" : "links";
		return abs < 60 ? "leicht " + s : s;
	}

	/**
	 * Zeichnet eine Markierung an die Stelle auf dem Bildschirm, wo ein Punkt der Welt liegt.
	 * Weil sie über die Welt gemalt wird, sieht man sie auch durch Wände.
	 */
	private static void markierung(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ziel, int farbe,
			String name, int maxEntfernungFuerText) {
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
			return;
		}
		double sx = vx * rx + vz * rz;
		double sy = vx * ux + vy * uy + vz * uz;

		double halbeHoehe = g.guiHeight() / 2.0;
		double skala = halbeHoehe / Math.tan(Math.toRadians(kamera.getFov()) / 2.0);
		int px = (int) Math.round(g.guiWidth() / 2.0 + sx / tiefe * skala);
		int py = (int) Math.round(halbeHoehe - sy / tiefe * skala);
		if (px < -50 || py < -50 || px > g.guiWidth() + 50 || py > g.guiHeight() + 50) {
			return;
		}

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
