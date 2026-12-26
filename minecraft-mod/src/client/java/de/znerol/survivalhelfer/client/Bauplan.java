package de.znerol.survivalhelfer.client;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/** Ein fertig gezeichneter Bauplan (eigener Entwurf): welcher Block wohin gehört, Mitte des Bodens = 0/0/0. */
final class Bauplan {
	private static final Map<String, Bauplan> GELADEN = new HashMap<>();
	private static final List<Property<?>> WICHTIG = List.of(BlockStateProperties.FACING, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.HALF, BlockStateProperties.SLAB_TYPE,
			BlockStateProperties.AXIS, BlockStateProperties.OPEN, BlockStateProperties.CHEST_TYPE, BlockStateProperties.ATTACH_FACE);

	/** Ein Tier oder ein Rüstungsständer. */
	record Extra(String was, BlockPos ort, float yaw) {
	}

	final Map<BlockPos, BlockState> bloecke = new HashMap<>();
	final List<Extra> extras = new ArrayList<>();
	int vonX, bisX, vonH, bisH, vonZ, bisZ;

	static Bauplan laden(ClientLevel level, String name) {
		return GELADEN.computeIfAbsent(name, n -> lesen(level, n));
	}

	private static Bauplan lesen(ClientLevel level, String name) {
		Bauplan p = new Bauplan();
		try (var in = Bauplan.class.getResourceAsStream("/assets/survivalhelfer/bau/" + name + ".txt");
				var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			String[] k = r.readLine().split(" ");
			p.vonX = Integer.parseInt(k[0]);
			p.bisX = Integer.parseInt(k[1]);
			p.vonH = Integer.parseInt(k[2]);
			p.bisH = Integer.parseInt(k[3]);
			p.vonZ = Integer.parseInt(k[4]);
			p.bisZ = Integer.parseInt(k[5]);
			var suche = level.registryAccess().lookupOrThrow(Registries.BLOCK);
			Map<Character, BlockState> palette = new HashMap<>();
			for (int i = Integer.parseInt(k[6]); i > 0; i--) {
				String z = r.readLine();
				palette.put(z.charAt(0), BlockStateParser.parseForBlock(suche, z.substring(2), false).blockState());
			}
			for (int h = p.vonH; h <= p.bisH; h++) {
				for (int z = p.vonZ; z <= p.bisZ; z++) {
					String zeile = r.readLine();
					for (int i = 0; i < zeile.length(); i++) {
						if (zeile.charAt(i) != ' ') {
							p.bloecke.put(new BlockPos(p.vonX + i, h, z), palette.get(zeile.charAt(i)));
						}
					}
				}
			}
			for (String z; (z = r.readLine()) != null;) {
				String[] t = z.split(" ");
				if (t.length == 5) {
					p.extras.add(new Extra(t[0], new BlockPos(Integer.parseInt(t[1]), Integer.parseInt(t[2]), Integer.parseInt(t[3])), Float.parseFloat(t[4])));
				}
			}
		} catch (Exception e) {
			throw new IllegalStateException("Bauplan " + name + ": " + e, e);
		}
		return p;
	}

	/** Steht da schon das Richtige, richtig herum? */
	static boolean passt(BlockState da, BlockState soll) {
		if (soll.isAir()) {
			return da.isAir();
		}
		if (soll.getBlock() instanceof LiquidBlock) {
			return da.getFluidState().isSource();
		}
		if (da.getBlock() != soll.getBlock()) {
			return false;
		}
		if (soll.is(net.minecraft.world.level.block.Blocks.END_ROD)) { // an einem anderen Stab dreht sich ein Endstab um, das sieht gleich aus
			return da.getValue(BlockStateProperties.FACING).getAxis() == soll.getValue(BlockStateProperties.FACING).getAxis();
		}
		for (Property<?> e : WICHTIG) {
			if (soll.hasProperty(e) && !soll.getValue(e).equals(da.getValue(e))) {
				return false;
			}
		}
		return true;
	}

	/** Voller Block (Wand, Boden, Säule), auf dem anderes halten kann. */
	static boolean voll(BlockState s) {
		return !s.isAir() && !(s.getBlock() instanceof LiquidBlock) && !(s.getBlock() instanceof SlabBlock) && !(s.getBlock() instanceof ChestBlock)
				&& s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
	}
}
