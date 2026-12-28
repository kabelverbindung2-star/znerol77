package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Was der Bot wirklich sehen kann (kein X-Ray): Strahlen vom Auge zum Block. Und Abbauen nur da, wohin das
 * Fadenkreuz wirklich zeigt: ist etwas anderes im Weg, sagt {@link #abbauen} welcher Block das ist.
 */
final class Sicht {
	private Sicht() {
	}

	/** Erster Block auf dem Strahl von a nach b. Pflanzen und Gras ohne Hitbox lässt er durch, außer es ist das Ziel. */
	static BlockHitResult strahl(Level level, LocalPlayer p, Vec3 a, Vec3 b, BlockPos ziel) {
		Vec3 start = a;
		for (int i = 0; i < 5; i++) {
			BlockHitResult h = level.clip(new ClipContext(start, b, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
			if (h.getType() != HitResult.Type.BLOCK) {
				return null;
			}
			BlockPos pos = h.getBlockPos();
			BlockState s = level.getBlockState(pos);
			if (pos.equals(ziel) || !s.getCollisionShape(level, pos).isEmpty()) {
				return h;
			}
			// Gras, Blumen, Fackeln: kurz dahinter weiter schauen
			start = h.getLocation().add(b.subtract(a).normalize().scale(0.05));
		}
		return null;
	}

	/** Sieht man den Block vom Auge aus? Probiert die Mitte und die Mitte jeder Seite. */
	static boolean sichtbar(Level level, LocalPlayer p, BlockPos pos) {
		return sichtPunkt(level, p, pos) != null;
	}

	/** Die Mitte von dem, was man vom Block wirklich sieht und trifft (Blumen, Fackeln und Schnee sind kleiner als der Block). */
	private static Vec3 formMitte(Level level, LocalPlayer p, BlockPos pos) {
		var form = level.getBlockState(pos).getShape(level, pos, net.minecraft.world.phys.shapes.CollisionContext.of(p));
		return form.isEmpty() ? Vec3.atCenterOf(pos) : form.bounds().move(pos).getCenter();
	}

	/** Ein Punkt auf dem Block, den man sieht (oder null). */
	static Vec3 sichtPunkt(Level level, LocalPlayer p, BlockPos pos) {
		Vec3 auge = p.getEyePosition();
		Vec3 mitte = Vec3.atCenterOf(pos);
		if (auge.distanceTo(mitte) > 40) {
			return null;
		}
		BlockHitResult h = strahl(level, p, auge, mitte, pos);
		if (h != null && h.getBlockPos().equals(pos)) {
			return h.getLocation();
		}
		Vec3 form = formMitte(level, p, pos);
		if (form.distanceToSqr(mitte) > 0.001) {
			h = strahl(level, p, auge, form, pos);
			if (h != null && h.getBlockPos().equals(pos)) {
				return h.getLocation();
			}
		}
		for (Direction d : Direction.values()) {
			Vec3 seite = mitte.add(d.getStepX() * 0.45, d.getStepY() * 0.45, d.getStepZ() * 0.45);
			if (seite.subtract(auge).dot(new Vec3(d.getStepX(), d.getStepY(), d.getStepZ())) > 0) {
				continue; // Rückseite sieht man nicht
			}
			h = strahl(level, p, auge, seite, pos);
			if (h != null && h.getBlockPos().equals(pos)) {
				return h.getLocation();
			}
		}
		// Niedriger als ein ganzer Block (Kiste, Bett, Stufe): genau auf die Oberseite zielen, sonst geht der Blick knapp darüber weg
		var form2 = level.getBlockState(pos).getShape(level, pos, net.minecraft.world.phys.shapes.CollisionContext.of(p));
		if (!form2.isEmpty() && form2.bounds().maxY < 0.95 && auge.y > pos.getY() + form2.bounds().maxY) {
			var k = form2.bounds().move(pos);
			for (double x : new double[] {0.5, 0.15, 0.85}) {
				for (double z : new double[] {0.5, 0.15, 0.85}) {
					h = strahl(level, p, auge, new Vec3(k.minX + (k.maxX - k.minX) * x, k.maxY - 0.03, k.minZ + (k.maxZ - k.minZ) * z), pos);
					if (h != null && h.getBlockPos().equals(pos)) {
						return h.getLocation();
					}
				}
			}
		}
		return null;
	}

	/** Eine Stelle, die er auch trifft, wenn die Hand etwas wackelt (nicht haarscharf an einem Nachbarblock vorbei). */
	private static Vec3 guterPunkt(LocalPlayer p, BlockPos pos, Vec3 sp, Vec3 mitte, double anteil) {
		Vec3 punkt = sp.lerp(mitte, anteil); // etwas zur Blockmitte hin, nie genau die Mitte
		int best = treffer(p, pos, punkt);
		if (best >= 5) {
			return punkt;
		}
		for (double w : new double[] {0.07, 0}) { // die gesehene Stelle selbst
			int n = treffer(p, pos, sp.lerp(mitte, w));
			if (n > best) {
				best = n;
				punkt = sp.lerp(mitte, w);
			}
		}
		for (Direction d : Direction.values()) {
			Vec3 seite = Vec3.atCenterOf(pos).add(d.getStepX() * 0.48, d.getStepY() * 0.48, d.getStepZ() * 0.48);
			int n = treffer(p, pos, seite);
			if (n > best) {
				best = n;
				punkt = seite;
			}
		}
		return punkt;
	}

	/** Wohin er zielt, um einen Block anzuklicken (Ofen, Werkbank, Kiste). Sieht er ihn nicht, die Mitte. */
	static Vec3 klickPunkt(LocalPlayer p, BlockPos pos) {
		Vec3 sp = sichtPunkt(p.level(), p, pos);
		return sp == null ? Vec3.atCenterOf(pos) : guterPunkt(p, pos, sp, formMitte(p.level(), p, pos), 0.2);
	}

	/** Worauf zeigt das Fadenkreuz gerade (oder null)? */
	static BlockHitResult fadenkreuz(LocalPlayer p) {
		Vec3 auge = p.getEyePosition();
		Vec3 ende = auge.add(p.getViewVector(1F).scale(p.blockInteractionRange()));
		BlockHitResult h = p.level().clip(new ClipContext(auge, ende, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		return h.getType() == HitResult.Type.BLOCK ? h : null;
	}

	// ------------------------------------------------------------------ Abbauen wie ein Mensch

	private static BlockPos aktuell;
	private static boolean angefangen;
	private static int daneben, leer, vorbei;
	private static Vec3 zielPunkt;
	/** Der Block, der im Weg ist, wenn {@link #abbauen} IM_WEG meldet. */
	static BlockPos imWeg;

	static final int LAEUFT = 0;
	static final int IM_WEG = 1;
	static final int NICHT_ZU_SEHEN = 2;

	/** Hört mit dem Abbauen auf (z. B. weil der Bot etwas anderes macht). */
	/** Schaut er auf etwas, das bei Rechtsklick aufgeht (Ofen, Kiste, Tür, Bett …) oder auf ein Tier/einen Dorfbewohner? */
	static boolean klickbar(Minecraft mc, LocalPlayer p) {
		if (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult e) {
			return !(e.getEntity() instanceof net.minecraft.world.entity.monster.Monster);
		}
		if (!(mc.hitResult instanceof BlockHitResult h) || h.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || p.isSecondaryUseActive()) {
			return false;
		}
		return geht(p.level(), h.getBlockPos());
	}

	/** Geht dieser Block bei Rechtsklick auf (Ofen, Kiste, Tür, Bett …)? */
	static boolean geht(Level level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		var b = s.getBlock();
		return s.hasBlockEntity() || s.getMenuProvider(level, pos) != null || b instanceof net.minecraft.world.level.block.DoorBlock
				|| b instanceof net.minecraft.world.level.block.TrapDoorBlock || b instanceof net.minecraft.world.level.block.FenceGateBlock
				|| b instanceof net.minecraft.world.level.block.ButtonBlock || b instanceof net.minecraft.world.level.block.LeverBlock
				|| b instanceof net.minecraft.world.level.block.BedBlock || b instanceof net.minecraft.world.level.block.CakeBlock;
	}

	/** Essen (Rechtsklick halten), ohne dabei aus Versehen einen Ofen oder eine Kiste zu öffnen. */
	static void essen(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) {
			mc.options.keyUse.setDown(false);
			p.closeContainer();
			return;
		}
		if (p.isUsingItem() && p.getUsedItemHand() != net.minecraft.world.InteractionHand.MAIN_HAND) {
			mc.options.keyUse.setDown(false); // der Schild ist noch oben: erst einen Tick loslassen, sonst blockt er endlos statt zu essen
			return;
		}
		if (!p.isUsingItem() && klickbar(mc, p)) {
			mc.options.keyUse.setDown(false);
			Mensch.drehen(p, p.getYRot() + 8F, p.getXRot() > -50F ? -60F : 20F, 14F); // wegschauen
			return;
		}
		mc.options.keyUse.setDown(true);
	}

	static void loslassen(Minecraft mc) {
		if (angefangen && mc.gameMode != null) {
			mc.gameMode.stopDestroyBlock();
		}
		angefangen = false;
		aktuell = null;
		zielPunkt = null;
	}

	/**
	 * Ein Tick Abbauen: hinschauen, bestes Werkzeug, dann nur abbauen, wenn das Fadenkreuz wirklich auf dem Block
	 * ist. Ob der Block weg ist, prüft der Aufrufer.
	 */
	static int abbauen(Minecraft mc, LocalPlayer p, BlockPos pos, float tempo) {
		if (traegtMich(p, pos)) {
			loslassen(mc);
			imWeg = null;
			return NICHT_ZU_SEHEN;
		}
		if (!pos.equals(aktuell)) {
			loslassen(mc);
			aktuell = pos;
			vorbei = 0;
		}
		if (zielPunkt == null && wunsch != null && wunsch.distanceTo(p.getEyePosition()) < p.blockInteractionRange() - 0.2 && treffer(p, pos, wunsch) >= 4) {
			zielPunkt = wunsch;
		}
		wunsch = null;
		if (zielPunkt == null && BlockPos.containing(p.getEyePosition()).equals(pos)) {
			zielPunkt = p.getEyePosition().add(p.getLookAngle().scale(0.6));
		}
		if (zielPunkt == null) {
			Vec3 sp = sichtPunkt(p.level(), p, pos);
			sp = sp == null ? rand(p.level(), p, pos) : sp;
			if (sp == null) {
				// Von hier sieht man ihn nicht: was ist im Weg?
				BlockHitResult h = strahl(p.level(), p, p.getEyePosition(), Vec3.atCenterOf(pos), pos);
				imWeg = h != null && !h.getBlockPos().equals(pos) ? h.getBlockPos() : null;
				return imWeg != null ? IM_WEG : NICHT_ZU_SEHEN;
			}
			Vec3 mitte = formMitte(p.level(), p, pos);
			zielPunkt = guterPunkt(p, pos, sp, mitte, Mensch.zufall(0.15, 0.4));
		}
		if (BlockPos.containing(p.getEyePosition()).equals(pos)) {
			zielPunkt = p.getEyePosition().add(p.getLookAngle().scale(0.6)); // er steckt mit dem Kopf darin: egal wohin er schaut, er trifft ihn. Kopf still halten
		}
		boolean drauf = Mensch.schauen(p, zielPunkt, tempo);
		BlockHitResult h = fadenkreuz(p);
		if (h == null || !h.getBlockPos().equals(pos)) {
			// Beim Hindrehen kurz gestreift und angefangen, jetzt ist aber Schnee oder Gras davor: nicht ewig warten
			daneben = drauf && h != null && angefangen ? daneben + 1 : 0;
			if (daneben > 6) {
				daneben = 0;
				mc.gameMode.stopDestroyBlock();
				angefangen = false;
			}
			// Er schaut hin, trifft aber gar nichts (knapp vorbei ins Leere): eine neue Stelle suchen, nicht davor stehen bleiben
			leer = drauf && h == null ? leer + 1 : 0;
			if (leer > 8) {
				leer = 0;
				zielPunkt = null;
				if (angefangen) {
					mc.gameMode.stopDestroyBlock();
					angefangen = false;
				}
				if (++vorbei > 3) {
					vorbei = 0;
					imWeg = null;
					return NICHT_ZU_SEHEN;
				}
				return LAEUFT;
			}
			if (drauf && h != null && !angefangen) {
				imWeg = h.getBlockPos();
				zielPunkt = null;
				return IM_WEG;
			}
			if (angefangen && !drauf) {
				mc.gameMode.stopDestroyBlock();
				angefangen = false;
			}
			return LAEUFT;
		}
		daneben = 0;
		leer = 0;
		vorbei = 0;
		HolBot.besteWerkzeug(p, p.level().getBlockState(pos));
		Gemerkt.schlaegt(p, pos);
		if (p.isInWater() && !p.isUnderWater() && !HolBot.frei(p.level(), p.blockPosition().below())
				&& p.level().getFluidState(p.blockPosition().below()).isEmpty()) {
			mc.options.keyJump.setDown(false); // im flachen Wasser stehen bleiben: schwimmend gräbt man fünfmal langsamer
		}
		if (!angefangen) {
			mc.gameMode.startDestroyBlock(pos, h.getDirection());
			angefangen = true;
		} else {
			mc.gameMode.continueDestroyBlock(pos, h.getDirection());
		}
		Gemerkt.geschlagen(p, pos);
		p.swing(InteractionHand.MAIN_HAND);
		return LAEUFT;
	}

	/** Dorthin zielt er beim nächsten neuen Block am liebsten (nur wenn er die Stelle auch trifft). */
	static Vec3 wunsch;

	/** Steht er nur auf diesem Block, und darunter geht es tief hinunter oder in Lava (z. B. auf der eigenen Brücke)? Den baut er nie ab. */
	static boolean traegtMich(LocalPlayer p, BlockPos pos) {
		if (!p.onGround() || p.getAbilities().flying || Math.abs(pos.getY() + 1 - p.getY()) > 0.6) {
			return false;
		}
		Level level = p.level();
		net.minecraft.world.phys.AABB b = p.getBoundingBox();
		boolean drauf = false;
		for (int x = net.minecraft.util.Mth.floor(b.minX + 0.01); x <= net.minecraft.util.Mth.floor(b.maxX - 0.01); x++) {
			for (int z = net.minecraft.util.Mth.floor(b.minZ + 0.01); z <= net.minecraft.util.Mth.floor(b.maxZ - 0.01); z++) {
				if (x == pos.getX() && z == pos.getZ()) {
					drauf = true;
				} else if (!HolBot.frei(level, new BlockPos(x, pos.getY(), z))) {
					return false; // steht auch noch auf dem Nachbarn
				}
			}
		}
		if (!drauf) {
			return false;
		}
		for (int i = 1; i <= 4; i++) {
			BlockPos u = pos.below(i);
			if (level.getFluidState(u).is(net.minecraft.tags.FluidTags.LAVA)) {
				return true;
			}
			if (!HolBot.frei(level, u) || !level.getFluidState(u).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Von der Mitte und den Seitenmitten sieht man nichts: vielleicht noch einen Rand (ein Block tief unten im Schacht). */
	private static Vec3 rand(Level level, LocalPlayer p, BlockPos pos) {
		Vec3 auge = p.getEyePosition(), beste = null;
		int wert = 0;
		for (Direction d : Direction.values()) {
			Vec3 n = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ()), seite = Vec3.atCenterOf(pos).add(n.scale(0.49));
			if (seite.subtract(auge).dot(n) > 0) {
				continue; // Rückseite
			}
			for (double u : new double[] {0, 0.4, -0.4, 0.2, -0.2}) {
				for (double v : new double[] {0, 0.4, -0.4}) {
					Vec3 q = seite.add(d.getAxis() == Direction.Axis.X ? 0 : u, d.getAxis() == Direction.Axis.Y ? 0 : d.getAxis() == Direction.Axis.X ? u : v, d.getAxis() == Direction.Axis.Z ? 0 : v);
					if (auge.distanceTo(q) > p.blockInteractionRange() - 0.05) {
						continue;
					}
					int t = treffer(p, pos, q);
					if (t > wert) {
						wert = t;
						beste = q;
					}
				}
			}
		}
		return beste;
	}

	/** Wie viele von 5 Blicken auf und knapp neben diesen Punkt treffen den Block? */
	private static int treffer(LocalPlayer p, BlockPos pos, Vec3 punkt) {
		Vec3 auge = p.getEyePosition(), blick = punkt.subtract(auge).normalize();
		Vec3 seite = blick.cross(new Vec3(0, 1, 0)), hoch;
		seite = seite.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : seite.normalize();
		hoch = seite.cross(blick);
		int n = 0;
		for (Vec3 v : new Vec3[] {Vec3.ZERO, seite.scale(0.08), seite.scale(-0.08), hoch.scale(0.08), hoch.scale(-0.08)}) {
			BlockHitResult h = p.level().clip(new ClipContext(auge, punkt.add(v).add(blick.scale(0.4)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
			if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(pos)) {
				n++;
			}
		}
		return n;
	}

	/** Der Block im Weg, an dem gerade gearbeitet wird (bleibt, bis er weg ist). */
	private static BlockPos weg;

	/**
	 * Wie {@link #abbauen}, aber ein Block im Weg (wenn {@code darf} ihn erlaubt) wird erst ganz abgebaut, statt jeden
	 * Tick zwischen Ziel und Hindernis zu wechseln (sonst fängt der Fortschritt immer wieder bei null an).
	 */
	static int durch(Minecraft mc, LocalPlayer p, BlockPos pos, float tempo, java.util.function.Predicate<BlockPos> erlaubt) {
		// Ranken, Gras und Farn darf er immer weghauen: sie halten ihn nicht auf, aber das Fadenkreuz bleibt an ihnen hängen
		java.util.function.Predicate<BlockPos> darf = b -> erlaubt.test(b) || pflanze(p.level(), b);
		if (weg != null) {
			BlockState s = p.level().getBlockState(weg);
			boolean nah = p.getEyePosition().distanceTo(Vec3.atCenterOf(weg)) <= p.blockInteractionRange() + 0.5;
			if (!s.isAir() && s.getFluidState().isEmpty() && nah && darf.test(weg)) {
				int r = abbauen(mc, p, weg, tempo);
				if (r == IM_WEG && imWeg != null && darf.test(imWeg)) {
					weg = imWeg;
				}
				if (r != NICHT_ZU_SEHEN) {
					return IM_WEG;
				}
			}
			weg = null;
		}
		int r = abbauen(mc, p, pos, tempo);
		if (r == IM_WEG && imWeg != null && darf.test(imWeg)) {
			weg = imWeg;
		}
		return r;
	}

	private static boolean pflanze(Level level, BlockPos b) {
		BlockState s = level.getBlockState(b);
		return !s.isAir() && s.canBeReplaced() && s.getFluidState().isEmpty() && s.getCollisionShape(level, b).isEmpty();
	}

	static void wegVergessen() {
		weg = null;
	}
}
