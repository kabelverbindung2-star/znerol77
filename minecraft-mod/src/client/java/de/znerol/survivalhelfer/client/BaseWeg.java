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

	private static List<BlockPos> weg = List.of();
	private static List<BlockPos> graben = List.of();
	private static BaseEsp.Base ziel;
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
		BaseEsp.Base beste = null;
		for (BaseEsp.Base b : BaseEsp.basen()) {
			if (b.punkte() >= ab && (beste == null || b.mitte().distanceToSqr(p.position()) < beste.mitte().distanceToSqr(p.position()))) {
				beste = b;
			}
		}
		if (beste == null) {
			weg = List.of();
			graben = List.of();
			ziel = null;
			return;
		}
		BlockPos start = p.blockPosition();
		boolean neu = beste != ziel && (ziel == null || !beste.chunk().equals(ziel.chunk()));
		if (!neu && startVorher != null && start.distManhattan(startVorher) < 6 && !weg.isEmpty()) {
			return; // noch aktuell
		}
		ziel = beste;
		startVorher = start;
		sucheZiel = BlockPos.containing(beste.mitte());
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
		return (long) ((Math.abs(a.getX() - b.getX()) + Math.abs(a.getY() - b.getY()) + Math.abs(a.getZ() - b.getZ())) * 13L);
	}

	private static void weiterSuchen(ClientLevel level) {
		int graben = Einstellungen.BASE_WEG_GRABEN.wert();
		for (int i = 0; i < PRO_TICK; i++) {
			if (offen.isEmpty() || knoten++ > MAX_KNOTEN) {
				offen = null; // kein Weg gefunden – alten behalten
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
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.baseEsp || weg.isEmpty() || mc.player == null) {
			return;
		}
		double[] vorher = null;
		for (BlockPos b : weg) {
			double[] jetzt = HelferHud.projizieren(g, mc, Vec3.atBottomCenterOf(b).add(0, 0.2, 0));
			if (vorher != null && jetzt != null) {
				Anzeigen.linie(g, (int) vorher[0], (int) vorher[1], (int) jetzt[0], (int) jetzt[1], 0xFF55FF55);
			}
			vorher = jetzt;
		}
		Vec3 ich = mc.player.position();
		for (BlockPos b : graben) {
			if (Vec3.atCenterOf(b).distanceToSqr(ich) < 40 * 40) {
				HelferHud.markierung(g, mc, font, Vec3.atCenterOf(b), 0xFFFF5555, "", -1);
			}
		}
		BlockPos ende = weg.get(weg.size() - 1);
		HelferHud.markierung(g, mc, font, Vec3.atCenterOf(ende), 0xFF55FF55, "Weg: " + weg.size() + " Schritte, " + graben.size()
				+ " Blöcke graben", 100000);
	}
}
