package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Hinhören beim Graben: Stöhnt hinter dem Stein ein Zombie, klappert ein Skelett oder quiekt eine Fledermaus, dann ist dort eine Höhle.
 * Nur Geräusche, die jeder Spieler hört (dieselbe Quelle wie die Untertitel im Spiel).
 */
final class Gehoer {
	private static final int WEIT = 18;
	private static final List<BlockPos> WAR = new ArrayList<>();
	private static boolean an;
	private static BlockPos ort;
	private static long zeit;

	private Gehoer() {
	}

	static void vergessen() {
		WAR.clear();
		ort = null;
	}

	private record Laut(BlockPos wo, long wann, boolean schuetze) {
	}

	private static final java.util.List<Laut> LAUT = new java.util.ArrayList<>();

	static void tick(Minecraft mc) {
		if (!an && mc.player != null) {
			an = true;
			mc.getSoundManager().addListener((ton, wer, weit) -> gehoert(mc, ton));
		}
	}

	private static void gehoert(Minecraft mc, SoundInstance ton) {
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (p != null && level != null && HolBot.aktiv() && !ton.isRelative() && ton.getIdentifier().getPath().startsWith("block.lava.")) {
			BlockPos l = BlockPos.containing(ton.getX(), ton.getY() - 0.3, ton.getZ());
			// Mehrmals aus derselben Ecke: Da ist ein See, nicht nur ein Rinnsal
			lavaZahl = lava != null && lava.closerThan(l, 12) && level.getGameTime() - lavaZeit < 20 * 30 ? lavaZahl + 1 : 1;
			lava = l;
			lavaZeit = level.getGameTime();
			return;
		}
		if (p == null || level == null || !HolBot.aktiv() || level.dimension() != Level.OVERWORLD || ton.isRelative()
				|| ton.getSource() != SoundSource.HOSTILE && !ton.getIdentifier().getPath().startsWith("entity.bat")) {
			return;
		}
		BlockPos b = BlockPos.containing(ton.getX(), ton.getY() + 0.2, ton.getZ());
		// Ohne Schild nicht zu Skeletten graben, und nie zu einem ganzen Haufen (Verlies): dort kommt er nicht mehr heraus
		boolean schild = p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD);
		String laut = ton.getIdentifier().getPath();
		if (!laut.startsWith("entity.bat") && b.closerThan(p.blockPosition(), WEIT + 6)) {
			boolean schuetze = laut.startsWith("entity.skeleton") || laut.startsWith("entity.stray") || laut.startsWith("entity.bogged") || laut.startsWith("entity.witch");
			LAUT.removeIf(x -> level.getGameTime() - x.wann() > 20 * 12);
			LAUT.add(new Laut(b, level.getGameTime(), schuetze));
			long orte = LAUT.stream().map(x -> new BlockPos(x.wo().getX() >> 2, x.wo().getY() >> 2, x.wo().getZ() >> 2)).distinct().count();
			if (orte >= (schild ? 5 : 3) || !schild && schuetze) {
				if (ort != null && ort.closerThan(b, 14)) {
					ort = null;
				}
				if (WAR.stream().noneMatch(w -> w.closerThan(b, 10))) {
					WAR.add(b);
				}
				return;
			}
		}
		// Nur was unter der Erde ist, nicht schon neben ihm, und wo er noch nicht nachgesehen hat
		if (!b.closerThan(p.blockPosition(), WEIT) || b.closerThan(p.blockPosition(), 4) || b.getY() > p.getBlockY() + 8
				|| level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) < b.getY() + 6
				|| WAR.stream().anyMatch(w -> w.closerThan(b, 20))) {
			return;
		}
		ort = b;
		zeit = level.getGameTime();
	}

	private static BlockPos lava;
	private static long lavaZeit;
	private static int lavaZahl;

	/** Wo er gerade Lava blubbern hört (null = nirgends). */
	static BlockPos lava(LocalPlayer p) {
		return lava == null || lavaZahl < 2 || p.level().getGameTime() - lavaZeit > 20 * 15 || !lava.closerThan(p.blockPosition(), 24) ? null : lava;
	}

	/** Wo er gerade eine Höhle gehört hat (null = nirgends). Danach gilt die Stelle als erledigt. */
	static BlockPos hoehle(LocalPlayer p) {
		BlockPos b = ort;
		if (b == null || p.level().getGameTime() - zeit > 20 * 20 || !b.closerThan(p.blockPosition(), WEIT + 6)) {
			return null;
		}
		ort = null;
		WAR.add(b);
		return b;
	}
}
