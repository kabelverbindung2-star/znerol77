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
			return new Truhe(be.getBlockPos(), 0xFF7A2DC8, "Endertruhe");
		}
		if (be instanceof BarrelBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFCC8844, "Fass");
		}
		if (be instanceof ChestBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFB5733A, "Truhe");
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
		BaseWeg.zeichnen(g, mc, font);
		GrabSpuren.zeichnen(g, mc, font);
		BlockEsp.zeichnen(g, mc, font);
		if (!(mc.gui.screen() instanceof HudEditor)) {
			Kuchen.zeichnen(g, mc, font);
		}
		Esp.zeichnen(g, mc, font, player);
		SpielerEsp.zeichnen(g, mc, font, player);

		if (HelferState.truhenEsp) {
			Vec3 ich = player.position();
			java.util.Set<String> beschriftet = new java.util.HashSet<>();
			for (Truhe t : truhen) {
				blockRahmen(g, mc, t.pos(), blockFarbe(mc.level.getBlockState(t.pos()).getBlock()));
				if (t.pos().distToCenterSqr(ich) < 48 * 48 && beschriftet.add(t.name())) { // jede Sorte nur einmal beschriften
					double[] s = projizieren(g, mc, Vec3.atCenterOf(t.pos()).add(0, 0.7, 0));
					if (s != null) {
						kleinText(g, font, t.name(), s[0], s[1], t.farbe());
					}
				}
			}
			if (!truhen.isEmpty() && Esp.pfeil("truhen_esp")) {
				// je Sorte ein Pfeil zur nächsten (schon nach Entfernung sortiert), höchstens 4
				java.util.Set<String> mitPfeil = new java.util.HashSet<>();
				for (Truhe n : truhen) {
					if (mitPfeil.size() < 4 && mitPfeil.add(n.name())) {
						pfeil(g, mc, font, Vec3.atCenterOf(n.pos()), n.farbe(), n.name() + " " + (int) Math.sqrt(n.pos().distToCenterSqr(ich)) + "m",
								mitPfeil.size() - 1);
					}
				}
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
			BasenSuche.zeichnen(g, mc, font);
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
			if (hack.istAn() && !hack.id().equals("info") && !hack.id().equals("esp_pfeile")) {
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

	/** Punkt im Blick der Kamera: {rechts, oben, vorne} (vorne < 0 = hinter dir). */
	static double[] kameraRaum(Minecraft mc, Vec3 ziel) {
		Camera kamera = mc.gameRenderer.mainCamera();
		Vec3 cam = kamera.position();
		double vx = ziel.x - cam.x, vy = ziel.y - cam.y, vz = ziel.z - cam.z;
		double yaw = Math.toRadians(kamera.yRot());
		double pitch = Math.toRadians(kamera.xRot());
		double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
		return new double[] {vx * rx + vz * rz, vx * ux + vy * uy + vz * uz, vx * fx + vy * fy + vz * fz};
	}

	/** Pfeil um das Fadenkreuz herum, der zu einem Punkt der Welt zeigt (auch nach hinten/oben/unten). */
	static void pfeil(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ziel, int farbe, String text) {
		pfeil(g, mc, font, ziel, farbe, text, 0);
	}

	/** Schönes Schild an einem Ort der Welt: Raute am Punkt, Stiel, Kasten mit Farbstreifen, Titel und kleiner Zeile. */
	static void schild(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ort, int farbe, String titel, String zeile) {
		double[] b = projizieren(g, mc, ort);
		if (b == null) {
			return;
		}
		int px = (int) Math.round(b[0]), py = (int) Math.round(b[1]);
		// Raute
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(px, py);
		pose.rotate((float) Math.toRadians(45));
		g.fill(-3, -3, 3, 3, 0xAA000000);
		g.outline(-3, -3, 6, 6, farbe);
		pose.popMatrix();
		// Stiel
		g.fill(px, py - 14, px + 1, py - 4, farbe & 0x00FFFFFF | 0xAA000000);
		// Kasten
		int bt = font.width(titel);
		int bz = zeile == null ? 0 : (int) Math.ceil(font.width(zeile) * 0.6);
		int breite = Math.max(bt, bz) + 8;
		int hoehe = zeile == null ? 12 : 18;
		int x0 = px - breite / 2, y0 = py - 14 - hoehe;
		g.fill(x0, y0, x0 + breite, y0 + hoehe, 0xB0101014);
		g.fill(x0, y0, x0 + breite, y0 + 1, farbe);
		g.text(font, titel, x0 + 4, y0 + 3, farbe);
		if (zeile != null) {
			pose.pushMatrix();
			pose.translate(x0 + 4, y0 + 12);
			pose.scale(0.6F, 0.6F);
			g.text(font, zeile, 0, 0, 0xFFBBBBBB);
			pose.popMatrix();
		}
	}

	/** Weit weg: nur Raute und kleiner Name (60 %). */
	static void schildKlein(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ort, int farbe, String name) {
		double[] b = projizieren(g, mc, ort);
		if (b == null) {
			return;
		}
		int px = (int) Math.round(b[0]), py = (int) Math.round(b[1]);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(px, py);
		pose.rotate((float) Math.toRadians(45));
		g.outline(-2, -2, 4, 4, farbe);
		pose.popMatrix();
		kleinText(g, font, name, px, py - 5, farbe & 0x00FFFFFF | 0xCC000000);
	}

	/**
	 * Kleine Karte über einem Punkt am Bildschirm (x = Mitte, y = Unterkante): optional Item-Bild links, Titel, kleine
	 * Zeile darunter, optional Balken (0–1) ganz unten, oben ein Farbstreifen.
	 */
	static void karte(GuiGraphicsExtractor g, Font font, int x, int y, int farbe, String titel, String zeile,
			net.minecraft.world.item.ItemStack bild, float balken, int balkenFarbe) {
		var pose = g.pose();
		boolean mitBild = bild != null && !bild.isEmpty();
		int tw = (int) Math.ceil(font.width(titel) * 0.8);
		int zw = zeile == null ? 0 : (int) Math.ceil(font.width(zeile) * 0.6);
		int links = mitBild ? 14 : 3;
		int breite = links + Math.max(tw, zw) + 4;
		int hoehe = (zeile == null ? 10 : 15) + (balken >= 0 ? 3 : 0);
		hoehe = Math.max(hoehe, mitBild ? 14 : 0);
		int x0 = x - breite / 2, y0 = y - hoehe;
		g.fill(x0, y0, x0 + breite, y0 + hoehe, 0xB0101014);
		g.fill(x0, y0, x0 + breite, y0 + 1, farbe);
		if (mitBild) {
			pose.pushMatrix();
			pose.translate(x0 + 1, y0 + (hoehe - 12) / 2f);
			pose.scale(0.75F, 0.75F);
			g.item(bild, 0, 0);
			pose.popMatrix();
		}
		pose.pushMatrix();
		pose.translate(x0 + links, y0 + 3);
		pose.scale(0.8F, 0.8F);
		g.text(font, titel, 0, 0, farbe);
		pose.popMatrix();
		if (zeile != null) {
			pose.pushMatrix();
			pose.translate(x0 + links, y0 + 10);
			pose.scale(0.6F, 0.6F);
			g.text(font, zeile, 0, 0, 0xFFBBBBBB);
			pose.popMatrix();
		}
		if (balken >= 0) {
			g.fill(x0 + 1, y0 + hoehe - 2, x0 + breite - 1, y0 + hoehe - 1, 0xFF333333);
			g.fill(x0 + 1, y0 + hoehe - 2, x0 + 1 + Math.round((breite - 2) * Math.min(1F, balken)), y0 + hoehe - 1, balkenFarbe);
		}
	}

	/** Kleine Schrift (60 %) für Block-Namen und Pfeil-Texte. */
	static void kleinText(GuiGraphicsExtractor g, Font font, String text, double x, double y, int farbe) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate((float) x, (float) y);
		pose.scale(0.6F, 0.6F);
		g.centeredText(font, net.minecraft.network.chat.Component.literal(text), 0, -4, farbe);
		pose.popMatrix();
	}

	/** Mehrere Pfeile: nr 0, 1, 2 … liegen in Ringen weiter außen, damit sich die Texte nicht überdecken. */
	static void pfeil(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ziel, int farbe, String text, int nr) {
		double[] k = kameraRaum(mc, ziel);
		double rechts = k[0], oben = k[1];
		if (k[2] < 0 && Math.abs(rechts) < 0.01 && Math.abs(oben) < 0.01) {
			rechts = 1; // genau hinter dir
		}
		if (k[2] > 0 && Math.hypot(rechts, oben) / k[2] < 0.06) {
			return; // liegt schon (fast) im Fadenkreuz
		}
		double winkel = Math.atan2(-oben, rechts); // Bildschirm: y nach unten
		double cx = g.guiWidth() / 2.0, cy = g.guiHeight() / 2.0;
		double r = 16 + nr * 9;
		double sx = cx + Math.cos(winkel) * r, sy = cy + Math.sin(winkel) * r;
		double tx = cx + Math.cos(winkel) * (r + 7), ty = cy + Math.sin(winkel) * (r + 7);
		double qx = -Math.sin(winkel) * 3.5, qy = Math.cos(winkel) * 3.5;
		strich(g, sx + qx, sy + qy, tx, ty, farbe);
		strich(g, sx - qx, sy - qy, tx, ty, farbe);
		strich(g, sx + qx, sy + qy, sx - qx, sy - qy, farbe);
		strich(g, (sx + tx) / 2, (sy + ty) / 2, sx, sy, farbe);
		if (text != null) {
			double lx = cx + Math.cos(winkel) * (r + 14), ly = cy + Math.sin(winkel) * (r + 11);
			kleinText(g, font, text, lx, ly, farbe);
		}
	}

	/** Durchgezogene Linie (1 Pixel). */
	static void strich(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1, int farbe) {
		strich(g, x0, y0, x1, y1, farbe, 1);
	}

	/** Strich mit Dicke (in Pixeln, mittig auf der Linie). */
	static void strich(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1, int farbe, int dicke) {
		// Ein gedrehtes Rechteck statt Pixel für Pixel (früher bis zu tausende fill() pro Kante = starkes Ruckeln)
		double dx = x1 - x0, dy = y1 - y0;
		double laenge = Math.sqrt(dx * dx + dy * dy);
		if (laenge > 4000 || laenge < 0.5) {
			return;
		}
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate((float) x0, (float) y0);
		pose.rotate((float) Math.atan2(dy, dx));
		g.fill(0, -dicke / 2, (int) Math.ceil(laenge), dicke - dicke / 2, farbe);
		pose.popMatrix();
	}

	/** Eigene Farbe je Block für die Umrandungen (Endertruhe dunkellila, Truhe braun …). */
	static int blockFarbe(net.minecraft.world.level.block.Block b) {
		String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
		return switch (id) {
			case "chest" -> 0xFFB5733A;
			case "trapped_chest" -> 0xFFD9452B;
			case "barrel" -> 0xFF8A5A2B;
			case "ender_chest" -> 0xFF7A2DC8;
			case "hopper" -> 0xFF8C8C9A;
			case "piston", "sticky_piston", "piston_head" -> 0xFF9DBA55;
			case "obsidian", "crying_obsidian" -> 0xFF5A2A8C;
			case "beacon" -> 0xFF55FFFF;
			case "enchanting_table" -> 0xFFCC3355;
			case "anvil", "chipped_anvil", "damaged_anvil" -> 0xFF606060;
			case "furnace", "blast_furnace", "smoker" -> 0xFFB0B0B0;
			case "brewing_stand" -> 0xFFE0C040;
			case "respawn_anchor" -> 0xFFB040FF;
			case "spawner" -> 0xFF30A0A0;
			default -> {
				if (id.endsWith("shulker_box")) {
					int c = b.defaultMapColor().col;
					yield id.equals("shulker_box") ? 0xFFB070C0 : 0xFF000000 | (c == 0 ? 0xFF77DD : c);
				}
				int c = b.defaultMapColor().col;
				yield c == 0 ? 0xFF55FF55 : 0xFF000000 | c;
			}
		};
	}

	/** Umrandet einen Block in der Welt (die 12 Kanten, innen hohl), sichtbar durch Wände. */
	static void blockRahmen(GuiGraphicsExtractor g, Minecraft mc, net.minecraft.core.BlockPos pos, int farbe) {
		kastenRahmen(g, mc, new net.minecraft.world.phys.AABB(pos), farbe);
	}

	/** Umrandet einen Kasten (z. B. einen Mob) in der Welt. */
	static void kastenRahmen(GuiGraphicsExtractor g, Minecraft mc, net.minecraft.world.phys.AABB k, int farbe) {
		double[][] p = new double[8][];
		for (int i = 0; i < 8; i++) {
			p[i] = projizieren(g, mc, new Vec3((i & 1) == 0 ? k.minX : k.maxX, (i >> 1 & 1) == 0 ? k.minY : k.maxY, (i >> 2 & 1) == 0 ? k.minZ : k.maxZ));
			if (p[i] == null) {
				return;
			}
		}
		int[][] kanten = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
		for (int[] ka : kanten) {
			strich(g, p[ka[0]][0], p[ka[0]][1], p[ka[1]][0], p[ka[1]][1], farbe);
		}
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
