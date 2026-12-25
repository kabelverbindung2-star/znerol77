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
			return new Truhe(be.getBlockPos(), 0xFFA855F7, "Endertruhe");
		}
		if (be instanceof BarrelBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFC98A4B, "Fass");
		}
		if (be instanceof ChestBlockEntity) {
			return new Truhe(be.getBlockPos(), 0xFFE0913F, "Truhe");
		}
		return null;
	}

	// ---------------------------------------------------------------- Zeichnen

	private static boolean farbenDa;
	private static List<String> letzteListe = List.of();
	private static long listeSeit;

	public static void zeichnen(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || !Erlaubt.hier(mc) || Sauber.an()) {
			return;
		}
		Font font = mc.font;
		if (!farbenDa) {
			farbenDa = true;
			HelferMenu.farbenAnwenden(); // eigene Menü-Farbe gilt auch hier
		}
		Leinwand.anfang(g, mc);
		BELEGT.clear();
		FEST.clear();
		FEST.addAll(FEST_NEU);
		FEST_NEU.clear();
		PFEILE.clear();
		WUENSCHE.clear();
		Freecam.zeichnen(g, mc, font);
		BotSicht.fenster(g, mc);
		boolean ruhe = HolBot.ruhe();
		BaseEsp.zeichnen(g, mc, font);
		if (!ruhe) {
			BaseWeg.zeichnen(g, mc, font);
			GrabSpuren.zeichnen(g, mc, font);
			BlockEsp.zeichnen(g, mc, font);
		}
		if (!(mc.gui.screen() instanceof HudEditor)) {
			Kuchen.zeichnen(g, mc, font);
		}
		if (!ruhe) {
			Esp.zeichnen(g, mc, font, player);
			SpielerEsp.zeichnen(g, mc, font, player);
		}

		if (HelferState.truhenEsp && !ruhe) {
			Vec3 ich = player.position();
			java.util.Set<String> beschriftet = new java.util.HashSet<>();
			for (Truhe t : truhen) {
				blockRahmen(g, mc, t.pos(), t.farbe());
				if (t.pos().distToCenterSqr(ich) < 48 * 48 && beschriftet.add(t.name())) { // jede Sorte nur einmal beschriften
					blockName(g, mc, t.pos(), t.name(), t.farbe());
				}
			}
			if (!truhen.isEmpty() && Esp.pfeil("truhen_esp")) {
				// je Sorte ein Pfeil zur nächsten (schon nach Entfernung sortiert), höchstens 4
				java.util.Set<String> mitPfeil = new java.util.HashSet<>();
				for (Truhe n : truhen) {
					if (mitPfeil.size() < (Einstellungen.UEBERSICHT.wert() == 0 ? 1 : 4) && mitPfeil.add(n.name())) {
						pfeil(g, mc, font, Vec3.atCenterOf(n.pos()), n.farbe(), n.name() + " " + (int) Math.sqrt(n.pos().distToCenterSqr(ich)) + "m",
								2);
					}
				}
			}
		}

		Extras.zeichnen(g, mc, font, player);
		if (!ruhe) {
			Anzeigen.zeichnen(g, mc, font, player);
		}

		String dimension = mc.level.dimension().identifier().toString();
		for (Waypoints.Punkt p : Waypoints.alle()) {
			if (!ruhe && p.aktiv && dimension.equals(p.dimension)) {
				markierung(g, mc, font, new Vec3(p.x + 0.5, p.y + 1.0, p.z + 0.5), 0xFF55FFFF, p.name, Integer.MAX_VALUE);
			}
		}

		schilderZeichnen();
		pfeileZeichnen(g);

		// Im HUD-Editor zeichnet der Editor die Anzeigen selbst.
		if (!(mc.gui.screen() instanceof HudEditor)) {
			if (HelferState.infoAnzeige) {
				float[] pos = Einstellungen.infoPos();
				block(g, font, infoZeilen(player, dimension), pos[0], pos[1], 0xFFF4F4F5);
			}
			if (!ruhe) {
				MobRadar.zeichnen(g, font, player);
			}
			HudMehr.zeichnen(g, mc, player, ruhe);
			HolBot.zeichnen(g, mc);
			BasenSuche.zeichnen(g, mc, font);
			List<String> liste = listeZeilen();
			if (!liste.equals(letzteListe)) {
				letzteListe = liste;
				listeSeit = System.currentTimeMillis();
			}
			// einfach: die Liste kommt nur kurz, wenn du etwas an- oder ausschaltest
			if (!ruhe && Einstellungen.hilfenListe() && !liste.isEmpty() && (!einfach() || System.currentTimeMillis() - listeSeit < 5000)) {
				float[] pos = Einstellungen.listePos();
				block(g, font, liste, pos[0], pos[1], 0);
			}
		}

		if (HelferState.lebenWarnung && player.getHealth() <= Einstellungen.LEBEN_AB.wert() * 2 && player.isAlive()
				&& (player.tickCount / 10) % 2 == 0) {
			Stil.meldung(g, "WENIG LEBEN!", null, g.guiWidth() / 2F, g.guiHeight() / 2F - 40, 0xFFFF5555);
		}
	}

	/** Eigenes Fadenkreuz. Gibt false zurück, wenn das normale gezeichnet werden soll. */
	public static boolean fadenkreuz(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		int stil = Einstellungen.fadenkreuz();
		if (stil == 0 || Sauber.an() || !Erlaubt.hier(mc)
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
			if (hack.istAn() && !hack.id().equals("info") && !hack.id().equals("esp_pfeile") && !hack.kategorie().equals(Hacks.AUSSEHEN)) {
				zeilen.add(hack.name());
			}
		}
		zeilen.sort(java.util.Comparator.comparingInt((String z) -> -Stil.breite(z)));
		if (Einstellungen.UEBERSICHT.wert() == 0 && zeilen.size() > 6) { // einfach: nicht den halben Rand vollschreiben
			int mehr = zeilen.size() - 5;
			zeilen = new ArrayList<>(zeilen.subList(0, 5));
			zeilen.add("+ " + mehr + " weitere");
		}
		return zeilen;
	}

	private static final int ZEILE = 13;

	/** Breite und Höhe eines Blocks aus Zeilen. */
	public static int[] groesse(Font font, List<String> zeilen) {
		int breite = 0;
		for (String zeile : zeilen) {
			breite = Math.max(breite, Stil.breite(zeile));
		}
		return HelferMenu.ruhig() ? new int[] {breite + 24, zeilen.size() * ZEILE + 6} : new int[] {breite + 14, zeilen.size() * ZEILE};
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
		int n = 0;
		if (HelferMenu.ruhig()) { // eine ruhige Karte statt einzelner Streifen
			if (!zeilen.isEmpty()) {
				Stil.rund(g, ecke[0], y, ecke[0] + groesse[0], y + groesse[1], 8, 0xE0171916);
			}
			for (String zeile : zeilen) {
				float zy = y + 3 + n * ZEILE;
				if (farbe == 0) {
					Stil.rund(g, ecke[0] + 8, zy + 5, ecke[0] + 11, zy + 8, 1.5F, HelferMenu.AKZENT);
				}
				Stil.text(g, zeile, ecke[0] + (farbe == 0 ? 16 : 11), zy + 3, farbe == 0 || farbe == 0xFFF4F4F5 ? n == 0 || farbe == 0 ? 0xFFE9EBE6 : 0xFFB4B8AF : farbe);
				n++;
			}
			besetzt(ecke[0], ecke[1], ecke[0] + groesse[0], ecke[1] + groesse[1]);
			return new int[] {ecke[0], ecke[1], groesse[0], groesse[1]};
		}
		for (String zeile : zeilen) {
			int breite = Stil.breite(zeile) + 12;
			int x = rechts ? ecke[0] + groesse[0] - breite : ecke[0];
			// Nach unten hin langsam in die zweite Farbe übergehen
			int f = farbe != 0 ? farbe : Stil.mischen(Stil.mischen(HelferMenu.AKZENT, HelferMenu.AKZENT2, (float) n / Math.max(1, zeilen.size() - 1)),
					0xFFFFFFFF, 0.25F);
			if (rechts) {
				Stil.verlauf(g, x - 2, y, x + breite, y + ZEILE, 0, 0x90101014, 0xE0101014);
			} else {
				Stil.verlauf(g, x, y, x + breite + 2, y + ZEILE, 0, 0xE0101014, 0x90101014);
			}
			int strich = rechts ? x + breite - 2 : x;
			g.fill(strich, y, strich + 2, y + ZEILE, f);
			Stil.text(g, zeile, rechts ? x + 4 : x + 7, y + 3, f);
			y += ZEILE;
			n++;
		}
		besetzt(ecke[0], ecke[1], ecke[0] + groesse[0], ecke[1] + groesse[1]);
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

	/** Wo in diesem Bild schon Schilder sind {x1, y1, x2, y2}: neue rutschen nach oben, damit man alle lesen kann. */
	private static final List<float[]> BELEGT = new ArrayList<>();

	/** Ein Schild, das gezeichnet werden will. Kleiner Rang = wichtiger. */
	private record Wunsch(double rang, String text, Runnable zeichnen) {
	}

	private static final List<Wunsch> WUENSCHE = new ArrayList<>();
	/** Wie weit der zuletzt mit {@link #projizieren} umgerechnete Ort weg ist (alle Schilder rechnen direkt vorher um). */
	private static double letzteTiefe;

	private static double letzteX, letzteY;

	/** Übersicht „einfach“: Namen und kräftige Farben nur da, wo man hinschaut. */
	static boolean einfach() {
		return Einstellungen.UEBERSICHT.wert() == 0;
	}

	/** Wie nah ein Ort im Bild am Fadenkreuz ist: 1 = man schaut hin, 0 = weit daneben, dazwischen weich. */
	static float fokus(double x, double y) {
		Minecraft mc = Minecraft.getInstance();
		double b = mc.getWindow().getGuiScaledWidth() / 2.0, h = mc.getWindow().getGuiScaledHeight() / 2.0;
		return (float) Math.max(0, Math.min(1, 1 - (Math.hypot(x - b, y - h) / h - 0.18) / 0.22));
	}

	/** Beim Schleichen: diese Schilder immer zeigen, egal wohin man schaut. */
	static boolean alleSchilder;

	/**
	 * Schild anmelden. {@code gewicht}: so viel zählt die Entfernung (Spieler wenig, Blocknamen viel). In „einfach“ sind
	 * nur Spieler, Basen und der Weg immer beschriftet, alles andere erst, wenn man hinschaut.
	 */
	private static void wunsch(double gewicht, String text, Runnable zeichnen) {
		if (alleSchilder) {
			WUENSCHE.add(new Wunsch(-0.5, text, zeichnen));
			return;
		}
		double rang = Math.max(1, letzteTiefe) * gewicht;
		if (einfach()) {
			float f = fokus(letzteX, letzteY);
			if (gewicht > 0.36 && f < 0.5F) {
				return;
			}
			rang *= 1 - 0.8 * f;
		}
		WUENSCHE.add(new Wunsch(rang, text, zeichnen));
	}

	/** Damit es übersichtlich bleibt, wenn vieles an ist: nur die wichtigsten Schilder, von jedem Text nur das nächste. */
	private static void schilderZeichnen() {
		int hoechstens = Einstellungen.UEBERSICHT_SCHILDER[Einstellungen.UEBERSICHT.wert()];
		WUENSCHE.sort(Comparator.comparingDouble(Wunsch::rang));
		java.util.Set<String> da = new java.util.HashSet<>();
		int n = 0;
		for (Wunsch w : WUENSCHE) {
			if (n >= hoechstens && w.rang() >= 0) {
				break;
			}
			if (w.rang() >= 0 && Einstellungen.UEBERSICHT.wert() < 2 && !da.add(w.text())) {
				continue;
			}
			w.zeichnen().run();
			n++;
		}
		WUENSCHE.clear();
	}

	/** Wo die festen Anzeigen am Rand sind (aus dem letzten Bild): dort kommt kein Schild und kein Pfeil-Text hin. */
	private static final List<float[]> FEST = new ArrayList<>();
	private static final List<float[]> FEST_NEU = new ArrayList<>();

	static void besetzt(float x1, float y1, float x2, float y2) {
		FEST_NEU.add(new float[] {x1, y1, x2, y2});
	}

	/** Schilder ganz auf dem Bildschirm halten. */
	private static float imBild(GuiGraphicsExtractor g, float x, float b) {
		return Math.max(2, Math.min(g.guiWidth() - b - 2, x));
	}

	/** Freie Höhe für ein Schild (Oberkante). NaN, wenn in der Nähe kein Platz ist. */
	private static float frei(float x, float y, float b, float h, float hoechstens) {
		float start = y;
		for (int versuch = 0; versuch < 12; versuch++) {
			float neu = y;
			for (float[] r : BELEGT) {
				if (x < r[2] && x + b > r[0] && y < r[3] && y + h > r[1]) {
					neu = Math.min(neu, r[1] - h - 1.5F);
				}
			}
			if (neu == y) {
				for (float[] r : FEST) {
					if (x < r[2] && x + b > r[0] && y < r[3] && y + h > r[1]) {
						return Float.NaN;
					}
				}
				BELEGT.add(new float[] {x, y, x + b, y + h});
				return y;
			}
			y = neu;
			if (start - y > hoechstens) {
				break;
			}
		}
		return Float.NaN;
	}

	private static void kasten(GuiGraphicsExtractor g, float x, float y, float b, float h, int farbe) {
		Stil.rund(g, x, y, x + b, y + h, 4.5F, HelferMenu.ruhig() ? 0xE0171916 : 0xDC0E0E13);
		Stil.verlauf(g, x, y, x + b, y + h, 4.5F, Stil.deck(farbe, 0.22F), Stil.deck(farbe, 0.03F));
		Stil.rahmen(g, x, y, x + b, y + h, 4.5F, Stil.deck(farbe, 0.65F));
	}

	/** Schild an einem Ort der Welt: Raute am Punkt, Stiel, Kasten mit Titel und kleiner Zeile. */
	static void schild(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ort, int farbe, String titel, String zeile) {
		double[] p = projizieren(g, mc, ort);
		if (p == null) {
			return;
		}
		float x = (float) p[0], y = (float) p[1];
		float b = Math.max(Stil.breite(titel, 8.8F, true), zeile == null ? 0 : Stil.breite(zeile, 6.8F, false)) + 14;
		float h = zeile == null ? 15 : 23;
		Leinwand.raute(x, y, 2.6, einfach() ? Stil.deck(farbe, 0.5F + 0.5F * fokus(x, y)) : farbe);
		wunsch(titel.startsWith("Weg") ? 0.05 : titel.startsWith("BASE") ? 0.2 : titel.startsWith("Base") ? 0.35 : 0.8, titel,
				() -> schildJetzt(g, x, y, b, h, farbe, titel, zeile));
	}

	private static void schildJetzt(GuiGraphicsExtractor g, float x, float y, float b, float h, int farbe, String titel, String zeile) {
		float links = imBild(g, x - b / 2, b), mitte = links + b / 2;
		float oben = frei(links, y - 14 - h, b, h, 60);
		if (Float.isNaN(oben)) {
			return;
		}
		Leinwand.linie(x, y - 4, x, oben + h, 0.8, Stil.deck(farbe, 0.9F), Stil.deck(farbe, 0.5F));
		kasten(g, links, oben, b, h, farbe);
		Stil.mitte(g, titel, mitte, oben + 4.4F, 8.8F, true, Stil.mischen(farbe, 0xFFFFFFFF, 0.35F));
		if (zeile != null) {
			Stil.mitte(g, zeile, mitte, oben + 14F, 6.8F, false, 0xFFD0D0D8);
		}
	}

	/** Weit weg: nur Raute und kleiner Name. */
	static void schildKlein(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ort, int farbe, String name) {
		double[] p = projizieren(g, mc, ort);
		if (p != null) {
			Leinwand.raute(p[0], p[1], einfach() ? 1.3 : 1.8, einfach() ? Stil.deck(farbe, 0.4F + 0.6F * fokus(p[0], p[1])) : farbe);
			wunsch(2.5, name, () -> kleinJetzt(g, name, p[0], p[1] - 8, farbe));
		}
	}

	/** Name über einem umrandeten Block. */
	static void blockName(GuiGraphicsExtractor g, Minecraft mc, net.minecraft.core.BlockPos pos, String name, int farbe) {
		double[] s = projizieren(g, mc, Vec3.atCenterOf(pos).add(0, 0.7, 0));
		if (s != null) {
			kleinText(g, null, name, s[0], s[1] - 5, farbe);
		}
	}

	/**
	 * Kleine Karte über einem Punkt am Bildschirm (x = Mitte, y = Unterkante): optional Item-Bild links, Titel, kleine
	 * Zeile darunter, optional Balken (0–1) ganz unten.
	 */
	static void karte(GuiGraphicsExtractor g, Font font, double x, double y, int farbe, String titel, String zeile,
			net.minecraft.world.item.ItemStack bild, float balken, int balkenFarbe) {
		wunsch(balken >= 0 ? 0.15 : bild != null ? 0.7 : 0.4, titel, () -> karteJetzt(g, x, y, farbe, titel, zeile, bild, balken, balkenFarbe));
	}

	private static void karteJetzt(GuiGraphicsExtractor g, double x, double y, int farbe, String titel, String zeile,
			net.minecraft.world.item.ItemStack bild, float balken, int balkenFarbe) {
		boolean mitBild = bild != null && !bild.isEmpty();
		float links = mitBild ? 18 : 6;
		float b = links + Math.max(Stil.breite(titel, 8F, true), zeile == null ? 0 : Stil.breite(zeile, 6.6F, false)) + 7;
		float h = (zeile == null ? 14 : 20) + (balken >= 0 ? 4 : 0);
		if (mitBild) {
			h = Math.max(h, 16);
		}
		float x0 = imBild(g, (float) x - b / 2, b);
		float y0 = frei(x0, (float) y - h, b, h, 50);
		if (Float.isNaN(y0)) {
			return;
		}
		kasten(g, x0, y0, b, h, farbe);
		if (mitBild) {
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(x0 + 4, y0 + (h - 12) / 2);
			pose.scale(0.75F, 0.75F);
			g.item(bild, 0, 0);
			pose.popMatrix();
		}
		Stil.text(g, titel, x0 + links, y0 + (zeile == null ? (h - 6) / 2 : 4F), 8F, true, Stil.mischen(farbe, 0xFFFFFFFF, 0.45F));
		if (zeile != null) {
			Stil.text(g, zeile, x0 + links, y0 + 12.2F, 6.6F, false, 0xFFC8C8D0);
		}
		if (balken >= 0) {
			float bx = x0 + links, bw = b - links - 7, by = y0 + h - 5;
			Stil.rund(g, bx, by, bx + bw, by + 2, 1, 0xFF33333D);
			if (balken > 0.02F) {
				Stil.rund(g, bx, by, bx + bw * Math.min(1F, balken), by + 2, 1, balkenFarbe);
			}
		}
	}

	/** Schild am Ziel der Flugbahn: immer da, egal wie voll es ist. */
	static void zielKarte(GuiGraphicsExtractor g, Minecraft mc, Vec3 ort, int farbe, String titel, String zeile) {
		double[] b = projizieren(g, mc, ort);
		if (b != null) {
			WUENSCHE.add(new Wunsch(-1, "ziel:" + titel, () -> karteJetzt(g, b[0], b[1], farbe, titel, zeile, null, -1, 0)));
		}
	}

	/** Kleiner Name auf dunklem Grund (Blöcke, Mobs, weite Bauwerke), Mitte bei x/y. Fällt weg, wenn kein Platz ist. */
	static void kleinText(GuiGraphicsExtractor g, Font font, String text, double x, double y, int farbe) {
		wunsch(1.5, text, () -> kleinJetzt(g, text, x, y, farbe));
	}

	private static void kleinJetzt(GuiGraphicsExtractor g, String text, double x, double y, int farbe) {
		float b = Stil.breite(text, 6.8F, true) + 7;
		float x0 = imBild(g, (float) x - b / 2, b);
		float y0 = frei(x0, (float) y - 5.5F, b, 11, 36);
		if (!Float.isNaN(y0)) {
			Stil.rund(g, x0, y0, x0 + b, y0 + 11, 3.5F, 0xB80E0E13);
			Stil.text(g, text, x0 + 3.5F, y0 + 3F, 6.8F, true, Stil.mischen(farbe, 0xFFFFFFFF, 0.25F) | 0xFF000000);
		}
	}

	// ---------------------------------------------------------------- Pfeile

	private record Pfeil(double winkel, int farbe, String text, float deck, int rang, double weit) {
	}

	private static final List<Pfeil> PFEILE = new ArrayList<>();

	/**
	 * Pfeil um das Fadenkreuz, der zu einem Ort zeigt. Gesammelt und am Ende zusammen gezeichnet (siehe unten).
	 * {@code rang}: 0 Spieler und Basen, 1 Mobs, 2 Truhen, Items und Blöcke, 3 Bauwerke und Spuren.
	 */
	static void pfeil(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ziel, int farbe, String text, int rang) {
		double[] k = kameraRaum(mc, ziel);
		double rechts = k[0], oben = k[1];
		if (k[2] < 0 && Math.abs(rechts) < 0.01 && Math.abs(oben) < 0.01) {
			rechts = 1; // genau hinter dir
		}
		if (einfach()) { // was man schon sieht, braucht keinen Pfeil
			double[] da = projizieren(g, mc, ziel);
			if (da != null && da[0] > 0 && da[1] > 0 && da[0] < g.guiWidth() && da[1] < g.guiHeight()) {
				return;
			}
		}
		// Schaust du hin, blendet er weich aus
		double daneben = k[2] > 0 ? Math.hypot(rechts, oben) / k[2] : 9;
		float deck = (float) Math.max(0, Math.min(1, (daneben - 0.06) / 0.08));
		if (deck > 0) {
			PFEILE.add(new Pfeil(Math.atan2(-oben, rechts), farbe, text, deck, rang, ziel.distanceTo(mc.player.position()))); // Bildschirm: y nach unten
		}
	}

	/** Alle Pfeile auf einem Ring. Zeigen zwei fast in dieselbe Richtung, kommt der zweite weiter nach außen. */
	private static void pfeileZeichnen(GuiGraphicsExtractor g) {
		float mx = g.guiWidth() / 2F, my = g.guiHeight() / 2F;
		List<Pfeil> da = new ArrayList<>();
		List<Integer> ringe = new ArrayList<>();
		List<float[]> texte = new ArrayList<>(FEST);
		texte.addAll(BELEGT); // nicht über Schilder schreiben
		PFEILE.sort(Comparator.comparingInt(Pfeil::rang).thenComparingDouble(Pfeil::weit));
		int hoechstens = Einstellungen.UEBERSICHT_PFEILE[Einstellungen.UEBERSICHT.wert()];
		if (einfach() && !PFEILE.isEmpty()) { // Truhen, Items, Blöcke, Spuren: nur ein Pfeil und nur, wenn es nichts Wichtigeres gibt
			int wichtig = (int) PFEILE.stream().filter(p -> p.rang() < 2).count();
			hoechstens = wichtig == 0 ? 1 : Math.min(hoechstens, wichtig);
		}
		for (Pfeil p : PFEILE.subList(0, Math.min(hoechstens, PFEILE.size()))) {
			int ring = 0;
			boolean wieder = true;
			while (wieder && ring < 6) {
				wieder = false;
				for (int i = 0; i < da.size(); i++) {
					double w = Math.abs(Mth.wrapDegrees(Math.toDegrees(da.get(i).winkel() - p.winkel())));
					if (ringe.get(i) == ring && w < 22) {
						ring++;
						wieder = true;
						break;
					}
				}
			}
			da.add(p);
			ringe.add(ring);
			double c = Math.cos(p.winkel()), s = Math.sin(p.winkel());
			double r = 26 + ring * 13;
			float sx = (float) (mx + c * r), sy = (float) (my + s * r);
			Leinwand.pfeilspitze(sx, sy, p.winkel(), 5.5, Stil.deck(p.farbe(), p.deck()));
			texte.add(new float[] {sx - 5, sy - 5, sx + 5, sy + 5}); // auf Pfeilen soll kein Text liegen
		}
		for (int i = 0; i < da.size(); i++) {
			Pfeil p = da.get(i);
			if (p.text() == null) {
				continue;
			}
			double c = Math.cos(p.winkel()), s = Math.sin(p.winkel()), r = 26 + ringe.get(i) * 13;
			// Text außen daneben; ist da schon einer, rutscht er nach oben oder unten weg
			float b = Stil.breite(p.text(), 6.8F, true) + 7, h = 11;
			float ax = (float) (mx + c * (r + 9)), ay = (float) (my + s * (r + 9));
			float x0 = c > 0.35 ? ax : c < -0.35 ? ax - b : ax - b / 2;
			float y0 = Math.abs(c) > 0.35 ? ay - h / 2 : s > 0 ? ay : ay - h;
			float schritt = s >= 0 ? 4 : -4;
			for (int v = 0; v < 30; v++) {
				boolean belegt = false;
				for (float[] t : texte) {
					belegt |= x0 < t[2] && x0 + b > t[0] && y0 < t[3] && y0 + h > t[1];
				}
				if (!belegt) {
					break;
				}
				y0 += schritt;
			}
			texte.add(new float[] {x0, y0, x0 + b, y0 + h});
			Stil.rund(g, x0, y0, x0 + b, y0 + h, 3.5F, Stil.deck(0xC80E0E13, p.deck()));
			Stil.text(g, p.text(), x0 + 3.5F, y0 + 3F, 6.8F, true, Stil.deck(Stil.mischen(p.farbe(), 0xFFFFFFFF, 0.3F), p.deck()));
		}
	}

	/** Strich mit Dicke (in GUI-Pixeln, mittig auf der Linie). */
	static void strich(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1, int farbe, double dicke) {
		Leinwand.linie(x0, y0, x1, y1, dicke, farbe, farbe);
	}

	/** Eigene Farbe je Block für die Umrandungen (Endertruhe dunkellila, Truhe braun …). */
	static int blockFarbe(net.minecraft.world.level.block.Block b) {
		String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
		return switch (id) {
			case "chest" -> 0xFFE0913F;
			case "trapped_chest" -> 0xFFD9452B;
			case "barrel" -> 0xFFC98A4B;
			case "ender_chest" -> 0xFFA855F7;
			case "hopper" -> 0xFF8C8C9A;
			case "piston", "sticky_piston", "piston_head" -> 0xFF9DBA55;
			case "obsidian", "crying_obsidian" -> 0xFF8455C8;
			case "beacon" -> 0xFF55FFFF;
			case "enchanting_table" -> 0xFFCC3355;
			case "anvil", "chipped_anvil", "damaged_anvil" -> 0xFF9098A8;
			case "furnace", "blast_furnace", "smoker" -> 0xFFB0B0B0;
			case "brewing_stand" -> 0xFFE0C040;
			case "respawn_anchor" -> 0xFFB040FF;
			case "spawner" -> 0xFF2DD4BF;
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

	/** Umrandet einen Block in seiner echten Form, sichtbar durch Wände. Doppeltruhen werden ein Kasten. */
	static void blockRahmen(GuiGraphicsExtractor g, Minecraft mc, net.minecraft.core.BlockPos pos, int farbe) {
		var zustand = mc.level.getBlockState(pos);
		if (zustand.getBlock() instanceof net.minecraft.world.level.block.ChestBlock
				&& zustand.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
			var andere = pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(zustand));
			if (mc.level.getBlockState(andere).is(zustand.getBlock())) {
				if (zustand.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.RIGHT) {
					Leinwand.kasten(form(mc, pos).minmax(form(mc, andere)), farbe, false);
				}
				return; // die linke Hälfte zeichnet die rechte mit
			}
		}
		Leinwand.kasten(form(mc, pos), farbe, false);
	}

	/** Block mit kräftigem Rahmen (Ziel der Flugbahn), auch in „einfach“ nie blass. */
	static void blockRahmenStark(Minecraft mc, net.minecraft.core.BlockPos pos, int farbe) {
		Leinwand.kasten(form(mc, pos).inflate(0.004), farbe, true);
	}

	private static net.minecraft.world.phys.AABB form(Minecraft mc, net.minecraft.core.BlockPos pos) {
		var form = mc.level.getBlockState(pos).getShape(mc.level, pos);
		return form.isEmpty() ? new net.minecraft.world.phys.AABB(pos) : form.bounds().move(pos);
	}

	/** Umrandet einen Mob oder Spieler in der Welt (nur die Ecken, innen zart gefüllt). */
	static void kastenRahmen(GuiGraphicsExtractor g, Minecraft mc, net.minecraft.world.phys.AABB k, int farbe) {
		Leinwand.kasten(k, farbe, true);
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
		letzteTiefe = tiefe;
		letzteX = letzteY = -1000;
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
		letzteX = px;
		letzteY = py;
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
		float f = einfach() ? fokus(b[0], b[1]) : 1;
		if (f > 0) {
			Leinwand.fleck(b[0], b[1], 9, 9, 0.1, Stil.deck(farbe, 0.4F * f));
		}
		Leinwand.raute(b[0], b[1], 1.8 + 1.2 * f, Stil.deck(farbe, 0.45F + 0.55F * f));
		int entfernung = (int) Math.round(ziel.distanceTo(mc.gameRenderer.mainCamera().position()));
		if (entfernung <= maxEntfernungFuerText) {
			karte(g, font, b[0], b[1] - 7, farbe, name, entfernung + " m", null, -1, 0);
		}
	}
}
