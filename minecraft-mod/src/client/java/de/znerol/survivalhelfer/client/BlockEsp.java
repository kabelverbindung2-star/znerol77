package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/**
 * Block-ESP (seit 1.39.0): umrandet die Blöcke, die du selbst ausgesucht hast (Rechtsklick auf die Kachel →
 * Blöcke wählen, mit Suche). Sucht in den geladenen Chunks um dich herum, die nächsten zuerst.
 */
final class BlockEsp {
	private static final int MAX = 300;
	private static List<BlockPos> gefunden = List.of();
	private static List<BlockPos> neu = new ArrayList<>();
	private static List<long[]> warteschlange = new ArrayList<>();
	private static Set<Block> bloecke = Set.of();
	private static ClientLevel letzteWelt;

	private BlockEsp() {
	}

	/** Auswahl hat sich geändert: neu suchen. */
	static void neuSuchen() {
		warteschlange.clear();
		neu.clear();
		gefunden = List.of();
	}

	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer p = mc.player;
		if (level != letzteWelt) {
			neuSuchen();
			letzteWelt = level;
		}
		if (!HelferState.blockEsp || level == null || p == null || !Erlaubt.hier(mc)) {
			return;
		}
		if (warteschlange.isEmpty()) {
			gefunden = neu;
			neu = new ArrayList<>();
			Set<Block> b = new HashSet<>();
			for (String id : Einstellungen.blockEspBloecke()) {
				BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace(id)).ifPresent(b::add);
			}
			bloecke = b;
			if (b.isEmpty()) {
				return;
			}
			int weite = Math.min(mc.options.getEffectiveRenderDistance(), Einstellungen.BLOCK_ESP_WEITE.wert());
			int cx = p.blockPosition().getX() >> 4, cz = p.blockPosition().getZ() >> 4;
			for (int x = cx - weite; x <= cx + weite; x++) {
				for (int z = cz - weite; z <= cz + weite; z++) {
					warteschlange.add(new long[] {x, z});
				}
			}
			warteschlange.sort(java.util.Comparator.comparingLong((long[] k) -> -(Math.abs(k[0] - cx) + Math.abs(k[1] - cz))));
		}
		for (int i = 0; i < 4 && !warteschlange.isEmpty() && neu.size() < MAX; i++) {
			long[] k = warteschlange.remove(warteschlange.size() - 1);
			LevelChunk chunk = level.getChunkSource().getChunk((int) k[0], (int) k[1], ChunkStatus.FULL, false);
			if (chunk != null) {
				pruefen(chunk);
			}
		}
		if (neu.size() >= MAX) {
			warteschlange.clear();
		}
	}

	private static void pruefen(LevelChunk chunk) {
		LevelChunkSection[] abschnitte = chunk.getSections();
		for (int s = 0; s < abschnitte.length; s++) {
			LevelChunkSection sec = abschnitte[s];
			if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(st -> bloecke.contains(st.getBlock()))) {
				continue;
			}
			int y0 = chunk.getSectionYFromSectionIndex(s) << 4;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState st = sec.getBlockState(x, y, z);
						if (bloecke.contains(st.getBlock()) && neu.size() < MAX) {
							neu.add(new BlockPos(chunk.getPos().getMinBlockX() + x, y0 + y, chunk.getPos().getMinBlockZ() + z));
						}
					}
				}
			}
		}
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.blockEsp || mc.player == null) {
			return;
		}
		Vec3 ich = mc.player.position();
		List<BlockPos> alle = new ArrayList<>(gefunden);
		alle.sort(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(ich)));
		Set<Block> beschriftet = new HashSet<>();
		for (int i = 0; i < Math.min(80, alle.size()); i++) {
			BlockPos pos = alle.get(i);
			Block b = mc.level.getBlockState(pos).getBlock();
			if (!bloecke.contains(b)) {
				continue; // inzwischen abgebaut
			}
			int farbe = farbe(b);
			HelferHud.blockRahmen(g, mc, pos, farbe);
			if (beschriftet.add(b) && pos.distToCenterSqr(ich) < 48 * 48) {
				double[] s = HelferHud.projizieren(g, mc, Vec3.atCenterOf(pos).add(0, 0.7, 0));
				if (s != null) {
					HelferHud.kleinText(g, font, b.getName().getString(), s[0], s[1], farbe);
				}
			}
		}
		if (!alle.isEmpty() && Esp.pfeil("block_esp")) {
			// je Blocksorte ein Pfeil zum nächsten, höchstens 4
			Set<Block> mitPfeil = new HashSet<>();
			for (BlockPos n : alle) {
				Block b = mc.level.getBlockState(n).getBlock();
				if (mitPfeil.size() >= 4) {
					break;
				}
				if (bloecke.contains(b) && mitPfeil.add(b)) {
					HelferHud.pfeil(g, mc, font, Vec3.atCenterOf(n), farbe(b), b.getName().getString() + " " + (int) Math.sqrt(n.distToCenterSqr(ich)) + "m",
							mitPfeil.size() - 1);
				}
			}
		}
	}

	static int farbe(Block b) {
		return HelferHud.blockFarbe(b);
	}
}
