package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Grab-Spuren (seit 1.39.0): Stellen unter der Erde, die fast sicher ein Spieler gegraben hat. Die Natur macht keine
 * genau 1 Block breiten, schnurgeraden Gänge, keine 1×1-Schächte senkrecht nach unten und keine gleichmäßigen Treppen.
 * <ul>
 * <li>Gang: 1 breit, 2 hoch, gerade, ab 8 Blöcken, rundum fest (Boden, Decke, Wände).</li>
 * <li>Schacht: 1×1 senkrecht, ab 6 Blöcken, alle vier Wände fest.</li>
 * <li>Treppe: jeder Schritt 1 vor und 1 runter, ab 6 Stufen, Wände fest.</li>
 * </ul>
 * Liest nur, was dein Spiel schon geladen hat.
 */
final class GrabSpuren {
	record Spur(String art, BlockPos von, BlockPos bis, int laenge) {
	}

	private static final Map<Long, List<Spur>> GEFUNDEN = new HashMap<>();
	private static List<Long> warteschlange = new ArrayList<>();
	private static ClientLevel letzteWelt;

	private GrabSpuren() {
	}

	/** Auch für den Weg zur Base: Ist hier ein gegrabener Gang? */
	static boolean anSpur(BlockPos pos) {
		List<Spur> l = GEFUNDEN.get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
		if (l == null) {
			return false;
		}
		for (Spur s : l) {
			int x0 = Math.min(s.von().getX(), s.bis().getX()), x1 = Math.max(s.von().getX(), s.bis().getX());
			int y0 = Math.min(s.von().getY(), s.bis().getY()), y1 = Math.max(s.von().getY(), s.bis().getY()) + 1;
			int z0 = Math.min(s.von().getZ(), s.bis().getZ()), z1 = Math.max(s.von().getZ(), s.bis().getZ());
			if (pos.getX() >= x0 && pos.getX() <= x1 && pos.getY() >= y0 && pos.getY() <= y1 && pos.getZ() >= z0 && pos.getZ() <= z1) {
				return true;
			}
		}
		return false;
	}

	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer p = mc.player;
		if (level != letzteWelt) {
			GEFUNDEN.clear();
			warteschlange.clear();
			letzteWelt = level;
		}
		if (!HelferState.grabSpuren || level == null || p == null || !Erlaubt.hier(mc)) {
			return;
		}
		if (warteschlange.isEmpty()) {
			int weite = Math.min(mc.options.getEffectiveRenderDistance(), Einstellungen.SPUREN_WEITE.wert());
			int cx = p.blockPosition().getX() >> 4;
			int cz = p.blockPosition().getZ() >> 4;
			for (int x = cx - weite; x <= cx + weite; x++) {
				for (int z = cz - weite; z <= cz + weite; z++) {
					warteschlange.add(ChunkPos.pack(x, z));
				}
			}
			warteschlange.sort(java.util.Comparator.comparingInt((Long k) -> -(Math.abs(ChunkPos.getX(k) - cx) + Math.abs(ChunkPos.getZ(k) - cz))));
			GEFUNDEN.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - cx) > weite + 2 || Math.abs(ChunkPos.getZ(k) - cz) > weite + 2);
		}
		// 2 Chunks pro Aufruf (jeden Tick) – ein Chunk sind bis zu 100 000 Blöcke
		for (int i = 0; i < 2 && !warteschlange.isEmpty(); i++) {
			long k = warteschlange.remove(warteschlange.size() - 1);
			LevelChunk chunk = level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false);
			if (chunk == null) {
				GEFUNDEN.remove(k);
				continue;
			}
			List<Spur> l = pruefen(level, chunk);
			if (l.isEmpty()) {
				GEFUNDEN.remove(k);
			} else {
				GEFUNDEN.put(k, l);
			}
		}
	}

	private static boolean fest(ClientLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return !s.isAir() && s.getFluidState().isEmpty() && s.isSolidRender();
	}

	private static boolean luft(ClientLevel level, BlockPos pos) {
		return frei(level.getBlockState(pos));
	}

	/** Luft oder etwas, durch das man läuft (Fackel, Schiene, Leiter …) – Spieler stellen in Gänge oft Fackeln. */
	static boolean frei(BlockState s) {
		return s.isAir() || !s.blocksMotion() && s.getFluidState().isEmpty();
	}

	private static List<Spur> pruefen(ClientLevel level, LevelChunk chunk) {
		List<Spur> l = new ArrayList<>();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		LevelChunkSection[] abschnitte = chunk.getSections();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int s = 0; s < abschnitte.length; s++) {
			LevelChunkSection sec = abschnitte[s];
			if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(st -> st.isAir())) {
				continue;
			}
			int y0 = chunk.getSectionYFromSectionIndex(s) << 4;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						if (!frei(sec.getBlockState(x, y, z))) {
							continue;
						}
						int wx = minX + x, wy = y0 + y, wz = minZ + z;
						// nur unter der Oberfläche (sonst ist jede Lücke zwischen Bäumen ein "Gang")
						if (wy >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz) - 3) {
							continue;
						}
						m.set(wx, wy, wz);
						BlockPos pos = m.immutable();
						schacht(level, pos, l);
						for (Direction d : new Direction[] {Direction.EAST, Direction.SOUTH}) {
							gang(level, pos, d, l);
						}
						for (Direction d : Direction.Plane.HORIZONTAL) {
							treppe(level, pos, d, l);
						}
					}
				}
			}
		}
		return l;
	}

	/** 1×1 senkrecht nach unten: nur am oberen Ende starten. */
	private static void schacht(ClientLevel level, BlockPos oben, List<Spur> l) {
		if (luft(level, oben.above()) && waendeFest(level, oben.above())) {
			return;
		}
		BlockPos pos = oben;
		int n = 0;
		while (n < 200 && luft(level, pos) && waendeFest(level, pos)) {
			n++;
			pos = pos.below();
		}
		if (n >= Einstellungen.SPUREN_MIN.wert() - 2) {
			l.add(new Spur("Schacht", oben, pos.above(), n));
		}
	}

	private static boolean waendeFest(ClientLevel level, BlockPos pos) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (!fest(level, pos.relative(d))) {
				return false;
			}
		}
		return true;
	}

	/** Gang 1 breit, 2 hoch: Querschnitt passt genau. */
	private static boolean querschnitt(ClientLevel level, BlockPos fuss, Direction d) {
		if (!luft(level, fuss) || !luft(level, fuss.above()) || !fest(level, fuss.below()) || !fest(level, fuss.above(2))) {
			return false;
		}
		Direction a = d.getClockWise();
		return fest(level, fuss.relative(a)) && fest(level, fuss.relative(a.getOpposite()))
				&& fest(level, fuss.above().relative(a)) && fest(level, fuss.above().relative(a.getOpposite()));
	}

	private static void gang(ClientLevel level, BlockPos start, Direction d, List<Spur> l) {
		if (!querschnitt(level, start, d) || querschnitt(level, start.relative(d.getOpposite()), d)) {
			return; // nicht passend oder nicht der Anfang
		}
		BlockPos pos = start;
		int n = 0;
		while (n < 300 && querschnitt(level, pos, d)) {
			n++;
			pos = pos.relative(d);
		}
		if (n >= Einstellungen.SPUREN_MIN.wert()) {
			l.add(new Spur("Gang", start, pos.relative(d.getOpposite()), n));
		}
	}

	/** Stufe: 1 vor und 1 runter, Platz für Kopf, Wände links und rechts fest. */
	private static boolean stufe(ClientLevel level, BlockPos fuss, Direction d) {
		if (!luft(level, fuss) || !luft(level, fuss.above()) || !luft(level, fuss.above(2)) || !fest(level, fuss.below())) {
			return false;
		}
		Direction a = d.getClockWise();
		return fest(level, fuss.relative(a)) && fest(level, fuss.relative(a.getOpposite()));
	}

	private static void treppe(ClientLevel level, BlockPos start, Direction d, List<Spur> l) {
		if (!stufe(level, start, d) || stufe(level, start.relative(d.getOpposite()).above(), d)) {
			return;
		}
		BlockPos pos = start;
		int n = 0;
		while (n < 200 && stufe(level, pos, d)) {
			n++;
			pos = pos.relative(d).below();
		}
		if (n >= Einstellungen.SPUREN_MIN.wert() - 2) {
			l.add(new Spur("Treppe", start, pos.relative(d.getOpposite()).above(), n));
		}
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.grabSpuren || mc.player == null) {
			return;
		}
		for (List<Spur> l : GEFUNDEN.values()) {
			for (Spur s : l) {
				int farbe = s.art().equals("Schacht") ? 0xFFFF5555 : s.art().equals("Treppe") ? 0xFFFFAA00 : 0xFF55FFFF;
				Vec3 a = Vec3.atCenterOf(s.von());
				Vec3 b = Vec3.atCenterOf(s.bis());
				double[] pa = HelferHud.projizieren(g, mc, a);
				double[] pb = HelferHud.projizieren(g, mc, b);
				if (pa != null && pb != null) {
					Anzeigen.linie(g, (int) pa[0], (int) pa[1], (int) pb[0], (int) pb[1], farbe);
				}
				HelferHud.markierung(g, mc, font, a, farbe, s.art() + " " + s.laenge(), 64);
			}
		}
		if (Esp.pfeil("grab_spuren")) {
			pfeilZeichnen(g, mc, font);
		}
	}

	private static void pfeilZeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		Spur beste = null;
		double bd = Double.MAX_VALUE;
		for (List<Spur> l : GEFUNDEN.values()) {
			for (Spur s : l) {
				double d = s.von().distToCenterSqr(mc.player.position());
				if (d < bd) {
					bd = d;
					beste = s;
				}
			}
		}
		if (beste != null) {
			HelferHud.pfeil(g, mc, font, Vec3.atCenterOf(beste.von()), 0xFF55FFFF, beste.art() + " " + (int) Math.sqrt(bd) + "m");
		}
	}

	static String anzahl() {
		int n = 0;
		for (List<Spur> l : GEFUNDEN.values()) {
			n += l.size();
		}
		return n + " Spuren";
	}
}
