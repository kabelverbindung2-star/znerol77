package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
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
 * Blöcke, die du abbauen müsstest, sind rot markiert. Gerechnet wird in einem eigenen Faden neben dem Spiel, damit nichts ruckelt.
 */
final class BaseWeg {
	private static final int MAX_KNOTEN = 250_000;
	/** Suche ohne Ergebnis (zu weit, zugebaut): dann wenigstens die Luftlinie zeigen. */
	private static boolean keinWeg;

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
			{"Antike Stadt", "Antike Stadt"}, {"Ozeanmonument", "Ozeanmonument"}, {"Ozean-Ruine", "Ozean-Ruine"},
			{"Schiffswrack", "Schiffswrack"}, {"Waldanwesen", "Waldanwesen"}, {"Hexenhütte", "Hexenhütte"}, {"Iglu", "Iglu"},
			{"Pfadruine", "Pfadruine (Trail Ruins)"}, {"Wüstenbrunnen", "Wüstenbrunnen"},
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

	private static Suche suche;
	private static long keinWegSeit;
	private static final java.util.concurrent.ExecutorService SUCHER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Weg-Suche");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});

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
		if (suche != null) {
			if (suche.da) {
				if (!suche.weg.isEmpty()) {
					ziel = suche.ziel;
					weg = suche.weg;
					glatt = glaetten(weg);
					graben = suche.graben;
				}
				if (suche.weg.isEmpty() && warLeicht) {
					weg = List.of(); // nur noch Wege mit zu viel Graben: nichts zeigen
					graben = List.of();
					ziel = null;
				}
				keinWeg = weg.isEmpty(); // keiner gefunden: alten behalten, sonst Luftlinie
				keinWegSeit = System.currentTimeMillis();
				gefundenUm = keinWegSeit;
				suche = null;
			}
			return;
		}
		if (--pause > 0) {
			return;
		}
		pause = 20;
		List<Ziel> moeglich = new ArrayList<>();
		if (zielZahl("base").an()) {
			for (BaseEsp.Base b : BaseEsp.basen()) {
				if (b.punkte() >= ab) {
					moeglich.add(new Ziel("Base (" + b.punkte() + " Punkte)", b.mitte()));
				}
			}
		}
		for (BaseEsp.Struktur st : BaseEsp.sichtbareStrukturen()) {
			if (zielAn(st.name())) {
				moeglich.add(new Ziel(st.name(), st.mitte()));
			}
		}
		if (moeglich.isEmpty()) {
			weg = List.of();
			graben = List.of();
			ziel = null;
			return;
		}
		moeglich.sort(java.util.Comparator.comparingDouble(z -> z.mitte().distanceToSqr(p.position())));
		boolean leicht = Einstellungen.WEG_LEICHT.an();
		BlockPos start = p.blockPosition();
		boolean neu = !moeglich.get(0).gleich(naechstes) || leicht != warLeicht;
		if (!neu && startVorher != null) {
			if (!weg.isEmpty() && System.currentTimeMillis() - gefundenUm < 30_000 && !zugebaut(level) && (start.distManhattan(startVorher) < 6 || aufDemWeg(start))) {
				return; // noch aktuell: du bist noch auf dem Weg
			}
			if (weg.isEmpty() && keinWeg && start.distManhattan(startVorher) < 24 && System.currentTimeMillis() - keinWegSeit < 20_000) {
				return; // gerade keiner gefunden: nicht gleich wieder alles absuchen
			}
		}
		if (neu) {
			weg = List.of(); // nicht mehr den Weg zum alten Ziel zeigen
			graben = List.of();
			keinWeg = false;
		}
		naechstes = moeglich.get(0);
		warLeicht = leicht;
		startVorher = start;
		if (!leicht || neu) {
			ziel = leicht ? null : naechstes; // bei „nur leichte Wege“ erst zeigen, wenn einer gefunden ist
		}
		// Nur leichte Wege: ist das nächste Ziel zu fest eingebaut, die nächsten paar auch probieren
		List<Ziel> ziele = List.copyOf(moeglich.subList(0, leicht ? Math.min(6, moeglich.size()) : 1));
		Suche s = new Suche(level, start, ziele, Einstellungen.BASE_WEG_GRABEN.wert(), leicht ? Einstellungen.WEG_LEICHT_BLOECKE.wert() : 0,
				GrabSpuren.kopie());
		suche = s;
		SUCHER.execute(s);
	}

	/** Das nächste Ziel bei der letzten Suche (geführt wird bei „nur leichte Wege“ vielleicht zu einem anderen). */
	private static Ziel naechstes;
	private static boolean warLeicht;

	private static long gefundenUm;

	/** Ist etwas auf dem Weg fest geworden, das beim Suchen noch frei war? */
	private static boolean zugebaut(ClientLevel level) {
		java.util.Set<BlockPos> geplant = new java.util.HashSet<>(graben);
		for (BlockPos b : weg) {
			if (!geplant.contains(b) && level.isLoaded(b)) {
				BlockState s = level.getBlockState(b);
				if (!GrabSpuren.frei(s) && s.getFluidState().isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean aufDemWeg(BlockPos ich) {
		for (BlockPos b : weg) {
			if (b.distManhattan(ich) <= 5) {
				return true;
			}
		}
		return false;
	}

	private static void vergessen() {
		weg = List.of();
		graben = List.of();
		ziel = null;
		naechstes = null;
		startVorher = null;
		if (suche != null) {
			suche.abbrechen = true;
			suche = null;
		}
	}

	/** Ein Weg wird neben dem Spiel gesucht (eigener Faden), damit dabei nichts ruckelt. Liest nur schon geladene Blöcke. */
	private static final class Suche implements Runnable {
		private final ClientLevel level;
		private final BlockPos start;
		private final List<Ziel> ziele;
		/** Weniger als so viele Blöcke abbauen, 0 = egal. */
		private final int unter;
		private Ziel ziel;
		private BlockPos hin;
		private final int grabKosten;
		private final Map<Long, List<GrabSpuren.Spur>> spuren;
		private Long2LongOpenHashMap herkunft;
		volatile boolean abbrechen;
		/** Ergebnis: fertig ist es, sobald {@code da} true ist. */
		private List<BlockPos> weg = List.of();
		private List<BlockPos> graben = List.of();
		volatile boolean da;

		Suche(ClientLevel level, BlockPos start, List<Ziel> ziele, int grabKosten, int unter, Map<Long, List<GrabSpuren.Spur>> spuren) {
			this.level = level;
			this.start = start;
			this.ziele = ziele;
			this.unter = unter;
			this.grabKosten = unter > 0 ? 60 : grabKosten; // so wenig graben wie möglich
			this.spuren = spuren;
		}

		@Override
		public void run() {
			try {
				// erst sorgfältig, dann gieriger (durch Fels gibt es sonst zu viele Möglichkeiten)
				for (Ziel z : ziele) {
					ziel = z;
					hin = BlockPos.containing(z.mitte());
					for (int gier = 13; gier < 300 && !abbrechen && weg.isEmpty(); gier *= 3) {
						suchen(gier);
						if (unter > 0) {
							break; // gieriger hieße mehr graben
						}
					}
					if (abbrechen || !weg.isEmpty()) {
						break;
					}
				}
			} catch (RuntimeException e) {
				weg = List.of(); // Chunk wurde gerade entladen: beim nächsten Mal klappt es wieder
				graben = List.of();
			}
			herkunft = null;
			da = true;
		}

		private long schaetzung(BlockPos a, int gier) {
			// leicht übergewichtet: schneller, Weg fast so gut
			return (long) a.distManhattan(hin) * gier;
		}

		private void suchen(int gier) {
			PriorityQueue<long[]> offen = new PriorityQueue<>((a, b) -> Long.compare(a[1], b[1]));
			Long2IntOpenHashMap kosten = new Long2IntOpenHashMap();
			kosten.defaultReturnValue(Integer.MAX_VALUE);
			herkunft = new Long2LongOpenHashMap();
			kosten.put(start.asLong(), 0);
			Long2IntOpenHashMap gegraben = new Long2IntOpenHashMap(); // Blöcke bis hierhin (nur, wenn es eine Grenze gibt)
			offen.add(new long[] {start.asLong(), schaetzung(start, gier), 0});
			for (int knoten = 0; knoten < MAX_KNOTEN && !offen.isEmpty() && !abbrechen;) {
				long[] kopf = offen.poll();
				long jetzt = kopf[0];
				int g = kosten.get(jetzt);
				if (kopf[2] > g) {
					continue; // schon günstiger erreicht
				}
				knoten++;
				BlockPos pos = BlockPos.of(jetzt);
				if (pos.distManhattan(hin) <= 2) {
					fertig(jetzt);
					return;
				}
				for (BlockPos n : nachbarn(pos)) {
					int c = schritt(level, spuren, pos, n, grabKosten);
					if (c < 0) {
						continue;
					}
					long nl = n.asLong();
					int blocke = 0;
					if (unter > 0) {
						blocke = gegraben.get(jetzt) + imWeg(n) + (n.getX() == pos.getX() && n.getZ() == pos.getZ() ? 0 : imWeg(n.above()));
						if (blocke >= unter) {
							continue;
						}
					}
					if (g + c < kosten.get(nl)) {
						kosten.put(nl, g + c);
						if (blocke > 0 || unter > 0) {
							gegraben.put(nl, blocke);
						}
						herkunft.put(nl, jetzt);
						offen.add(new long[] {nl, g + c + schaetzung(n, gier), g + c});
					}
				}
			}
		}

		private int imWeg(BlockPos b) {
			BlockState s = level.getBlockState(b);
			return GrabSpuren.frei(s) || !s.getFluidState().isEmpty() ? 0 : 1;
		}

		private void fertig(long ende) {
			List<BlockPos> w = new ArrayList<>();
			long k = ende;
			while (k != start.asLong()) {
				w.add(BlockPos.of(k));
				k = herkunft.get(k);
			}
			w.add(start);
			Collections.reverse(w);
			java.util.Set<BlockPos> g = new java.util.LinkedHashSet<>();
			for (BlockPos b : w) {
				for (BlockPos x : new BlockPos[] {b, b.above()}) {
					BlockState s = level.getBlockState(x);
					if (!GrabSpuren.frei(s) && s.getFluidState().isEmpty()) {
						g.add(x);
					}
				}
			}
			if (unter > 0 && g.size() >= unter) {
				return;
			}
			weg = w;
			graben = List.copyOf(g);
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
	private static int schritt(ClientLevel level, Map<Long, List<GrabSpuren.Spur>> spuren, BlockPos von, BlockPos nach, int grabKosten) {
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
		if (GrabSpuren.anSpur(spuren, nach)) {
			c -= 4;
		}
		return Math.max(c, 4);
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
		linieZeichnen(ich);
		int rot = Einstellungen.UEBERSICHT.wert() == 0 ? 8 : 60; // einfach: nur, was als Nächstes dran ist
		for (BlockPos b : graben) {
			if (rot > 0 && Vec3.atCenterOf(b).distanceToSqr(ich) < 40 * 40 && !GrabSpuren.frei(mc.level.getBlockState(b))) {
				rot--;
				HelferHud.blockRahmen(g, mc, b, 0xFFFF5555);
			}
		}
		int meter = (int) Math.sqrt(ziel.mitte().distanceToSqr(ich));
		int fest = 0;
		for (BlockPos b : graben) {
			fest += GrabSpuren.frei(mc.level.getBlockState(b)) ? 0 : 1; // schon abgebaute nicht mehr zählen
		}
		HelferHud.schild(g, mc, font, ziel.mitte(), 0xFF55FF9A, "Weg: " + ziel.name(),
				meter + " m · " + (fest == 0 ? "Weg ist frei" : fest == 1 ? "1 Block abbauen" : fest + " Blöcke abbauen"));
	}

	private static List<Vec3> glatt = List.of();

	/** Aus den eckigen Block-Schritten eine runde Linie machen. */
	private static List<Vec3> glaetten(List<BlockPos> weg) {
		List<Vec3> l = new ArrayList<>();
		for (BlockPos b : weg) {
			l.add(Vec3.atBottomCenterOf(b).add(0, 0.12, 0));
		}
		for (int runde = 0; runde < 3; runde++) {
			List<Vec3> n = new ArrayList<>(l);
			for (int i = 1; i + 1 < l.size(); i++) {
				n.set(i, l.get(i - 1).add(l.get(i + 1)).scale(0.25).add(l.get(i).scale(0.5)));
			}
			l = n;
		}
		return l;
	}

	/** Leuchtendes Band am Boden, grün → türkis zum Ziel hin. Ein sanftes Licht läuft darin in die richtige Richtung. */
	private static void linieZeichnen(Vec3 ich) {
		int start = 0;
		double nah = Double.MAX_VALUE;
		for (int i = 0; i < glatt.size(); i++) { // der Teil hinter dir wird nicht mehr gezeigt
			double d = glatt.get(i).distanceToSqr(ich);
			if (d < nah) {
				nah = d;
				start = i;
			}
		}
		int n = glatt.size();
		double zeit = System.currentTimeMillis() % 100_000 / 1000.0;
		Vec3 quer = null;
		int f0 = 0;
		for (int i = start; i + 1 < n; i++) {
			Vec3 a = glatt.get(i), b = glatt.get(i + 1);
			Vec3 r = b.subtract(a);
			double flach = Math.hypot(r.x, r.z);
			Vec3 quer2 = flach > 0.15 || quer == null ? new Vec3(-r.z, 0, r.x).scale(1 / Math.max(flach, 0.001)) : quer;
			float t = (float) (i + 1 - start) / Math.max(1, n - start);
			float licht = (float) Math.pow(0.5 + 0.5 * Math.sin((i + 1) * 0.55 - zeit * 5), 3);
			float deck = Math.min(1, (i + 1 - start) / 3F) * 0.95F; // direkt vor den Füßen ausblenden
			int farbe = Stil.deck(Stil.mischen(0xFF000000 | mischen(0x4ADE80, 0x38BDF8, t), 0xFFFFFFFF, licht * 0.55F), deck);
			if (quer == null) {
				quer = quer2;
				f0 = Stil.deck(farbe, 0.2F);
			}
			Leinwand.band(a, b, quer, quer2, 0.09, 0.30, f0, farbe);
			quer = quer2;
			f0 = farbe;
		}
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
