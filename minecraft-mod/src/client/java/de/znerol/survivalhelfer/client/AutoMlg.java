package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Auto-MLG: Fällst du tief, schaut der Mod kurz vor dem Boden nach unten und setzt Wasser aus dem
 * Eimer. Nach der Landung hebt er das Wasser wieder auf und stellt Blick und Slot zurück.
 * Ohne Eimer nimmt er, was da ist, und zwar das, was am wenigsten kostet: Süßbeeren, Leiter, Ranken, Spinnennetz, Heu …,
 * bei gefährlichen Stürzen eine Windkugel und nur, wenn der Sturz tödlich wäre, eine Enderperle.
 * Läuft am Anfang jedes Ticks, damit das Wasser vor der Landung da ist. Nur in der eigenen Welt.
 */
final class AutoMlg {
	private static boolean wasserGesetzt;
	private static int warten;
	private static int alterSlot = -1;
	private static float alterBlick;
	// Menschlich: weich nach unten schauen, nach der Landung kurz warten, Blick weich zurück
	private static boolean dreht;
	private static float zielPitch;
	private static int aufhebenIn;
	private static int zurueck;

	private AutoMlg() {
	}

	/** Setzt oder holt er gerade Wasser? Dann soll der Hol-Bot kurz nichts steuern. */
	static boolean beschaeftigt() {
		return wasserGesetzt || dreht;
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null || !Erlaubt.hier(mc) || !(HelferState.autoMlg || HolBot.aktiv())) {
			wasserGesetzt = false;
			dreht = false;
			zurueck = 0;
			ducken(mc, false);
			return;
		}
		if (zurueck > 0) {
			zurueck--;
			if (Mensch.drehen(p, p.getYRot(), alterBlick, 14F)) {
				zurueck = 0;
			}
			return;
		}
		if (wasserGesetzt) {
			if (Boolean.getBoolean("holbot.debug") && bodenPos != null) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG NACH y={} wasserOben={} wasserAuf={} inWasser={} boden={}", p.getY(),
						p.level().getFluidState(bodenPos.above()).isEmpty() ? "nein" : "ja",
						p.level().getFluidState(bodenPos.above(2)).isEmpty() ? "nein" : "ja", p.isInWater(), p.onGround());
			}
			aufheben(mc, p);
			return;
		}
		if (p.isCreative() || p.isSpectator() || p.getAbilities().flying || p.isFallFlying() || p.isPassenger()
				|| p.onGround() || p.isInWater() || p.isInLava() || mc.gui.screen() != null && !(HolBot.aktiv() && HolBot.deinFenster(mc))) {
			if (dreht) {
				dreht = false;
				fertig(p);
			}
			return;
		}
		Vec3 tempo = p.getDeltaMovement();
		if (tempo.y > -0.4 || p.fallDistance + 2 < Einstellungen.MLG_AB.wert()) {
			return;
		}
		double boden = bodenUnter(p, 64);
		if (Double.isNaN(boden)) {
			return;
		}
		double abstand = p.getY() - boden;
		if (p.fallDistance + abstand < Einstellungen.MLG_AB.wert()) {
			return;
		}
		// Ein paar Ticks vorher das Mittel in die Hand nehmen und anfangen, nach unten zu schauen
		if (!dreht) {
			double ticks = abstand / Math.max(0.1, -tempo.y);
			if (ticks > 14) {
				return;
			}
			int slot = p.getInventory().getSelectedSlot();
			Mittel m = waehlen(p, p.fallDistance + abstand, ticks);
			if (m == null) {
				return;
			}
			mittel = m;
			alterSlot = slot;
			alterBlick = p.getXRot();
			zielPitch = (float) Mensch.zufall(80, 89);
			dreht = true;
		}
		if (mittel == Mittel.WIND || mittel == Mittel.PERLE) {
			werfen(mc, p, abstand);
			return;
		}
		if (mittel != Mittel.WASSER) {
			hinstellen(mc, p, abstand);
			return;
		}
		// Laub, Treppen, Stufen …: geduckt kommt das Wasser obendrauf statt in den Block hinein
		ducken(mc, nimmtWasserAuf(p.level().getBlockState(bodenPos)));
		// Genau auf die Landestelle schauen (nicht nur ungefähr nach unten, sonst landet das Wasser daneben)
		// Pflanzen (Gras, Laubstreu) nicht treffen: sonst landet das Wasser einen Block zu hoch
		Vec3 frei = freieStelle(p, boden);
		Mensch.schauen(p, frei != null ? frei : landePunkt, 60F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG y={} vy={} abstand={} pitch={} treffer={} boden={}", p.getY(), tempo.y,
					abstand, p.getXRot(), h == null ? null : h.getBlockPos(), bodenPos);
		}
		// Trifft er den Boden oder eine Pflanze darauf (Gras, Laubstreu …)? Beides geht für den Eimer.
		// Auch ein Nachbarblock in gleicher Höhe zählt, solange das Wasser dort noch unter der Hitbox landet
		// (beim Fallen mit Schwung wechselt der Block unter den Füßen von Tick zu Tick).
		// Nur Laub (o. Ä.) unter dir: erst einen Block draufsetzen, dann Wasser darauf (sonst saugt das Laub das Wasser auf)
		int blockSlot = -1;
		if (h != null && !p.isShiftKeyDown() && !landetDarauf(p, h, boden) && laubZiel(p, h, boden)) {
			blockSlot = Werkbank.leisteMit(p, Werkbank::bauBlock);
		}
		if (blockSlot >= 0) {
			double naechsterFall = -(tempo.y - 0.08) * 0.98;
			// Der Block passt nur hin, solange du noch über ihm bist
			if (abstand < 1.02 || abstand - naechsterFall > 1.05 && p.yo - boden + p.getEyeHeight() > p.blockInteractionRange() - 0.05) {
				if (abstand >= 1.02) {
					return; // nächsten Tick
				}
			} else {
				int eimer = p.getInventory().getSelectedSlot();
				p.getInventory().setSelectedSlot(blockSlot);
				net.minecraft.world.InteractionResult r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND,
						new BlockHitResult(h.getLocation(), Direction.UP, h.getBlockPos(), false));
				p.getInventory().setSelectedSlot(eimer);
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG BLOCK {} abstand={}", r, abstand);
				}
				h = Sicht.fadenkreuz(p);
				boden += 1;
				bodenPos = bodenPos.above();
				if (h == null || !h.getBlockPos().equals(bodenPos)) {
					return;
				}
				useAndFinish(mc, p, abstand - 1, h);
				return;
			}
		}
		if (h == null || !landetDarauf(p, h, boden)) {
			if (h != null && Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG NEIN seite={} block={} boden={} bb={}", h.getDirection(),
						p.level().getBlockState(h.getBlockPos()), boden, p.getBoundingBox());
			}
			return;
		}
		// Der Server prüft die Reichweite (im Test nachgewiesen) noch von der Position des letzten Ticks aus, die beim
		// schnellen Fallen fast 2 Blöcke höher ist: erst klicken, wenn auch die in Reichweite ist.
		double naechsterFall = -(tempo.y - 0.08) * 0.98;
		if (p.yo - boden + p.getEyeHeight() > p.blockInteractionRange() - 0.05 && abstand > naechsterFall + 0.05) {
			return; // nächsten Tick ist es sicherer (sonst ist es die letzte Gelegenheit)
		}
		useAndFinish(mc, p, abstand, h);
	}

	private static void useAndFinish(Minecraft mc, LocalPlayer p, double abstand, BlockHitResult h) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG KLICK abstand={} boden={} treffer={} block={}", abstand, bodenPos, h.getBlockPos(),
					p.level().getBlockState(h.getBlockPos()));
		}
		net.minecraft.world.InteractionResult ergebnis = mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG ERGEBNIS {} hand={} wasserOben={}", ergebnis, p.getMainHandItem().getItem(),
					p.level().getFluidState(bodenPos.above()).isEmpty() ? "nein" : "ja");
		}
		dreht = false;
		wasserGesetzt = true;
		warten = 60;
		aufhebenIn = Mensch.ticks(3, 8);
	}

	/** Nach der Landung das Wasser wieder in den Eimer. */
	private static void aufheben(Minecraft mc, LocalPlayer p) {
		if (--warten <= 0) {
			fertig(p);
			return;
		}
		if (!p.onGround() && !p.isInWater()) {
			return;
		}
		if (aufhebenIn-- > 0) {
			return; // kurz durchatmen, dann aufheben
		}
		BlockPos wasser = bodenPos == null ? null : bodenPos.above();
		if (!Einstellungen.MLG_AUFHEBEN.an() || wasser == null || !p.getInventory().getSelectedItem().is(Items.BUCKET)
				|| !p.level().getFluidState(wasser).isSource()) {
			fertig(p);
			return;
		}
		// Zum Wasser schauen und aufheben, wenn der Blick es trifft
		Mensch.schauen(p, Vec3.atCenterOf(wasser).add(0, -0.3, 0), 30F);
		Vec3 auge = p.getEyePosition();
		BlockHitResult h = p.level().clip(new net.minecraft.world.level.ClipContext(auge, auge.add(p.getViewVector(1F).scale(p.blockInteractionRange())),
				net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.SOURCE_ONLY, p));
		if (h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && h.getBlockPos().equals(wasser)) {
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
			fertig(p);
		}
	}

	private static void fertig(LocalPlayer p) {
		ducken(Minecraft.getInstance(), false);
		if (alterSlot >= 0) {
			p.getInventory().setSelectedSlot(alterSlot);
			zurueck = 20; // Blick weich zurück
		}
		alterSlot = -1;
		wasserGesetzt = false;
	}

	/**
	 * Ein Punkt auf der Oberseite eines Landeblocks, den der Blick direkt trifft (nicht durch eine Pflanze verdeckt),
	 * möglichst nah an der Landestelle. null, wenn keiner frei ist.
	 */
	private static Vec3 freieStelle(LocalPlayer p, double boden) {
		Vec3 auge = p.getEyePosition();
		Vec3 v = p.getDeltaMovement();
		net.minecraft.world.phys.AABB bb = p.getBoundingBox().expandTowards(v.x * 2, 0, v.z * 2);
		Vec3 best = null;
		double bestAbstand = 99;
		int y = net.minecraft.util.Mth.floor(boden - 0.01);
		for (int x = net.minecraft.util.Mth.floor(bb.minX); x <= net.minecraft.util.Mth.floor(bb.maxX); x++) {
			for (int z = net.minecraft.util.Mth.floor(bb.minZ); z <= net.minecraft.util.Mth.floor(bb.maxZ); z++) {
				BlockPos pos = new BlockPos(x, y, z);
				BlockState st = p.level().getBlockState(pos);
				VoxelShape form = st.getCollisionShape(p.level(), pos);
				if (form.isEmpty() || nimmtWasserAuf(st) && !p.isShiftKeyDown() || Math.abs(y + form.max(Direction.Axis.Y) - boden) > 0.01) {
					continue;
				}
				for (double a = 0.12; a < 0.9; a += 0.19) {
					for (double b = 0.12; b < 0.9; b += 0.19) {
						Vec3 punkt = new Vec3(x + a, boden, z + b);
						if (!punkt.closerThan(auge, p.blockInteractionRange() + 3)) {
							continue;
						}
						BlockHitResult h = p.level().clip(new net.minecraft.world.level.ClipContext(auge, punkt.add(punkt.subtract(auge).normalize().scale(0.05)),
								net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
						if (h.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || !h.getBlockPos().equals(pos)
								|| h.getDirection() != Direction.UP) {
							continue;
						}
						double d = punkt.distanceToSqr(landePunkt);
						if (d < bestAbstand) {
							bestAbstand = d;
							best = punkt;
						}
					}
				}
			}
		}
		return best;
	}

	/** Trifft der Blick oben auf Laub (oder einen anderen wasserspeichernden Block) in Landehöhe unter dir? */
	private static boolean laubZiel(LocalPlayer p, BlockHitResult h, double boden) {
		BlockPos pos = h.getBlockPos();
		BlockState st = p.level().getBlockState(pos);
		VoxelShape form = st.getCollisionShape(p.level(), pos);
		if (h.getDirection() != Direction.UP || !nimmtWasserAuf(st) || form.isEmpty()
				|| Math.abs(pos.getY() + form.max(Direction.Axis.Y) - boden) > 0.01 || !p.level().getBlockState(pos.above()).canBeReplaced()) {
			return false;
		}
		net.minecraft.world.phys.AABB bb = p.getBoundingBox().inflate(0.05, 0, 0.05);
		return pos.getX() < bb.maxX && pos.getX() + 1 > bb.minX && pos.getZ() < bb.maxZ && pos.getZ() + 1 > bb.minZ;
	}

	/** Trifft der Blick die Oberseite eines Blocks (oder eine Pflanze darauf) in Landehöhe unter der Hitbox? */
	private static boolean landetDarauf(LocalPlayer p, BlockHitResult h, double boden) {
		BlockPos pos = h.getBlockPos();
		BlockState state = p.level().getBlockState(pos);
		if (state.getCollisionShape(p.level(), pos).isEmpty() && (!state.canBeReplaced() || freieStelle(p, boden) != null)) {
			return false; // Pflanze getroffen, obwohl es eine freie Stelle gibt: weiter zielen
		}
		BlockPos unten = state.getCollisionShape(p.level(), pos).isEmpty() ? pos.below() : pos;
		if (unten == pos && h.getDirection() != Direction.UP) {
			return false;
		}
		BlockState untenState = p.level().getBlockState(unten);
		if (nimmtWasserAuf(untenState) && !p.isShiftKeyDown()) {
			return false; // Laub, Treppen, Stufen …: das Wasser ginge in den Block statt darauf
		}
		VoxelShape form = untenState.getCollisionShape(p.level(), unten);
		if (form.isEmpty() || Math.abs(unten.getY() + form.max(Direction.Axis.Y) - boden) > 0.01) {
			return false;
		}
		Vec3 v = p.getDeltaMovement();
		net.minecraft.world.phys.AABB bb = p.getBoundingBox().expandTowards(v.x * 2, 0, v.z * 2).inflate(0.05, 0, 0.05);
		return unten.getX() < bb.maxX && unten.getX() + 1 > bb.minX && unten.getZ() < bb.maxZ && unten.getZ() + 1 > bb.minZ;
	}

	/** Wasserspeichernde Blöcke (Laub, Stufen, Treppen …) nehmen das Wasser in sich auf, es landet nicht darauf. */
	private static boolean nimmtWasserAuf(BlockState s) {
		return s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlockContainer
				&& s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
				&& !s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED);
	}

	private enum Mittel {
		WASSER, PULVERSCHNEE, BEEREN, LEITER, RANKEN, NETZ, SCHLEIM, HEU, WIND, PERLE
	}

	private static Mittel mittel = Mittel.WASSER;
	private static BlockHitResult ersatz;
	/** Erst Erde hinlegen (für Süßbeeren auf Stein oder Laub). */
	private static boolean erstErde;
	private static boolean geduckt;
	private static BlockPos bodenPos;

	private static void ducken(Minecraft mc, boolean an) {
		if (an == geduckt) {
			if (an && !mc.options.keyShift.isDown()) {
				mc.options.keyShift.setDown(true);
			}
			return;
		}
		geduckt = an;
		if (mc.options.toggleCrouch().get()) {
			if (mc.options.keyShift.isDown() != an) {
				mc.options.keyShift.setDown(true); // Umschalt-Modus: jeder Druck wechselt
			}
		} else {
			mc.options.keyShift.setDown(an || HolBot.physisch(mc, mc.options.keyShift));
		}
	}

	/** So viel Schaden (halbe Herzen) macht ein Sturz aus dieser Höhe ungefähr, mit Federfall, Schutz und Resistenz. */
	static double schaden(LocalPlayer p, double hoehe) {
		double s = Math.floor(hoehe - p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SAFE_FALL_DISTANCE))
				* p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FALL_DAMAGE_MULTIPLIER);
		var res = p.getEffect(net.minecraft.world.effect.MobEffects.RESISTANCE);
		if (res != null) {
			s *= Math.max(0, 1 - 0.2 * (res.getAmplifier() + 1));
		}
		int schutz = 0;
		for (var platz : net.minecraft.world.entity.EquipmentSlot.values()) {
			if (platz.getType() != net.minecraft.world.entity.EquipmentSlot.Type.HUMANOID_ARMOR) {
				continue;
			}
			for (var e : p.getItemBySlot(platz).getEnchantments().entrySet()) {
				if (e.getKey().is(net.minecraft.world.item.enchantment.Enchantments.FEATHER_FALLING)) {
					schutz += 3 * e.getIntValue();
				} else if (e.getKey().is(net.minecraft.world.item.enchantment.Enchantments.PROTECTION)) {
					schutz += e.getIntValue();
				}
			}
		}
		return Math.max(0, s * (1 - Math.min(20, schutz) * 0.04));
	}

	/** Das billigste Mittel, das hier hilft (und das er schon in die Hand nimmt), oder null. */
	private static Mittel waehlen(LocalPlayer p, double hoehe, double ticks) {
		ersatz = null;
		erstErde = false;
		if (bodenPos == null) {
			return null;
		}
		double schaden = schaden(p, hoehe);
		double leben = p.getHealth() + p.getAbsorptionAmount();
		boolean toedlich = schaden >= leben - 0.5;
		if (ticks <= 10 && p.level().dimension() != net.minecraft.world.level.Level.NETHER && Hand.nimm(s -> s.is(Items.WATER_BUCKET))) {
			return Mittel.WASSER; // kostet nichts, er hebt es wieder auf
		}
		// Kleiner Sturz, der kaum weh tut: nichts verschwenden
		if (schaden < 5 && !toedlich) {
			return null;
		}
		BlockPos lande = bodenPos.above();
		BlockState boden = p.level().getBlockState(bodenPos);
		if (ticks <= 10 && p.level().getBlockState(lande).canBeReplaced()) {
			BlockHitResult oben = new BlockHitResult(Vec3.atBottomCenterOf(lande), Direction.UP, bodenPos, false);
			boolean erde = boden.is(net.minecraft.tags.BlockTags.DIRT) || boden.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || boden.is(net.minecraft.world.level.block.Blocks.FARMLAND);
			boolean voll = boden.isFaceSturdy(p.level(), bodenPos, Direction.UP);
			if (erde && Hand.nimm(s -> s.is(Items.SWEET_BERRIES))) {
				ersatz = oben;
				return Mittel.BEEREN;
			}
			// Leiter an eine Wand gleich neben der Landestelle
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos wand = lande.relative(d);
				if (p.level().getBlockState(wand).isFaceSturdy(p.level(), wand, d.getOpposite())) {
					if (Hand.nimm(s -> s.is(Items.LADDER))) {
						ersatz = new BlockHitResult(Vec3.atCenterOf(lande).add(d.getStepX() * 0.5, -0.2, d.getStepZ() * 0.5), d.getOpposite(), wand, false);
						return Mittel.LEITER;
					}
					break;
				}
			}
			ersatz = oben;
			if (voll && Hand.nimm(s -> s.is(Items.TWISTING_VINES) || s.is(Items.SCAFFOLDING))) {
				return Mittel.RANKEN;
			}
			if (Hand.nimm(s -> s.is(Items.COBWEB))) {
				return Mittel.NETZ;
			}
			if (Hand.nimm(s -> s.is(Items.SLIME_BLOCK))) {
				return Mittel.SCHLEIM;
			}
			if (Hand.nimm(s -> s.is(Items.POWDER_SNOW_BUCKET))) {
				return Mittel.PULVERSCHNEE;
			}
			if (schaden * 0.2 < leben - 0.5 && Hand.nimm(s -> s.is(Items.HAY_BLOCK))) {
				return Mittel.HEU;
			}
			// Beeren, aber kein Erdboden: erst Erde hinlegen, dann die Beeren darauf
			if (!erde && Werkbank.leisteMit(p, AutoMlg::istErde) >= 0 && Hand.nimm(s -> s.is(Items.SWEET_BERRIES)) && Werkbank.leisteMit(p, AutoMlg::istErde) >= 0) {
				erstErde = true;
				return Mittel.BEEREN;
			}
			ersatz = null;
		}
		// Früher als der Rest: Er muss beim Werfen schon ganz nach unten schauen
		if ((ticks <= 10 || !Werkbank.hat(p, AutoMlg::istBesser)) && (toedlich || schaden >= leben * 0.5) && Hand.nimm(s -> s.is(Items.WIND_CHARGE))) {
			return Mittel.WIND;
		}
		// Die Perle selbst kostet 2,5 Herzen
		if (toedlich && leben > 5.5 && ticks > 2 && Werkbank.hat(p, s -> s.is(Items.ENDER_PEARL)) && !Werkbank.hat(p, s -> s.is(Items.WIND_CHARGE))
				&& !p.getCooldowns().isOnCooldown(new net.minecraft.world.item.ItemStack(Items.ENDER_PEARL)) && Hand.nimm(s -> s.is(Items.ENDER_PEARL))) {
			return Mittel.PERLE;
		}
		return null;
	}

	/** Alles, was zuverlässiger ist als eine Windkugel. */
	private static boolean istBesser(net.minecraft.world.item.ItemStack s) {
		return s.is(Items.WATER_BUCKET) || s.is(Items.SWEET_BERRIES) || s.is(Items.LADDER) || s.is(Items.TWISTING_VINES) || s.is(Items.SCAFFOLDING)
				|| s.is(Items.COBWEB) || s.is(Items.SLIME_BLOCK) || s.is(Items.POWDER_SNOW_BUCKET) || s.is(Items.HAY_BLOCK);
	}

	private static boolean istErde(net.minecraft.world.item.ItemStack s) {
		return s.is(Items.DIRT) || s.is(Items.COARSE_DIRT) || s.is(Items.ROOTED_DIRT) || s.is(Items.GRASS_BLOCK) || s.is(Items.PODZOL) || s.is(Items.MOSS_BLOCK);
	}

	/** Etwas in die Landestelle setzen, das den Fall abfängt. Die Reichweite zählt vom Auge aus. */
	private static void hinstellen(Minecraft mc, LocalPlayer p, double abstand) {
		if (ersatz == null) {
			dreht = false;
			fertig(p);
			return;
		}
		// Beim Fallen mit Schwung wechselt der Block unter den Füßen: Klick mitnehmen
		if (ersatz.getDirection() == Direction.UP && !ersatz.getBlockPos().equals(bodenPos)) {
			ersatz = new BlockHitResult(Vec3.atBottomCenterOf(bodenPos.above()), Direction.UP, bodenPos, false);
		}
		Mensch.schauen(p, ersatz.getLocation(), 60F);
		double naechsterFall = -(p.getDeltaMovement().y - 0.08) * 0.98;
		double weit = abstand + p.getEyeHeight();
		boolean letzte = abstand - naechsterFall < 1.1; // nächsten Tick wäre es zu spät
		boolean drin = mittel == Mittel.BEEREN || mittel == Mittel.NETZ || mittel == Mittel.RANKEN || mittel == Mittel.PULVERSCHNEE;
		if (p.getXRot() < 45F || weit > p.blockInteractionRange() + (drin || letzte ? 0.8 : -0.2)) {
			return; // der Server erlaubt beim Hinsetzen einen Block mehr als die normale Reichweite
		}
		if (drin && ersatz.getDirection() == Direction.UP) {
			// Er muss einen Tick lang im Busch (Netz …) stecken, bevor er aufkommt. Fällt er daran vorbei, kommt es höher
			boolean erde = mittel == Mittel.BEEREN;
			int slot = Werkbank.leisteMit(p, erde ? AutoMlg::istErde : Werkbank::bauBlock);
			int da = slot < 0 ? 0 : Math.min(2, p.getInventory().getItem(slot).getCount());
			int n = unterbau(p.getDeltaMovement().y, abstand, erstErde ? 1 : 0, da);
			int beeren = p.getInventory().getSelectedSlot();
			for (int i = 0; i < n && abstand > i + 1.02; i++) {
				p.getInventory().setSelectedSlot(slot);
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, ersatz);
				ersatz = new BlockHitResult(Vec3.atBottomCenterOf(bodenPos.above(i + 2)), Direction.UP, bodenPos.above(i + 1), false);
			}
			p.getInventory().setSelectedSlot(beeren);
		}
		var r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, ersatz);
		if (!r.consumesAction() && mittel == Mittel.PULVERSCHNEE) {
			r = mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		}
		p.swing(InteractionHand.MAIN_HAND);
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG {} {} abstand={} vy={}", mittel, r, abstand, p.getDeltaMovement().y);
		}
		dreht = false;
		ersatz = null;
		fertig(p);
	}

	/** Wie viele Blöcke unter den Busch müssen, damit er beim Fallen wirklich einen Tick lang darin ist. */
	private static int unterbau(double vy, double abstand, int mindestens, int da) {
		for (int n = mindestens; n <= da; n++) {
			double v = vy, h = abstand;
			for (int k = 0; k < 8 && h > n; k++) {
				h += v;
				v = (v - 0.08) * 0.98;
				if (h > n + 0.05 && h < n + 0.95) {
					return n;
				}
			}
		}
		return Math.min(mindestens, da);
	}

	/** Windkugel (muss kurz vor der Landung unter den Füßen platzen) oder Enderperle (so früh wie möglich) nach unten werfen. */
	private static void werfen(Minecraft mc, LocalPlayer p, double abstand) {
		Mensch.drehen(p, p.getYRot(), 90F, 60F);
		if (p.getXRot() < 80F) {
			return;
		}
		if (mittel == Mittel.WIND && !windJetzt(p, abstand)) {
			return;
		}
		p.setXRot(90F);
		mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		p.swing(InteractionHand.MAIN_HAND);
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MLG {} geworfen abstand={} vy={}", mittel, abstand, p.getDeltaMovement().y);
		}
		dreht = false;
		fertig(p);
	}

	/**
	 * Rechnet jeden möglichen Wurf der nächsten Ticks durch: Die Kugel muss platzen, wenn er noch in der Luft, aber höchstens gut
	 * 2 Blöcke darüber ist (dann zählt der Sturz erst ab dort). Am besten in der Mitte davon, damit auch ein kleiner Lag nichts ausmacht.
	 */
	private static boolean windJetzt(LocalPlayer p, double abstand) {
		double v = p.getDeltaMovement().y, h = abstand, auge = p.getEyeHeight();
		double jetzt = windAbweichung(v, h, auge);
		for (int k = 0; k < 12 && h > 0; k++) {
			h += v;
			v = (v - 0.08) * 0.98;
			if (h > 0 && windAbweichung(v, h, auge) < jetzt - 0.01) {
				return false; // später passt es besser
			}
		}
		return jetzt < 5 || abstand + p.getDeltaMovement().y * 2 < 0.1;
	}

	/** Wie weit er beim Platzen von der besten Höhe (1,25 Blöcke) weg ist, 99 = klappt so gar nicht. */
	private static double windAbweichung(double vy, double hoehe, double auge) {
		double kugel = hoehe + auge, tempo = 1.45 - vy, v = vy; // im Spiel nachgemessen
		for (int k = 1; k < 12; k++) {
			hoehe += v; // v enthält die Schwerkraft für diesen Tick schon
			v = (v - 0.08) * 0.98;
			kugel -= tempo;
			if (hoehe < 0.05) {
				return 99; // schon unten, bevor sie platzt
			}
			if (kugel <= 0) {
				return hoehe < 2.2 ? Math.abs(hoehe - 1.25) : 99;
			}
		}
		return 99;
	}

	/** Oberkante des ersten festen Blocks unter den Füßen, oder NaN. */
	/** Wo er genau aufkommt (Punkt auf der Oberseite von {@link #bodenPos}). */
	private static Vec3 landePunkt;

	/**
	 * Höchster Boden unter der ganzen Hitbox (nicht nur unter der Mitte: mit der Kante landet man oft auf einem
	 * höheren Nachbarblock). NaN, wenn unter der Mitte Wasser/Lava ist oder nichts in Reichweite.
	 */
	private static double bodenUnter(LocalPlayer p, int tiefe) {
		net.minecraft.world.phys.AABB bb = p.getBoundingBox();
		double best = Double.NaN;
		BlockPos bestPos = null;
		for (int x = net.minecraft.util.Mth.floor(bb.minX); x <= net.minecraft.util.Mth.floor(bb.maxX - 1.0E-7); x++) {
			for (int z = net.minecraft.util.Mth.floor(bb.minZ); z <= net.minecraft.util.Mth.floor(bb.maxZ - 1.0E-7); z++) {
				BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, p.getBlockY(), z);
				for (int i = 0; i <= tiefe && pos.getY() >= p.level().getMinY(); i++) {
					BlockState state = p.level().getBlockState(pos);
					if (!state.getFluidState().isEmpty()) {
						if (x == p.getBlockX() && z == p.getBlockZ()) {
							return Double.NaN; // Wasser oder Lava darunter: nichts tun
						}
						break;
					}
					VoxelShape form = state.getCollisionShape(p.level(), pos);
					if (!form.isEmpty() && pos.getY() + form.max(Direction.Axis.Y) <= p.getY() + 0.001) {
						double top = pos.getY() + form.max(Direction.Axis.Y);
						// Bei gleicher Höhe lieber einen Block, auf dem Wasser liegen bleibt (nicht Laub)
						boolean besser = bestPos != null && Math.abs(top - best) < 0.01
								&& nimmtWasserAuf(p.level().getBlockState(bestPos)) && !nimmtWasserAuf(state);
						if (Double.isNaN(best) || top > best + 0.01 || besser) {
							best = top;
							bestPos = pos.immutable();
						}
						break;
					}
					pos.move(Direction.DOWN);
				}
			}
		}
		if (bestPos != null) {
			bodenPos = bestPos;
			landePunkt = new Vec3(net.minecraft.util.Mth.clamp(p.getX(), bestPos.getX() + 0.1, bestPos.getX() + 0.9), best,
					net.minecraft.util.Mth.clamp(p.getZ(), bestPos.getZ() + 0.1, bestPos.getZ() + 0.9));
		}
		return best;
	}

}
