package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Scaffold: setzt beim Laufen Blöcke unter die Füße (Brücke) und beim Springen im Stehen unter dich (Turm).
 * Nimmt Blöcke aus der Leiste; ist sie leer, holt er welche aus dem Inventar.
 */
public final class Geruest {
	/** Auf dieser Höhe liegt die Brücke. */
	private static int ebene;
	private static boolean bereit;

	private Geruest() {
	}

	/** Solange Scaffold an ist, läufst du nicht über die Kante, wenn kein Block mehr kommt. */
	static boolean haelt(LocalPlayer p) {
		return HelferState.scaffold && bereit && !Minecraft.getInstance().options.keyShift.isDown();
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null || !HelferState.scaffold || !Erlaubt.hier(mc) || p.isSpectator() || HelferState.freecam
				|| p.isPassenger() || p.getAbilities().flying || p.isFallFlying() || p.isInWater() || p.isInLava() || p.onClimbable()) {
			bereit = false;
			return;
		}
		Options o = mc.options;
		Vec3 richtung = richtung(p, o);
		boolean laeuft = richtung.lengthSqr() > 0;
		if (p.onGround() || !bereit) {
			ebene = (int) Math.floor(p.getY() - 0.01);
			bereit = true;
		} else if (o.keyJump.isDown() && !laeuft && p.getY() >= ebene + 2) {
			ebene++; // Turm: im Sprung einen höher
		} else if (p.getY() < ebene + 0.99) {
			ebene = (int) Math.floor(p.getY()) - 1; // heruntergefallen: hier auffangen
		}
		if (o.keyShift.isDown() || p.isUsingItem()) {
			return;
		}
		if (setzen(mc, p, BlockPos.containing(p.getX(), ebene, p.getZ())) || !laeuft) {
			return;
		}
		double weit = 0.5 + p.getDeltaMovement().horizontalDistance() * 2;
		setzen(mc, p, BlockPos.containing(p.getX() + richtung.x * weit, ebene, p.getZ() + richtung.z * weit));
	}

	/** Wohin die gedrückten Tasten führen (Länge 1 oder 0). */
	static Vec3 richtung(LocalPlayer p, Options o) {
		int vor = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
		int links = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
		if (vor == 0 && links == 0) {
			return Vec3.ZERO;
		}
		double w = Math.toRadians(p.getYRot());
		return new Vec3(-Math.sin(w) * vor + Math.cos(w) * links, 0, Math.cos(w) * vor + Math.sin(w) * links).normalize();
	}

	/** true = es wurde ein Block gesetzt. */
	private static boolean setzen(Minecraft mc, LocalPlayer p, BlockPos b) {
		if (!p.level().getBlockState(b).canBeReplaced()) {
			return false;
		}
		if (anbauen(mc, p, b)) {
			return true;
		}
		// Schräg: erst den Nachbarn setzen, dann hat der nächste Tick eine Fläche
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos n = b.relative(d);
			if (p.level().getBlockState(n).canBeReplaced() && n.distToCenterSqr(p.getX(), ebene + 0.5, p.getZ()) < 2.3 && anbauen(mc, p, n)) {
				return true;
			}
		}
		return false;
	}

	private static boolean anbauen(Minecraft mc, LocalPlayer p, BlockPos b) {
		if (p.getBoundingBox().intersects(new AABB(b))) {
			return false;
		}
		for (Direction d : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
			BlockPos n = b.relative(d);
			BlockState s = p.level().getBlockState(n);
			Direction seite = d.getOpposite();
			Vec3 punkt = Vec3.atCenterOf(n).add(seite.getStepX() * 0.5, seite.getStepY() * 0.5, seite.getStepZ() * 0.5);
			if (s.canBeReplaced() || s.hasBlockEntity() || !s.isFaceSturdy(p.level(), n, seite)
					|| p.getEyePosition().distanceTo(punkt) > p.blockInteractionRange()) {
				continue;
			}
			int slot = slot(mc, p);
			if (slot < 0) {
				return false;
			}
			return mitSlot(p, slot, () -> {
				boolean ja = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(punkt, seite, n, false)).consumesAction();
				if (ja) {
					p.swing(InteractionHand.MAIN_HAND);
				}
				return ja;
			});
		}
		return false;
	}

	/** Kurz diesen Platz der Leiste nehmen, etwas tun und zurückwechseln. */
	static boolean mitSlot(LocalPlayer p, int slot, java.util.function.BooleanSupplier was) {
		Inventory inv = p.getInventory();
		int vorher = inv.getSelectedSlot();
		inv.setSelectedSlot(slot);
		try {
			return was.getAsBoolean();
		} finally {
			inv.setSelectedSlot(vorher);
		}
	}

	static boolean bauBlock(ItemStack s) {
		return s.getItem() instanceof BlockItem b && !(b.getBlock() instanceof FallingBlock) && !b.getBlock().defaultBlockState().hasBlockEntity()
				&& b.getBlock().defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
	}

	/** Wie viele Blöcke noch da sind (für die Anzeige). */
	static int uebrig(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			n += bauBlock(s) ? s.getCount() : 0;
		}
		return n;
	}

	private static int slot(Minecraft mc, LocalPlayer p) {
		Inventory inv = p.getInventory();
		if (bauBlock(inv.getItem(inv.getSelectedSlot()))) {
			return inv.getSelectedSlot();
		}
		for (int i = 0; i < 9; i++) {
			if (bauBlock(inv.getItem(i))) {
				return i;
			}
		}
		if (p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) {
			return -1;
		}
		for (int i = 9; i < 36; i++) {
			if (bauBlock(inv.getItem(i))) {
				int ziel = inv.getSelectedSlot();
				for (int k = 0; k < 9; k++) {
					if (inv.getItem(k).isEmpty()) {
						ziel = k;
						break;
					}
				}
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, i, ziel, ContainerInput.SWAP, p);
				return ziel;
			}
		}
		return -1;
	}
}
