package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Handgriffe für die Schritte beim Durchspielen: Block setzen, anklicken, Eimer, Sachen aufheben, Blöcke suchen. */
final class Griff {
	private Griff() {
	}

	static final int LAEUFT = 0, FEHLT = 1, GEHT_NICHT = 2, GEKLICKT = 3;

	private static BlockPos ort;
	private static int ticks;
	private static int pause;
	private static Vec3 punkt;
	/** Er steht beim Setzen still: dann darf er die volle Reichweite nutzen, auch wenn er es eilig hat. */
	static boolean steht;

	private static boolean warten(BlockPos b) {
		if (!b.equals(ort)) {
			ort = b.immutable();
			ticks = 0;
			punkt = null;
		}
		ticks++;
		if (pause > 0) {
			pause--;
			return true;
		}
		return false;
	}

	/** Punkt auf dieser Seite des Blocks, den man wirklich sieht (oder null). */
	static Vec3 seite(ClientLevel level, LocalPlayer p, BlockPos b, Direction d) {
		return seite(level, p, p.getEyePosition(), b, d);
	}

	/** Könnte er von hier aus (Auge) einen Block an diese leere Stelle setzen? */
	static boolean setzbar(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b) {
		boolean vorher = eilig;
		eilig = true; // mit derselben Reichweite rechnen, mit der er dann baut
		boolean geht = false;
		for (Direction d : Direction.values()) {
			BlockPos n = b.relative(d);
			geht |= !geht && !Graben.offen(level, n) && !Sicht.geht(level, n) && seite(level, p, auge, n, d.getOpposite()) != null;
		}
		eilig = vorher;
		return geht;
	}

	private static Vec3 seite(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b, Direction d) {
		// Ackerboden, Truhen und Stufen sind oben niedriger als ein ganzer Block
		var form = level.getBlockState(b).getShape(level, b);
		double oben = d == Direction.UP && !form.isEmpty() ? form.max(Direction.Axis.Y) - 1 : 0;
		for (double u : new double[] {0, 0.3, -0.3}) {
			for (double v : new double[] {0, 0.3, -0.3}) {
				Vec3 m = Vec3.atCenterOf(b).add(d.getStepX() * 0.5 + (d.getStepX() == 0 ? u : 0), oben + d.getStepY() * 0.5 + (d.getStepY() == 0 ? v : 0),
						d.getStepZ() * 0.5 + (d.getStepZ() == 0 ? d.getStepX() == 0 ? v : u : 0));
				if (auge.distanceTo(m) > p.blockInteractionRange() - (eilig && !steht ? 0.3 : 0.1)) {
					continue;
				}
				Vec3 hinein = m.subtract(d.getStepX() * 0.02, d.getStepY() * 0.02, d.getStepZ() * 0.02);
				BlockHitResult h = level.clip(new ClipContext(auge, hinein, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
				if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(b) && h.getDirection() == d) {
					return m;
				}
			}
		}
		return null;
	}

	/** Im Notfall: ein Item aus dem großen Inventar sofort in die Hand tauschen (wie die Zifferntaste im Inventar). */
	static void schnellNehmen(Minecraft mc, LocalPlayer p, Predicate<ItemStack> was) {
		if (Werkbank.leisteMit(p, was) >= 0 || p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) {
			return;
		}
		for (int i = 9; i < 36; i++) {
			if (was.test(p.getInventory().getItem(i))) {
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, i, p.getInventory().getSelectedSlot(),
						net.minecraft.world.inventory.ContainerInput.SWAP, p);
				return;
			}
		}
	}

	/** Unter Beschuss baut man schneller (gilt, solange es gesetzt ist). */
	static boolean eilig;

	/** Setzt einen Block genau an diese Stelle. Ob er da ist, prüft der Aufrufer. */
	static int setzen(Minecraft mc, LocalPlayer p, BlockPos b, Predicate<ItemStack> was) {
		HolBot.tastenLos(mc);
		if (!Werkbank.hat(p, was)) {
			return FEHLT;
		}
		if (warten(b) || !HolBot.nimm(p, was)) {
			return LAEUFT;
		}
		ClientLevel level = (ClientLevel) p.level();
		if (ticks > (eilig ? 45 : 100)) {
			ort = null;
			if (Boolean.getBoolean("holbot.debug")) {
				BlockHitResult fk = Sicht.fadenkreuz(p);
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("GRIFF geht nicht {} hand={} punkt={} kreuz={} {}", b, p.getMainHandItem(), punkt, fk == null ? null : fk.getBlockPos(), fk == null ? null : fk.getDirection());
			}
			return GEHT_NICHT;
		}
		BlockState jetzt = level.getBlockState(b);
		if (!jetzt.isAir() && jetzt.canBeReplaced() && jetzt.getFluidState().isEmpty()) {
			// Gras, Laub am Boden, Schnee: draufklicken ersetzt es
			Vec3 da = Sicht.sichtPunkt(level, p, b);
			if (da != null && da.distanceTo(p.getEyePosition()) < p.blockInteractionRange() - 0.1) {
				Mensch.schauen(p, da, 22F);
				BlockHitResult h = Sicht.fadenkreuz(p);
				if (h != null && h.getBlockPos().equals(b)) {
					HolBot.gesetztUm = System.currentTimeMillis();
					mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
					p.swing(InteractionHand.MAIN_HAND);
					pause = eilig ? Mensch.ticks(1, 3) : Mensch.ticks(4, 8);
					return GEKLICKT;
				}
				return LAEUFT;
			}
		}
		if (!jetzt.isAir() && !jetzt.canBeReplaced() && jetzt.getFluidState().isEmpty() && jetzt.getCollisionShape(level, b).isEmpty()) {
			// Pilz, Blume, Setzling, Fackel: da lässt sich nichts draufsetzen, also erst wegmachen
			Sicht.abbauen(mc, p, b, 22F);
			return LAEUFT;
		}
		BlockPos halt = null;
		Direction hd = null;
		Vec3 wo = null;
		double gerade = 0;
		for (Direction d : Direction.values()) {
			BlockPos n = b.relative(d);
			if (Graben.offen(level, n) || Sicht.geht(level, n)) {
				continue; // Luft, oder etwas, das beim Klicken aufgeht
			}
			Vec3 s = seite(level, p, n, d.getOpposite());
			if (s == null) {
				continue;
			}
			// Am liebsten die Fläche, auf die er am geradesten schaut: an einer schrägen zielt man leicht vorbei
			Vec3 weg = p.getEyePosition().subtract(s);
			double w = Math.abs(weg.x * d.getStepX() + weg.y * d.getStepY() + weg.z * d.getStepZ()) / Math.max(0.1, weg.length()) - weg.length() * 0.05;
			if (wo == null || w > gerade) {
				gerade = w;
				wo = s;
				halt = n;
				hd = d.getOpposite();
			}
		}
		if (wo == null) {
			// Gras oder Blumen davor? Kurz wegmachen
			for (Vec3 ziel : new Vec3[] {Vec3.atBottomCenterOf(b).add(0, 0.05, 0), Vec3.atCenterOf(b)}) {
				BlockHitResult h = level.clip(new ClipContext(p.getEyePosition(), ziel, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
				if (h.getType() == HitResult.Type.BLOCK && !h.getBlockPos().equals(b) && p.getEyePosition().distanceTo(h.getLocation()) < p.blockInteractionRange() - 0.1
						&& level.getBlockState(h.getBlockPos()).getCollisionShape(level, h.getBlockPos()).isEmpty()) {
					Sicht.abbauen(mc, p, h.getBlockPos(), 22F);
					ticks = Math.max(1, ticks - 1);
					return LAEUFT;
				}
			}
			if (ticks > 30) {
				ort = null; // beim nächsten Versuch wieder in Ruhe hinschauen
				return GEHT_NICHT;
			}
			return LAEUFT;
		}
		Sicht.loslassen(mc);
		if (punkt == null || punkt.distanceTo(wo) > 0.5 || ticks % 25 == 0) { // trifft er so nicht, ein bisschen anders zielen
			punkt = wo.add(hd.getStepX() == 0 ? Mensch.zufall(-0.08, 0.08) : 0, 0, hd.getStepZ() == 0 ? Mensch.zufall(-0.08, 0.08) : 0);
		}
		Mensch.schauen(p, punkt, eilig ? 48F : 22F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		// Egal welcher Nachbar: Hauptsache, der Block kommt an die richtige Stelle
		if (h != null && (h.getBlockPos().equals(halt) && h.getDirection() == hd
				|| h.getBlockPos().relative(h.getDirection()).equals(b) && !Sicht.geht(level, h.getBlockPos()))) {
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = eilig ? Mensch.ticks(1, 3) : Mensch.ticks(4, 8);
			return GEKLICKT;
		}
		return LAEUFT;
	}

	/** Rechtsklick auf eine Seite eines Blocks ({@code d} null = egal welche), mit diesem Item in der Hand (null = egal). */
	static int klicken(Minecraft mc, LocalPlayer p, BlockPos b, Direction d, Predicate<ItemStack> was) {
		HolBot.tastenLos(mc);
		if (was != null && !Werkbank.hat(p, was)) {
			return FEHLT;
		}
		if (warten(b) || was != null && !HolBot.nimm(p, was)) {
			return LAEUFT;
		}
		if (ticks > 100) {
			ort = null;
			return GEHT_NICHT;
		}
		Vec3 wo = d != null ? seite((ClientLevel) p.level(), p, b, d) : Sicht.sichtPunkt(p.level(), p, b);
		if (wo == null || wo.distanceTo(p.getEyePosition()) > p.blockInteractionRange() - 0.05) {
			return ticks > 30 ? GEHT_NICHT : LAEUFT;
		}
		if (d == null) {
			// Zur Mitte von dem, was man sieht: Eine offene Tür ist nur ein dünnes Blatt am Rand, zur Blockmitte hin zielte er daneben
			var form = p.level().getBlockState(b).getShape(p.level(), b);
			wo = wo.lerp(form.isEmpty() ? Vec3.atCenterOf(b) : form.bounds().getCenter().add(b.getX(), b.getY(), b.getZ()), 0.15);
		}
		boolean drauf = Mensch.schauen(p, wo, 22F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (h != null && h.getBlockPos().equals(b) && (d == null || h.getDirection() == d)) {
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = Mensch.ticks(5, 10);
			return GEKLICKT;
		}
		if (drauf && h != null && !h.getBlockPos().equals(b)) {
			// Er steht im Farn oder hohes Gras ist davor: wegschlagen
			var s = p.level().getBlockState(h.getBlockPos());
			if (s.canBeReplaced() && s.getFluidState().isEmpty() && s.getDestroySpeed(p.level(), h.getBlockPos()) == 0) {
				mc.gameMode.startDestroyBlock(h.getBlockPos(), h.getDirection());
				p.swing(InteractionHand.MAIN_HAND);
				pause = Mensch.ticks(3, 6);
			}
		}
		return LAEUFT;
	}

	/** Wasser- oder Lavaquelle mit dem leeren Eimer aufnehmen. */
	static int schoepfen(Minecraft mc, LocalPlayer p, BlockPos quelle) {
		HolBot.tastenLos(mc);
		if (!Werkbank.hat(p, s -> s.is(Items.BUCKET))) {
			return FEHLT;
		}
		if (warten(quelle) || !HolBot.nimm(p, s -> s.is(Items.BUCKET))) {
			return LAEUFT;
		}
		if (ticks > 80) {
			ort = null;
			return GEHT_NICHT;
		}
		Mensch.schauen(p, Vec3.atCenterOf(quelle).add(0, 0.2, 0), 22F);
		Vec3 auge = p.getEyePosition();
		BlockHitResult h = p.level().clip(new ClipContext(auge, auge.add(p.getViewVector(1F).scale(p.blockInteractionRange())),
				ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
		if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(quelle)) {
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
			p.swing(InteractionHand.MAIN_HAND);
			pause = Mensch.ticks(6, 12);
			return GEKLICKT;
		}
		return LAEUFT;
	}

	private static int aufhebenId = -1;
	private static int aufhebenTicks;
	private static int nahSeit;

	/** Darauf läuft er gerade zu: Das zählt als drei Blöcke näher, sonst dreht er zwischen zwei Sachen ständig um. */
	static double fern(LocalPlayer p, ItemEntity e) {
		return e.distanceToSqr(p) - (e.getId() == aufhebenId ? 9 : 0);
	}

	/** Dahin kam er eben nicht: eine Weile liegen lassen. */
	static boolean laesst(ItemEntity e) {
		return LASSEN.containsKey(e.getId());
	}

	/** So weit darf der Umweg zum nächsten {@link #aufheben} höchstens sein (gilt für einen Aufruf). */
	static double umweg = 80;

	/** Liegen gebliebene Sachen einsammeln. true = nichts (mehr) da, was sich lohnt. */
	static boolean aufheben(Minecraft mc, LocalPlayer p, Predicate<ItemStack> was, double weite) {
		double umwegJetzt = umweg;
		umweg = 80;
		if (aufhebenId != -1 && aufhebenTicks > 20 * 15) {
			LASSEN.put(aufhebenId, p.level().getGameTime() + 20 * 90); // kommt er nicht hin, eine Weile nicht mehr versuchen
		}
		LASSEN.values().removeIf(t -> t < p.level().getGameTime());
		ItemEntity e = p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(weite, weite / 2, weite),
						i -> i.isAlive() && was.test(i.getItem()) && !LASSEN.containsKey(i.getId()) && !i.isInLava())
				.stream().min(Comparator.comparingDouble(i -> fern(p, i))).orElse(null);
		if (e != null && !e.onGround() && !e.isInWater() && e.getY() < p.getY() - 0.4 && inDenAbgrund(p.level(), e.blockPosition())) {
			LASSEN.put(e.getId(), p.level().getGameTime() + 20 * 90); // fällt gerade in die Schlucht: weg ist weg
			return false;
		}
		if (e == null) {
			if (aufhebenId != -1) {
				aufhebenId = -1;
				Reise.stopp();
				HolBot.tastenLos(mc);
			}
			return true;
		}
		if (e.getId() != aufhebenId) {
			aufhebenId = e.getId();
			aufhebenTicks = 0;
			Reise.stopp();
		}
		aufhebenTicks++;
		if (!Reise.unterwegs()) {
			boolean nah = !inDenAbgrund(p.level(), e.blockPosition()) && p.distanceTo(e) < 2.5 && Math.abs(e.getY() - p.getY()) < 1.2;
			nahSeit = nah ? nahSeit + 1 : 0;
			if (nah && p.level().getBlockState(e.blockPosition()).is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH) && !Gemerkt.schutz(e.blockPosition())
					&& nahSeit < 40 && Sicht.abbauen(mc, p, e.blockPosition(), 24F) == Sicht.LAEUFT) {
				HolBot.tastenLos(mc); // liegt im Beerenstrauch: erst den Strauch weghauen, nicht hineinlaufen
				return false;
			}
			if (nah && nahSeit > 18) {
				nahSeit = 0; // liegt in einem Loch oder hinter einer Ecke: nicht dagegen springen, sondern den Weg freimachen
				Reise.zu(e.blockPosition(), 0.7);
				Reise.hoechstens(40);
			} else if (nah) {
				HolBot.gehe(mc, p, e.position(), p.horizontalCollision);
				return false;
			}
			// Liegt es im Wasser in einem Loch, treibt ihn die Strömung wieder weg: direkt hin und abtauchen
			if (aufhebenTicks > 60 && aufhebenTicks % 60 < 40 && p.distanceTo(e) < 3.5 && p.isInWater() && !lavaBei(p.level(), e.blockPosition())) {
				HolBot.gehe(mc, p, e.position(), false);
				mc.options.keyJump.setDown(false);
				mc.options.keyShift.setDown(e.getY() < p.getY() - 0.3);
				return false;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(e.blockPosition(), 1.1);
				Reise.hoechstens(umwegJetzt);
			}
		}
		if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
			aufhebenTicks = 9999;
		}
		return false;
	}

	private static final java.util.Map<Integer, Long> LASSEN = new java.util.HashMap<>();

	/** Geht es an dieser Stelle tief hinunter oder in Lava? */
	private static boolean inDenAbgrund(net.minecraft.world.level.Level level, BlockPos b) {
		for (int i = 0; i <= 5; i++) {
			if (level.getFluidState(b.below(i)).is(net.minecraft.tags.FluidTags.LAVA)) {
				return true;
			}
			if (!level.getFluidState(b.below(i)).isEmpty() || !level.getBlockState(b.below(i)).getCollisionShape(level, b.below(i)).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static boolean lavaBei(net.minecraft.world.level.Level level, BlockPos m) {
		for (BlockPos b : BlockPos.betweenClosed(m.offset(-1, -2, -1), m.offset(1, 1, 1))) {
			if (level.getFluidState(b).is(net.minecraft.tags.FluidTags.LAVA)) {
				return true;
			}
		}
		return false;
	}

	static int zaehlen(LocalPlayer p, Predicate<ItemStack> passt) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (!s.isEmpty() && passt.test(s)) {
				n += s.getCount();
			}
		}
		return passt.test(p.getOffhandItem()) && !p.getOffhandItem().isEmpty() ? n + p.getOffhandItem().getCount() : n;
	}

	// ------------------------------------------------------------------ Blöcke in der geladenen Welt suchen

	/** Sucht im Hintergrund alle passenden Blöcke in den geladenen Chunks, die nächsten zuerst. */
	static final class Blocksuche implements Runnable {
		private final ClientLevel level;
		private final BlockPos mitte;
		private final Vec3 auge;
		private final double weit;
		private final int radius;
		private final Predicate<BlockState> was;
		private final BiPredicate<ClientLevel, BlockPos> auch;
		private final int hoechstens;
		private final List<BlockPos> funde = new ArrayList<>();
		private volatile boolean fertig;

		private Blocksuche(LocalPlayer p, int radius, int hoechstens, Predicate<BlockState> was, BiPredicate<ClientLevel, BlockPos> auch) {
			level = (ClientLevel) p.level();
			mitte = p.blockPosition();
			auge = p.getEyePosition();
			weit = net.minecraft.client.Minecraft.getInstance().options.getEffectiveRenderDistance() * 16;
			this.radius = radius;
			this.was = was;
			this.auch = auch;
			this.hoechstens = hoechstens;
		}

		/** {@code chunks}: wie viele Chunks weit, {@code auch}: zweite, genauere Prüfung (oder null). */
		static Blocksuche los(LocalPlayer p, int chunks, int hoechstens, Predicate<BlockState> was, BiPredicate<ClientLevel, BlockPos> auch) {
			Blocksuche s = new Blocksuche(p, chunks, hoechstens, was, auch);
			Thread t = new Thread(s, "Survival-Helfer Blocksuche");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY);
			t.start();
			return s;
		}

		boolean fertig() {
			return fertig;
		}

		List<BlockPos> funde() {
			return funde;
		}

		@Override
		public void run() {
			try {
				List<long[]> chunks = new ArrayList<>();
				int cx = SectionPos.blockToSectionCoord(mitte.getX()), cz = SectionPos.blockToSectionCoord(mitte.getZ());
				for (int x = -radius; x <= radius; x++) {
					for (int z = -radius; z <= radius; z++) {
						chunks.add(new long[] {x, z, x * x + z * z});
					}
				}
				chunks.sort(Comparator.comparingLong(a -> a[2]));
				int genug = Integer.MAX_VALUE;
				for (long[] c : chunks) {
					if (c[2] > genug) {
						break;
					}
					LevelChunk chunk = level.getChunkSource().getChunk(cx + (int) c[0], cz + (int) c[1], ChunkStatus.FULL, false);
					if (chunk == null) {
						continue;
					}
					LevelChunkSection[] teile = chunk.getSections();
					for (int i = 0; i < teile.length; i++) {
						if (teile[i].hasOnlyAir() || !teile[i].maybeHas(was)) {
							continue;
						}
						int y0 = chunk.getSectionYFromSectionIndex(i) << 4;
						for (int k = 0; k < 4096; k++) {
							int x = k & 15, y = k >> 8, z = k >> 4 & 15;
							if (was.test(teile[i].getBlockState(x, y, z))) {
								BlockPos b = new BlockPos(chunk.getPos().getMinBlockX() + x, y0 + y, chunk.getPos().getMinBlockZ() + z);
								if (!Gemerkt.schutz(b) && (auch == null || auch.test(level, b)) && Gesehen.kennt(level, auge, b, weit)) {
									funde.add(b);
								}
							}
						}
					}
					if (funde.size() >= hoechstens && genug == Integer.MAX_VALUE) {
						genug = (int) c[2] + 6; // noch die Chunks gleich daneben, dann reicht es
					}
				}
				funde.sort(Comparator.comparingDouble(b -> b.distSqr(mitte)));
			} catch (RuntimeException e) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Blocksuche abgebrochen", e);
			} finally {
				fertig = true;
			}
		}
	}

	/** Wie {@link Blocksuche}, aber gleich jetzt (nur für wenige Chunks). */
	static List<BlockPos> sofort(LocalPlayer p, int chunks, int hoechstens, Predicate<BlockState> was, BiPredicate<ClientLevel, BlockPos> auch) {
		Blocksuche s = new Blocksuche(p, chunks, hoechstens, was, auch);
		s.run();
		return s.funde;
	}

	/** Liegt der Block an Luft (oder Wasser)? Ganz eingeschlossene Blöcke kann er nicht gesehen haben. */
	static boolean offen(ClientLevel level, BlockPos b) {
		for (Direction d : Direction.values()) {
			BlockState s = level.getBlockState(b.relative(d));
			if (s.isAir() || !s.canOcclude()) {
				return true;
			}
		}
		return false;
	}
}
