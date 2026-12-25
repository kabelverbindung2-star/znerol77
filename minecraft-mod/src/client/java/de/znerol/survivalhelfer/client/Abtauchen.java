package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Unter dem Meer in den Stein kommen, wie es Spieler machen: Luft holen, zum Grund tauchen, drei Blöcke hinuntergraben und
 * das Loch über dem Kopf zumachen. Dann läuft das Wasser ab, und er kann trocken weitergraben.
 */
final class Abtauchen {
	private enum Stufe { HIN, LUFT, RUNTER, GRABEN, ZU, ABLAUFEN }

	private Stufe stufe = Stufe.HIN;
	private BlockPos grund;
	private int ticks;
	private int versuche;
	private int fehler;
	String was = "taucht zum Meeresgrund";

	/** Steht hier Wasser über dem Grund? */
	static boolean meer(ClientLevel level, int x, int z) {
		return level.getFluidState(new BlockPos(x, level.getSeaLevel() - 1, z)).is(FluidTags.WATER);
	}

	private static boolean fest(ClientLevel level, BlockPos b) {
		BlockState s = level.getBlockState(b);
		return s.isCollisionShapeFullBlock(level, b) && s.getFluidState().isEmpty();
	}

	/** Eine flache Stelle in der Nähe, an der das Loch rundum dicht ist. */
	private BlockPos stelle(ClientLevel level, BlockPos um, LocalPlayer p) {
		BlockPos beste = null;
		double wert = 1e9;
		for (int x = -14; x <= 14; x++) {
			for (int z = -14; z <= 14; z++) {
				int y = level.getSeaLevel() - 1;
				if (!meer(level, um.getX() + x, um.getZ() + z)) {
					continue;
				}
				BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(um.getX() + x, y, um.getZ() + z);
				boolean frei = true;
				while (y > 8 && !fest(level, m)) {
					frei &= level.getBlockState(m).getCollisionShape(level, m).isEmpty() && !level.getFluidState(m).isEmpty();
					m.setY(--y);
				}
				if (!frei || y <= 8) {
					continue;
				}
				double w = (level.getSeaLevel() - y) * 2 + Math.hypot(x, z) * 0.8;
				for (int t = 0; t < 4 && frei; t++) {
					BlockPos b = m.below(t);
					frei = fest(level, b) && level.getBlockState(b).getDestroySpeed(level, b) >= 0;
					w += level.getBlockState(b).getBlock() instanceof FallingBlock ? 2 : 0;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						frei &= fest(level, b.relative(d));
					}
				}
				if (frei && w < wert) {
					wert = w;
					beste = m.immutable();
				}
			}
		}
		return beste;
	}

	/** null = läuft, true = sitzt trocken im Stein, false = geht hier nicht. */
	Boolean tick(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos um) {
		ticks++;
		if (fehler > 6) {
			return false;
		}
		if (stufe != Stufe.HIN && stufe != Stufe.LUFT && p.getAirSupply() < 70 && p.isUnderWater() && stufe != Stufe.ABLAUFEN) {
			weiter(Stufe.LUFT);
			Sicht.loslassen(mc);
			fehler += ++versuche > 6 ? 1 : 0;
		}
		switch (stufe) {
			case HIN -> {
				if (grund == null) {
					grund = stelle(level, um, p);
					if (grund == null) {
						return false;
					}
				}
				was = "schwimmt über die Stelle zum Tauchen";
				double d = Vec3.atBottomCenterOf(grund).subtract(p.position()).horizontalDistance();
				if (d > 3) {
					if (!Reise.unterwegs()) {
						if (++versuche > 6) {
							return false;
						}
						Reise.zuXZ(grund.getX(), grund.getZ(), 2.5);
					}
					Reise.tick(mc, p);
				} else {
					Reise.stopp();
					versuche = 0;
					weiter(Stufe.LUFT);
				}
			}
			case LUFT -> {
				was = "holt noch einmal tief Luft";
				HolBot.tastenLos(mc);
				mc.options.keyShift.setDown(false);
				ueber(mc, p);
				mc.options.keyJump.setDown(true);
				if (p.getAirSupply() >= p.getMaxAirSupply() - 5) {
					weiter(Stufe.RUNTER);
				} else if (ticks > 20 * 25) {
					return false;
				}
			}
			case RUNTER -> {
				was = "taucht zum Meeresgrund";
				HolBot.tastenLos(mc);
				mc.options.keyJump.setDown(false);
				mc.options.keyShift.setDown(false);
				Vec3 hin = new Vec3(grund.getX() + 0.5, grund.getY() + 1, grund.getZ() + 0.5);
				Vec3 weg = hin.subtract(p.getEyePosition());
				double seit = weg.horizontalDistance();
				if (p.getY() > grund.getY() + 1.6) {
					// Kopfüber kraulen: so ist er in wenigen Sekunden unten
					Mensch.drehen(p, seit > 0.25 ? (float) Math.toDegrees(Math.atan2(-weg.x, weg.z)) : p.getYRot(),
							(float) Math.min(86, Math.toDegrees(Math.atan2(-weg.y, seit))), 20F);
					mc.options.keyUp.setDown(p.getXRot() > 50);
					mc.options.keySprint.setDown(true);
					mc.options.keyShift.setDown(!p.isSwimming());
				} else {
					mc.options.keySprint.setDown(false);
					ueber(mc, p);
					mc.options.keyShift.setDown(!p.isSwimming()); // mit Schleichen hört das Kraulen nicht auf
				}
				if (p.getY() < grund.getY() + 1.3 && p.onGround() || p.getY() < grund.getY() + 0.9) {
					weiter(Stufe.GRABEN);
				} else if (ticks > 20 * 14) {
					fehler++;
					weiter(Stufe.LUFT);
				}
			}
			case GRABEN -> {
				was = "gräbt sich in den Meeresgrund";
				if (p.getY() > grund.getY() + 3) {
					Sicht.loslassen(mc);
					weiter(Stufe.LUFT); // war zwischendurch oben: wieder hinunter
					return null;
				}
				mc.options.keyShift.setDown(false);
				int tief = -1;
				for (int t = 0; t < 3 && tief < 0; t++) {
					BlockState s = level.getBlockState(grund.below(t));
					if (!s.getCollisionShape(level, grund.below(t)).isEmpty()) {
						tief = t;
					}
				}
				HolBot.tastenLos(mc);
				mc.options.keyJump.setDown(false); // hier will er unten bleiben
				if (tief < 0) {
					Sicht.loslassen(mc);
					ueber(mc, p);
					if (p.getY() < grund.getY() - 1.8) {
						weiter(Stufe.ZU);
					}
					return null;
				}
				if (ticks % 5 == 0 && Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("TAUCHGRAB boden={} schwimmt={} pitch={} y={} v={} luft={} tief={} block={}", p.onGround(), p.isSwimming(), (int) p.getXRot(),
							p.getY(), p.getDeltaMovement().y, p.getAirSupply(), tief, level.getBlockState(grund.below(tief < 0 ? 0 : tief)).getBlock());
				}
				if (!p.onGround()) {
					// Nur mit Boden unter sich gräbt man im Wasser schnell: hinunterdrücken
					Sicht.loslassen(mc);
					ueber(mc, p);
					mc.options.keyShift.setDown(!p.isSwimming());
					if (p.isSwimming()) {
						Mensch.drehen(p, p.getYRot(), 88F, 45F);
						mc.options.keyUp.setDown(p.getXRot() > 70);
						mc.options.keySprint.setDown(true);
					}
					return null;
				}
				int r = Sicht.abbauen(mc, p, grund.below(tief), 30F);
				if (r == Sicht.IM_WEG && Sicht.imWeg != null) {
					Sicht.abbauen(mc, p, Sicht.imWeg, 30F); // Seegras oder Tang davor
				} else if (r == Sicht.NICHT_ZU_SEHEN) {
					ueber(mc, p);
				}
				if (ticks > 20 * 60) {
					return false;
				}
			}
			case ZU -> {
				was = "macht das Loch über sich zu";
				mc.options.keyShift.setDown(false);
				if (fest(level, grund)) {
					weiter(Stufe.ABLAUFEN);
					return null;
				}
				Griff.eilig = true;
				int r = Griff.setzen(mc, p, grund, Werkbank::bauBlock);
				Griff.eilig = false;
				mc.options.keyJump.setDown(false);
				if (r == Griff.FEHLT) {
					return false;
				}
				if (r == Griff.GEHT_NICHT) {
					fehler++;
				}
			}
			case ABLAUFEN -> {
				was = "wartet, bis das Wasser abgelaufen ist";
				HolBot.tastenLos(mc);
				if (!p.isInWater()) {
					return true;
				}
				if (ticks > 20 * 6) {
					fehler += 3;
					grund = null;
					weiter(Stufe.HIN);
				}
			}
		}
		return null;
	}

	private void weiter(Stufe s) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("TAUCHEN {} -> {} nach {} grund={}", stufe, s, ticks, grund);
		}
		stufe = s;
		ticks = 0;
	}

	/** Genau über der Mitte des Lochs bleiben und dabei nach unten schauen. */
	private void ueber(Minecraft mc, LocalPlayer p) {
		Mensch.drehen(p, p.getYRot(), Mth.clamp(p.getXRot() + 12, 0, 80), 14F);
		Mensch.halten(mc, p, Vec3.atBottomCenterOf(grund));
	}
}
