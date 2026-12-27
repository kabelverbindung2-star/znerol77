package de.znerol.survivalhelfer.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * "!haus dorf" (seit 1.62.0): erst ein Dorf suchen (an der Glocke zu erkennen) und das Haus daneben bauen. Die Häuser der
 * Dorfbewohner bleiben ganz: Was dort gebaut ist, gilt für den Bot als geschützt, er holt sein Holz und seinen Stein woanders.
 */
final class Dorf {
	private Dorf() {
	}

	private static final int WEIT = 56;
	/** Gebaute Blöcke im Dorf. Liest auch der Wegfinder in seinem eigenen Thread, deshalb nie verändern, nur austauschen. */
	private static volatile Set<Long> bau = Set.of();
	private static Set<Long> neu;
	private static BlockPos fuer;
	private static Object welt;
	private static int reihe;

	static boolean gehoert(BlockPos b) {
		Set<Long> s = bau;
		return !s.isEmpty() && s.contains(b.asLong());
	}

	/** Das Dorf nach und nach (eine Reihe pro Tick) ansehen, sobald es geladen ist. */
	static void tick(Minecraft mc) {
		if (mc.level != welt) {
			welt = mc.level;
			bau = Set.of();
			neu = null;
			fuer = null;
		}
		if (mc.level == null || mc.player == null || !Haus.an) {
			return;
		}
		BlockPos d = mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? Haus.ort(Haus.merk(mc).dorf) : null;
		if (d == null) {
			if (!bau.isEmpty()) {
				bau = Set.of();
			}
			fuer = null;
			return;
		}
		if (d.equals(fuer) && neu == null || !mc.player.blockPosition().closerThan(d, 60)) {
			return;
		}
		if (neu == null || !d.equals(fuer)) {
			fuer = d;
			neu = new HashSet<>();
			reihe = -WEIT;
		}
		ClientLevel level = mc.level;
		BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();
		for (int z = -WEIT; z <= WEIT; z++) {
			int x = d.getX() + reihe, zz = d.getZ() + z;
			if (!level.hasChunk(x >> 4, zz >> 4)) {
				neu = null;
				fuer = null; // später nochmal ganz
				return;
			}
			int oben = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, zz);
			for (int y = oben; y > oben - 14; y--) {
				if (gebaut(level, b.set(x, y, zz))) {
					neu.add(b.asLong());
				}
			}
		}
		if (++reihe > WEIT) {
			bau = neu;
			neu = null;
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("DORF {} gebaute Blöcke um {}", bau.size(), d);
			}
		}
	}

	private static boolean gebaut(ClientLevel level, BlockPos b) {
		BlockState s = level.getBlockState(b);
		if (s.isAir() || !s.getFluidState().isEmpty()) {
			return false;
		}
		if (s.is(BlockTags.LOGS)) {
			// Hauspfosten oder Baum? Beim Haus ist gleich daneben etwas Gebautes
			for (BlockPos n : BlockPos.betweenClosed(b.offset(-1, -1, -1), b.offset(1, 1, 1))) {
				if (kunst(level.getBlockState(n))) {
					return true;
				}
			}
			return false;
		}
		return kunst(s);
	}

	private static boolean kunst(BlockState s) {
		return s.is(BlockTags.PLANKS) || s.is(BlockTags.STAIRS) || s.is(BlockTags.SLABS) || s.is(BlockTags.WALLS) || s.is(BlockTags.FENCES) || s.is(BlockTags.FENCE_GATES)
				|| s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.BEDS) || s.is(BlockTags.WOOL) || s.is(BlockTags.CROPS) || s.is(BlockTags.IMPERMEABLE)
				|| s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.HAY_BLOCK) || s.is(Blocks.BELL)
				|| s.is(Blocks.CUT_SANDSTONE) || s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.CHISELED_SANDSTONE) || s.is(Blocks.GLASS_PANE) || s.is(Blocks.SNOW_BLOCK)
				|| s.is(Blocks.PACKED_ICE) || s.is(Blocks.SMOOTH_STONE) || s.is(Blocks.BOOKSHELF) || s.hasBlockEntity();
	}

	static int bewohner(ClientLevel level, BlockPos d) {
		int n = 0;
		for (var e : level.entitiesForRendering()) {
			n += e instanceof Villager v && v.isAlive() && v.blockPosition().closerThan(d, 80) ? 1 : 0;
		}
		return n;
	}

	/** Umherlaufen, bis irgendwo eine Glocke steht. */
	static final class Suchen extends Durchspielen.Basis {
		private BlockPos ziel;
		private Notizen.Ort bekannt;
		private boolean gefragt;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (ticks > 20 * 60 * 25) {
				Reise.stopp();
				return "!Ich finde hier kein Dorf.";
			}
			if (!gefragt) {
				gefragt = true;
				bekannt = Notizen.naechster(mc, p, 1500, Notizen.DORF::equals, true);
				if (bekannt != null) {
					ziel = bekannt.pos();
					HolBot.melden("Ich kenne hier ein Dorf, " + (int) Math.sqrt(ziel.distToCenterSqr(p.position())) + " Blöcke entfernt. Da gehe ich hin.", false);
				}
			}
			if (ziel != null) {
				was = "geht zum Dorf";
				if (!Reise.unterwegs()) {
					Reise.zu(ziel, 14);
				}
				Reise.Stand r = Reise.tick(mc, p);
				if (r == Reise.Stand.LAEUFT) {
					return null;
				}
				Reise.stopp();
				if (r == Reise.Stand.KEIN_WEG && !p.blockPosition().closerThan(ziel, 50)) {
					ziel = null; // hier kommt er nicht hin, weitersuchen
					return null;
				}
				if (bekannt != null) {
					// Steht das gemerkte Dorf noch? Die Glocke ist die Mitte, sonst da, wo er die Bewohner gesehen hat
					BlockPos glocke = Griff.sofort(p, 5, 1, s -> s.is(Blocks.BELL), (w, b) -> true).stream().findFirst().orElse(null);
					if (glocke != null && glocke.closerThan(ziel, 110)) {
						ziel = glocke;
					} else if (bewohner(level, ziel) == 0) {
						Notizen.streichen(mc, bekannt);
						bekannt = null;
						ziel = null;
						return null; // da ist nichts mehr, weitersuchen
					}
				}
				Haus.Merk m = Haus.merk(mc);
				m.dorf = new int[] {ziel.getX(), ziel.getY(), ziel.getZ()};
				Haus.speichern();
				int n = bewohner(level, ziel);
				return "Dorf gefunden bei " + ziel.getX() + " / " + ziel.getZ() + (n > 0 ? " (" + n + " Dorfbewohner gesehen)." : ". Bewohner sehe ich noch keine.");
			}
			was = "sucht ein Dorf";
			List<BlockPos> l = nebenbei(p, 60, 8, s -> s.is(Blocks.BELL), (w, b) -> true);
			if (l != null && !l.isEmpty()) {
				ziel = l.get(0);
				Reise.stopp();
				HolBot.melden("Ich sehe ein Dorf, " + (int) Math.sqrt(ziel.distToCenterSqr(p.position())) + " Blöcke entfernt.", false);
				return null;
			}
			return weiterziehen(mc, p, 110) ? null : "!Ich komme hier nicht weiter.";
		}
	}
}
