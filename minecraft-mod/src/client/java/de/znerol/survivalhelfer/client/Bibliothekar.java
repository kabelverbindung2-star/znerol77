package de.znerol.survivalhelfer.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import de.znerol.survivalhelfer.AutoBibliothekar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.HitResult;

/** Auto-Bibliothekar von der Client-Seite: Chat-Befehl, Menü und KI. */
public final class Bibliothekar {
	private static final int MAX_VERSUCHE = 500;
	private static final Map<String, String> NAMEN = new HashMap<>();

	private Bibliothekar() {
	}

	private static BlockPos blick(Minecraft mc) {
		return mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : null;
	}

	/** Starten (wunsch = Verzauberung) oder stoppen (wunsch = "stop"). Wartet auf das Ergebnis: nicht auf dem Spiel-Thread aufrufen. */
	static String warten(Minecraft mc, String wunsch, int stufe) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null || mc.player == null) {
			return "Geht nur in der eigenen Welt.";
		}
		UUID id = mc.player.getUUID();
		BlockPos blick = mc.submit(() -> blick(mc)).join();
		String text = server.submit(() -> ausfuehren(server, id, blick, wunsch, stufe, Einstellungen.BIB_ECHT.an())).join();
		mc.execute(() -> zeigen(text));
		return text;
	}

	/** An genau diesem Lesepult suchen (für die Auftragsliste). */
	static void startenBei(Minecraft mc, BlockPos pult, String wunsch) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null || mc.player == null) {
			zeigen("Geht nur in deiner eigenen Welt.");
			return;
		}
		UUID id = mc.player.getUUID();
		server.submit(() -> ausfuehren(server, id, pult, wunsch, 0, Einstellungen.BIB_ECHT.an())).thenAccept(text -> mc.execute(() -> zeigen(text)));
	}

	/** Ohne zu warten; das Ergebnis kommt im Chat. Auf dem Spiel-Thread aufrufen. */
	static void starten(Minecraft mc, String wunsch, int stufe) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null || mc.player == null) {
			zeigen("Geht nur in deiner eigenen Welt.");
			return;
		}
		UUID id = mc.player.getUUID();
		BlockPos blick = blick(mc);
		server.submit(() -> ausfuehren(server, id, blick, wunsch, stufe, Einstellungen.BIB_ECHT.an())).thenAccept(text -> mc.execute(() -> zeigen(text)));
	}

	private static String ausfuehren(IntegratedServer server, UUID id, BlockPos blick, String wunsch, int stufe, boolean echt) {
		String w = wunsch.strip().toLowerCase(java.util.Locale.ROOT);
		if (w.equals("stop") || w.equals("stopp") || w.equals("aus")) {
			return AutoBibliothekar.stoppen(server, null);
		}
		return AutoBibliothekar.starten(server, id, blick, wunsch, stufe, MAX_VERSUCHE, echt);
	}

	private static void zeigen(String text) {
		Skripte.nachricht(Component.literal("[Bibliothekar] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(text).withStyle(ChatFormatting.YELLOW)));
	}

	/** Für die Menü-Kachel: an = starten mit der eingestellten Verzauberung, aus = stoppen. */
	static void umschalten(Minecraft mc) {
		starten(mc, AutoBibliothekar.laeuft() ? "stop" : Einstellungen.bibliothekarZiel(), 0);
	}

	/** Deutscher Name der eingestellten Verzauberung (für das Menü). */
	static String zielName() {
		String id = Einstellungen.bibliothekarZiel();
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server == null) {
			return id;
		}
		return NAMEN.computeIfAbsent(id, i -> AutoBibliothekar.nameVon(server, i));
	}

	// ------------------------------------------------------------ echter Modus

	private static boolean abbauen;
	private static int alterSlot = -1;
	private static int pause;
	private static Vec3 start;
	private static boolean geht;
	private static Vec3 zielPunkt;

	/**
	 * Echter Modus, jeden Tick: macht, was der Server-Teil gerade braucht, so wie ein Spieler es täte.
	 * Lesepult mit der Hand oder Axt abbauen, das Item aufsammeln (du stehst daneben) und wieder hinstellen.
	 */
	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		AutoBibliothekar.Auftrag auftrag = AutoBibliothekar.auftrag();
		if (p == null || mc.gameMode == null || mc.level == null || mc.getSingleplayerServer() == null
				|| auftrag == AutoBibliothekar.Auftrag.KEINER || mc.gui.screen() != null) {
			if (abbauen && mc.gameMode != null) {
				mc.gameMode.stopDestroyBlock();
			}
			abbauen = false;
			stehen(mc);
			if (!AutoBibliothekar.laeuft() && alterSlot >= 0 && p != null) {
				p.getInventory().setSelectedSlot(alterSlot);
				alterSlot = -1;
				start = null;
			}
			return;
		}
		BlockPos pos = AutoBibliothekar.pult();
		if (pos == null) {
			return;
		}
		Vec3 auge = p.getEyePosition();
		Vec3 mitte = Vec3.atCenterOf(pos);
		if (auge.distanceTo(mitte) > p.blockInteractionRange()) {
			p.sendOverlayMessage(Component.literal("Bibliothekar: Geh näher ans Lesepult").withStyle(ChatFormatting.GOLD));
			return;
		}
		if (alterSlot < 0) {
			alterSlot = p.getInventory().getSelectedSlot();
			start = p.position();
		}
		if (pause > 0) {
			pause--;
			return;
		}
		Direction seite = Direction.getApproximateNearest(auge.subtract(mitte));
		if (auftrag == AutoBibliothekar.Auftrag.ABBAUEN) {
			if (mc.level.getBlockState(pos).isAir()) {
				abbauen = false;
				return;
			}
			if (zielPunkt == null) {
				zielPunkt = Mensch.punktIn(pos);
			}
			if (!Mensch.schauen(p, zielPunkt, 20F) && !abbauen) {
				return; // erst hinschauen
			}
			if (!abbauen) {
				Hand.nimm(st -> st.is(ItemTags.AXES)); // mit Axt geht es schneller, ohne geht es auch
				mc.gameMode.startDestroyBlock(pos, seite);
				abbauen = true;
			} else {
				mc.gameMode.continueDestroyBlock(pos, seite);
			}
			p.swing(InteractionHand.MAIN_HAND);
		} else {
			abbauen = false;
			if (!mc.level.getBlockState(pos).isAir()) {
				return;
			}
			if (!Hand.nimm(st -> st.is(Items.LECTERN))) {
				// Das Lesepult ist weggerollt: hinlaufen und aufsammeln (der Server bricht nach 10 Sekunden ab)
				ItemEntity item = mc.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(5),
						e -> e.getItem().is(Items.LECTERN)).stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
				if (item != null) {
					laufen(mc, p, item.position());
				} else {
					stehen(mc);
				}
				return;
			}
			// Zurück an den Startplatz, damit du nicht da stehst, wo das Pult hin soll
			if (start != null && p.position().subtract(start).horizontalDistance() > 0.35) {
				laufen(mc, p, start);
				return;
			}
			stehen(mc);
			zielPunkt = null;
			BlockPos unten = pos.below();
			if (!Mensch.schauen(p, Vec3.atCenterOf(unten).add(Mensch.zufall(-0.3, 0.3), 0.5, Mensch.zufall(-0.3, 0.3)), 20F)) {
				return; // erst auf die Stelle schauen
			}
			BlockHitResult treffer = new BlockHitResult(Vec3.atCenterOf(unten).add(0, 0.5, 0), Direction.UP, unten, false);
			if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, treffer).consumesAction()) {
				p.swing(InteractionHand.MAIN_HAND);
			}
			pause = Mensch.ticks(4, 14);
		}
	}

	private static void laufen(Minecraft mc, LocalPlayer p, Vec3 ziel) {
		double dx = ziel.x - p.getX();
		double dz = ziel.z - p.getZ();
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		Mensch.drehen(p, yaw, 40F, 16F);
		mc.options.keyUp.setDown(Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot())) < 50F);
		geht = true;
	}

	private static void stehen(Minecraft mc) {
		if (geht) {
			mc.options.keyUp.setDown(false);
			geht = false;
		}
	}

	/** "!bibliothekar Reparatur", "!bibliothekar Effizienz 5", "!bibliothekar stop". */
	public static boolean chat(String nachricht) {
		String n = nachricht.strip();
		String rest = null;
		for (String befehl : new String[] {"!bibliothekar", "!bib"}) {
			if (n.regionMatches(true, 0, befehl, 0, befehl.length())
					&& (n.length() == befehl.length() || n.charAt(befehl.length()) == ' ')) {
				rest = n.substring(befehl.length()).strip();
				break;
			}
		}
		if (rest == null) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		if (rest.isEmpty()) {
			zeigen("Schau auf das Lesepult und schreib z. B. !bibliothekar Reparatur oder !bibliothekar Effizienz 5. Stoppen: !bibliothekar stop");
			return false;
		}
		starten(mc, rest, 0);
		return false;
	}
}
