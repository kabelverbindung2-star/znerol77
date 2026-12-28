package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;

/**
 * Das Gedächtnis vom Hol-Bot (seit 1.53.0): wo nichts kaputtgeht (Spawn-Schutz), wo gerade ein Monster steht, was schon
 * nicht geklappt hat und wo er schon war. Damit probiert er dasselbe nicht immer wieder.
 */
final class Gemerkt {
	private record Bereich(ResourceKey<Level> welt, int x, int z, int radius, long bis) {
		boolean drin(int bx, int bz) {
			return Math.max(Math.abs(bx - x), Math.abs(bz - z)) <= radius;
		}
	}

	private static final class Bruch {
		final BlockState vorher;
		int angefasst;
		int wegSeit = -1;
		boolean gesehen;

		Bruch(BlockState vorher) {
			this.vorher = vorher;
		}
	}

	/** Hier geht kein Block kaputt. Wird auch vom Wegfinder in einem anderen Thread gelesen. */
	private static final List<Bereich> SCHUTZ = new CopyOnWriteArrayList<>();
	private static final List<Bereich> MEIDEN = new CopyOnWriteArrayList<>();
	private static final Map<BlockPos, Bruch> BRUECHE = new LinkedHashMap<>();
	/** Kam zurück: welcher Block und wann. Bleibt er? */
	private static final Map<BlockPos, Object[]> ZWEIFEL = new LinkedHashMap<>();
	private static final Map<String, Integer> FEHLER = new HashMap<>();
	private static final Deque<BlockPos> SPUR = new ArrayDeque<>();
	private static BlockPos ersterRest;
	private static int ersterRestZeit;
	private static Object verbindung;
	private static volatile ResourceKey<Level> welt;

	private Gemerkt() {
	}

	/** Wird jeden Tick aufgerufen, in dem der Bot an diesem Block schlägt. */
	static void schlaegt(LocalPlayer p, BlockPos pos) {
		BlockState s = p.level().getBlockState(pos);
		if (s.isAir()) {
			return;
		}
		Bruch b = BRUECHE.computeIfAbsent(pos.immutable(), k -> new Bruch(s));
		b.angefasst = p.tickCount;
	}

	/** Direkt nach dem Schlag: Ist der Block weg? (Schickt ihn der Server sofort zurück, sieht der nächste Tick das Loch gar nicht.) */
	static void geschlagen(LocalPlayer p, BlockPos pos) {
		Bruch b = BRUECHE.get(pos);
		if (b != null && b.wegSeit < 0 && p.level().getBlockState(pos).isAir()) {
			b.wegSeit = p.tickCount;
		}
	}

	/** Hier wurde gerade etwas hingesetzt oder gepflanzt: Was dort jetzt steht, ist nicht „zurückgekommen“. */
	static void gesetzt(BlockPos an, BlockPos daneben) {
		BRUECHE.remove(an);
		BRUECHE.remove(daneben);
		ZWEIFEL.remove(an);
		ZWEIFEL.remove(daneben);
	}

	/** true, wenn gerade ein Block zurückgekommen ist (dann zählt er nicht als abgebaut). */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		if (mc.getConnection() != verbindung) {
			verbindung = mc.getConnection();
			SCHUTZ.clear();
			MEIDEN.clear();
			FEHLER.clear();
			SPUR.clear();
			BRUECHE.clear();
			ZWEIFEL.clear();
			ersterRest = null;
		}
		welt = p.level().dimension();
		long zeit = p.level().getGameTime();
		MEIDEN.removeIf(b -> b.bis < zeit);
		if (p.tickCount % 200 == 0 && (SPUR.isEmpty() || SPUR.peekLast().distSqr(p.blockPosition()) > 100)) {
			SPUR.addLast(p.blockPosition());
			if (SPUR.size() > 60) {
				SPUR.removeFirst();
			}
		}
		boolean zurueck = false;
		for (Iterator<Map.Entry<BlockPos, Bruch>> it = BRUECHE.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Bruch b = e.getValue();
			if (Math.abs(p.tickCount - Math.max(b.angefasst, b.wegSeit)) > 80) {
				it.remove(); // von früher (der Bot war zwischendurch aus): Dort kann inzwischen jemand gebaut haben
				continue;
			}
			BlockState jetzt = p.level().getBlockState(e.getKey());
			if (jetzt.isAir()) {
				b.gesehen = true;
				b.wegSeit = b.wegSeit < 0 ? p.tickCount : b.wegSeit;
			} else if (b.wegSeit >= 0 && jetzt.is(b.vorher.getBlock())) {
				it.remove();
				if (jetzt.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) {
					continue; // Kies oder Sand ist von oben nachgerutscht
				}
				zurueck |= b.gesehen;
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("ZURUECK {} {} weg vor {} angefasst vor {} gesehen={}", e.getKey(), b.vorher.getBlock(), p.tickCount - b.wegSeit, p.tickCount - b.angefasst, b.gesehen);
				}
				ZWEIFEL.putIfAbsent(e.getKey(), new Object[] {b.vorher.getBlock(), p.tickCount});
				continue;
			}
			if (Math.abs(p.tickCount - Math.max(b.angefasst, b.wegSeit)) > 60) {
				it.remove();
			}
		}
		// Bei Lag kommt ein Block kurz zurück und bricht dann doch: Erst wenn er stehen bleibt, ist es ein Schutz
		for (Iterator<Map.Entry<BlockPos, Object[]>> it = ZWEIFEL.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			int her = p.tickCount - (int) e.getValue()[1];
			if (her >= 0 && her < 25) {
				continue;
			}
			it.remove();
			if (her >= 0 && her < 40 && p.level().getBlockState(e.getKey()).is((net.minecraft.world.level.block.Block) e.getValue()[0])) {
				kamZurueck(mc, p, e.getKey());
			}
		}
		return zurueck;
	}

	/** Ein gerade hingestellter Block ist sofort wieder weg: In geschützten Bereichen nimmt der Server ihn zurück. Beim zweiten Mal geht er dort weg. */
	static void verschwunden(Minecraft mc, LocalPlayer p, BlockPos pos) {
		kamZurueck(mc, p, pos);
	}

	private static void kamZurueck(Minecraft mc, LocalPlayer p, BlockPos pos) {
		Bericht.blockZurueck(pos);
		if (ersterRest == null || ersterRest.distManhattan(pos) > 48 || Math.abs(p.tickCount - ersterRestZeit) > 20 * 120) {
			ersterRest = pos;
			ersterRestZeit = p.tickCount;
			return; // einmal kann Lag sein
		}
		ersterRest = null;
		BlockPos spawn = mc.level.getRespawnData().pos();
		int weit = Math.max(Math.abs(spawn.getX() - pos.getX()), Math.abs(spawn.getZ() - pos.getZ()));
		boolean amSpawn = weit <= 64;
		SCHUTZ.add(new Bereich(p.level().dimension(), amSpawn ? spawn.getX() : pos.getX(), amSpawn ? spawn.getZ() : pos.getZ(),
				amSpawn ? Math.max(18, weit + 5) : 20, Long.MAX_VALUE));
		HolBot.melden("Hier kann ich nichts abbauen oder hinstellen, der Server macht es rückgängig (" + (amSpawn ? "Spawn-Schutz" : "geschützter Bereich")
				+ "). Das merke ich mir und mache woanders weiter.", false);
	}

	/** Liegt der Ort in einem Bereich, in dem nichts kaputtgeht? */
	static boolean schutz(int x, int z) {
		for (Bereich b : SCHUTZ) {
			if (b.welt == welt && b.drin(x, z)) {
				return true;
			}
		}
		return false;
	}

	/** Geschützter Bereich oder das eigene Haus. */
	static boolean schutz(BlockPos b) {
		return !SCHUTZ.isEmpty() && schutz(b.getX(), b.getZ()) || Haus.gehoert(b);
	}

	/** Um diesen Ort eine Weile einen Bogen machen (dort steht ein Monster). */
	static void meide(LocalPlayer p, BlockPos ort, int radius, int ticks) {
		MEIDEN.removeIf(b -> Math.max(Math.abs(b.x - ort.getX()), Math.abs(b.z - ort.getZ())) < 8);
		MEIDEN.add(new Bereich(p.level().dimension(), ort.getX(), ort.getZ(), radius, p.level().getGameTime() + ticks));
	}

	static boolean gemieden(BlockPos ort) {
		for (Bereich b : MEIDEN) {
			if (b.welt == welt && b.drin(ort.getX(), ort.getZ())) {
				return true;
			}
		}
		return false;
	}

	/** Dieser Schritt ging nicht: wie viele Ticks er ihn sein lässt. Jedes Mal deutlich länger. */
	static int gingNicht(String schritt, int grund) {
		int n = FEHLER.merge(schritt, 1, Integer::sum);
		return (int) Math.min(20 * 60 * 20, grund * Math.pow(3, n - 1));
	}

	static void geschafft(String schritt) {
		FEHLER.remove(schritt);
	}

	/**
	 * Die beste Richtung zum Umschauen: über Land statt aufs Meer, nicht dahin, wo er schon war, und für Holz dahin, wo man
	 * Bäume sieht. {@code weg} (oder null): nur Richtungen, die davon wegführen. NaN = rundum nur Wasser.
	 */
	static float richtung(ClientLevel level, LocalPlayer p, boolean holz, Vec3 weg) {
		float beste = Float.NaN;
		double bestWert = -1.0E9;
		boolean land = false;
		int weit = Math.clamp(net.minecraft.client.Minecraft.getInstance().options.getEffectiveRenderDistance() * 16, 64, 192);
		float start = (float) Mensch.zufall(0, 360);
		// Hier (Insel, Halbinsel) war er schon überall: dann lieber hinüberschwimmen, statt im Kreis zu laufen
		double wasser = 6 - 5 * abgesucht(p);
		for (int i = 0; i < 24; i++) {
			float winkel = start + i * 15;
			Vec3 r = Vec3.directionFromRotation(0, winkel);
			if (weg != null && r.dot(weg) < 0.2) {
				continue;
			}
			int nass = 0, da = 0, baum = 0, gruen = 0;
			double hoch = 0;
			int vorher = p.getBlockY();
			for (int w = 8; w <= weit; w += 8) {
				int x = (int) Math.floor(p.getX() + r.x * w), z = (int) Math.floor(p.getZ() + r.z * w);
				if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) {
					break;
				}
				da++;
				int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
				BlockState s = level.getBlockState(new BlockPos(x, y, z));
				if (s.getFluidState().is(FluidTags.WATER) || s.is(BlockTags.ICE)) {
					nass++;
				} else if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) {
					baum += w < 72 ? 2 : 1;
					gruen++;
				} else if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN)) {
					gruen++; // in Sand und Schnee stehen kaum Bäume
				}
				hoch += Math.min(12, Math.abs(y - vorher)) / 12.0;
				vorher = y;
			}
			if (da == 0) {
				continue;
			}
			double wert = Mensch.zufall(0, 0.5) - wasser * nass / da - 1.0 * hoch / da + (holz ? 4.0 * Math.min(6, baum) / 6 + 2.0 * gruen / da : 0)
					+ (weg != null ? 1.2 * r.dot(weg) : 0); // auf Kurs bleiben, sonst läuft er im Bogen
			Vec3 ziel = p.position().add(r.scale(64));
			for (BlockPos war : SPUR) {
				if (war.distToCenterSqr(ziel.x, war.getY(), ziel.z) < 40 * 40) {
					wert -= 0.6;
				}
			}
			if (schutz((int) ziel.x, (int) ziel.z)) {
				wert -= 4;
			}
			// Nicht zurück in die Richtung, in der die Monster stehen, vor denen er gerade weggelaufen ist
			for (Bereich b : MEIDEN) {
				double vx = b.x - p.getX(), vz = b.z - p.getZ(), vor = vx * r.x + vz * r.z, seit = Math.abs(vx * r.z - vz * r.x);
				if (b.welt == level.dimension() && vor > 0 && vor < 90 && seit < b.radius) {
					wert -= 5;
				}
			}
			land |= nass * 2 < da;
			if (wert > bestWert) {
				bestWert = wert;
				beste = winkel;
			}
		}
		return land || weg != null ? beste : Float.NaN;
	}

	/** Wie gründlich war er in dieser Gegend schon? 0 = neu, 1 = überall. */
	static double abgesucht(LocalPlayer p) {
		int n = 0;
		for (BlockPos war : SPUR) {
			n += war.distSqr(p.blockPosition()) < 90 * 90 ? 1 : 0;
		}
		return net.minecraft.util.Mth.clamp((n - 8) / 8.0, 0, 1);
	}

	/** Aus dem geschützten Bereich heraus: ein Ziel knapp dahinter, möglichst über Land. */
	static BlockPos hinaus(ClientLevel level, LocalPlayer p) {
		for (Bereich b : SCHUTZ) {
			if (b.welt == welt && b.drin(p.getBlockX(), p.getBlockZ())) {
				Vec3 weg = new Vec3(p.getX() - b.x, 0, p.getZ() - b.z);
				float w = richtung(level, p, true, weg.lengthSqr() < 4 ? null : weg.normalize());
				if (Float.isNaN(w)) {
					w = (float) Math.toDegrees(Math.atan2(-weg.x, weg.z));
				}
				Vec3 r = Vec3.directionFromRotation(0, w);
				Vec3 z = p.position();
				for (int i = 0; i < 120 && b.drin((int) Math.floor(z.x), (int) Math.floor(z.z)); i++) {
					z = z.add(r.scale(2));
				}
				z = z.add(r.scale(8));
				return BlockPos.containing(z);
			}
		}
		return null;
	}
}
