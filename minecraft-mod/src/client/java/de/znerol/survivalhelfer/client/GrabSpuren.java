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
	/** Schnappschuss für die Weg-Suche (die läuft in einem eigenen Faden). */
	static Map<Long, List<Spur>> kopie() {
		return new HashMap<>(GEFUNDEN);
	}

	static boolean anSpur(Map<Long, List<Spur>> gefunden, BlockPos pos) {
		List<Spur> l = gefunden.get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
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
			GEPRUEFT.clear();
			warteschlange.clear();
			letzteWelt = level;
		}
		if (!HelferState.grabSpuren || level == null || p == null || !Erlaubt.hier(mc)) {
			return;
		}
		tick++;
		int cx = p.blockPosition().getX() >> 4, cz = p.blockPosition().getZ() >> 4;
		if (warteschlange.isEmpty() && tick % 10 == 0) {
			int weite = Math.min(mc.options.getEffectiveRenderDistance(), Einstellungen.SPUREN_WEITE.wert());
			for (int x = cx - weite; x <= cx + weite; x++) {
				for (int z = cz - weite; z <= cz + weite; z++) {
					long k = ChunkPos.pack(x, z);
					Integer wann = GEPRUEFT.get(k);
					// Gänge ändern sich selten: um dich herum alle 5 s, weiter weg jede Minute noch einmal schauen
					if (wann == null || tick - wann > (Math.max(Math.abs(x - cx), Math.abs(z - cz)) <= 1 ? 100 : 1200)) {
						warteschlange.add(k);
					}
				}
			}
			warteschlange.sort(java.util.Comparator.comparingInt((Long k) -> -(Math.abs(ChunkPos.getX(k) - cx) + Math.abs(ChunkPos.getZ(k) - cz))));
			GEFUNDEN.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - cx) > weite + 2 || Math.abs(ChunkPos.getZ(k) - cz) > weite + 2);
			GEPRUEFT.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - cx) > weite + 2 || Math.abs(ChunkPos.getZ(k) - cz) > weite + 2);
		}
		// Höchstens 1 ms je Tick anfangen – ein Chunk sind bis zu 100 000 Blöcke
		long ende = System.nanoTime() + 1_000_000L;
		while (!warteschlange.isEmpty() && System.nanoTime() < ende) {
			long k = warteschlange.remove(warteschlange.size() - 1);
			LevelChunk chunk = level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false);
			if (chunk == null) {
				GEFUNDEN.remove(k);
				continue;
			}
			GEPRUEFT.put(k, tick);
			List<Spur> l = pruefen(level, chunk);
			if (l.isEmpty()) {
				GEFUNDEN.remove(k);
			} else {
				GEFUNDEN.put(k, l);
			}
		}
	}

	private static final Map<Long, Integer> GEPRUEFT = new HashMap<>();
	private static int tick;

	private static boolean fest(BlockState s) {
		return !s.isAir() && s.getFluidState().isEmpty() && s.isSolidRender();
	}

	/** Wände auf zwei gegenüberliegenden Seiten? Ohne die ist es weder Schacht noch Gang noch Treppe (fast alles in Höhlen). */
	private static boolean eng(ClientLevel level, LevelChunkSection sec, int x, int y, int z, BlockPos.MutableBlockPos m, int wx, int wy, int wz) {
		return fest(x > 0 ? sec.getBlockState(x - 1, y, z) : level.getBlockState(m.set(wx - 1, wy, wz)))
				&& fest(x < 15 ? sec.getBlockState(x + 1, y, z) : level.getBlockState(m.set(wx + 1, wy, wz)))
				|| fest(z > 0 ? sec.getBlockState(x, y, z - 1) : level.getBlockState(m.set(wx, wy, wz - 1)))
				&& fest(z < 15 ? sec.getBlockState(x, y, z + 1) : level.getBlockState(m.set(wx, wy, wz + 1)));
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
						if (!eng(level, sec, x, y, z, m, wx, wy, wz)) {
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
		List<Spur> alle = new ArrayList<>();
		GEFUNDEN.values().forEach(alle::addAll);
		Vec3 ich = mc.player.position();
		boolean einfach = HelferHud.einfach();
		if (einfach) { // nur die 4 nächsten, dünn
			alle.sort(java.util.Comparator.comparingDouble(s -> s.von().distToCenterSqr(ich)));
		}
		for (Spur s : einfach ? alle.subList(0, Math.min(4, alle.size())) : alle) {
			int farbe = s.art().equals("Schacht") ? 0xFFFF5555 : s.art().equals("Treppe") ? 0xFFFFAA00 : 0xFF55FFFF;
			Vec3 a = Vec3.atCenterOf(s.von());
			Vec3 b = Vec3.atCenterOf(s.bis());
			if (!einfach) {
				Leinwand.linie3(a, b, 2.2, 0x70000000, 0x70000000);
			}
			Leinwand.linie3(a, b, einfach ? 1 : 1.3, einfach ? Stil.deck(farbe, 0.6F) : farbe, Stil.deck(farbe, einfach ? 0.25F : 0.5F));
			HelferHud.markierung(g, mc, font, a, farbe, s.art() + " " + s.laenge(), 64);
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
			HelferHud.pfeil(g, mc, font, Vec3.atCenterOf(beste.von()), 0xFF55FFFF, beste.art() + " " + (int) Math.sqrt(bd) + "m", 3);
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
