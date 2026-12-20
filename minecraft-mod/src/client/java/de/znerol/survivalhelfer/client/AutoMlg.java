package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Auto-MLG: Fällst du tief, schaut der Mod kurz vor dem Boden nach unten und setzt Wasser aus dem
 * Eimer. Nach der Landung hebt er das Wasser wieder auf und stellt Blick und Slot zurück.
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

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null || mc.getSingleplayerServer() == null || !(HelferState.autoMlg || HolBot.aktiv())) {
			wasserGesetzt = false;
			dreht = false;
			zurueck = 0;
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
			aufheben(mc, p);
			return;
		}
		if (p.isCreative() || p.isSpectator() || p.getAbilities().flying || p.isFallFlying() || p.isPassenger()
				|| p.onGround() || p.isInWater() || p.isInLava() || mc.gui.screen() != null) {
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
		// Ein paar Ticks vorher den Eimer nehmen und anfangen, nach unten zu schauen
		if (!dreht) {
			if (abstand / Math.max(0.1, -tempo.y) > 7) {
				return;
			}
			int slot = p.getInventory().getSelectedSlot();
			ersatz = null;
			if (!Hand.nimm(stack -> stack.is(Items.WATER_BUCKET))) {
				// Ohne Wassereimer (nur beim Hol-Bot): Süßbeeren-Strauch oder Leiter, beides fängt den Fall ab
				ersatz = HolBot.aktiv() ? ersatzKlick(p) : null;
				if (ersatz == null) {
					return;
				}
			}
			alterSlot = slot;
			alterBlick = p.getXRot();
			zielPitch = (float) Mensch.zufall(80, 89);
			dreht = true;
		}
		if (ersatz != null) {
			// Strauch oder Leiter hat keine Hitbox: schon etwas früher setzen
			Mensch.schauen(p, ersatz.getLocation(), 40F);
			if (abstand + p.getEyeHeight() < p.blockInteractionRange() - 0.3 && p.getXRot() > 45F) {
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, ersatz);
				p.swing(InteractionHand.MAIN_HAND);
				dreht = false;
				ersatz = null;
				fertig(p);
			}
			return;
		}
		Mensch.drehen(p, p.getYRot(), zielPitch, 35F);
		// So weit fällt man in diesem Tick ungefähr (Schwerkraft eingerechnet)
		double naechsterFall = -(tempo.y - 0.08) * 0.98;
		if (p.getXRot() < 70F || abstand > naechsterFall + 0.8 || abstand + p.getEyeHeight() > p.blockInteractionRange()) {
			return;
		}
		mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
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
		if (Einstellungen.MLG_AUFHEBEN.an() && p.getInventory().getSelectedItem().is(Items.BUCKET)
				&& p.level().getFluidState(p.blockPosition()).isSource()) {
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		}
		fertig(p);
	}

	private static void fertig(LocalPlayer p) {
		if (alterSlot >= 0) {
			p.getInventory().setSelectedSlot(alterSlot);
			zurueck = 20; // Blick weich zurück
		}
		alterSlot = -1;
		wasserGesetzt = false;
	}

	private static net.minecraft.world.phys.BlockHitResult ersatz;
	private static BlockPos bodenPos;

	/** Süßbeeren auf Erde/Gras, sonst eine Leiter an eine Wand neben der Landestelle. Nimmt das Item in die Hand. */
	private static net.minecraft.world.phys.BlockHitResult ersatzKlick(LocalPlayer p) {
		if (bodenPos == null) {
			return null;
		}
		BlockPos lande = bodenPos.above();
		if (!p.level().getBlockState(lande).canBeReplaced()) {
			return null;
		}
		BlockState boden = p.level().getBlockState(bodenPos);
		if ((boden.is(net.minecraft.tags.BlockTags.DIRT) || boden.is(net.minecraft.world.level.block.Blocks.FARMLAND))
				&& Hand.nimm(s -> s.is(Items.SWEET_BERRIES))) {
			return new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(bodenPos.getX() + 0.5,
					bodenPos.getY() + 1, bodenPos.getZ() + 0.5), Direction.UP, bodenPos, false);
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos wand = lande.relative(d);
			if (p.level().getBlockState(wand).isFaceSturdy(p.level(), wand, d.getOpposite())) {
				if (!Hand.nimm(s -> s.is(Items.LADDER))) {
					return null;
				}
				return new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(lande)
						.add(d.getStepX() * 0.5, -0.2, d.getStepZ() * 0.5), d.getOpposite(), wand, false);
			}
		}
		return null;
	}

	/** Oberkante des ersten festen Blocks unter den Füßen, oder NaN. */
	private static double bodenUnter(LocalPlayer p, int tiefe) {
		BlockPos.MutableBlockPos pos = p.blockPosition().mutable();
		for (int i = 0; i <= tiefe && pos.getY() >= p.level().getMinY(); i++) {
			BlockState state = p.level().getBlockState(pos);
			if (!state.getFluidState().isEmpty()) {
				return Double.NaN; // Wasser oder Lava darunter: nichts tun
			}
			VoxelShape form = state.getCollisionShape(p.level(), pos);
			if (!form.isEmpty() && pos.getY() + form.max(Direction.Axis.Y) <= p.getY() + 0.001) {
				bodenPos = pos.immutable();
				return pos.getY() + form.max(Direction.Axis.Y);
			}
			pos.move(Direction.DOWN);
		}
		return Double.NaN;
	}
}
