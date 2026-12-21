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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
			for (Player s : mc.level.players()) {
				if (s == p || s.isSpectator()) {
					continue;
				}
				double d = p.distanceTo(s);
				int farbe = d < 10 ? 0xFFFF4444 : d < 30 ? 0xFFFFDD44 : 0xFF55FF55;
				if (HelferState.tracers) {
					double[] b = HelferHud.projizieren(g, mc, s.position().add(0, s.getBbHeight() / 2, 0));
					if (b != null) {
						linie(g, g.guiWidth() / 2, g.guiHeight() / 2, (int) b[0], (int) b[1], farbe);
					}
				}
				if (HelferState.nametags && d < 96) {
					double[] b = HelferHud.projizieren(g, mc, s.position().add(0, s.getBbHeight() + 0.6, 0));
					if (b != null) {
						String text = s.getName().getString() + "  " + Math.round(s.getHealth() + s.getAbsorptionAmount()) + " ❤  "
								+ Math.round(d) + " m";
						int w = font.width(text);
						int x = (int) b[0];
						int y = (int) b[1];
						g.fill(x - w / 2 - 3, y - 2, x + w / 2 + 3, y + 10, 0xA0000000);
						g.centeredText(font, text, x, y, 0xFFFFFFFF);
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
			flugbahn(g, mc, font, p);
		}
		LivingEntity ziel = Kampf.ziel();
		if (HelferState.zielEsp && ziel != null && ziel.isAlive()) {
			HelferHud.markierung(g, mc, font, ziel.position().add(0, ziel.getBbHeight() / 2, 0), 0xFFFF3355,
					"Ziel " + Math.round(ziel.getHealth()) + " ❤", 64);
		}
	}

	/** Gestrichelte Linie aus kleinen Punkten. */
	static void linie(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int farbe) {
		int schritte = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) / 2;
		for (int i = 0; i <= schritte; i++) {
			int x = x0 + (x1 - x0) * i / Math.max(1, schritte);
			int y = y0 + (y1 - y0) * i / Math.max(1, schritte);
			g.fill(x, y, x + 1, y + 1, farbe);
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

	// ---------------------------------------------------------------- Flugbahnen

	private static void flugbahn(GuiGraphicsExtractor g, Minecraft mc, Font font, LocalPlayer p) {
		ItemStack s = p.getMainHandItem();
		double tempo;
		double schwer;
		int farbe = 0xFFFFFFFF;
		if (s.is(Items.BOW)) {
			if (!p.isUsingItem()) {
				return;
			}
			float t = (p.getTicksUsingItem()) / 20.0F;
			float kraft = Math.min(1.0F, (t * t + t * 2.0F) / 3.0F);
			if (kraft < 0.1F) {
				return;
			}
			tempo = 3.0 * kraft;
			schwer = 0.05;
		} else if (s.is(Items.CROSSBOW)) {
			tempo = 3.15;
			schwer = 0.05;
		} else if (s.is(Items.TRIDENT)) {
			if (!p.isUsingItem()) {
				return;
			}
			tempo = 2.5;
			schwer = 0.05;
		} else if (s.is(Items.ENDER_PEARL)) {
			tempo = 1.5;
			schwer = 0.03;
			farbe = 0xFFCC66FF;
		} else if (s.is(Items.SNOWBALL) || s.is(Items.EGG) || s.is(Items.WIND_CHARGE)) {
			tempo = 1.5;
			schwer = 0.03;
		} else if (s.is(Items.EXPERIENCE_BOTTLE)) {
			tempo = 0.7;
			schwer = 0.07;
		} else if (s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION)) {
			tempo = 0.5;
			schwer = 0.05;
		} else {
			return;
		}
		Vec3 pos = p.getEyePosition().add(0, -0.1, 0);
		Vec3 v = p.getViewVector(1.0F).scale(tempo);
		Vec3 ende = null;
		for (int i = 0; i < 300; i++) {
			Vec3 naechste = pos.add(v);
			BlockHitResult hit = mc.level.clip(new ClipContext(pos, naechste, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (hit.getType() != HitResult.Type.MISS) {
				ende = hit.getLocation();
				break;
			}
			double[] b = HelferHud.projizieren(g, mc, naechste);
			if (b != null && i > 1) {
				g.fill((int) b[0], (int) b[1], (int) b[0] + 2, (int) b[1] + 2, farbe);
			}
			pos = naechste;
			v = v.scale(0.99).add(0, -schwer, 0);
			if (pos.y < mc.level.getMinY() - 10) {
				break;
			}
		}
		if (ende != null) {
			HelferHud.markierung(g, mc, font, ende, farbe, "landet hier", 200);
		}
	}
}
