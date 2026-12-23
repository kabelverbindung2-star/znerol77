package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Render-Hacks, über das Bild gemalt: Tracers, Nametags, Hole-ESP, Flugbahnen, Ziel-ESP. */
public final class Anzeigen {
	private record Loch(BlockPos pos, boolean sicher) {
	}

	private static final List<Loch> LOECHER = new ArrayList<>();
	private static int scanPause;

	private Anzeigen() {
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font, LocalPlayer p) {
		if (HelferState.tracers || HelferState.nametags) {
			List<Player> alle = new ArrayList<>(mc.level.players());
			alle.sort(java.util.Comparator.comparingDouble(p::distanceToSqr));
			int linien = HelferHud.einfach() ? 3 : 1000; // einfach: nur zu den 3 nächsten
			for (Player s : alle) {
				if (s == p || s.isSpectator()) {
					continue;
				}
				double d = p.distanceTo(s);
				int farbe = d < 10 ? 0xFFFF4444 : d < 30 ? 0xFFFFDD44 : 0xFF55FF55;
				if (HelferState.tracers && linien-- > 0) {
					double[] b = HelferHud.projizieren(g, mc, s.position().add(0, s.getBbHeight() / 2, 0));
					if (b != null) {
						Leinwand.linie(g.guiWidth() / 2.0, g.guiHeight() / 2.0, b[0], b[1], 1, Stil.deck(farbe, 0.05F),
								HelferHud.einfach() ? Stil.deck(farbe, 0.6F) : farbe);
					}
				}
				if (HelferState.nametags && d < 96 && !HelferState.spielerEsp) { // Spieler-ESP zeigt den Namen schon
					double[] b = HelferHud.projizieren(g, mc, s.position().add(0, s.getBbHeight() + 0.6, 0));
					if (b != null) {
						float leben = s.getHealth() / Math.max(1F, s.getMaxHealth());
						HelferHud.karte(g, font, b[0], b[1] + 6, farbe, s.getName().getString(), Math.round(d) + " m · "
								+ Math.round(s.getHealth() + s.getAbsorptionAmount()) + " ❤", null, leben,
								leben > 0.6F ? 0xFF55FF55 : leben > 0.3F ? 0xFFFFAA00 : 0xFFFF5555);
					}
				}
			}
		}
		if (HelferState.lochEsp) {
			if (--scanPause <= 0) {
				scanPause = 20;
				loecherSuchen(mc.level, p.blockPosition());
			}
			for (Loch l : LOECHER) {
				HelferHud.markierung(g, mc, font, Vec3.atBottomCenterOf(l.pos()).add(0, 0.1, 0),
						l.sicher() ? 0xFF55FF55 : 0xFFFFDD44, l.sicher() ? "Loch (Bedrock)" : "Loch", 12);
			}
		}
		if (HelferState.flugbahn) {
			Flugbahn.zeichnen(g, mc, p);
		}
		LivingEntity ziel = Kampf.ziel();
		if (HelferState.zielEsp && ziel != null && ziel.isAlive()) {
			HelferHud.markierung(g, mc, font, ziel.position().add(0, ziel.getBbHeight() / 2, 0), 0xFFFF3355,
					"Ziel " + Math.round(ziel.getHealth()) + " ❤", 64);
		}
	}

	// ---------------------------------------------------------------- Hole-ESP

	private static boolean hart(Block b) {
		return b == Blocks.OBSIDIAN || b == Blocks.BEDROCK || b == Blocks.CRYING_OBSIDIAN || b == Blocks.RESPAWN_ANCHOR
				|| b == Blocks.ENDER_CHEST || b == Blocks.NETHERITE_BLOCK;
	}

	private static void loecherSuchen(Level level, BlockPos mitte) {
		LOECHER.clear();
		for (BlockPos pos : BlockPos.betweenClosed(mitte.offset(-8, -4, -8), mitte.offset(8, 3, 8))) {
			if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()
					|| !level.getBlockState(pos.above(2)).isAir()) {
				continue;
			}
			boolean alles = true;
			boolean bedrock = true;
			for (Direction r : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
				Block b = level.getBlockState(pos.relative(r)).getBlock();
				alles &= hart(b);
				bedrock &= b == Blocks.BEDROCK;
			}
			if (alles) {
				LOECHER.add(new Loch(pos.immutable(), bedrock));
				if (LOECHER.size() > 40) {
					return;
				}
			}
		}
	}
}
