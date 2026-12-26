package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Atemluft: Egal, was der Hol-Bot gerade tut – bevor die Luft ausgeht, schwimmt er zur nächsten Stelle mit Luft. */
final class Luft {
	private Luft() {
	}

	private static List<BlockPos> weg = List.of();
	private static int alter;
	private static boolean holt;
	private static int stillstand;
	private static int bester = 999;
	private static int gerade;
	/** Wo er zuletzt im Wasser stand und noch atmen konnte (enge, vollgelaufene Gänge, in denen die Suche keine Luft findet). */
	private static BlockPos atem;
	private static int atemZeit;

	/** Muss er jetzt Luft holen? Dann steuert er selbst und gibt true zurück. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		int luft = p.getAirSupply();
		if (!p.isUnderWater() && p.isInWater()) {
			atem = p.blockPosition();
			atemZeit = p.tickCount;
		}
		if (!p.isUnderWater() && (!holt || luft >= p.getMaxAirSupply() - 60 || p.onGround() && !p.isInWater())) {
			holt = false;
			weg = List.of();
			stillstand = 0;
			gerade = 0;
			bester = 999;
			return false;
		}
		if (p.getMaxAirSupply() - luft < 30 && !holt) {
			return false;
		}
		if (!holt) {
			if (luft < 270 && ++alter % 10 == 0) {
				suchen(p);
			}
			// Pro Block Weg etwa 8 Ticks, dazu etwas Reserve
			boolean gerade = weg.size() > 3 && weg.get(weg.size() - 1).getX() == weg.get(1).getX() && weg.get(weg.size() - 1).getZ() == weg.get(1).getZ()
					&& p.getFoodData().getFoodLevel() > 6; // freies Wasser darüber: da ist er schnell oben
			// Direkt hier konnte er eben noch atmen: erst den Block fertig abbauen, statt immer wieder von vorne anzufangen
			boolean gleich = weg.isEmpty() && atem != null && p.tickCount >= atemZeit && p.tickCount - atemZeit < 20 * 20 && atem.distManhattan(p.blockPosition()) <= 2;
			if (gleich && luft > 130) {
				return false;
			}
			if (luft > (gerade ? 60 : 100) + (gerade ? 5 : 8) * (weg.isEmpty() && luft < 260 ? 20 : Math.max(3, weg.size()))) {
				return false;
			}
			holt = true;
		}
		schwimmen(mc, p);
		return true;
	}

	static boolean holt() {
		return holt;
	}

	/** Zur nächsten Luft schwimmen (ein Tick). */
	static void schwimmen(Minecraft mc, LocalPlayer p) {
		if (p.tickCount % 10 == 0 && Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("LUFT {} weg={} nach={} bei={} pose={} v={} blick={}/{} boden={} stoss={} up={} gerade={} still={}", p.getAirSupply(), weg.size(), weg.size() > 1 ? weg.get(1) : null, p.position(), p.getPose(), p.getDeltaMovement(), (int) p.getYRot(), (int) p.getXRot(), p.onGround(), p.horizontalCollision, mc.options.keyUp.isDown(), gerade, stillstand);
		}
		HolBot.tastenLos(mc);
		mc.options.keyUse.setDown(false);
		mc.options.keyShift.setDown(false);
		mc.options.keyJump.setDown(true);
		if (!p.isUnderWater()) {
			return; // oben: über Wasser bleiben und durchatmen
		}
		if (++alter % 8 == 0 || weg.isEmpty()) {
			suchen(p);
		}
		int hier = weg.lastIndexOf(p.blockPosition());
		if (hier > 0) {
			weg = new ArrayList<>(weg.subList(hier, weg.size())); // schon geschafft: nicht wieder umdrehen
		}
		// Kein Fortschritt (z. B. weil Welt und Server gerade nicht zusammenpassen): eine Zeit lang gerade nach oben,
		// was im Weg ist, abbauen – das gleicht den Block auch wieder mit dem Server ab
		if (weg.size() < bester && !weg.isEmpty()) {
			bester = weg.size();
			stillstand = 0;
		} else if (gerade <= 0 && ++stillstand > 25) { // während „gerade hoch“ nicht zählen, sonst hört es nie auf
			stillstand = 0;
			bester = 999;
			gerade = 30;
		}
		if (weg.size() < 2 || --gerade > 0) {
			// Nirgends Luft: nach oben graben
			BlockPos oben = BlockPos.containing(p.getEyePosition()).above();
			BlockPos kante = null;
			// Er stößt mit dem Kopf an, auch wenn es nur die Kante vom Block daneben ist
			for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(p.getBoundingBox().minX, p.getBoundingBox().maxY + 0.2, p.getBoundingBox().minZ),
					BlockPos.containing(p.getBoundingBox().maxX, p.getBoundingBox().maxY + 0.2, p.getBoundingBox().maxZ))) {
				if (!passt(p.level(), b) && (kante == null || b.distToCenterSqr(p.getEyePosition()) < kante.distToCenterSqr(p.getEyePosition()))) {
					kante = b.immutable();
				}
			}
			if (!passt(p.level(), oben)) {
				Sicht.abbauen(mc, p, oben, 25F);
			} else if (kante != null) { // über ihm ist frei: in die Mitte unter das Loch
				Sicht.loslassen(mc);
				Vec3 m = Vec3.atBottomCenterOf(oben).subtract(p.position());
				if (m.horizontalDistance() > 0.12) {
					Mensch.drehen(p, (float) Math.toDegrees(Math.atan2(-m.x, m.z)), 0F, 35F);
					mc.options.keyUp.setDown(Math.abs(net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-m.x, m.z)) - p.getYRot())) < 50F);
				} else {
					Sicht.abbauen(mc, p, kante, 25F);
				}
			}
			return;
		}
		Sicht.loslassen(mc);
		// Bis zum Ende des geraden Stücks zielen, sonst dreht und bremst er bei jedem Block
		int vor = 1;
		while (vor + 1 < weg.size() && vor < 6 && weg.get(vor + 1).getY() == weg.get(1).getY() && weg.get(1).getY() == weg.get(0).getY()
				&& weg.get(vor + 1).subtract(weg.get(vor)).equals(weg.get(1).subtract(weg.get(0)))) {
			vor++;
		}
		BlockPos nach = weg.get(vor);
		// Freies Wasser über ihm: nach oben schauen und kraulen, das ist viel schneller als nur zu strampeln.
		// Wichtig auch am Grund: Wer dort schwimmt und nach unten schaut, kommt mit Springen allein nicht mehr hoch.
		int hoch = 0;
		while (hoch + 1 < weg.size() && weg.get(hoch + 1).getX() == p.getBlockX() && weg.get(hoch + 1).getZ() == p.getBlockZ() && weg.get(hoch + 1).getY() > p.getY()) {
			hoch++;
		}
		if (hoch >= 3 && p.getFoodData().getFoodLevel() > 6 || p.isSwimming() && p.onGround()) {
			Mensch.drehen(p, p.getYRot(), -86F, 45F);
			boolean auf = p.getXRot() < -45F;
			mc.options.keyUp.setDown(auf && hoch >= 3);
			mc.options.keySprint.setDown(auf && hoch >= 3);
			return;
		}
		Vec3 z = Vec3.atBottomCenterOf(nach).subtract(p.position());
		if (z.horizontalDistance() > 0.2) {
			float yaw = (float) Math.toDegrees(Math.atan2(-z.x, z.z));
			boolean kraulen = p.getFoodData().getFoodLevel() > 6 && z.y > -0.6 && z.y < 0.6;
			Mensch.drehen(p, yaw, z.y > 0.5 ? -35F : kraulen ? (float) Math.clamp(-z.y * 40, -25, 25) : 0F, 30F);
			boolean hin = Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot())) < 60F;
			mc.options.keyUp.setDown(hin);
			mc.options.keySprint.setDown(hin && kraulen); // kraulend ist er dreimal so schnell
		}
		boolean runter = nach.getY() < p.getY() - 0.4;
		mc.options.keyJump.setDown(!runter && !(p.isSwimming() && Math.abs(z.y) < 0.3));
		// Auf festem Grund nie schleichen: An einer Kante hält ihn das fest (so ist er schon ertrunken). Er sinkt auch von allein
		mc.options.keyShift.setDown(runter && !p.onGround());
	}

	private static boolean passt(Level level, BlockPos b) {
		return level.getBlockState(b).getCollisionShape(level, b).isEmpty() && !level.getFluidState(b).is(FluidTags.LAVA);
	}

	/** Breitensuche durchs Wasser bis zur nächsten Stelle, an der der Kopf an der Luft ist. */
	private static void suchen(LocalPlayer p) {
		Level level = p.level();
		BlockPos start = p.blockPosition();
		Map<BlockPos, BlockPos> von = new HashMap<>();
		ArrayDeque<BlockPos> offen = new ArrayDeque<>();
		von.put(start, start);
		offen.add(start);
		weg = List.of();
		while (!offen.isEmpty() && von.size() < 9000) {
			BlockPos b = offen.poll();
			if (level.getFluidState(b.above()).isEmpty() && passt(level, b.above())) {
				List<BlockPos> l = new ArrayList<>();
				for (BlockPos k = b; !k.equals(start); k = von.get(k)) {
					l.add(k);
				}
				l.add(start);
				Collections.reverse(l);
				weg = l;
				return;
			}
			for (Direction d : new Direction[] {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN}) {
				BlockPos n = b.relative(d);
				if (!von.containsKey(n) && n.distManhattan(start) < 90 && passt(level, n) && passt(level, n.above())) {
					von.put(n, b);
					offen.add(n);
				}
			}
		}
	}
}
