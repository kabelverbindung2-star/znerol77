package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.SeagrassBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Baut im Kreativ-Modus einen {@link Bauplan}: Er fliegt hin, nimmt sich die Blöcke aus dem Kreativ-Inventar, höhlt den Raum aus und setzt
 * jeden Block selbst (seit 1.84.0). Nur was man im Kreativ-Modus sowieso darf.
 */
final class KreativBau {
	private static final int HUELLE = 0, INNEN = 1, KLEIN = 2, WASSER = 3, DECKEL = 4, EXTRAS = 5;
	private static final String[] TEXT = {"höhlt den Raum aus und baut die Wände", "baut Säulen und Galerie", "stellt Kisten auf und macht die Einzelheiten", "lässt Wasser ein", "macht alles zu", "holt die Tiere und Rüstungsständer"};
	private static final double WEIT = 4.4;

	private static Bauplan plan;
	private static BlockPos mitte, gedreht, zuerst;
	private static Object welt;
	private static int stufe, runde, ticks, still, gesamt, pause;
	private static final List<BlockPos> offen = new ArrayList<>();
	private static final Set<BlockPos> nichtHin = new HashSet<>();
	private static List<BlockPos> weg = List.of();
	private static boolean unten;
	private static int extra;
	private static ItemStack vorher;
	private static int platz;

	private KreativBau() {
	}

	static boolean laeuft() {
		return plan != null;
	}

	static String starten(Minecraft mc, String satz, boolean oben) {
		LocalPlayer p = mc.player;
		if (!p.getAbilities().mayfly) {
			return "Dafür muss ich fliegen können (Kreativ-Modus).";
		}
		plan = Bauplan.laden(mc.level, "stash");
		welt = mc.level;
		int boden = mc.level.getMinY();
		boolean hier = oben || satz.matches(".*\\b(hier|oben|draußen)\\b.*") || p.getBlockY() - boden < 45 && p.getBlockY() > boden + 2;
		// Flache Welt: ganz unten ist Grundgestein, der Pearl-Schacht braucht Platz darüber. Und oben ist auch einmal Schluss
		int tief = plan.bloecke.keySet().stream().mapToInt(BlockPos::getY).min().orElse(0), hoch = plan.bloecke.keySet().stream().mapToInt(BlockPos::getY).max().orElse(0);
		int h = Math.min(Math.max(hier ? p.getBlockY() - 1 : boden + 20, boden + 1 - tief), mc.level.getMaxY() - hoch);
		mitte = new BlockPos(p.getBlockX(), h, p.getBlockZ());
		stufe = HUELLE;
		runde = 0;
		ticks = 0;
		still = 0;
		pause = 0;
		extra = 0;
		gedreht = null;
		zuerst = null;
		unten = hier;
		weg = List.of();
		if (!satz.contains("trotzdem")) {
			for (var e : plan.bloecke.entrySet()) {
				BlockState da = mc.level.getBlockState(welt(e.getKey()));
				if (da.hasBlockEntity() && !Bauplan.passt(da, e.getValue())) {
					BlockPos b = welt(e.getKey());
					plan = null;
					return "Da " + (hier ? "" : "unten ") + "steht schon etwas (" + da.getBlock().getName().getString() + " bei " + b.getX() + " / " + b.getY() + " / " + b.getZ()
							+ "), das würde ich kaputt machen. Geh ein Stück weiter weg und sag es noch einmal, oder sag: !baue trotzdem eine Stash";
				}
			}
		}
		platz = p.getInventory().getSelectedSlot();
		vorher = p.getInventory().getItem(platz).copy();
		fuellen(mc.level);
		gesamt = 0;
		for (BlockPos b : plan.bloecke.keySet()) {
			gesamt += Bauplan.passt(mc.level.getBlockState(welt(b)), plan.bloecke.get(b)) ? 0 : 1;
		}
		return "Du bist im Kreativ-Modus: Ich nehme mir alles aus dem Kreativ-Inventar und baue die große Stash " + (hier ? "hier" : "tief unter dir") + " (" + gesamt + " Blöcke, Mitte " + mitte.getX() + " / "
				+ mitte.getY() + " / " + mitte.getZ() + "). Bitte solange nichts drücken. Stoppen: !hol stop";
	}

	static void stoppen(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p != null && vorher != null) {
			hand(mc, p, vorher);
			p.setDeltaMovement(Vec3.ZERO);
		}
		plan = null;
		vorher = null;
		offen.clear();
	}

	private static BlockPos welt(BlockPos b) {
		return mitte.offset(b);
	}

	private static boolean rand(BlockPos b) {
		for (Direction d : Direction.values()) {
			if (!plan.bloecke.containsKey(b.relative(d))) {
				return true;
			}
		}
		return false;
	}

	private static boolean nass(BlockPos b) {
		BlockState s = plan.bloecke.get(b);
		return s != null && (s.getBlock() instanceof LiquidBlock || s.getBlock() instanceof SeagrassBlock);
	}

	private static int stufe(BlockPos b, BlockState s) {
		if (s.isAir()) {
			return HUELLE;
		}
		if (s.getBlock() instanceof LiquidBlock) {
			return WASSER;
		}
		if (s.getBlock() instanceof SeagrassBlock) {
			return DECKEL;
		}
		for (int i = 1; i <= 3; i++) {
			if (nass(b.below(i))) {
				return DECKEL; // das Becken macht er erst zu, wenn das Wasser drin ist
			}
		}
		if (!Bauplan.voll(s)) {
			return KLEIN;
		}
		for (Direction d : Direction.values()) {
			if (nass(b.relative(d))) {
				return HUELLE;
			}
		}
		return rand(b) ? HUELLE : INNEN;
	}

	/** Was jetzt dahin soll: Beim Aushöhlen ist alles außer den Wänden erst einmal Luft. */
	private static BlockState soll(BlockPos b) {
		BlockState s = plan.bloecke.get(b);
		return stufe == HUELLE && stufe(b, s) != HUELLE ? Blocks.AIR.defaultBlockState() : s;
	}

	private static boolean gut(BlockState da, BlockPos b) {
		// Fließendes Wasser verschwindet von selbst, sobald alles zu ist
		return Bauplan.passt(da, plan.bloecke.get(b)) || soll(b).isAir() && (da.isAir() || da.getBlock() instanceof LiquidBlock && !da.getFluidState().isSource());
	}

	/** Alles, was in dieser Stufe noch fehlt. */
	private static void fuellen(ClientLevel level) {
		offen.clear();
		nichtHin.clear();
		plan.bloecke.forEach((b, s) -> {
			BlockState da = level.getBlockState(welt(b));
			if ((stufe == HUELLE || stufe(b, s) == stufe) && !gut(da, b)) {
				offen.add(b);
			}
		});
		if (stufe == WASSER) {
			offen.sort(Comparator.comparingInt((BlockPos b) -> b.getY()).thenComparingInt(b -> b.getZ()));
		}
	}

	static void tick(Minecraft mc) {
		if (plan == null) {
			return;
		}
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (p == null || level != welt || !p.isCreative()) {
			plan = null;
			offen.clear();
			return;
		}
		if (mc.isPaused()) {
			return;
		}
		ticks++;
		if (!p.getAbilities().flying) {
			p.getAbilities().flying = true;
			p.onUpdateAbilities();
		}
		if (ticks % 10 == 0) {
			p.sendOverlayMessage(Component.literal((unten ? "Der Bot " + TEXT[stufe] + " – noch " + (offen.size()) : "Der Bot gräbt sich nach unten") + (stufe < EXTRAS && unten ? " Blöcke" : "")).withStyle(ChatFormatting.LIGHT_PURPLE));
		}
		if (Boolean.getBoolean("holbot.debug") && ticks % 100 == 0) {
			SurvivalHelfer.LOGGER.info("KREATIV {} s Stufe {} Runde {} offen {} unerreichbar {} bei {}", ticks / 20, stufe, runde, offen.size(), nichtHin.size(), p.blockPosition().subtract(mitte).toShortString());
		}
		if (!unten) {
			hinunter(mc, p, level);
			return;
		}
		if (stufe == EXTRAS) {
			extras(mc, p, level);
			return;
		}
		if (stufe == WASSER) {
			wasser(mc, p, level);
			return;
		}
		if (gedreht != null) { // der Server merkt sich die Kopfdrehung erst im nächsten Tick
			p.setDeltaMovement(Vec3.ZERO);
			if (--pause <= 0) {
				BlockPos b = gedreht;
				machen(mc, p, level, b);
				gedreht = null;
			}
			return;
		}
		if (zuerst != null) {
			if (weg.isEmpty()) {
				BlockPos z = zuerst;
				weg = suchen(level, p.blockPosition(), n -> n.equals(z));
				if (weg == null) {
					weg = List.of();
				}
			}
			if (fliegen(p)) {
				zuerst = null;
			}
			return;
		}
		int frei = mc.getSingleplayerServer() != null ? 5 : 1;
		Vec3 auge = p.getEyePosition();
		AABB koerper = p.getBoundingBox().inflate(0.05);
		int getan = 0;
		while (getan < frei) {
			BlockPos b = null;
			double best = WEIT * WEIT;
			for (BlockPos o : offen) {
				double d = Vec3.atCenterOf(welt(o)).distanceToSqr(auge);
				if (d < best && (soll(o).isAir() || !koerper.intersects(new AABB(welt(o))))) {
					best = d;
					b = o;
				}
			}
			if (b == null) {
				break;
			}
			BlockState s = soll(b);
			if (s.getBlock() instanceof ObserverBlock || s.getBlock() instanceof DispenserBlock || s.getBlock() instanceof ButtonBlock) {
				if (getan == 0) {
					offen.remove(b);
					gedreht = b;
					pause = 3;
					blick(mc, p, blickFuer(s));
				}
				getan++;
				break;
			}
			offen.remove(b);
			machen(mc, p, level, b);
			getan++;
			if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				BlockPos n = b.relative(ChestBlock.getConnectedDirection(s));
				if (offen.remove(n)) {
					machen(mc, p, level, n);
					getan++;
				}
			}
		}
		if (getan > 0) {
			still = 0;
			p.setDeltaMovement(p.getDeltaMovement().scale(0.3));
			weg = List.of();
			return;
		}
		if (offen.isEmpty()) {
			weiter(mc, p, level);
			return;
		}
		if (weg.isEmpty()) {
			BlockPos ziel = offen.stream().filter(o -> !nichtHin.contains(o)).min(Comparator.comparingDouble(o -> Vec3.atCenterOf(welt(o)).distanceToSqr(auge))).orElse(null);
			if (ziel == null) {
				weiter(mc, p, level);
				return;
			}
			BlockPos z = welt(ziel);
			boolean luft = soll(ziel).isAir();
			weg = suchen(level, p.blockPosition(), n -> Vec3.atCenterOf(z).distanceToSqr(n.getX() + 0.5, n.getY() + 1.62, n.getZ() + 0.5) < (WEIT - 0.4) * (WEIT - 0.4) && (luft || !n.equals(z) && !n.above().equals(z)));
			if (weg == null) {
				weg = List.of();
				nichtHin.add(ziel);
				return;
			}
		}
		fliegen(p);
	}

	private static void weiter(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (++still < 15) { // kurz warten, bis der Server alles bestätigt hat
			p.setDeltaMovement(Vec3.ZERO);
			return;
		}
		still = 0;
		weg = List.of();
		int alt = offen.size();
		fuellen(level);
		if (!offen.isEmpty() && ++runde < 5) {
			return; // da ging etwas schief: noch einmal
		}
		if (Boolean.getBoolean("holbot.debug")) {
			SurvivalHelfer.LOGGER.info("KREATIV Stufe {} fertig nach {} s, fehlt {} ({} blieben): {}", stufe, ticks / 20, offen.size(), alt,
					offen.stream().limit(12).map(b -> b.toShortString() + " soll " + plan.bloecke.get(b) + " ist " + level.getBlockState(welt(b))).toList());
		}
		runde = 0;
		stufe++;
		if (stufe < EXTRAS) {
			fuellen(level);
		}
		if (stufe == DECKEL) {
			zuerst = welt(new BlockPos(0, 2, 0)); // raus aus dem Becken, bevor der Deckel drauf kommt
		}
	}

	private static void fertig(Minecraft mc, LocalPlayer p, ClientLevel level) {
		int falsch = 0;
		for (var e : plan.bloecke.entrySet()) {
			boolean ok = Bauplan.passt(level.getBlockState(welt(e.getKey())), e.getValue()) || e.getValue().isAir() && level.getBlockState(welt(e.getKey())).getCollisionShape(level, welt(e.getKey())).isEmpty();
			if (!ok) {
				falsch++;
				if (Boolean.getBoolean("holbot.debug") && falsch < 25) {
					SurvivalHelfer.LOGGER.info("KREATIV falsch {} soll {} ist {}", e.getKey().toShortString(), e.getValue(), level.getBlockState(welt(e.getKey())));
				}
			}
		}
		HolBot.melden("Die Stash ist fertig, nach " + (ticks / 1200) + " Minuten und " + ticks / 20 % 60 + " Sekunden." + (falsch > 0 ? " " + falsch + " Blöcke sind nicht ganz richtig." : "") + " Mitte: " + mitte.getX() + " / " + (mitte.getY() + 1) + " / "
				+ mitte.getZ() + ". Auto-Regear: Rüstung und Items in die 6 Werfer unter dem Balkon legen, hineinstellen, Notenblock rechts anklicken.", true);
		stoppen(mc);
	}

	// ------------------------------------------------------------------ Fliegen

	/** Erst über die Kuppel, dann senkrecht nach unten; hinter sich macht er das Loch wieder zu. */
	private static void hinunter(Minecraft mc, LocalPlayer p, ClientLevel level) {
		int y = mitte.getY() + plan.bisH - 2;
		Vec3 ziel = new Vec3(mitte.getX() + 0.5, p.getY() - 0.6, mitte.getZ() + 0.5);
		if (p.getBlockY() <= y) {
			unten = true;
			p.setDeltaMovement(Vec3.ZERO);
			return;
		}
		BlockPos f = new BlockPos(mitte.getX(), p.getBlockY(), mitte.getZ());
		if (Math.abs(p.getX() - ziel.x) > 0.15 || Math.abs(p.getZ() - ziel.z) > 0.15) {
			p.setDeltaMovement((ziel.x - p.getX()) * 0.5, 0, (ziel.z - p.getZ()) * 0.5);
			return;
		}
		for (int i = 0; i <= 3; i++) {
			BlockPos b = f.below(i);
			if (!level.getBlockState(b).isAir()) {
				if (!level.getFluidState(b).isEmpty()) {
					setzen(mc, p, level, b, Blocks.STONE.defaultBlockState());
				}
				mc.gameMode.startDestroyBlock(b, Direction.UP);
			}
		}
		BlockPos zu = f.above(3);
		if (level.getBlockState(zu).canBeReplaced() && !level.canSeeSky(zu.above()) && zu.getY() > y + 3) {
			setzen(mc, p, level, zu, (zu.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState());
		}
		p.setDeltaMovement(0, level.getBlockState(f.below()).getCollisionShape(level, f.below()).isEmpty() ? -0.6 : 0, 0);
	}

	private static boolean durch(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).getCollisionShape(level, b).isEmpty();
	}

	/** Kürzester Flugweg durch die Luft zu einem Platz, der {@code gut} ist. */
	private static List<BlockPos> suchen(ClientLevel level, BlockPos von, Predicate<BlockPos> gut) {
		Map<BlockPos, BlockPos> her = new HashMap<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		her.put(von, von);
		q.add(von);
		while (!q.isEmpty() && her.size() < 40000) {
			BlockPos b = q.poll();
			if (gut.test(b)) {
				List<BlockPos> l = new ArrayList<>();
				for (BlockPos x = b; !x.equals(von); x = her.get(x)) {
					l.add(0, x);
				}
				if (l.isEmpty()) {
					l.add(b);
				}
				return l;
			}
			for (Direction d : Direction.values()) {
				BlockPos n = b.relative(d);
				BlockPos r = n.subtract(mitte);
				if (!her.containsKey(n) && r.getX() >= plan.vonX && r.getX() <= plan.bisX && r.getY() >= plan.vonH && r.getY() <= plan.bisH && r.getZ() >= plan.vonZ && r.getZ() <= plan.bisZ && durch(level, n) && durch(level, n.above())) {
					her.put(n, b);
					q.add(n);
				}
			}
		}
		return null;
	}

	/** Einen Schritt auf dem Weg weiter. true = angekommen. */
	private static boolean fliegen(LocalPlayer p) {
		if (weg.isEmpty()) {
			return true;
		}
		Vec3 z = Vec3.atBottomCenterOf(weg.get(0)).add(0, 0.05, 0);
		Vec3 d = z.subtract(p.position());
		if (d.length() < (weg.size() == 1 ? 0.12 : 0.3)) {
			weg = new ArrayList<>(weg.subList(1, weg.size()));
			still = 0;
			if (weg.isEmpty()) {
				p.setDeltaMovement(Vec3.ZERO);
				return true;
			}
			return false;
		}
		if (++still > 40) {
			still = 0;
			weg = List.of();
			return false;
		}
		p.setDeltaMovement(d.length() > 0.6 ? d.normalize().scale(0.6) : d);
		if (d.horizontalDistance() > 0.1) {
			Mensch.drehenWeich(p, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), 15, 12);
		}
		return false;
	}

	// ------------------------------------------------------------------ Setzen

	private static void machen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b) {
		BlockPos w = welt(b);
		BlockState soll = soll(b), da = level.getBlockState(w);
		if (soll.getBlock() instanceof SeagrassBlock) {
			setzen(mc, p, level, w, soll);
			return;
		}
		if (level.getFluidState(w).isSource() && soll.isAir()) {
			setzen(mc, p, level, w, Blocks.STONE.defaultBlockState());
			da = level.getBlockState(w);
		}
		if (!da.isAir() && !(da.getBlock() instanceof LiquidBlock)) {
			mc.gameMode.startDestroyBlock(w, Direction.UP);
		}
		if (!soll.isAir()) {
			setzen(mc, p, level, w, soll);
		}
	}

	private static void hand(Minecraft mc, LocalPlayer p, ItemStack s) {
		if (p.getInventory().getSelectedSlot() != platz) {
			p.getInventory().setSelectedSlot(platz);
		}
		if (!ItemStack.isSameItemSameComponents(p.getInventory().getItem(platz), s)) {
			p.getInventory().setItem(platz, s);
			mc.gameMode.handleCreativeModeItemAdd(s, 36 + platz);
		}
	}

	private static Direction blickFuer(BlockState s) {
		return s.getBlock() instanceof ObserverBlock ? s.getValue(BlockStateProperties.FACING) : s.getValue(s.getBlock() instanceof ButtonBlock ? BlockStateProperties.HORIZONTAL_FACING : BlockStateProperties.FACING).getOpposite();
	}

	/** So hinsehen, dass der Block richtig herum steht. */
	private static void blick(Minecraft mc, LocalPlayer p, Direction d) {
		float yaw = d.getAxis() == Direction.Axis.Y ? p.getYRot() : d.toYRot(), pitch = d == Direction.UP ? -90 : d == Direction.DOWN ? 90 : 0;
		p.setYRot(yaw);
		p.setYHeadRot(yaw);
		p.setXRot(pitch);
		mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, p.onGround(), p.horizontalCollision));
	}

	private static void setzen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos w, BlockState soll) {
		Direction seite = Direction.UP;
		Direction blick = null;
		var bl = soll.getBlock();
		if (bl instanceof StairBlock) {
			blick = soll.getValue(StairBlock.FACING);
			seite = soll.getValue(StairBlock.HALF) == Half.TOP ? Direction.DOWN : Direction.UP;
		} else if (bl instanceof TrapDoorBlock) {
			blick = soll.getValue(TrapDoorBlock.FACING).getOpposite();
			seite = soll.getValue(TrapDoorBlock.HALF) == Half.TOP ? Direction.DOWN : Direction.UP;
		} else if (soll.hasProperty(BlockStateProperties.SLAB_TYPE)) {
			seite = soll.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.TOP ? Direction.DOWN : Direction.UP;
		} else if (bl instanceof ObserverBlock || bl instanceof DispenserBlock || bl instanceof ButtonBlock) {
			blick = blickFuer(soll);
		} else if (soll.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			blick = soll.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
		} else if (soll.hasProperty(BlockStateProperties.FACING)) {
			seite = soll.getValue(BlockStateProperties.FACING);
		} else if (soll.hasProperty(BlockStateProperties.AXIS)) {
			seite = Direction.fromAxisAndDirection(soll.getValue(BlockStateProperties.AXIS), Direction.AxisDirection.POSITIVE);
		}
		hand(mc, p, new ItemStack(bl.asItem()));
		if (blick != null) {
			blick(mc, p, blick);
		}
		Vec3 o = Vec3.atCenterOf(w).add(seite.getStepX() * 0.4, seite.getStepY() * -0.4, seite.getStepZ() * 0.4);
		mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(o, seite, w, false));
		p.swing(InteractionHand.MAIN_HAND);
		if (soll.hasProperty(BlockStateProperties.OPEN) && soll.getValue(BlockStateProperties.OPEN)) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(o, Direction.UP, w, false));
		}
	}

	// ------------------------------------------------------------------ Wasser, Tiere, Rüstungsständer

	/** Von wo aus trifft er eine Fläche, vor der dann {@code w} voll Wasser läuft? */
	private static Vec3 giessPunkt(LocalPlayer p, ClientLevel level, Vec3 auge, BlockPos w) {
		for (Direction d : Direction.values()) {
			BlockPos n = w.relative(d);
			if (durch(level, n)) {
				continue;
			}
			Vec3 v = Vec3.atCenterOf(n).add(-d.getStepX() * 0.48, -d.getStepY() * 0.48, -d.getStepZ() * 0.48);
			if (auge.distanceTo(v) > 4.9) {
				continue;
			}
			BlockHitResult h = level.clip(new ClipContext(auge, v, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
			if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(n) && h.getDirection() == d.getOpposite()) {
				return v;
			}
		}
		return null;
	}

	/** Eimer nach {@code w} ausgießen. true = gegossen oder geht nicht. */
	private static boolean giessen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos w, Item eimer) {
		if (weg.isEmpty()) {
			Vec3 v = giessPunkt(p, level, p.getEyePosition(), w);
			if (v != null && p.getDeltaMovement().lengthSqr() < 0.001) {
				Vec3 d = v.subtract(p.getEyePosition());
				p.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
				p.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
				hand(mc, p, new ItemStack(eimer));
				mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				p.swing(InteractionHand.MAIN_HAND);
				pause = 2;
				return true;
			}
			if (v != null) {
				p.setDeltaMovement(Vec3.ZERO);
				return false;
			}
			weg = suchen(level, p.blockPosition(), n -> n.distSqr(w) < 30 && giessPunkt(p, level, new Vec3(n.getX() + 0.5, n.getY() + 0.05 + p.getEyeHeight(), n.getZ() + 0.5), w) != null);
			if (weg == null) {
				weg = List.of();
				return true;
			}
		}
		fliegen(p);
		return false;
	}

	private static void wasser(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (pause > 0) {
			pause--;
			p.setDeltaMovement(Vec3.ZERO);
			return;
		}
		offen.removeIf(b -> level.getFluidState(welt(b)).isSource());
		if (offen.isEmpty()) {
			weiter(mc, p, level);
			return;
		}
		if (giessen(mc, p, level, welt(offen.get(0)), Items.WATER_BUCKET)) {
			offen.remove(0);
		}
	}

	private static void extras(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (pause > 0) {
			pause--;
			p.setDeltaMovement(Vec3.ZERO);
			return;
		}
		if (extra >= plan.extras.size()) {
			if (weg.isEmpty() && p.blockPosition().subtract(mitte).distManhattan(new BlockPos(0, 1, 15)) > 1) {
				BlockPos z = mitte.offset(0, 1, 15);
				List<BlockPos> l = suchen(level, p.blockPosition(), n -> n.equals(z));
				weg = l == null ? List.of() : l;
				if (weg.isEmpty()) {
					fertig(mc, p, level);
					return;
				}
			}
			if (fliegen(p)) {
				p.setYRot(180);
				p.setXRot(-5);
				fertig(mc, p, level);
			}
			return;
		}
		Bauplan.Extra e = plan.extras.get(extra);
		BlockPos w = welt(e.ort());
		if (e.was().equals("axolotl")) {
			if (giessen(mc, p, level, w, Items.AXOLOTL_BUCKET)) {
				extra++;
			}
			return;
		}
		if (weg.isEmpty() && p.getEyePosition().distanceTo(Vec3.atBottomCenterOf(w)) > 4) {
			weg = suchen(level, p.blockPosition(), n -> n.distManhattan(w) > 1 && Vec3.atBottomCenterOf(w).distanceTo(new Vec3(n.getX() + 0.5, n.getY() + 1.67, n.getZ() + 0.5)) < 3.8);
			if (weg == null) {
				weg = List.of();
				extra++;
			}
			return;
		}
		if (!fliegen(p)) {
			return;
		}
		hand(mc, p, new ItemStack(Items.ARMOR_STAND));
		// Der Ständer schaut dem entgegen, der ihn hinstellt
		float yaw = e.yaw() - 180;
		p.setYRot(yaw);
		mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(yaw, 40, p.onGround(), p.horizontalCollision));
		mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(w), Direction.UP, w.below(), false));
		pause = 4;
		extra++;
	}
}
