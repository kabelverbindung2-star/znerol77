package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.Deque;

import de.znerol.survivalhelfer.HelferState;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Fliegen, Kein Fallschaden und Flächen-Abbau auf freigegebenen Servern (Liste "Mod-Server").
 * In der eigenen Welt macht das der eingebaute Server; hier macht es der Client selbst.
 */
public final class MehrspielerHilfen {
	private static final float NORMAL_FLUG_TEMPO = 0.05F;

	private static boolean flugGesetzt;
	private static final Deque<BlockPos> ABBAU = new ArrayDeque<>();
	private static BlockPos ziel;
	private static Direction seite = Direction.UP;
	private static int zielTicks;

	private MehrspielerHilfen() {
	}

	static void registrieren() {
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> abgebaut(Minecraft.getInstance(), level, player, pos));
	}

	/** Auf einem freigegebenen Server (nicht in der eigenen Welt)? */
	private static boolean server(Minecraft mc) {
		return mc.player != null && Erlaubt.hier(mc) && !Erlaubt.eigeneWelt(mc);
	}

	/** Für die Bewegungs-Pakete: soll der Server "am Boden" hören? */
	public static boolean amBodenMelden(LocalPlayer p) {
		Minecraft mc = Minecraft.getInstance();
		if (p != mc.player || !server(mc) || p.isCreative() || p.isSpectator()) {
			return false;
		}
		if (HelferState.fly && p.getAbilities().flying) {
			return true;
		}
		// Ab 2 Blöcken Fall: der Server setzt die Fallhöhe zurück, bevor Schaden entsteht
		return (HelferState.noFall || HelferState.botVoll) && p.fallDistance > 2 && !p.isFallFlying();
	}

	/** Am Anfang jedes Ticks (vor Maus und Tastatur). */
	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null) {
			flugGesetzt = false;
			stoppen();
			return;
		}
		if (!server(mc)) {
			if (flugGesetzt && !Erlaubt.eigeneWelt(mc)) {
				flugAus(p);
			}
			flugGesetzt = false;
			stoppen();
			return;
		}
		fliegen(p);
		flaecheTick(mc, p);
	}

	// ---------------------------------------------------------------- Fliegen

	private static void fliegen(LocalPlayer p) {
		if (p.isCreative() || p.isSpectator()) {
			flugGesetzt = false;
			return;
		}
		Abilities a = p.getAbilities();
		if (HelferState.fly) {
			float tempo = NORMAL_FLUG_TEMPO * Math.max(1, Math.min(5, HelferState.flugTempo));
			if (!a.mayfly || a.getFlyingSpeed() != tempo) {
				a.mayfly = true;
				a.setFlyingSpeed(tempo);
			}
			flugGesetzt = true;
		} else if (flugGesetzt) {
			flugAus(p);
			flugGesetzt = false;
		}
	}

	private static void flugAus(LocalPlayer p) {
		if (p.isCreative() || p.isSpectator()) {
			return;
		}
		Abilities a = p.getAbilities();
		a.mayfly = false;
		a.flying = false;
		a.setFlyingSpeed(NORMAL_FLUG_TEMPO);
	}

	// ---------------------------------------------------------------- Flächen-Abbau

	private static void abgebaut(Minecraft mc, Level level, LocalPlayer p, BlockPos mitte) {
		if (!HelferState.abbau3x3 || !server(mc) || ziel != null || !ABBAU.isEmpty() || HolBot.aktiv() || p.isCreative()) {
			return;
		}
		float pitch = p.getXRot();
		Direction.Axis achse = pitch > 50 || pitch < -50 ? Direction.Axis.Y : p.getDirection().getAxis();
		seite = mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b.getDirection()
				: p.getDirection().getOpposite();
		int r = Math.max(1, Math.min(2, HelferState.abbauRadius));
		for (int a = -r; a <= r; a++) {
			for (int b = -r; b <= r; b++) {
				if (a == 0 && b == 0) {
					continue;
				}
				BlockPos pos = switch (achse) {
					case Y -> mitte.offset(a, 0, b);
					case Z -> mitte.offset(a, b, 0);
					case X -> mitte.offset(0, a, b);
				};
				if (passt(level, p, pos)) {
					ABBAU.add(pos.immutable());
				}
			}
		}
	}

	/** Wie in der eigenen Welt: nur Blöcke, für die das Werkzeug passt; nichts mit Inhalt. */
	private static boolean passt(Level level, LocalPlayer p, BlockPos pos) {
		ItemStack werkzeug = p.getMainHandItem();
		BlockState state = level.getBlockState(pos);
		return !werkzeug.isEmpty()
				&& !state.isAir()
				&& level.getBlockEntity(pos) == null
				&& state.getDestroySpeed(level, pos) >= 0
				&& werkzeug.getDestroySpeed(state) > 1.0F
				&& p.hasCorrectToolForDrops(state)
				&& p.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= p.blockInteractionRange() + 0.5;
	}

	private static void flaecheTick(Minecraft mc, LocalPlayer p) {
		if (!HelferState.abbau3x3 || HolBot.aktiv()) {
			stoppen();
			return;
		}
		if (ziel == null) {
			if (ABBAU.isEmpty()) {
				return;
			}
			ziel = ABBAU.poll();
			zielTicks = 0;
		}
		// Solange die Fläche abgebaut wird, hält die Maus nichts anderes fest
		mc.options.keyAttack.setDown(false);
		if (!passt(p.level(), p, ziel) || ++zielTicks > 20 * 30) {
			ziel = null;
			if (ABBAU.isEmpty() && mc.gameMode != null) {
				mc.gameMode.stopDestroyBlock();
			}
			return;
		}
		if (mc.gameMode != null && mc.gameMode.continueDestroyBlock(ziel, seite)) {
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	private static void stoppen() {
		ABBAU.clear();
		ziel = null;
	}
}
