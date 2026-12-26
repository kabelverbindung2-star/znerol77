package de.znerol.survivalhelfer.client;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Die Augen und das Gedächtnis des Bots: Er soll nur wissen, was ein Spieler auch wissen kann. Blöcke und Wesen zählen erst,
 * wenn er sie von dort, wo er steht, sehen kann oder schon einmal gesehen hat. Nichts durch Wände.
 */
final class Gesehen {
	/** Merkt sich nebenbei wichtige Blöcke (je Welt): Position → Zeit. Wird auch von der Blocksuche in einem anderen Thread gelesen. */
	private static final Map<ResourceKey<Level>, Map<Long, Boolean>> BLOECKE = new ConcurrentHashMap<>();
	private static final Map<Integer, Integer> WESEN = new HashMap<>();
	private static final int GRENZE = 60000;
	private static Object verbindung;

	private Gesehen() {
	}

	/** Was man sich merkt, wenn man vorbeiläuft. */
	private static boolean wichtig(BlockState s) {
		return s.is(Blocks.OBSIDIAN) || s.is(Blocks.LAVA) && s.getFluidState().isSource() || s.is(Blocks.GRAVEL) || s.is(Blocks.END_PORTAL_FRAME)
				|| s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.NETHER_BRICKS) || s.is(Blocks.SPAWNER) || s.is(Blocks.WARPED_NYLIUM)
				|| s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BELL) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.HAY_BLOCK) || s.is(BlockTags.BEDS);
	}

	/** Erz, das man sich beim Vorbeigehen merkt. */
	static boolean wertvoll(BlockState s) {
		return s.is(BlockTags.IRON_ORES) || s.is(BlockTags.GOLD_ORES) || s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE);
	}

	/** Sieht man durch diesen Block hindurch? */
	private static boolean durch(BlockState s) {
		return s.isAir() || !s.canOcclude();
	}

	/** Jeden Tick: ein paar Blicke in die Richtung, in die er gerade schaut. */
	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (mc.getConnection() != verbindung) {
			verbindung = mc.getConnection();
			BLOECKE.clear();
			WESEN.clear();
			Erkunden.vergessen();
			Hoehlen.vergessen();
			AZALEEN.clear();
			Beute.vergessen();
		}
		if (p == null || mc.level == null) {
			return;
		}
		if (!HolBot.aktiv()) {
			// Du spielst selbst: Er schaut mit und merkt sich Höhlen, an denen du vorbeikommst. Dann weiß er beim nächsten Auftrag gleich, wohin
			if (p.tickCount % 2 == 0 && mc.level.dimension() == Level.OVERWORLD && !de.znerol.survivalhelfer.HelferState.freecam && !p.isSpectator()) {
				hoehlenBlick = true;
				float yaw = p.getYRot() + (float) ((Math.random() - 0.5) * 95), pitch = Mth.clamp(p.getXRot() + (float) ((Math.random() - 0.5) * 65), -90, 90);
				strahl(mc.level, p.getEyePosition(), p.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(64)), null, BLOECKE.computeIfAbsent(mc.level.dimension(), k -> new ConcurrentHashMap<>()));
			}
			return;
		}
		Map<Long, Boolean> da = BLOECKE.computeIfAbsent(mc.level.dimension(), k -> new ConcurrentHashMap<>());
		if (da.size() > GRENZE) {
			da.clear();
		}
		double weit = Math.min(mc.options.getEffectiveRenderDistance() * 16, 160);
		Vec3 auge = p.getEyePosition();
		for (int i = 0; i < 30; i++) {
			float yaw = p.getYRot() + (float) ((Math.random() - 0.5) * 95), pitch = Mth.clamp(p.getXRot() + (float) ((Math.random() - 0.5) * 65), -90, 90);
			hoehlenBlick = i < 3 && mc.level.dimension() == Level.OVERWORLD;
			strahl(mc.level, auge, auge.add(Vec3.directionFromRotation(pitch, yaw).scale(weit)), null, da);
		}
		if (p.tickCount % 20 == 0 && mc.level.dimension() == net.minecraft.world.level.Level.NETHER) {
			for (net.minecraft.world.entity.Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(48, 24, 48), x -> x instanceof net.minecraft.world.entity.monster.Blaze && x.isAlive())) {
				if (wesen(p, e)) {
					Durchspielen.loheGesehen(mc, e.blockPosition());
				}
			}
		}
		if (p.tickCount % 200 == 0) {
			WESEN.values().removeIf(t -> Math.abs(p.tickCount - t) > 20 * 600);
		}
	}

	private static boolean hoehlenBlick;
	/** Azaleenbäume, die er draußen gesehen hat: darunter ist immer eine Höhle. */
	static final java.util.Set<BlockPos> AZALEEN = new java.util.HashSet<>();

	/** Der Blick endet im Dunkeln unter der Erde an einer Wand: Ist dort eine Höhle, merkt er sie sich für die Suche nach Erz. */
	private static void hoehleMerken(ClientLevel level, BlockPos wand, BlockPos davor) {
		if (!level.getBlockState(davor).isAir() || level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, davor.getX(), davor.getZ()) < davor.getY() + 6
				|| level.getBrightness(net.minecraft.world.level.LightLayer.SKY, davor) > 5) {
			return;
		}
		for (int i = 0; i < 6; i++, davor = davor.below()) {
			if (!level.getBlockState(davor).isAir()) {
				return;
			}
			if (level.getBlockState(davor.below()).isFaceSturdy(level, davor.below(), Direction.UP)) {
				if (Hoehlen.geraeumig(level, davor)) {
					Durchspielen.hoehleGesehen(davor);
				}
				return;
			}
		}
	}

	/** Geht durch die Blöcke von a nach b. Mit {@code ziel}: true, wenn er es sieht. Mit {@code merken}: Wichtiges am Weg merken. */
	private static boolean strahl(ClientLevel level, Vec3 a, Vec3 b, BlockPos ziel, Map<Long, Boolean> merken) {
		int x = Mth.floor(a.x), y = Mth.floor(a.y), z = Mth.floor(a.z);
		double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
		int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
		double ax = dx == 0 ? 9e9 : Math.abs(1 / dx), ay = dy == 0 ? 9e9 : Math.abs(1 / dy), az = dz == 0 ? 9e9 : Math.abs(1 / dz);
		double tx = dx == 0 ? 9e9 : (dx > 0 ? x + 1 - a.x : a.x - x) * ax, ty = dy == 0 ? 9e9 : (dy > 0 ? y + 1 - a.y : a.y - y) * ay,
				tz = dz == 0 ? 9e9 : (dz > 0 ? z + 1 - a.z : a.z - z) * az;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int wasser = 0, vx = x, vy = y, vz = z;
		for (int n = 0; n < 700; n++) {
			m.set(x, y, z);
			if (ziel != null && m.equals(ziel)) {
				return true;
			}
			if (y > level.getMaxY() && sy > 0) {
				return false;
			}
			BlockState s = level.getBlockState(m);
			if (!s.isAir()) {
				if (merken != null && wasser == 0 && s.is(Blocks.WATER) && level.dimension() == Level.OVERWORLD) {
					Durchspielen.wasserGesehen(level, m.immutable());
				}
				if (merken != null && hoehlenBlick && (s.is(Blocks.AZALEA_LEAVES) || s.is(Blocks.FLOWERING_AZALEA_LEAVES)) && level.dimension() == Level.OVERWORLD
						&& AZALEEN.stream().noneMatch(baum -> baum.closerThan(m, 12)) && level.getBrightness(net.minecraft.world.level.LightLayer.SKY, m) > 9) {
					AZALEEN.add(m.immutable()); // ein Azaleenbaum an der Oberfläche wächst nur über einer Üppigen Höhle
				}
				if (merken != null && (s.is(Blocks.CRYING_OBSIDIAN) || s.is(Blocks.NETHERRACK) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CHEST))) {
					Beute.gesehen(level, m.immutable());
				}
				if (merken != null && wichtig(s)) {
					merken.put(m.asLong(), Boolean.TRUE);
					if (s.is(Blocks.SPAWNER) && level.dimension() == Level.OVERWORLD) {
						Reise.meiden(m, 10, 20 * 60 * 10); // da kommen immer neue heraus
					}
					if (s.is(Blocks.LAVA) && level.dimension() == Level.OVERWORLD) {
						Durchspielen.lavaGesehen(level, m.immutable());
					}
				}
				if (!durch(s) || s.getFluidState().is(FluidTags.LAVA) || s.getFluidState().is(FluidTags.WATER) && ++wasser > 14) {
					if (merken != null && level.dimension() == Level.OVERWORLD && s.getFluidState().isEmpty()) {
						if (wertvoll(s)) {
							Durchspielen.erzGesehen(m.immutable());
						} else if (hoehlenBlick) {
							hoehleMerken(level, m, new BlockPos(vx, vy, vz));
						}
					}
					return false;
				}
			}
			vx = x;
			vy = y;
			vz = z;
			if (tx <= ty && tx <= tz) {
				if (tx > 1) {
					return false;
				}
				x += sx;
				tx += ax;
			} else if (ty <= tz) {
				if (ty > 1) {
					return false;
				}
				y += sy;
				ty += ay;
			} else {
				if (tz > 1) {
					return false;
				}
				z += sz;
				tz += az;
			}
		}
		return false;
	}

	/** Ein Spawner fällt sofort auf (dunkler Käfig mit Flammen): der nächste, der gerade im Bild und nicht verdeckt ist. */
	static BlockPos spawnerImBild(LocalPlayer p, ClientLevel level) {
		Vec3 auge = p.getEyePosition(), blick = p.getViewVector(1F);
		BlockPos beste = null;
		double nah = 64;
		int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4;
		for (int x = cx - 4; x <= cx + 4; x++) {
			for (int z = cz - 4; z <= cz + 4; z++) {
				if (!level.getChunkSource().hasChunk(x, z)) {
					continue;
				}
				for (var e : level.getChunk(x, z).getBlockEntities().values()) {
					if (!(e instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity)) {
						continue;
					}
					Vec3 weg = Vec3.atCenterOf(e.getBlockPos()).subtract(auge);
					double d = weg.length();
					if (d < nah && weg.normalize().dot(blick) > 0.55 && sichtbar(level, auge, e.getBlockPos(), 64)) {
						nah = d;
						beste = e.getBlockPos().immutable();
					}
				}
			}
		}
		return beste;
	}

	/** Kann man den Block von hier aus sehen (eine freie Seite, nichts davor)? */
	static boolean sichtbar(ClientLevel level, Vec3 auge, BlockPos b, double weit) {
		Vec3 c = Vec3.atCenterOf(b);
		double d = c.distanceTo(auge);
		if (d > weit) {
			return false;
		}
		if (d < 1.8) {
			return true;
		}
		for (Direction s : Direction.values()) {
			Vec3 seite = c.add(s.getStepX() * 0.48, s.getStepY() * 0.48, s.getStepZ() * 0.48);
			// Nur Seiten, die zu ihm zeigen und frei liegen
			if ((auge.x - c.x) * s.getStepX() + (auge.y - c.y) * s.getStepY() + (auge.z - c.z) * s.getStepZ() <= 0.5 || !durch(level.getBlockState(b.relative(s)))) {
				continue;
			}
			if (strahl(level, auge, seite, b, null)) {
				return true;
			}
		}
		return false;
	}

	/** Sieht er den Block gerade, oder hat er ihn früher gesehen? */
	static boolean kennt(ClientLevel level, Vec3 auge, BlockPos b, double weit) {
		int wand = Stufen.durchWaende();
		if (wand > 0 && b.distToCenterSqr(auge) < (double) wand * wand) {
			return true;
		}
		Map<Long, Boolean> da = BLOECKE.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
		if (da.containsKey(b.asLong())) {
			return true;
		}
		if (!sichtbar(level, auge, b, weit)) {
			return false;
		}
		if (da.size() < GRENZE && wichtig(level.getBlockState(b))) {
			da.put(b.asLong(), Boolean.TRUE);
		}
		return true;
	}

	/** Weiß er von diesem Wesen? Er sieht es, hört es gleich nebenan oder hat es eben noch gesehen. */
	static boolean wesen(LocalPlayer p, Entity e) {
		return wesen(p, e, 15);
	}

	/** {@code sekunden}: so lange weiß er noch, wo es war (Dorfbewohner bleiben in der Gegend). */
	static boolean wesen(LocalPlayer p, Entity e, int sekunden) {
		if (e.distanceTo(p) < Math.max(5, Stufen.durchWaende()) || p.hasLineOfSight(e)) {
			WESEN.put(e.getId(), p.tickCount);
			return true;
		}
		Integer t = WESEN.get(e.getId());
		return t != null && p.tickCount >= t && p.tickCount - t < 20 * sekunden;
	}
}
