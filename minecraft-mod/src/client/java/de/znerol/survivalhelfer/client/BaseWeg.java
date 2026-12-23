package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Weg zur Base (seit 1.39.0): Für die nächste Base ab einer einstellbaren Punktzahl sucht er den einfachsten Weg –
 * am liebsten durch Luft, Höhlen und schon gegrabene Gänge, Graben nur wo es nicht anders geht. Gezeichnet als Linie,
 * Blöcke, die du abbauen müsstest, sind rot markiert. Gerechnet wird verteilt über mehrere Ticks, damit nichts ruckelt.
 */
final class BaseWeg {
	private static final int PRO_TICK = 4000;
	private static final int MAX_KNOTEN = 250_000;
	/** Suche ohne Ergebnis (zu weit, zugebaut): dann wenigstens die Luftlinie zeigen. */
	private static boolean keinWeg;
	/** Wie stark die Suche aufs Ziel drängt; wird bei einem Fehlschlag erhöht (schneller, Weg etwas schlechter). */
	private static long gier = 13;
	private static BlockPos sucheStart;

	private static List<BlockPos> weg = List.of();
	private static List<BlockPos> graben = List.of();
	/** Wohin der Weg führt: eine Base oder ein Bauwerk. */
	private record Ziel(String name, Vec3 mitte) {
		boolean gleich(Ziel o) {
			return o != null && o.name.equals(name) && o.mitte.distanceToSqr(mitte) < 16 * 16;
		}
	}

	private static Ziel ziel;

	/** Wege-Ziele: id (Anfang des Bauwerk-Namens) → Name in der Liste. */
	static final String[][] ZIELE = {{"base", "Basen (ab den Punkten oben)"}, {"Verlies", "Verliese (mit oder ohne Spawner)"},
			{"Vergrabener Schatz", "Vergrabener Schatz"}, {"Trial Chamber", "Trial Chamber"}, {"Ruined Portal", "Ruined Portal"},
			{"Wüstentempel", "Wüstentempel"}, {"Dschungeltempel", "Dschungeltempel"}, {"Dorf", "Dorf"},
			{"Plünderer-Außenposten", "Plünderer-Außenposten"}, {"Mine", "Mine"}, {"Stronghold", "Stronghold"},
			{"Antike Stadt", "Antike Stadt"}, {"Ozeanmonument", "Ozeanmonument"}, {"Ruine", "Ozean-Ruine"},
			{"Netherfestung", "Netherfestung"}, {"Bastion", "Bastion"}, {"Endstadt", "Endstadt"}};
	private static final Map<String, Einstellungen.Zahl> ZIEL_ZAHL = new HashMap<>();

	static Einstellungen.Zahl zielZahl(String id) {
		return ZIEL_ZAHL.computeIfAbsent(id, i -> new Einstellungen.Zahl("weg_" + i.toLowerCase(java.util.Locale.ROOT)
				.replaceAll("[^a-z0-9]+", "_"), 0, 1, i.equals("base") || i.equals("Verlies") || i.equals("Vergrabener Schatz") ? 1 : 0));
	}

	/** Soll für dieses Bauwerk ein Weg gesucht (und es deshalb auch angezeigt) werden? */
	static boolean zielAn(String bauwerk) {
		if (Einstellungen.BASE_WEG_AB.wert() == 0) {
			return false;
		}
		for (String[] z : ZIELE) {
			if (!z[0].equals("base") && bauwerk.startsWith(z[0]) && zielZahl(z[0]).an()) {
				return true;
			}
		}
		return false;
	}

	/** Führt der Weg gerade dorthin? */
	static boolean istZiel(Vec3 ort) {
		return ziel != null && !weg.isEmpty() && ziel.mitte().distanceToSqr(ort) < 1;
	}

	/** Haken-Liste „Weg zu …“ für die Base-ESP-Kachel. */
	static List<KachelOptionen.Option> liste() {
		List<KachelOptionen.Option> l = new ArrayList<>();
		for (String[] z : ZIELE) {
			l.add(new KachelOptionen.Schalter("Weg zu: " + z[1], "Grüne Linie zum nächsten Ziel dieser Art (das nächste von allen "
					+ "angehakten Zielen gewinnt). Angehakte Bauwerke werden auch immer angezeigt.", zielZahl(z[0])::an,
					an -> zielZahl(z[0]).setzen(an ? 1 : 0)));
		}
		return l;
	}
	private static BlockPos startVorher;
	private static int pause;

	// laufende Suche
	private static PriorityQueue<long[]> offen;
	private static Map<Long, Long> herkunft;
	private static Map<Long, Integer> kosten;
	private static BlockPos sucheZiel;
	private static int knoten;

	private BaseWeg() {
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		int ab = Einstellungen.BASE_WEG_AB.wert();
		if (!HelferState.baseEsp || ab == 0 || p == null || level == null || !Erlaubt.hier(mc)) {
			vergessen();
			return;
		}
		if (offen != null) {
			weiterSuchen(level);
			return;
		}
		if (--pause > 0) {
			return;
		}
		pause = 20;
		Ziel beste = null;
		if (zielZahl("base").an()) {
			for (BaseEsp.Base b : BaseEsp.basen()) {
				if (b.punkte() >= ab && (beste == null || b.mitte().distanceToSqr(p.position()) < beste.mitte().distanceToSqr(p.position()))) {
					beste = new Ziel("Base (" + b.punkte() + " Punkte)", b.mitte());
				}
			}
		}
		for (BaseEsp.Struktur st : BaseEsp.sichtbareStrukturen()) {
			if (zielAn(st.name()) && (beste == null || st.mitte().distanceToSqr(p.position()) < beste.mitte().distanceToSqr(p.position()))) {
				beste = new Ziel(st.name(), st.mitte());
			}
		}
		if (beste == null) {
			weg = List.of();
			graben = List.of();
			ziel = null;
			return;
		}
		BlockPos start = p.blockPosition();
		boolean neu = !beste.gleich(ziel);
		if (!neu && startVorher != null && start.distManhattan(startVorher) < 6 && !weg.isEmpty()) {
			return; // noch aktuell
		}
		if (neu) {
			weg = List.of(); // nicht mehr den Weg zum alten Ziel zeigen
			graben = List.of();
			keinWeg = false;
		}
		ziel = beste;
		startVorher = start;
		sucheZiel = BlockPos.containing(beste.mitte());
		gier = 13;
		sucheAnfangen(start);
	}

	private static void sucheAnfangen(BlockPos start) {
		sucheStart = start;
		offen = new PriorityQueue<>((a, b) -> Long.compare(a[1], b[1]));
		herkunft = new HashMap<>();
		kosten = new HashMap<>();
		knoten = 0;
		long s = start.asLong();
		kosten.put(s, 0);
		offen.add(new long[] {s, schaetzung(start, sucheZiel)});
	}

	private static void vergessen() {
		weg = List.of();
		graben = List.of();
		ziel = null;
		offen = null;
	}

	private static long schaetzung(BlockPos a, BlockPos b) {
		// leicht übergewichtet: schneller, Weg fast so gut
		return (long) ((Math.abs(a.getX() - b.getX()) + Math.abs(a.getY() - b.getY()) + Math.abs(a.getZ() - b.getZ())) * gier);
	}

	private static void weiterSuchen(ClientLevel level) {
		int graben = Einstellungen.BASE_WEG_GRABEN.wert();
		for (int i = 0; i < PRO_TICK; i++) {
			if (offen.isEmpty() || knoten++ > MAX_KNOTEN) {
				if (gier < 100 && sucheStart != null) {
					gier *= 3; // noch einmal, diesmal gieriger (durch Fels sonst zu viele Möglichkeiten)
					sucheAnfangen(sucheStart);
					return;
				}
				offen = null; // kein Weg gefunden – alten behalten, sonst Luftlinie
				keinWeg = weg.isEmpty();
				return;
			}
			long jetzt = offen.poll()[0];
			BlockPos pos = BlockPos.of(jetzt);
			if (pos.distManhattan(sucheZiel) <= 2) {
				fertig(level, jetzt);
				return;
			}
			int g = kosten.get(jetzt);
			for (BlockPos n : nachbarn(pos)) {
				int c = schritt(level, pos, n, graben);
				if (c < 0) {
					continue;
				}
				long nl = n.asLong();
				int ng = g + c;
				if (ng < kosten.getOrDefault(nl, Integer.MAX_VALUE)) {
					kosten.put(nl, ng);
					herkunft.put(nl, jetzt);
					offen.add(new long[] {nl, ng + schaetzung(n, sucheZiel)});
				}
			}
		}
	}

	private static List<BlockPos> nachbarn(BlockPos pos) {
		List<BlockPos> l = new ArrayList<>(14);
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos n = pos.relative(d);
			l.add(n);
			l.add(n.above());
			l.add(n.below());
		}
		l.add(pos.above());
		l.add(pos.below());
		return l;
	}

	/** Kosten eines Schritts (×10), -1 = geht nicht. Laufen billig, Graben teuer, Lava nie. */
	private static int schritt(ClientLevel level, BlockPos von, BlockPos nach, int grabKosten) {
		int c = 10;
		if (nach.getY() != von.getY()) {
			c += 3;
		}
		for (BlockPos b : new BlockPos[] {nach, nach.above()}) {
			BlockState s = level.getBlockState(b);
			if (s.is(Blocks.LAVA) || s.is(Blocks.BEDROCK) || s.is(Blocks.BARRIER) || s.getDestroySpeed(level, b) < 0) {
				return -1;
			}
			if (!s.getFluidState().isEmpty()) {
				c += 8;
			} else if (!GrabSpuren.frei(s)) {
				float hart = s.getDestroySpeed(level, b);
				c += grabKosten * 10 + (int) Math.min(hart * 3, 120); // Obsidian ist viel teurer als Erde
			}
		}
		// in der Luft ohne Boden (nicht beim Runterfallen): bauen/hochstapeln nötig
		if (nach.getY() >= von.getY() && GrabSpuren.frei(level.getBlockState(nach.below())) && level.getBlockState(nach.below()).getFluidState().isEmpty()) {
			c += 25;
		}
		// Schon gegrabene Gänge sind der unauffälligste Weg
		if (GrabSpuren.anSpur(nach)) {
			c -= 4;
		}
		return Math.max(c, 4);
	}

	private static void fertig(ClientLevel level, long ende) {
		List<BlockPos> w = new ArrayList<>();
		Long k = ende;
		while (k != null) {
			w.add(BlockPos.of(k));
			k = herkunft.get(k);
		}
		Collections.reverse(w);
		List<BlockPos> g = new ArrayList<>();
		for (BlockPos b : w) {
			for (BlockPos x : new BlockPos[] {b, b.above()}) {
				BlockState s = level.getBlockState(x);
				if (!GrabSpuren.frei(s) && s.getFluidState().isEmpty()) {
					g.add(x);
				}
			}
		}
		weg = w;
		graben = g;
		offen = null;
		keinWeg = false;
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.baseEsp || mc.player == null || ziel == null) {
			return;
		}
		Vec3 ich = mc.player.position();
		if (weg.isEmpty()) {
			luftlinie(g, mc, font, ich);
			return;
		}
		// ab dem Wegpunkt, der dir am nächsten ist (den Teil hinter dir nicht mehr zeigen)
		int start = 0;
		double nah = Double.MAX_VALUE;
		for (int i = 0; i < weg.size(); i++) {
			double d = Vec3.atBottomCenterOf(weg.get(i)).distanceToSqr(ich);
			if (d < nah) {
				nah = d;
				start = i;
			}
		}
		double[] vorher = null;
		int n = weg.size();
		for (int i = start; i < n; i++) {
			BlockPos b = weg.get(i);
			double[] jetzt = HelferHud.projizieren(g, mc, Vec3.atBottomCenterOf(b).add(0, 0.15, 0));
			if (vorher != null && jetzt != null) {
				// Farbverlauf grün → türkis zum Ziel hin, nah dicker
				float t = (float) (i - start) / Math.max(1, n - start);
				int farbe = 0xFF000000 | mischen(0x55FF55, 0x55DDFF, t);
				int dicke = jetzt[2] < 12 ? 3 : jetzt[2] < 40 ? 2 : 1;
				HelferHud.strich(g, vorher[0], vorher[1], jetzt[0], jetzt[1], 0x66000000, dicke + 2);
				HelferHud.strich(g, vorher[0], vorher[1], jetzt[0], jetzt[1], farbe, dicke);
				// alle 6 Schritte ein kleiner Pfeil in Laufrichtung
				if ((i - start) % 6 == 3 && jetzt[2] < 60) {
					double w = Math.atan2(jetzt[1] - vorher[1], jetzt[0] - vorher[0]);
					double mx = (vorher[0] + jetzt[0]) / 2, my = (vorher[1] + jetzt[1]) / 2;
					for (int s : new int[] {1, -1}) {
						HelferHud.strich(g, mx + Math.cos(w) * 3, my + Math.sin(w) * 3, mx + Math.cos(w + s * 2.4) * 4, my + Math.sin(w + s * 2.4) * 4,
								0xFFFFFFFF, 1);
					}
				}
			}
			vorher = jetzt;
		}
		for (BlockPos b : graben) {
			if (Vec3.atCenterOf(b).distanceToSqr(ich) < 40 * 40) {
				HelferHud.blockRahmen(g, mc, b, 0xFFFF5555);
			}
		}
		int meter = (int) Math.sqrt(ziel.mitte().distanceToSqr(ich));
		HelferHud.schild(g, mc, font, ziel.mitte(), 0xFF55FF55, "Weg: " + ziel.name(),
				meter + " m · " + (n - start) + " Schritte · " + graben.size() + " Blöcke graben");
	}

	/** Noch kein Weg (wird gesucht oder keiner gefunden): gestrichelte Linie direkt zum Ziel. */
	private static void luftlinie(GuiGraphicsExtractor g, Minecraft mc, Font font, Vec3 ich) {
		Vec3 ziel3 = ziel.mitte();
		Vec3 r = ziel3.subtract(ich);
		double laenge = r.length();
		int farbe = keinWeg ? 0xFFFFAA33 : 0xFF55FF55;
		double[] vorher = null;
		for (int i = 0; i <= 40; i++) {
			double t = Math.min(1, (2 + i * 1.5) / Math.max(laenge, 1)); // erst 2 m vor dir, dann alle 1,5 m
			double[] jetzt = HelferHud.projizieren(g, mc, ich.add(r.scale(t)).add(0, 0.15, 0));
			if (vorher != null && jetzt != null && i % 2 == 1) {
				HelferHud.strich(g, vorher[0], vorher[1], jetzt[0], jetzt[1], 0x66000000, 4);
				HelferHud.strich(g, vorher[0], vorher[1], jetzt[0], jetzt[1], farbe, 2);
			}
			vorher = jetzt;
			if (t >= 1) {
				break;
			}
		}
		HelferHud.schild(g, mc, font, ziel3, farbe, "Weg: " + ziel.name(),
				(int) laenge + " m · " + (keinWeg ? "kein Weg gefunden – Luftlinie" : "Weg wird gesucht …"));
	}

	private static int mischen(int a, int b, float t) {
		int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
		int gr = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | gr << 8 | bl;
	}
}
