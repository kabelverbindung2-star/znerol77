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
		if (p == null || mc.gameMode == null || mc.getSingleplayerServer() == null || !HelferState.autoMlg) {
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
			if (!Hand.nimm(stack -> stack.is(Items.WATER_BUCKET))) {
				return;
			}
			alterSlot = slot;
			alterBlick = p.getXRot();
			zielPitch = (float) Mensch.zufall(80, 89);
			dreht = true;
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
				return pos.getY() + form.max(Direction.Axis.Y);
			}
			pos.move(Direction.DOWN);
		}
		return Double.NaN;
	}
}
