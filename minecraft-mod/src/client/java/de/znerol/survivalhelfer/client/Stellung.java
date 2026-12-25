package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Deckung am Lohen-Spawner (seit 1.51.0): ein kleines Häuschen aus Bruchstein. Darin isst und erholt er sich. Sehen
 * die Lohen ihn ein paar Sekunden nicht, vergessen sie ihn: dann macht er die Tür auf, stürmt hinaus, schlägt zu,
 * holt die Ruten und geht wieder hinein, bevor es zu viele Feuerbälle werden.
 */
final class Stellung {
	private Stellung() {
	}

	private static BlockPos ort;
	private static Direction vorn;
	private static boolean draussen;
	private static int amRand;
	/** Mit dem Schwert hinaus zu den letzten ein, zwei Lohen (sonst nur zum Einsammeln). */
	private static boolean jagd;
	private static int ruhig;
	private static int schildFrei;
	private static int klick;
	private static int zeit;
	private static int zuSeit;
	private static int voll;
	private static boolean gebaut;
	private static int draussenSeit;
	private static boolean tuerAuf;
	private static int mitten;
	private static int amBlock;
	private static BlockPos letzterBlock;
	private static final Map<BlockPos, Integer> GEHT_NICHT = new HashMap<>();

	static void vergessen() {
		ort = null;
		nest = null;
	}

	/** Der Platz für die Deckung (oder null, wenn dort keiner passt). */
	static BlockPos platz(ClientLevel level, BlockPos spawner) {
		if (ort != null && spawner.equals(nest)) {
			return ort;
		}
		nest = spawner.immutable();
		falle = false;
		BlockPos lauer = fallenPlatz(level, spawner);
		if (lauer != null) {
			ort = lauer;
			vorn = Direction.NORTH;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (begehbar(level, ort.relative(d))) {
					vorn = d;
				}
			}
			neu();
			falle = true;
			return ort;
		}
		BlockPos fern = fernPlatz(level, spawner);
		if (fern != null) {
			ort = fern;
			vorn = Direction.NORTH;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (leer(level, ort.relative(d)) && level.getBlockState(ort.relative(d).below()).isFaceSturdy(level, ort.relative(d).below(), Direction.UP)) {
					vorn = d; // hier geht es hinaus
				}
			}
			neu();
			return ort;
		}
		ort = null;
		BlockPos beste = null;
		int note = Integer.MAX_VALUE;
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				for (int dy = -1; dy <= 0; dy++) {
					BlockPos f = spawner.offset(dx, dy, dz);
					if (dx == 0 && dz == 0 || !leer(level, f) || !leer(level, f.above())
							|| !level.getBlockState(f.below()).isFaceSturdy(level, f.below(), Direction.UP)) {
						continue;
					}
					int n = (Math.abs(dx) + Math.abs(dz) - 2) * (Math.abs(dx) + Math.abs(dz) - 2) * 3; // zwei Blöcke daneben ist am besten
					n += Math.abs(dx) == 2 && Math.abs(dz) == 2 ? 6 : 0;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						n += leer(level, f.relative(d)) ? 1 : 0;
						n += leer(level, f.relative(d).above()) ? 0 : 3; // hier wäre kein Fenster möglich
					}
					if (n < note) {
						note = n;
						beste = f;
					}
				}
			}
		}
		if (beste != null) {
			ort = beste.immutable();
			int x = spawner.getX() - ort.getX();
			int z = spawner.getZ() - ort.getZ();
			vorn = Math.abs(x) >= Math.abs(z) ? x > 0 ? Direction.EAST : Direction.WEST : z > 0 ? Direction.SOUTH : Direction.NORTH;
			neu();
		}
		return ort;
	}

	/** Wo er hinläuft, um hineinzukommen: ist das Loch schon gegraben, bis auf dessen Boden. */
	static BlockPos zugang(ClientLevel level) {
		return falle && leer(level, ort.below()) ? ort.below() : ort;
	}

	private static BlockPos nest;
	/** Lohen-Falle: in Kopfhöhe ist alles zu, unten bleiben Schlitze offen (siehe {@link #fallenPlatz}). */
	private static boolean falle;
	/** Diese Schlitze bleiben bis zu diesem Tick zu, weil dort etwas hereingeschossen hat. */
	private static final Map<Direction, Integer> SCHLITZ_ZU = new HashMap<>();
	private static int ausfall;

	/**
	 * Der Platz für die Lohen-Falle: direkt am Spawner. Er baut sich ringsum zu, gräbt sich einen Block tief ein und
	 * macht dann unten Schlitze auf. Seine Augen sind so knapp über dem Boden: Lohen, die zwei bis drei Blöcke vor dem
	 * Schlitz stehen, kann er treffen, sie sehen ihn aber nicht (der Block über dem Schlitz ist im Weg).
	 */
	private static BlockPos fallenPlatz(ClientLevel level, BlockPos spawner) {
		BlockPos beste = null;
		double note = -90;
		for (BlockPos f : BlockPos.betweenClosed(spawner.offset(-4, -3, -4), spawner.offset(4, 1, 4))) {
			// Ein Loch von früher (z. B. vor einem Tod) nur, wenn es sonst nichts gibt
			boolean loch = leer(level, f) && leer(level, f.above()) && leer(level, f.below());
			if (!loch && !(begehbar(level, f) && voll(level, f.below())) || f.distManhattan(spawner) < 2 || !voll(level, f.below(2))) {
				continue;
			}
			boolean dicht = true;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				dicht &= voll(level, f.below().relative(d));
			}
			if (!dicht) {
				continue; // unten kämen sie sonst seitlich heran
			}
			int schlitze = 0;
			double weit = Math.sqrt(f.distSqr(spawner));
			double n = -Math.abs(weit - 3.6) * 3 - (loch ? 40 : 0); // direkt am Spawner stehen beim Bauen zu viele um ihn herum; im alten Loch zu bauen dauert zu lange
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = f.relative(d);
				if (begehbar(level, b) && begehbar(level, b.relative(d))) {
					schlitze++;
					n += 3;
					for (int seite = -1; seite <= 1; seite++) {
						// Wo eine Lohe stehen muss, damit er sie trifft
						n += begehbar(level, b.relative(d).relative(d.getClockWise(), seite)) ? 0.5 : 0;
						n += begehbar(level, b.relative(d, 2).relative(d.getClockWise(), seite)) ? 0.3 : 0;
					}
				}
				for (BlockPos x : new BlockPos[] {b, b.above()}) {
					if (!leer(level, x) && !level.getBlockState(x).isCollisionShapeFullBlock(level, x)) {
						n -= 5; // Zaun oder Stufe: da sieht man hindurch
					}
				}
			}
			if (schlitze >= 2 && n > note) {
				note = n;
				beste = f.immutable();
			}
		}
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Falle: {} Note {} Spawner {}", beste, note, spawner);
		}
		return beste;
	}

	private static boolean voll(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).isCollisionShapeFullBlock(level, b) && !level.getBlockState(b).is(Blocks.SPAWNER);
	}

	/** Darf an dieser Seite unten ein Schlitz offen sein? */
	private static boolean schlitz(ClientLevel level, Direction d) {
		BlockPos b = ort.relative(d);
		return falle && gebaut && !erholen && leer(level, ort.below()) && !leer(level, ort.above()) && !leer(level, ort.relative(d).above()) && SCHLITZ_ZU.getOrDefault(d, 0) <= zeit && begehbar(level, b.relative(d)) && level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP);
	}

	/** Abbauen, aber mit der Spitzhacke in der Hand (mit einem Stein in der Hand dauert es ewig). */
	private static void graben(Minecraft mc, LocalPlayer p, BlockPos b, float tempo) {
		if (HolBot.nimm(p, s -> s.is(net.minecraft.tags.ItemTags.PICKAXES)) || !Werkbank.hat(p, s -> s.is(net.minecraft.tags.ItemTags.PICKAXES))) {
			Sicht.abbauen(mc, p, b, tempo);
		}
	}

	private static Entity sprungZiel;
	private static int sprungZeit;
	private static int kritPause;

	/**
	 * Im Fallen zuschlagen: das zählt als kritischer Treffer (mit dem Diamantschwert 10,5 statt 7), dann reichen zwei statt drei
	 * Schläge. Er springt schon, während das Schwert noch lädt. Lohnt nur, wenn es einen Schlag spart.
	 */
	private static boolean kritisch(Minecraft mc, LocalPlayer p, ClientLevel level, Entity ziel) {
		if (sprungZiel != null) {
			if (!sprungZiel.isAlive() || zeit - sprungZeit > 16 || p.onGround() && zeit - sprungZeit > 3) {
				sprungZiel = null; // gelandet, ohne zu treffen: der nächste Schlag wieder normal
				kritPause = zeit + 10;
				return false;
			}
			mc.options.keyUse.setDown(false);
			BotKampf.waffe(p, sprungZiel);
			var k = sprungZiel.getBoundingBox();
			Vec3 t = p.getDeltaMovement().y < 0 ? treffPunkt(p, level, sprungZiel) : null;
			Mensch.schauen(p, t != null ? t : new Vec3((k.minX + k.maxX) / 2, k.minY + 0.3, (k.minZ + k.maxZ) / 2), 40F);
			if (t != null && p.fallDistance > 0 && p.getAttackStrengthScale(0.5F) >= 0.95F) {
				schlagen(mc, p, sprungZiel);
				sprungZiel = null;
			}
			return true;
		}
		if (!(ziel instanceof net.minecraft.world.entity.LivingEntity l) || zeit < kritPause || !p.onGround() || p.isInWater()
				|| p.getAttackStrengthScale(0.5F) < (leer(level, p.blockPosition().above(2)) ? 0.3F : 0.75F)) { // unter dem Deckel ist der Hüpfer ganz kurz
			return false;
		}
		double schaden = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
		if (Math.ceil(l.getHealth() / (schaden * 1.5)) >= Math.ceil(l.getHealth() / schaden)) {
			return false;
		}
		sprungZiel = ziel;
		sprungZeit = zeit;
		mc.options.keyUse.setDown(false);
		mc.options.keySprint.setDown(false);
		mc.options.keyJump.setDown(true);
		return true;
	}

	/** Von drinnen auf Füße schlagen, Schlitze auf- und zumachen. true = dieser Tick ist verbraucht. */
	private static boolean lauern(Minecraft mc, LocalPlayer p, ClientLevel level, List<Entity> gesehen) {
		// Etwas sieht ihn durch einen Schlitz: diese Seite eine Weile zumachen
		boolean fern = p.getHealth() >= 11 && fernWaffe(p) != null;
		for (Entity e : gesehen) {
			if (!fern && e.distanceTo(p) > 3 && p.hurtTime > 0) {
				Vec3 r = e.position().subtract(p.position());
				SCHLITZ_ZU.put(Direction.getApproximateNearest(r.x, 0, r.z), zeit + 20 * 40);
			}
		}
		if (fern && ruhig > 40 && p.getHealth() >= 15) {
			SCHLITZ_ZU.clear(); // erholt: wieder hinausschauen und schießen, sonst sammeln sich draußen immer mehr
		}
		Entity ziel = null;
		Vec3 punkt = null;
		for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(3), x -> x instanceof Enemy && x.isAlive()
				&& !(x instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin))) {
			Vec3 t = treffPunkt(p, level, e);
			if (t != null && (ziel == null || ((net.minecraft.world.entity.LivingEntity) e).getHealth() < ((net.minecraft.world.entity.LivingEntity) ziel).getHealth())) {
				ziel = e;
				punkt = t;
			}
		}
		if (kritisch(mc, p, level, ziel)) {
			return true;
		}
		if (ziel != null) {
			kaempfen(mc, p, ziel, punkt);
			return true;
		}
		if (fern && schiessen(mc, p, gesehen)) {
			return true;
		}
		if (voll(level, ort.below()) && voll(level, ort.below(2))) {
			mc.options.keyUse.setDown(false);
			HolBot.oben(p, "gräbt sich ein", net.minecraft.ChatFormatting.AQUA);
			graben(mc, p, ort.below(), 26F);
			return true;
		}
		if (p.getHealth() < 8) {
			return false; // erst erholen
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos b = ort.relative(d);
			if (schlitz(level, d) && !leer(level, b) && !leer(level, b.above()) && Werkbank.bauBlock(new net.minecraft.world.item.ItemStack(level.getBlockState(b).getBlock()))) {
				mc.options.keyUse.setDown(false);
				HolBot.oben(p, "macht einen Schlitz auf", net.minecraft.ChatFormatting.AQUA);
				graben(mc, p, b, 26F);
				return true;
			}
		}
		if (!fern) {
			locken(p, level, gesehen);
		}
		return false;
	}

	/** Bogen mit Pfeilen, sonst Schneebälle (3 Schaden bei Lohen), oder null. */
	private static Item fernWaffe(LocalPlayer p) {
		return Werkbank.hat(p, s -> s.is(Items.BOW)) && Werkbank.hat(p, s -> s.is(net.minecraft.tags.ItemTags.ARROWS)) ? Items.BOW
				: Werkbank.hat(p, s -> s.is(Items.SNOWBALL)) ? Items.SNOWBALL : null;
	}

	/** Wie viele Lohen leben im Umkreis, auch hinter Wänden? */
	private static int lohen(LocalPlayer p, double weit) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(weit), e -> e instanceof net.minecraft.world.entity.monster.Blaze && e.isAlive()).size();
	}

	private static Entity schussZiel;
	private static int schuesse;
	private static float schussLeben;
	/** Lohen, die er mehrmals nicht getroffen hat (Nummer → bis wann er sie in Ruhe lässt). */
	private static final Map<Integer, Integer> DANEBEN = new HashMap<>();

	private static void geschossen() {
		float leben = ((net.minecraft.world.entity.LivingEntity) schussZiel).getHealth();
		schuesse = leben == schussLeben ? schuesse + 1 : 0;
		schussLeben = leben;
		if (schuesse >= 3) {
			DANEBEN.put(schussZiel.getId(), zeit + 20 * 4);
			schuesse = 0;
		}
	}

	/** Eine Stelle an ihr, zu der ein Pfeil frei fliegt: nicht nur die Sichtlinie, auch knapp daneben muss Platz sein. */
	private static Vec3 freierPunkt(LocalPlayer p, Entity e) {
		Vec3 auge = p.getEyePosition().add(0, -0.1, 0);
		for (double h : new double[] {0.5, 0.35, 0.7, 0.2, 0.85}) {
			Vec3 z = e.position().add(0, e.getBbHeight() * h, 0);
			boolean ok = true;
			for (double y : new double[] {-0.12, 0.12}) {
				ok &= p.level().clip(new ClipContext(auge.add(0, y, 0), z.add(0, y, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
			}
			if (ok) {
				return z;
			}
		}
		return null;
	}

	private static int schussPause;

	/** Durch den Schlitz auf Lohen schießen, die für das Schwert zu weit weg sind. true = dieser Tick ist verbraucht. */
	private static boolean schiessen(Minecraft mc, LocalPlayer p, List<Entity> gesehen) {
		DANEBEN.values().removeIf(t -> t < zeit);
		if (schussZiel == null || !schussZiel.isAlive() || !gesehen.contains(schussZiel) || schussZiel.distanceTo(p) > 15 || DANEBEN.containsKey(schussZiel.getId()) || freierPunkt(p, schussZiel) == null) {
			schussZiel = null;
			schuesse = 0;
			for (Entity e : gesehen) {
				if (e instanceof net.minecraft.world.entity.monster.Blaze && e.distanceTo(p) <= 14 && !DANEBEN.containsKey(e.getId()) && freierPunkt(p, e) != null && (schussZiel == null || e.distanceToSqr(p) < schussZiel.distanceToSqr(p))) {
					schussZiel = e;
				}
			}
		}
		Item womit = fernWaffe(p);
		if (schussZiel == null || womit == null) {
			if (p.isUsingItem() && p.getMainHandItem().is(Items.BOW)) {
				mc.options.keyUse.setDown(false);
			}
			return false;
		}
		HolBot.oben(p, "schießt aus der Falle", net.minecraft.ChatFormatting.RED);
		Sicht.loslassen(mc);
		if (!p.getMainHandItem().is(womit)) {
			mc.options.keyUse.setDown(false);
			HolBot.nimm(p, x -> x.is(womit));
			return true;
		}
		// Flugbahn: Pfeil 3 Blöcke je Tick und wenig Fall, Schneeball 1,5 Blöcke je Tick
		double v = womit == Items.BOW ? 3 : 1.5, g = womit == Items.BOW ? 0.05 : 0.03;
		Vec3 auge = p.getEyePosition();
		double flug = schussZiel.distanceTo(p) / v;
		Vec3 hin = freierPunkt(p, schussZiel).add(schussZiel.getDeltaMovement().multiply(flug, flug * 0.5, flug)).add(0, 0.5 * g * flug * flug, 0);
		boolean drauf = Mensch.schauen(p, hin, 30F);
		if (womit == Items.BOW) {
			boolean fertig = p.isUsingItem() && p.getTicksUsingItem() >= 21 && drauf;
			mc.options.keyUse.setDown(!fertig);
			if (fertig) {
				geschossen();
			}
			if (fertig && Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHUSS d={} zhp={}", schussZiel.distanceTo(p), ((net.minecraft.world.entity.LivingEntity) schussZiel).getHealth());
			}
			return true;
		}
		mc.options.keyUse.setDown(false);
		if (drauf && zeit >= schussPause) { // öfter bringt nichts: nach einem Treffer ist sie eine halbe Sekunde lang geschützt
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
			p.swing(InteractionHand.MAIN_HAND);
			schussPause = zeit + 10;
			geschossen();
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHUSS d={} zhp={}", schussZiel.distanceTo(p), ((net.minecraft.world.entity.LivingEntity) schussZiel).getHealth());
			}
		}
		return true;
	}

	private static int lockPause;
	/** Wenig Leben: alle Schlitze zu, in Ruhe essen und heilen, erst dann wieder lauern. */
	private static boolean erholen;

	/**
	 * Eine Lohe, die ihn sieht, bleibt stehen und schießt. Verliert sie ihn aus den Augen, fliegt sie eine Viertelsekunde lang genau auf
	 * ihn zu (Blaze.BlazeAttackGoal). Also den Schlitz, durch den sie hereinsieht, kurz zu- und gleich wieder aufmachen: so kommt sie
	 * Stück für Stück näher, und die Feuerbälle treffen die Wand.
	 */
	private static void locken(LocalPlayer p, ClientLevel level, List<Entity> gesehen) {
		if (zeit < lockPause || Griff.zaehlen(p, Werkbank::bauBlock) < 2) {
			return;
		}
		for (Entity e : gesehen) {
			if (!(e instanceof net.minecraft.world.entity.monster.Blaze) || e.distanceTo(p) < 3.4F) {
				continue;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = ort.relative(d);
				if (leer(level, b) && new net.minecraft.world.phys.AABB(b).clip(p.getEyePosition(), e.getEyePosition()).isPresent()) {
					SCHLITZ_ZU.put(d, zeit + 9);
					lockPause = zeit + 28;
				}
			}
		}
	}

	private static void neu() {
		lockPause = 0;
		erholen = false;
		holSeite = null;
		holPause = 0;
		holFehler = 0;
		draussen = false;
		ruhig = 0;
		tuerAuf = false;
		GEHT_NICHT.clear();
		SCHLITZ_ZU.clear();
		gebaut = false;
	}

	/**
	 * Ein Platz gut 17 Blöcke vom Spawner entfernt und außer Sicht: Bleibt man weiter als 16 Blöcke weg, macht der
	 * Spawner Pause. Sonst kommen beim Erholen ständig neue Lohen nach. Gesucht wird zu Fuß vom Spawner aus.
	 */
	private static BlockPos fernPlatz(ClientLevel level, BlockPos spawner) {
		Map<BlockPos, Integer> weit = new HashMap<>();
		java.util.ArrayDeque<BlockPos> offen = new java.util.ArrayDeque<>();
		for (BlockPos b : BlockPos.betweenClosed(spawner.offset(-3, -2, -3), spawner.offset(3, 0, 3))) {
			if (begehbar(level, b)) {
				weit.put(b.immutable(), 0);
				offen.add(b.immutable());
			}
		}
		BlockPos beste = null;
		int note = Integer.MAX_VALUE;
		while (!offen.isEmpty() && weit.size() < 6000) {
			BlockPos b = offen.poll();
			int w = weit.get(b);
			if (w > 45 || w > note) {
				break;
			}
			double d = Math.sqrt(b.distSqr(spawner));
			if (d > 17.5 && d < 26) {
				int n = w;
				for (Direction r : Direction.Plane.HORIZONTAL) {
					n += (leer(level, b.relative(r)) ? 1 : 0) + (leer(level, b.relative(r).above()) ? 1 : 0);
					n += leer(level, b.relative(r).below()) ? 3 : 0; // hier geht es hinunter
				}
				n += leer(level, b.above(2)) ? 2 : 0;
				boolean sicht = level.clip(new ClipContext(Vec3.atCenterOf(b.above()), Vec3.atCenterOf(spawner.above(2)), ClipContext.Block.COLLIDER,
						ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() == HitResult.Type.MISS;
				n += sicht ? 14 : 0;
				if (n < note) {
					note = n;
					beste = b;
				}
			}
			for (Direction r : Direction.Plane.HORIZONTAL) {
				for (int dy = 1; dy >= -2; dy--) {
					BlockPos x = b.relative(r).above(dy);
					if (begehbar(level, x) && (dy <= 0 || leer(level, b.above(2))) && (dy >= 0 || leer(level, b.relative(r).above()))) {
						if (weit.putIfAbsent(x, w + 1) == null) {
							offen.add(x);
						}
						break;
					}
				}
			}
		}
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Deckung fern: {} Weg {} Note {} ({} Zellen)", beste, beste == null ? 0 : weit.get(beste), note, weit.size());
		}
		return beste;
	}

	private static boolean begehbar(ClientLevel level, BlockPos b) {
		return leer(level, b) && leer(level, b.above()) && level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)
				&& !level.getBlockState(b).is(net.minecraft.tags.BlockTags.FIRE);
	}

	private static boolean leer(ClientLevel level, BlockPos b) {
		BlockState s = level.getBlockState(b);
		return s.getCollisionShape(level, b).isEmpty() && s.getFluidState().isEmpty();
	}

	static boolean steht(LocalPlayer p) {
		return ort != null && (p.blockPosition().equals(ort) || falle && p.blockPosition().equals(ort.below())
				|| falle && holSeite != null && p.blockPosition().equals(ort.below().relative(holSeite)));
	}

	/** In diese Richtung holt er gerade eine Rute (siehe {@link #ruteHolen}). */
	private static Direction holSeite;
	private static int holSeit;
	private static int holPause;
	private static int holFehler;
	private static boolean holZurueck;

	/** Liegt eine Rute so, dass er sie von dem Graben auf dieser Seite aus einsammeln kann? */
	private static boolean ruteBei(ClientLevel level, Direction d) {
		Vec3 m = Vec3.atBottomCenterOf(ort.relative(d));
		return !level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(m.x - 1.5, m.y - 1.2, m.z - 1.5, m.x + 1.5, m.y + 0.6, m.z + 1.5),
				e -> e.getItem().is(Items.BLAZE_ROD)).isEmpty();
	}

	/** Kann er auf dieser Seite einen Block weit vorgraben? Darunter muss Boden sein, und oben bleibt der Block als Dach. */
	private static boolean grabenGeht(ClientLevel level, Direction d) {
		BlockPos boden = ort.below().relative(d);
		return voll(level, boden.below()) && !leer(level, ort.above().relative(d)) && !level.getBlockState(ort.relative(d)).is(Blocks.SPAWNER)
				&& (leer(level, boden) || level.getBlockState(boden).getDestroySpeed(level, boden) >= 0 && level.getBlockState(boden).getDestroySpeed(level, boden) < 5)
				&& (leer(level, ort.relative(d)) || Werkbank.bauBlock(new net.minecraft.world.item.ItemStack(level.getBlockState(ort.relative(d)).getBlock())));
	}

	/**
	 * Eine Rute gleich vor dem Schlitz: Er gräbt aus der Grube heraus einen Block weit vor (der obere Block bleibt sein Dach), macht einen
	 * Schritt, sammelt sie ein und geht zurück. So muss er nicht hinaus zu den Lohen. true = dieser Tick ist verbraucht.
	 */
	private static boolean ruteHolen(Minecraft mc, LocalPlayer p, ClientLevel level, int sehen) {
		if (holSeite == null) {
			if (zeit < holPause || !gebaut || leer(level, ort.above()) || p.getY() > ort.getY() - 0.5 || !p.onGround() || p.getHealth() < 14 || sehen > 3 || um(p, p, 2.8) > 0) {
				return false;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (ruteBei(level, d) && grabenGeht(level, d)) {
					holSeite = d;
					holSeit = zeit;
					holZurueck = false;
					break;
				}
			}
			if (holSeite == null) {
				return false;
			}
		}
		HolBot.tastenLos(mc);
		mc.options.keyUse.setDown(false);
		HolBot.oben(p, holZurueck ? "geht in Deckung" : "holt eine Lohenrute", net.minecraft.ChatFormatting.AQUA);
		Vec3 mitte = Vec3.atBottomCenterOf(ort.below());
		boolean da = ruteBei(level, holSeite);
		if (!holZurueck && (!da || zeit - holSeit > 90 || p.getHealth() < 9 || !grabenGeht(level, holSeite))) {
			holFehler = da ? holFehler + 1 : 0;
			holPause = zeit + (da ? 200 : 20);
			holZurueck = true;
			holSeit = zeit;
		}
		if (holZurueck) {
			if (mitte.subtract(p.position()).horizontalDistance() < 0.2 || zeit - holSeit > 40) {
				holSeite = null;
				Sicht.loslassen(mc);
				return false;
			}
			schritt(mc, p, mitte);
			return true;
		}
		for (BlockPos b : new BlockPos[] {ort.relative(holSeite), ort.below().relative(holSeite)}) {
			if (!leer(level, b)) {
				graben(mc, p, b, 32F);
				return true;
			}
		}
		Sicht.loslassen(mc);
		schritt(mc, p, mitte.add(holSeite.getStepX() * 1.15, 0, holSeite.getStepZ() * 1.15));
		return true;
	}

	/** Ein Schritt in diese Richtung, ohne sich umzudrehen (Umdrehen kostet unter Beschuss zu viel Zeit). */
	private static void schritt(Minecraft mc, LocalPlayer p, Vec3 ziel) {
		float zur = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(p.getX() - ziel.x, ziel.z - p.getZ())) - p.getYRot());
		mc.options.keyUp.setDown(Math.abs(zur) < 67);
		mc.options.keyDown.setDown(Math.abs(zur) > 113);
		mc.options.keyRight.setDown(zur > 23 && zur < 157);
		mc.options.keyLeft.setDown(zur < -23 && zur > -157);
		mc.options.keySprint.setDown(false);
	}

	/** Der letzte halbe Schritt: genau in die Mitte des Platzes. */
	static boolean fastDa(Minecraft mc, LocalPlayer p) {
		Vec3 m = Vec3.atBottomCenterOf(ort);
		if (falle && ausgang != null && rausTick > 0 && zeitSeit(p) < 20 * 12 && Math.abs(m.y - p.getY()) < 1.3
				&& (m.subtract(p.position()).horizontalDistance() < 4.5 || gerade(p, Vec3.atBottomCenterOf(ort.relative(ausgang))))) {
			// Nach dem Ruten-Holen auf direktem Weg durch dieselbe Tür zurück
			BlockPos vorTuer = ort.relative(ausgang);
			Reise.stopp();
			HolBot.renne(mc, p, p.blockPosition().equals(vorTuer) ? m : Vec3.atBottomCenterOf(vorTuer), p.horizontalCollision);
			return true;
		}
		if (m.subtract(p.position()).horizontalDistance() > 1.1 || Math.abs(m.y - p.getY()) > 0.6) {
			return false;
		}
		Reise.stopp();
		HolBot.gehe(mc, p, m, false);
		mc.options.keySprint.setDown(false);
		return true;
	}

	/** Beim Ruten-Holen zählt nur das Tempo: Schild und Ausweichen würden ihn jedes Mal umdrehen, dann steht er auf der Stelle. */
	static boolean rennt(LocalPlayer p) {
		return sammelt(p) || falle && !draussen && !steht(p) && rausTick > 0 && zeitSeit(p) < 20 * 20 && ort != null && ort.closerThan(p.blockPosition(), 20)
				&& Werkbank.hat(p, s -> s.is(Items.BOW));
	}

	/** Ist die gerade Strecke dorthin frei und der Boden überall fest? Dann kann er ohne Wegsuche losrennen. */
	private static boolean gerade(LocalPlayer p, Vec3 ziel) {
		ClientLevel level = (ClientLevel) p.level();
		Vec3 weg = ziel.subtract(p.position());
		double lang = weg.horizontalDistance();
		if (lang > 18 || Math.abs(weg.y) > 1.1) {
			return false;
		}
		int y = (int) Math.floor(ziel.y + 0.1);
		Vec3 quer = new Vec3(-weg.z, 0, weg.x).normalize().scale(0.3);
		for (double s = 0.8; s < lang; s += 0.4) {
			for (int seite = -1; seite <= 1; seite += 2) {
				Vec3 v = p.position().add(weg.scale(s / lang)).add(quer.scale(seite));
				BlockPos b = BlockPos.containing(v.x, y, v.z);
				if (b.getX() == ort.getX() && b.getZ() == ort.getZ()) {
					continue;
				}
				if (!leer(level, b) || !leer(level, b.above()) || !level.getFluidState(b).isEmpty() || level.getBlockState(b).is(net.minecraft.tags.BlockTags.FIRE)
						|| !level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)) {
					return false;
				}
			}
		}
		return true;
	}

	/** Geradeaus zur nächsten Rute rennen. false = da ist etwas im Weg, dann mit Wegsuche. */
	static boolean zurRute(Minecraft mc, LocalPlayer p) {
		Entity e = beute(p);
		if (e == null || !gerade(p, e.position())) {
			return false;
		}
		Reise.stopp();
		Sicht.loslassen(mc);
		mc.options.keyUse.setDown(false);
		mc.options.keyShift.setDown(false);
		HolBot.renne(mc, p, e.position(), p.horizontalCollision);
		return true;
	}

	/** Mit Bogen in der Tasche geht er nur hinaus, um Ruten zu holen (kämpfen kann er besser aus der Falle). */
	static boolean sammelt(LocalPlayer p) {
		return falle && draussen && ort != null && Werkbank.hat(p, s -> s.is(Items.BOW)) && beute(p) != null;
	}

	/** Mehrere Schützen und die Deckung ist nah: erst dorthin statt draußen zu kämpfen. */
	static boolean hin(LocalPlayer p) {
		if (ort == null || steht(p) || !ort.closerThan(p.blockPosition(), 45)) {
			return false;
		}
		int n = schuetzen(p).size();
		// Lange nichts getroffen: Sie sind so nicht zu erreichen. Hineingehen, essen, dann neu ansetzen
		boolean patt = BotKampf.ohneSchlag(p) > 20 * 15 && zeitSeit(p) > 20 * 15;
		if (sammelt(p)) {
			// Mit Bogen: draußen nur im Laufen einsammeln. Lohen, die ihn neu sehen, laden erst 3 Sekunden auf: so lange rennt er
			// auf jeden Fall, danach nur noch zu nahen Ruten
			int t = zeitSeit(p);
			double d = beute(p).distanceTo(p);
			boolean um = t > 20 * 14 || p.getHealth() < 11 || um(p, p, 3.4) >= 3 || t > 45 && (n >= 4 && d > 2.5 || n >= 2 && d > 5 || n == 1 && d > 10);
			if (um) {
				draussen = false;
			}
		} else if (draussen && jagd && falle && zeitSeit(p) < 20 * 12 && p.getHealth() >= 15 && lohen(p, 14) >= 1 && lohen(p, 14) <= 2) {
			return false; // die ein, zwei Lohen mit dem Schwert
		} else if (draussen && (n > 0 && (schwach(p, n) || patt) || falle && (beute(p) == null || zeitSeit(p) > 20 * 4))) {
			draussen = false; // genug, zurück ins Häuschen
		}
		if (draussen && n == 0 && p.getHealth() <= 12) {
			draussen = false; // keiner sieht ihn: gute Gelegenheit zum Erholen
		}
		// Steht das Häuschen noch nicht, bringt es mitten im Kampf nichts: bei gutem Leben erst kämpfen
		return !draussen && (n > 0 && (falle || gebaut || p.getHealth() < 15) || rennt(p)); // nach dem Ruten-Holen immer erst zurück
	}

	/** Auf den letzten Metern des Rückzugs: nicht mehr für jeden Feuerball stehen bleiben. */
	static boolean eilig(LocalPlayer p) {
		if (steht(p) && !draussen && naechsterBlock((ClientLevel) p.level()) != null && Griff.zaehlen(p, Werkbank::bauBlock) > 0) {
			return true; // eine Wand hält alles ab: erst zumauern, statt hinter dem Schild zu warten
		}
		return ort != null && !draussen && gebaut && !steht(p) && ort.closerThan(p.blockPosition(), 5) && !schuetzen(p).isEmpty();
	}

	/** Auf dem Rückweg: eine Lohe direkt neben ihm bekommt einen Schlag (und fliegt ein Stück weg). true = dieser Tick ist verbraucht. */
	static boolean imVorbeigehen(Minecraft mc, LocalPlayer p) {
		if (p.getAttackStrengthScale(0.5F) < 0.9F) {
			return false;
		}
		// Auch Magmawürfel und Witherskelette: sie springen ihm nach und versperren die Grube
		boolean nah = ort.closerThan(p.blockPosition(), 4); // weiter weg gilt bei Lohen: rennen, nicht anhalten
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(3), x -> x instanceof Enemy && x.isAlive()
				&& !(x instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin) && (nah || !(x instanceof net.minecraft.world.entity.monster.Blaze)))) {
			Vec3 punkt = e.distanceTo(p) < 2.7F ? treffPunkt(p, (ClientLevel) p.level(), e) : null;
			if (punkt != null) {
				kaempfen(mc, p, e, punkt);
				return true;
			}
		}
		return false;
	}

	private static int ohneTreffer;
	private static int rausTick;
	/** Die Tür, durch die er zuletzt hinaus ist. */
	private static Direction ausgang;

	private static int zeitSeit(LocalPlayer p) {
		return p.tickCount < rausTick ? 9999 : p.tickCount - rausTick;
	}

	/** Ist er gerade nicht zum Kämpfen draußen? */
	static boolean rein() {
		return !draussen;
	}

	private static boolean schwach(LocalPlayer p, int schuetzen) {
		// Zwei oder mehr direkt an ihm: das kostet in wenigen Sekunden alle Herzen, sofort weg
		int dran = um(p, p, 3.4);
		if (dran >= 3 || dran == 2 && p.getHealth() < 19) {
			return true;
		}
		return p.getHealth() <= (schuetzen >= 3 ? 16 : schuetzen == 2 ? 14 : 10);
	}

	static boolean istDraussen() {
		return draussen;
	}

	/** Wie viele andere Lohen sind so nah an e? */
	static int um(LocalPlayer p, Entity e, double weite) {
		return p.level().getEntities(e, e.getBoundingBox().inflate(weite), x -> x instanceof net.minecraft.world.entity.monster.Blaze && x.isAlive() && x.distanceTo(e) < weite).size();
	}

	/** Nah genug am Häuschen? Weiter weg ist der Rückweg zu lang, wenn es brenzlig wird. */
	static boolean nah(Entity e) {
		return nest == null || Math.abs(e.getY() - nest.getY()) < 5 && Vec3.atBottomCenterOf(nest).subtract(e.position()).horizontalDistance() < 7.5;
	}

	/** Liegt der Boden dort so tief unter dem Häuschen, dass er nicht mehr einfach zurücklaufen kann? */
	static boolean zuTief(BlockPos b) {
		return nest != null && b.getY() < nest.getY() - 2;
	}

	/** Die nächste Lohe, zu der er hinlaufen kann (nicht zu hoch oder zu tief), oder null. */
	static Entity naechste(LocalPlayer p, boolean weit) {
		return p.level().getEntities(p, new net.minecraft.world.phys.AABB(nest).inflate(weit ? 15 : 5, 1.5, weit ? 15 : 5), e -> e instanceof net.minecraft.world.entity.monster.Blaze && e.isAlive())
				.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
	}

	private static List<Entity> schuetzen(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(20), e -> e instanceof Enemy && e.isAlive()
				&& (e instanceof net.minecraft.world.entity.monster.Blaze || e instanceof net.minecraft.world.entity.monster.Ghast) && p.hasLineOfSight(e));
	}

	private static boolean fehlt(ClientLevel level, BlockPos b) {
		return leer(level, b) && GEHT_NICHT.getOrDefault(b, -9999) < zeit;
	}

	/** Könnte auf dieser Seite unten ein Schlitz sein, vor dem Lohen stehen können? */
	private static boolean schlitzSeite(ClientLevel level, Direction d) {
		BlockPos b = ort.relative(d);
		return begehbar(level, b.relative(d)) && level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP) && !level.getBlockState(b).is(Blocks.SPAWNER);
	}

	/** Unter Beschuss reichen oben zwei Seiten (für zwei Schlitze), mit wenig Leben eine: daran hält der Deckel, und eingegraben sieht ihn keiner. */
	private static boolean obenReicht(ClientLevel level, LocalPlayer p) {
		if (!falle) {
			return false;
		}
		int gut = 0, oben = 0, moeglich = 0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (leer(level, ort.relative(d)) && !schlitz(level, d)) {
				return false; // unten muss erst alles zu sein
			}
			boolean zu = !leer(level, ort.above().relative(d));
			oben += zu ? 1 : 0;
			gut += zu && schlitzSeite(level, d) ? 1 : 0;
			moeglich += schlitzSeite(level, d) ? 1 : 0;
		}
		return oben > 0 && (gut >= Math.min(2, moeglich) || p.getHealth() < 11) && (p.getY() < ort.getY() - 0.5 || p.hurtTime > 0 || !schuetzen(p).isEmpty());
	}

	private static BlockPos naechsterBlock(ClientLevel level) {
		LocalPlayer ich = Minecraft.getInstance().player;
		if (obenReicht(level, ich)) {
			return leer(level, ort.below()) && ich.getY() < ort.getY() - 0.5 && fehlt(level, ort.above()) ? ort.above() : null;
		}
		if (falle && !gebaut) {
			// Unter Beschuss: Seite für Seite ganz zu, zuerst da, wo die meisten schießen
			LocalPlayer p = Minecraft.getInstance().player;
			List<Entity> s = schuetzen(p);
			List<Direction> seiten = new ArrayList<>(List.of(vorn, vorn.getClockWise(), vorn.getCounterClockWise(), vorn.getOpposite()));
			seiten.sort(java.util.Comparator.comparingInt(d -> (int) -s.stream().filter(e -> (e.getX() - p.getX()) * d.getStepX() + (e.getZ() - p.getZ()) * d.getStepZ() > 0.6 * e.distanceTo(p)).count()));
			for (int h = 0; h <= 1; h++) { // erst unten ringsum, dann oben (zuerst da, wo ein Schlitz hinkommt)
				if (h == 1) {
					seiten.sort(java.util.Comparator.comparingInt(d -> schlitzSeite(level, d) ? 0 : 1));
				}
				for (Direction d : seiten) {
					if (fehlt(level, ort.above(h).relative(d)) && !leer(level, ort.above(h).relative(d).below())) {
						return ort.above(h).relative(d);
					}
				}
			}
		}
		// Zuerst zu den Füßen und in Kopfhöhe rundherum, dann das Dach
		for (int h = 0; h <= 1; h++) {
			for (Direction d : new Direction[] {vorn, vorn.getClockWise(), vorn.getCounterClockWise(), vorn.getOpposite()}) {
				BlockPos b = ort.above(h).relative(d);
				if (fehlt(level, b) && !(h == 0 && schlitz(level, d))) {
					if (h == 0 && leer(level, b.below()) && fehlt(level, b.below())) {
						return b.below(); // hier geht es hinunter: erst den Boden
					}
					if (h == 1 && leer(level, b.below()) && leer(level, ort.below()) && GEHT_NICHT.getOrDefault(b.below(), -9999) < zeit) {
						return b.below(); // aus dem Loch heraus geht der obere nur auf dem unteren (der kommt danach wieder weg)
					}
					return b;
				}
			}
		}
		if (falle) {
			// Erst eingraben, dann den Deckel gleich über den Kopf: der hält an den Wänden, das geht mit einem Klick
			LocalPlayer p = Minecraft.getInstance().player;
			return leer(level, ort.below()) && p.getY() < ort.getY() - 0.5 && fehlt(level, ort.above()) ? ort.above() : null;
		}
		BlockPos dach = ort.above(2);
		if (fehlt(level, dach)) {
			boolean halt = !leer(level, dach.above());
			for (Direction d : Direction.Plane.HORIZONTAL) {
				halt |= !leer(level, dach.relative(d));
			}
			if (halt) {
				return dach;
			}
			// Ein Hilfsblock oben auf einer Wand, daran hält das Dach. Klappt eine Seite nicht, die nächste
			for (Direction d : new Direction[] {vorn.getOpposite(), vorn.getClockWise(), vorn.getCounterClockWise(), vorn}) {
				if (fehlt(level, dach.relative(d)) && !leer(level, dach.relative(d).below())) {
					return dach.relative(d);
				}
			}
		}
		return null;
	}

	/** Hier geht er hinaus: eine Seite mit Boden, am liebsten vorn. */
	/** Eine Lohenrute gleich vor der Falle, die er schnell holen kann. */
	private static net.minecraft.world.entity.item.ItemEntity beute(LocalPlayer p) {
		return p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(ort).inflate(Werkbank.hat(p, s -> s.is(Items.BOW)) ? 15 : 7, 1.6, Werkbank.hat(p, s -> s.is(Items.BOW)) ? 15 : 7),
				e -> e.getItem().is(Items.BLAZE_ROD) && !e.isInLava()).stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
	}

	private static Direction tuer(LocalPlayer p, ClientLevel level) {
		Entity rute = falle ? beute(p) : null;
		if (rute != null) {
			// Die Seite, die der Rute am nächsten ist
			Direction beste = null;
			double weit = Double.MAX_VALUE;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				double w = rute.position().distanceTo(Vec3.atBottomCenterOf(ort.relative(d, 2)));
				if (w < weit && begehbar(level, ort.relative(d, 2)) && level.getBlockState(ort.relative(d).below()).isFaceSturdy(level, ort.relative(d).below(), Direction.UP)
						&& !level.getBlockState(ort.relative(d)).is(Blocks.SPAWNER) && !level.getBlockState(ort.relative(d).above()).is(Blocks.SPAWNER)) {
					weit = w;
					beste = d;
				}
			}
			if (beste != null) {
				return beste;
			}
		}
		for (Direction d : new Direction[] {vorn, vorn.getClockWise(), vorn.getCounterClockWise(), vorn.getOpposite()}) {
			BlockPos b = ort.relative(d);
			if (level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP) && !level.getBlockState(b).is(Blocks.SPAWNER)
					&& !level.getBlockState(b.above()).is(Blocks.SPAWNER)) {
				return d;
			}
		}
		return vorn;
	}

	/** Einmal pro Tick, solange er in der Deckung steht. false = der Bot soll etwas anderes tun (z. B. Ruten holen). */
	static boolean tick(Minecraft mc, LocalPlayer p, boolean beuteDraussen) {
		ClientLevel level = (ClientLevel) p.level();
		zeit++;
		List<Entity> feinde = p.level().getEntities(p, p.getBoundingBox().inflate(16), e -> e instanceof Enemy && e.isAlive()
				&& !(e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin) && p.hasLineOfSight(e));
		ruhig = feinde.isEmpty() ? ruhig + 1 : 0;
		float hp = p.getHealth();
		ohneTreffer = p.hurtTime > 0 ? 0 : ohneTreffer + 1;
		if (falle && zeit % 100 == 0 && Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Falle: ruhig {} ohneTreffer {} sehen {} dran {} rute {} dach {} lohen {}", ruhig, ohneTreffer, feinde.size(), um(p, p, 2.2), beute(p) != null, !leer(level, ort.above()), lohen(p, 14));
		}
		if (draussen) {
			if (zeit - draussenSeit < 80 && (sammelt(p) || !schwach(p, schuetzen(p).size()))) {
				HolBot.tastenLos(mc);
				mc.options.keyShift.setDown(false);
				HolBot.oben(p, "stürmt hinaus", net.minecraft.ChatFormatting.RED);
				HolBot.renne(mc, p, Vec3.atBottomCenterOf(ort.relative(tuer(p, level), 2)), p.horizontalCollision);
				return true; // erst ganz vor die Tür, dann kämpfen
			}
			draussen = false;
			zuSeit = zeit;
		}
		// Steht er noch auf dem Rand der Grube: zuerst hinein. Schleichend fällt er nicht hinunter und wäre oben ein leichtes Ziel
		if (falle && p.onGround() && p.getY() > ort.getY() - 0.4 && leer(level, ort.below()) && ++amRand < 30) {
			HolBot.tastenLos(mc);
			Sicht.loslassen(mc);
			mc.options.keyShift.setDown(false);
			HolBot.oben(p, "geht in Deckung", net.minecraft.ChatFormatting.AQUA);
			schritt(mc, p, Vec3.atBottomCenterOf(ort));
			return true;
		}
		if (p.getY() < ort.getY() - 0.4) {
			amRand = 0;
		}
		// Erholt und eine Weile unsichtbar gewesen: die Lohen haben ihn vergessen. Jetzt hinaus und schnell zuschlagen.
		voll = hp >= 19F ? voll + 1 : 0; // je länger er drin sitzt, desto mehr Lohen kommen dazu
		boolean satt = p.getFoodData().getFoodLevel() >= 18 || !Werkbank.hat(p, HolBot::istEssen);
		boolean fern = falle && fernWaffe(p) != null;
		// Mit Bogen: Lohen abschießen, bis nur noch wenige da sind, dann gleich einsammeln. Wartet er auf völlige Ruhe,
		// kommt schon die nächste Welle, und am Ende sind die Pfeile leer und keine Rute ist geholt
		// Sieht er länger keine und es sind nur ein, zwei da: hinaus und mit dem Schwert hin, sonst wartet er ewig
		boolean raus = fern && beute(p) == null && hp >= 19 && ruhig > 100 && lohen(p, 14) >= 1 && lohen(p, 14) <= 2 && zeit - ausfall > 20 * 8
				|| fern && beute(p) != null && holSeite == null && zeit - ausfall > 20 * 4
				&& (hp >= 17 && ruhig > 12 && lohen(p, 14) <= (hp < 19 ? 0 : ruhig > 60 ? 2 : 1)
						|| hp >= 19 && ohneTreffer > 20 && (feinde.size() <= 2 && lohen(p, 14) <= 3 || ruhig > 20 && lohen(p, 14) <= 6))
				|| !fern && (!falle || // Lohen, die ihn neu sehen, laden erst 3 Sekunden auf: hat ihn lange keine gesehen, kann er kurz hinausflitzen
				beute(p) != null && holSeite == null && (holFehler >= 3 || Direction.Plane.HORIZONTAL.stream().noneMatch(d -> ruteBei(level, d) && grabenGeht(level, d))) && (ruhig > 65 || ohneTreffer > 100 && feinde.size() <= 4) && hp >= 18 && um(p, p, 2.2) == 0 && zeit - ausfall > 20 * 5 || BotKampf.ohneSchlag(p) > 20 * 240 && voll > 20 * 240);
		if (falle && lohen(p, 18) > 7 && (beute(p) == null || beute(p).distanceTo(p) > 3)) {
			raus = false; // so viele auf einmal überlebt er draußen nicht
		}
		if (raus && (satt || falle) && (falle || voll > 20 * 7 || voll > 10 && ruhig > 30 && anDerTuer(p, tuer(p, level)) <= 2 || zeit - zuSeit > 20 * 40 && hp > 14) || tuerAuf) {
			tuerAuf = hp > 10;
			Direction t = tuer(p, level);
			for (BlockPos x : falle ? new BlockPos[] {ort.above(), ort.above().relative(t), ort.relative(t)} : new BlockPos[] {ort.above().relative(t), ort.relative(t)}) {
				if (!leer(level, x) && tuerAuf) {
					HolBot.tastenLos(mc);
					mc.options.keyUse.setDown(false);
					HolBot.oben(p, "macht die Tür auf", net.minecraft.ChatFormatting.AQUA);
					graben(mc, p, x, 30F);
					return true;
				}
			}
			if (tuerAuf) {
				tuerAuf = false;
				voll = 0;
				draussen = true;
				jagd = fern && beute(p) == null;
				ausfall = zeit;
				draussenSeit = zeit;
				rausTick = p.tickCount;
				ausgang = t;
				Sicht.loslassen(mc);
				return false;
			}
		}
		for (BlockPos x : new BlockPos[] {ort, ort.above(), ort.below()}) {
			if (level.getBlockState(x).is(net.minecraft.tags.BlockTags.FIRE)) {
				HolBot.tastenLos(mc);
				mc.options.keyUse.setDown(false);
				HolBot.oben(p, "macht das Feuer aus", net.minecraft.ChatFormatting.RED);
				graben(mc, p, x, 35F);
				return true;
			}
		}
		erholen = p.getHealth() < 9 || erholen && p.getHealth() < 17;
		if (falle && ruteHolen(mc, p, level, feinde.size())) {
			return true;
		}
		HolBot.tastenLos(mc);
		// Steht eine Lohe direkt neben ihm, bringt Mauern nichts (sie steht im Weg und schlägt zu): erst sie erledigen
		// Sitzt er aber schon in der Grube und mehrere schießen, hält der Deckel mehr ab als jeder Schlag
		boolean erstZu = falle && feinde.size() >= 2 && p.getY() < ort.getY() + 0.5 && amBlock < 25 && um(p, p, 0.9) == 0 && Griff.zaehlen(p, Werkbank::bauBlock) > 0 && naechsterBlock(level) != null;
		for (Entity e : erstZu ? List.<Entity>of() : feinde) {
			Vec3 punkt = e.distanceTo(p) < 2.6F ? treffPunkt(p, level, e) : null;
			if (punkt != null) {
				kaempfen(mc, p, e, punkt);
				return true;
			}
		}
		Vec3 mitte = Vec3.atBottomCenterOf(ort);
		if (Math.max(Math.abs(mitte.x - p.getX()), Math.abs(mitte.z - p.getZ())) > 0.17 && ++mitten < 25) {
			// Ragt er in den Nachbarblock, geht dort keine Wand hin
			mc.options.keyUse.setDown(false);
			schritt(mc, p, mitte);
			mc.options.keyShift.setDown(true);
			return true;
		}
		if (mitten > 0) {
			mitten = mitten >= 25 ? mitten + 1 : 0;
			if (mitten > 60) {
				mitten = 0;
			}
		}
		BlockPos b = Griff.zaehlen(p, Werkbank::bauBlock) > 0 ? naechsterBlock(level) : null;
		if (b != null) {
			mc.options.keyUse.setDown(false);
			HolBot.oben(p, "baut sich eine Deckung", net.minecraft.ChatFormatting.AQUA);
			Griff.eilig = !feinde.isEmpty() || p.hurtTime > 0;
			int r = Griff.setzen(mc, p, b, Werkbank::bauBlock);
			Griff.eilig = false;
			if (b.getY() == ort.getY() + 2 && !b.equals(ort.above(2)) || b.getY() == ort.getY() + 1 && !b.equals(ort.above()) && p.getY() < ort.getY() + 0.5) {
				mc.options.keyJump.setDown(true); // oben auf die Wand: das sieht er nur im Sprung
			}
			amBlock = b.equals(letzterBlock) ? amBlock + 1 : 0;
			letzterBlock = b.immutable();
			if (r == Griff.GEHT_NICHT || amBlock > 60) {
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Deckung: {} geht nicht (Platz {}, vorn {}) r={} am={} unten={} hand={} bei={} blick={}/{}", b, ort, vorn, r, amBlock, level.getBlockState(b.below()), p.getMainHandItem(), p.position(), (int) p.getYRot(), (int) p.getXRot());
				}
				GEHT_NICHT.put(b.immutable(), zeit + 20 * (b.equals(ort.above()) ? 2 : 45));
				amBlock = 0;
			}
			return true;
		}
		gebaut = true;
		if (falle && lauern(mc, p, level, feinde)) {
			return true;
		}
		// Etwas ist mit hereingekommen oder ein Block fehlt noch: zuschlagen
		for (Entity e : feinde) {
			Vec3 punkt = treffPunkt(p, level, e);
			if (punkt != null) {
				kaempfen(mc, p, e, punkt);
				return true;
			}
		}
		HolBot.oben(p, falle && hp >= 18 ? "lauert in der Lohen-Falle" : hp < 18 ? "erholt sich in der Deckung (" + (int) hp / 2 + " Herzen)" : "wartet in der Deckung", net.minecraft.ChatFormatting.GOLD);
		if (p.getFoodData().needsFood() && HolBot.nimm(p, HolBot::istEssen)) {
			Sicht.essen(mc, p);
		} else {
			mc.options.keyUse.setDown(false);
		}
		return true;
	}

	/** Wie viele Lohen warten direkt vor der Tür? */
	private static int anDerTuer(LocalPlayer p, Direction t) {
		return p.level().getEntities(p, new net.minecraft.world.phys.AABB(ort.relative(t, 2)).inflate(2.5), e -> e instanceof net.minecraft.world.entity.monster.Blaze && e.isAlive()).size();
	}

	/** Ein Punkt des Gegners, den er von hier aus trifft (oder null). */
	private static Vec3 treffPunkt(LocalPlayer p, ClientLevel level, Entity e) {
		var k = e.getBoundingBox().deflate(0.06);
		Vec3 auge = p.getEyePosition();
		List<Vec3> punkte = new ArrayList<>();
		punkte.add(new Vec3(Mth.clamp(auge.x, k.minX, k.maxX), Mth.clamp(auge.y, k.minY, k.maxY), Mth.clamp(auge.z, k.minZ, k.maxZ)));
		for (double h : new double[] {0.8, 0.5, 0.15}) {
			punkte.add(new Vec3((k.minX + k.maxX) / 2, Mth.lerp(h, k.minY, k.maxY), (k.minZ + k.maxZ) / 2));
		}
		for (double h : new double[] {0.02, 0.1, 0.2, 0.3, 0.4}) { // durch einen Schlitz sieht er nur die Füße
			punkte.add(new Vec3(Mth.clamp(auge.x, k.minX, k.maxX), Mth.lerp(h, k.minY, k.maxY), Mth.clamp(auge.z, k.minZ, k.maxZ)));
			punkte.add(new Vec3((k.minX + k.maxX) / 2, Mth.lerp(h, k.minY, k.maxY), (k.minZ + k.maxZ) / 2));
		}
		for (Vec3 z : punkte) {
			if (auge.distanceTo(z) <= p.entityInteractionRange() - 0.05
					&& level.clip(new ClipContext(auge, z, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) {
				return z;
			}
		}
		return null;
	}

	private static void kaempfen(Minecraft mc, LocalPlayer p, Entity ziel, Vec3 punkt) {
		HolBot.oben(p, "kämpft aus der Deckung gegen " + ziel.getName().getString(), net.minecraft.ChatFormatting.RED);
		Sicht.loslassen(mc);
		BotKampf.waffe(p, ziel);
		boolean drauf = Mensch.schauen(p, punkt, 30F);
		float bereit = p.getAttackStrengthScale(0.5F);
		if (bereit < 0.75F) {
			if (p.hasLineOfSight(ziel)) {
				mc.options.keyUse.setDown(p.getOffhandItem().is(Items.SHIELD));
				schildFrei = 2;
			}
			return;
		}
		mc.options.keyUse.setDown(false);
		if (schildFrei-- > 0 || bereit < 0.95F || !drauf || klick-- > 0) {
			return;
		}
		klick = Mensch.ticks(0, 2);
		schlagen(mc, p, ziel);
	}

	private static void schlagen(Minecraft mc, LocalPlayer p, Entity ziel) {
		mc.gameMode.attack(p, ziel);
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHLAG id={} zhp={} d={} aus der Deckung krit={}", ziel.getId(), ziel instanceof net.minecraft.world.entity.LivingEntity l ? l.getHealth() : 0, String.format("%.1f", p.distanceTo(ziel)), !p.onGround() && p.fallDistance > 0);
		}
		p.swing(InteractionHand.MAIN_HAND);
	}
}
