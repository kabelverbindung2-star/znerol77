package de.znerol.survivalhelfer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Auto-Bibliothekar: Lesepult weg und wieder hin, bis der Bibliothekar das gewünschte
 * Verzauberungsbuch anbietet. Nur in der eigenen Welt, läuft auf deren Server-Thread.
 * Das Lesepult wird dabei nicht abgebaut, sondern kurz entfernt und genau so wieder hingestellt.
 */
public final class AutoBibliothekar {
	private enum Phase { PRUEFEN, PULT_WEG, PULT_HIN, WARTEN_AUF_BERUF }

	/** Was der Spieler im echten Modus gerade tun soll (liest der Client). */
	public enum Auftrag { KEINER, ABBAUEN, HINSTELLEN }

	private static volatile Auftrag auftrag = Auftrag.KEINER;
	/** Echter Modus: Lesepult wirklich abbauen und wieder hinstellen (macht der Client wie ein Spieler). */
	private static boolean echt;
	private static volatile BlockPos pultFuerClient;

	/** Für die Anzeige im Menü (wird vom Spiel-Thread gelesen). */
	private static volatile boolean laeuft;
	private static UUID spielerId;
	private static UUID dorfbewohnerId;
	private static ResourceKey<net.minecraft.world.level.Level> dimension;
	private static BlockPos pult;
	private static BlockState pultZustand;
	private static Holder<Enchantment> ziel;
	private static int minStufe;
	private static int versuche;
	private static int maxVersuche;
	private static int warten;
	private static Phase phase;

	private AutoBibliothekar() {
	}

	public static boolean laeuft() {
		return laeuft;
	}

	private static volatile boolean gefunden;

	/** Hat der letzte Lauf das Buch gefunden? */
	public static boolean gefunden() {
		return gefunden;
	}

	/** Der Dorfbewohner vom letzten Lauf. */
	public static UUID dorfbewohner() {
		return dorfbewohnerId;
	}

	public static Auftrag auftrag() {
		return laeuft ? auftrag : Auftrag.KEINER;
	}

	public static BlockPos pult() {
		return pultFuerClient;
	}

	/** Startet die Suche. {@code blick} = Block, auf den der Spieler schaut (darf null sein). */
	public static String starten(MinecraftServer server, UUID spieler, BlockPos blick, String wunsch, int stufe, int max, boolean echterModus) {
		if (server.isDedicatedServer()) {
			return "Geht nur in deiner eigenen Welt.";
		}
		ServerPlayer p = server.getPlayerList().getPlayer(spieler);
		if (p == null) {
			return "Spieler nicht gefunden.";
		}
		if (laeuft) {
			stoppen(server, null);
		}
		ServerLevel level = p.level();
		Registry<Enchantment> registry = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);

		// Wunsch auseinandernehmen: "Effizienz 5", "mending", "Schärfe V"
		String w = wunsch.toLowerCase(Locale.ROOT).strip().replace("minecraft:", "");
		int stufeAusText = 0;
		String[] teile = w.split("\\s+");
		if (teile.length > 1) {
			int z = zahl(teile[teile.length - 1]);
			if (z > 0) {
				stufeAusText = z;
				w = w.substring(0, w.lastIndexOf(' ')).strip();
			}
		}
		Holder<Enchantment> gefunden = finden(registry, w);
		if (gefunden == null) {
			return "Diese Verzauberung kenne ich nicht: " + wunsch;
		}
		int hoechste = gefunden.value().getMaxLevel();
		int gewollt = stufe > 0 ? stufe : stufeAusText > 0 ? stufeAusText : hoechste;
		gewollt = Math.max(1, Math.min(hoechste, gewollt));

		// Lesepult: das, auf das du schaust, sonst das nächste in 5 Blöcken
		BlockPos lesepult = null;
		if (blick != null && level.getBlockState(blick).is(Blocks.LECTERN)) {
			lesepult = blick.immutable();
		} else {
			double beste = Double.MAX_VALUE;
			for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-5, -3, -5), p.blockPosition().offset(5, 3, 5))) {
				if (level.getBlockState(pos).is(Blocks.LECTERN) && pos.distSqr(p.blockPosition()) < beste) {
					beste = pos.distSqr(p.blockPosition());
					lesepult = pos.immutable();
				}
			}
		}
		if (lesepult == null) {
			return "Kein Lesepult in der Nähe. Stell dich direkt davor (höchstens 5 Blöcke).";
		}
		BlockState zustand = level.getBlockState(lesepult);
		if (zustand.getValue(LecternBlock.HAS_BOOK)) {
			return "Auf dem Lesepult liegt ein Buch. Nimm es bitte erst runter.";
		}

		// Dorfbewohner: der, dessen Arbeitsplatz dieses Lesepult ist, sonst der nächste ohne Beruf oder Bibliothekar
		GlobalPos platz = GlobalPos.of(level.dimension(), lesepult);
		List<Villager> naehe = new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(lesepult).inflate(8), Villager::isAlive));
		BlockPos lp = lesepult;
		naehe.sort(Comparator.comparingDouble(v -> v.distanceToSqr(lp.getX() + 0.5, lp.getY() + 0.5, lp.getZ() + 0.5)));
		Villager dorfi = null;
		for (Villager v : naehe) {
			Optional<GlobalPos> job = v.getBrain().getMemory(MemoryModuleType.JOB_SITE);
			if (job.isPresent() && job.get().equals(platz)) {
				dorfi = v;
				break;
			}
		}
		if (dorfi == null) {
			for (Villager v : naehe) {
				Holder<VillagerProfession> beruf = v.getVillagerData().profession();
				if (v.getVillagerXp() == 0 && !v.isBaby()
						&& (beruf.is(VillagerProfession.NONE) || beruf.is(VillagerProfession.LIBRARIAN))) {
					dorfi = v;
					break;
				}
			}
		}
		if (dorfi == null) {
			return "Kein passender Dorfbewohner beim Lesepult (er braucht keinen anderen Beruf und darf kein Baby sein).";
		}
		if (dorfi.getVillagerXp() > 0) {
			return "Mit diesem Dorfbewohner wurde schon gehandelt. Seine Angebote ändern sich nicht mehr.";
		}

		spielerId = spieler;
		dorfbewohnerId = dorfi.getUUID();
		dimension = level.dimension();
		pult = lesepult;
		pultZustand = zustand;
		ziel = gefunden;
		minStufe = gewollt;
		versuche = 0;
		maxVersuche = Math.max(1, Math.min(2000, max));
		warten = 0;
		phase = Phase.PRUEFEN;
		echt = echterModus;
		auftrag = Auftrag.KEINER;
		pultFuerClient = lesepult;
		AutoBibliothekar.gefunden = false;
		laeuft = true;
		return "Auto-Bibliothekar sucht " + name(gefunden, gewollt) + (gewollt < hoechste ? " oder besser" : "")
				+ (echt ? ". Echter Modus: Ich baue das Lesepult wirklich ab und stelle es wieder hin. Bleib direkt davor stehen"
						+ " (Axt im Inventar geht schneller)." : ". Bleib in der Nähe.") + " Stoppen: !bibliothekar stop";
	}

	/** Beendet die Suche und stellt das Lesepult sicher wieder hin. */
	public static String stoppen(MinecraftServer server, String grund) {
		if (!laeuft) {
			return "Der Auto-Bibliothekar läuft gerade nicht.";
		}
		laeuft = false;
		auftrag = Auftrag.KEINER;
		ServerLevel level = server.getLevel(dimension);
		// Im echten Modus hast du das Lesepult im Inventar, dann nicht noch eins herzaubern
		if (!echt && level != null && pult != null && level.getBlockState(pult).isAir()) {
			level.setBlockAndUpdate(pult, pultZustand);
		}
		String text = grund != null ? grund : "Auto-Bibliothekar gestoppt nach " + versuche + " Versuchen.";
		ServerPlayer p = server.getPlayerList().getPlayer(spielerId);
		if (p != null && grund != null) {
			p.sendSystemMessage(Component.literal("[Bibliothekar] ").withStyle(ChatFormatting.GOLD)
					.append(Component.literal(text).withStyle(ChatFormatting.YELLOW)));
		}
		return text;
	}

	/** Jeden Server-Tick. */
	public static void tick(MinecraftServer server) {
		if (!laeuft) {
			return;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(spielerId);
		ServerLevel level = server.getLevel(dimension);
		if (p == null || level == null || p.level() != level || p.blockPosition().distSqr(pult) > 16 * 16) {
			stoppen(server, "Gestoppt: Du bist zu weit weg.");
			return;
		}
		if (!(level.getEntity(dorfbewohnerId) instanceof Villager dorfi) || !dorfi.isAlive()) {
			stoppen(server, "Gestoppt: Der Dorfbewohner ist weg.");
			return;
		}
		if (dorfi.getVillagerXp() > 0) {
			stoppen(server, "Gestoppt: Mit dem Dorfbewohner wurde gehandelt, seine Angebote bleiben jetzt so.");
			return;
		}
		if (dorfi.isTrading()) {
			return;
		}
		Holder<VillagerProfession> beruf = dorfi.getVillagerData().profession();
		switch (phase) {
			case PRUEFEN -> {
				if (!beruf.is(VillagerProfession.LIBRARIAN)) {
					phase = Phase.WARTEN_AUF_BERUF;
					warten = 0;
					return;
				}
				List<String> buecher = new ArrayList<>();
				for (MerchantOffer angebot : dorfi.getOffers()) {
					ItemStack ware = angebot.getResult();
					ItemEnchantments ench = ware.get(DataComponents.STORED_ENCHANTMENTS);
					if (ench == null) {
						continue;
					}
					for (Object2IntMap.Entry<Holder<Enchantment>> e : ench.entrySet()) {
						buecher.add(name(e.getKey(), e.getIntValue()));
						if (e.getKey().equals(ziel) || e.getKey().unwrapKey().equals(ziel.unwrapKey())) {
							if (e.getIntValue() >= minStufe) {
								erfolg(server, p, level, name(e.getKey(), e.getIntValue()));
								return;
							}
						}
					}
				}
				if (versuche >= maxVersuche) {
					stoppen(server, "Nach " + versuche + " Versuchen nichts gefunden. Vielleicht gibt es "
							+ name(ziel, minStufe) + " bei diesem Dorfbewohner (Biom) nicht.");
					return;
				}
				p.sendOverlayMessage(Component.literal("Bibliothekar: Versuch " + (versuche + 1) + " – "
						+ (buecher.isEmpty() ? "kein Buch" : String.join(", ", buecher))).withStyle(ChatFormatting.GOLD));
				if (!level.getBlockState(pult).is(Blocks.LECTERN)) {
					stoppen(server, "Gestoppt: Das Lesepult ist weg.");
					return;
				}
				if (echt) {
					auftrag = Auftrag.ABBAUEN;
				} else {
					level.removeBlock(pult, false);
				}
				phase = Phase.PULT_WEG;
				warten = 0;
			}
			case PULT_WEG -> {
				warten++;
				if (echt) {
					if (!level.getBlockState(pult).isAir()) {
						if (warten > 15 * 20) {
							stoppen(server, "Gestoppt: Das Lesepult ließ sich nicht abbauen (stehst du nah genug davor?).");
						}
						return;
					}
					auftrag = Auftrag.KEINER;
					// Abgebaut: warten, bis der Dorfbewohner den Beruf verliert, dann wieder hinstellen lassen
					if (beruf.is(VillagerProfession.NONE) || warten > 15 * 20 + 60) {
						auftrag = Auftrag.HINSTELLEN;
						phase = Phase.PULT_HIN;
						warten = 0;
					}
					return;
				}
				// Warten, bis der Dorfbewohner seinen Beruf verliert (höchstens 3 Sekunden)
				if (beruf.is(VillagerProfession.NONE) || warten > 60) {
					if (level.getBlockState(pult).isAir()) {
						level.setBlockAndUpdate(pult, pultZustand);
					}
					versuche++;
					phase = Phase.WARTEN_AUF_BERUF;
					warten = 0;
				}
			}
			case PULT_HIN -> {
				warten++;
				if (level.getBlockState(pult).is(Blocks.LECTERN)) {
					auftrag = Auftrag.KEINER;
					versuche++;
					phase = Phase.WARTEN_AUF_BERUF;
					warten = 0;
				} else if (!level.getBlockState(pult).isAir()) {
					stoppen(server, "Gestoppt: Wo das Lesepult war, steht jetzt ein anderer Block.");
				} else if (warten % 200 == 199 && warten < 90 * 20) {
					p.sendOverlayMessage(Component.literal("Bibliothekar: wartet, bis der Platz für das Lesepult frei ist").withStyle(ChatFormatting.GOLD));
				} else if (warten > 90 * 20) { // oft steht der Dorfbewohner selbst im Weg
					stoppen(server, "Gestoppt: Ich konnte das Lesepult nicht wieder hinstellen. Hast du eins im Inventar?");
				}
			}
			case WARTEN_AUF_BERUF -> {
				warten++;
				if (beruf.is(VillagerProfession.LIBRARIAN)) {
					phase = Phase.PRUEFEN;
				} else if (!beruf.is(VillagerProfession.NONE)) {
					stoppen(server, "Gestoppt: Der Dorfbewohner hat einen anderen Beruf genommen.");
				} else if (warten > 30 * 20) {
					stoppen(server, "Gestoppt: Der Dorfbewohner nimmt das Lesepult nicht (kommt er hin? Ist es Tag?).");
				}
			}
		}
	}

	private static void erfolg(MinecraftServer server, ServerPlayer p, ServerLevel level, String buch) {
		gefunden = true;
		laeuft = false;
		auftrag = Auftrag.KEINER;
		level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1F, 1F);
		p.sendSystemMessage(Component.literal("[Bibliothekar] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal("Gefunden nach " + (versuche + 1) + " Versuchen: " + buch + "! Jetzt handeln, dann bleibt das Angebot.")
						.withStyle(ChatFormatting.GREEN)));
		p.sendOverlayMessage(Component.literal("Gefunden: " + buch).withStyle(ChatFormatting.GREEN));
	}

	private static Holder<Enchantment> finden(Registry<Enchantment> registry, String w) {
		String unterstrich = w.replace(' ', '_');
		Holder<Enchantment> enthalten = null;
		for (Holder.Reference<Enchantment> h : registry.listElements().toList()) {
			String id = h.key().identifier().getPath();
			String name = h.value().description().getString().toLowerCase(Locale.ROOT);
			if (id.equals(unterstrich) || name.equals(w)) {
				return h;
			}
			if (enthalten == null && w.length() >= 3 && (id.contains(unterstrich) || name.contains(w))) {
				enthalten = h;
			}
		}
		return enthalten;
	}

	/** Zahl aus "5" oder "V". 0 = keine Zahl. */
	static int zahl(String t) {
		if (t.matches("\\d{1,2}")) {
			return Integer.parseInt(t);
		}
		return switch (t.toUpperCase(Locale.ROOT)) {
			case "I" -> 1;
			case "II" -> 2;
			case "III" -> 3;
			case "IV" -> 4;
			case "V" -> 5;
			default -> 0;
		};
	}

	public static String name(Holder<Enchantment> h, int stufe) {
		return Enchantment.getFullname(h, stufe).getString();
	}

	/** Name einer Verzauberung (nur der Name, ohne Stufe), z. B. für das Menü. */
	public static String nameVon(MinecraftServer server, String id) {
		Registry<Enchantment> registry = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> h = finden(registry, id);
		return h == null ? id : h.value().description().getString();
	}
}
