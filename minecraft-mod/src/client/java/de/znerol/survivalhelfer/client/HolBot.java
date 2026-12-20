package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.Predicate;

import de.znerol.survivalhelfer.AutoCraften;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Hol-Bot: "!hol pickaxe", "!hol holz 10", "!hol dirt 64". Läuft selbst hin, baut ab, sammelt auf und
 * craftet. Bei Monstern läuft er weg, bei wenig Leben isst er. Er greift nie an. Nur in der eigenen Welt.
 */
final class HolBot {
	private HolBot() {
	}

	private enum Phase { SUCHEN, LAUFEN, ABBAUEN, AUFSAMMELN, FLIEHEN, ESSEN }

	private static final int SUCH_RADIUS = 24;
	private static final int MAX_KNOTEN = 6000;

	private static boolean aktiv;
	private static String zielName = "";
	/** Pickaxe: 0 = keine, 1 = Holz, 2 = Stein. Sonst wird gesammelt. */
	private static int pickaxeStufe;
	private static int pickaxeGewollt;
	private static Predicate<BlockState> sammelBlock;
	private static String sammelName = "";
	private static int sammelZiel;
	private static int abgebaut;

	private static Phase phase = Phase.SUCHEN;
	private static List<BlockPos> weg = List.of();
	private static int wegIndex;
	private static BlockPos block;
	private static int ticks;
	private static int stecken;
	private static Vec3 letztePos = Vec3.ZERO;
	private static final List<BlockPos> UNERREICHBAR = new ArrayList<>();
	private static Phase vorFlucht = Phase.SUCHEN;
	private static int hungerVorher;
	/** Nach dem Craften kurz warten, bis das Inventar beim Client angekommen ist. */
	private static int craftPause;
	// Menschlich aussehen: Pausen, nicht genau die Mitte, leicht krumme Wege
	private static int pause;
	private static Vec3 zielPunkt;
	private static Vec3 versatz = Vec3.ZERO;
	private static int versatzFuer = -1;
	private static float gehBlick = 15F;
	private static boolean angefangen;
	// Monster: welche schon gemeldet wurden, und ob der Bot gerade für dich anhält
	private static final java.util.Set<Integer> GEMELDET = new java.util.HashSet<>();
	private static boolean wartetAufDich;
	static final String[] MONSTER_MODI = {"Weglaufen", "Anhalten, du kämpfst", "Weitermachen", "Verteidigen"};
	private static int kampfTicks;

	static void anmelden() {
		net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((d, k) -> d.register(
				net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("holbot").then(
						net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument("was",
								com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
							melden(starten(Minecraft.getInstance(),
									com.mojang.brigadier.arguments.StringArgumentType.getString(c, "was")), false);
							return 1;
						}))));
	}

	static boolean aktiv() {
		return aktiv;
	}

	// ------------------------------------------------------------------ Start / Stopp

	/** "!hol …". Gibt false zurück, wenn die Nachricht übernommen wurde. */
	static boolean chat(String nachricht) {
		String n = nachricht.strip();
		if (!n.regionMatches(true, 0, "!hol", 0, 4) || (n.length() > 4 && n.charAt(4) != ' ')) {
			return true;
		}
		String rest = n.substring(4).strip();
		if (rest.isEmpty()) {
			melden("Was soll ich holen? z. B. !hol pickaxe, !hol holz 10, !hol dirt 64. Stoppen: !hol stop", false);
			return false;
		}
		melden(starten(Minecraft.getInstance(), rest), false);
		return false;
	}

	/** Startet den Bot. {@code wunsch} z. B. "pickaxe", "steinpickaxe", "holz 10", "dirt 64". */
	static String starten(Minecraft mc, String wunsch) {
		if (mc.getSingleplayerServer() == null || mc.player == null) {
			return "Geht nur in deiner eigenen Welt.";
		}
		String w = wunsch.toLowerCase(Locale.ROOT).strip();
		// Was bei Monstern passieren soll (startet den Bot nicht)
		if (w.matches(".*(angreif|greif|attack|kämpf|kaempf|töte|toete|verteidig|wehr).*") || w.matches("(hau drauf|kill)")) {
			Einstellungen.BOT_MONSTER.setzen(3);
			return "Ich verteidige mich jetzt gegen Monster (nie gegen Spieler). Vor Creepern und bei wenig Leben laufe ich weg.";
		}
		if (w.matches("(weglaufen|weg|flüchten|fluechten|fliehen|renn weg|lauf weg)")) {
			Einstellungen.BOT_MONSTER.setzen(0);
			return "Bei Monstern laufe ich weg.";
		}
		if (w.matches("(anhalten|warten|halt|stehen bleiben)")) {
			Einstellungen.BOT_MONSTER.setzen(1);
			return "Bei Monstern halte ich an, du kämpfst. Danach mache ich weiter.";
		}
		if (w.matches("(weiter|weitermachen|ignorieren|egal)")) {
			Einstellungen.BOT_MONSTER.setzen(2);
			return "Ich mache bei Monstern weiter und laufe nur weg, wenn eins ganz nah ist.";
		}
		if (w.equals("stop") || w.equals("stopp") || w.equals("aus")) {
			if (!aktiv) {
				return "Der Hol-Bot läuft gerade nicht.";
			}
			stoppen(mc, null);
			return "Hol-Bot gestoppt.";
		}
		if (mc.player.isCreative() || mc.player.isSpectator()) {
			return "Der Hol-Bot geht nur im Überleben-Modus.";
		}
		int anzahl = 0;
		String[] teile = w.split("\\s+");
		for (String t : teile) {
			if (t.matches("\\d{1,4}")) {
				anzahl = Integer.parseInt(t);
			} else if (t.equals("stack")) {
				anzahl = 64;
			}
		}
		w = w.replaceAll("\\b(\\d{1,4}|stack|einen|eine|ein|mir|bitte|von|x)\\b", " ").replaceAll("\\s+", " ").strip();
		if (w.isEmpty()) {
			return "Was soll ich holen?";
		}
		pickaxeStufe = 0;
		sammelBlock = null;
		if (w.matches(".*(pickaxe|spitzhacke|picke|pickel|spitzhaue).*")) {
			pickaxeStufe = w.contains("stein") || w.contains("stone") ? 2 : 1;
			if (pickaxeStufe == 1 && besteSpitzhacke(mc.player) >= 1) {
				pickaxeStufe = 2; // Holz hast du schon: dann eine aus Stein
			}
			pickaxeGewollt = pickaxeStufe;
			zielName = pickaxeStufe == 2 ? "Steinspitzhacke" : "Holzspitzhacke";
		} else {
			sammelName = w;
			Predicate<BlockState> p = blockFinden(w);
			if (p == null) {
				return "Diesen Block kenne ich nicht: " + wunsch + " (Minecraft-Name wie dirt, sand, oak_log oder holz, stein)";
			}
			sammelBlock = p;
			sammelZiel = Math.max(1, Math.min(256, anzahl > 0 ? anzahl : 16));
			zielName = sammelZiel + "x " + sammelName;
		}
		abgebaut = 0;
		UNERREICHBAR.clear();
		GEMELDET.clear();
		wartetAufDich = false;
		kampfTicks = 0;
		neuSuchen();
		aktiv = true;
		return "Hol-Bot holt " + zielName + ". Ich laufe, baue ab und sammle auf. Bei Monstern: "
				+ MONSTER_MODI[Einstellungen.BOT_MONSTER.wert()] + " (ändern: Rechtsklick auf die Kachel oder !hol weglaufen / "
				+ "anhalten / weiter / verteidigen). Stoppen: !hol stop";
	}

	static void stoppen(Minecraft mc, String grund) {
		aktiv = false;
		tastenLos(mc);
		if (mc.gameMode != null && phase == Phase.ABBAUEN) {
			mc.gameMode.stopDestroyBlock();
		}
		phase = Phase.SUCHEN;
		if (grund != null) {
			melden(grund, true);
		}
	}

	private static void melden(String text, boolean wichtig) {
		Skripte.nachricht(Component.literal("[Hol-Bot] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(text).withStyle(wichtig ? ChatFormatting.YELLOW : ChatFormatting.WHITE)));
	}

	// ------------------------------------------------------------------ Jeden Tick

	static void tick(Minecraft mc) {
		if (!aktiv) {
			return;
		}
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (p == null || level == null || mc.gameMode == null || mc.getSingleplayerServer() == null) {
			aktiv = false;
			tastenLos(mc);
			return;
		}
		if (!p.isAlive()) {
			stoppen(mc, "Gestoppt: Du bist gestorben.");
			return;
		}
		if (mc.gui.screen() != null) {
			tastenLos(mc); // Pause, solange ein Fenster offen ist
			return;
		}
		ticks++;

		// 1. Sicherheit: Monster melden, dann je nach Einstellung weglaufen, anhalten oder weitermachen
		int modus = Einstellungen.BOT_MONSTER.wert();
		Entity monster = naechstesMonster(p, phase == Phase.FLIEHEN ? 14 : 10);
		if (monster != null && GEMELDET.add(monster.getId())) {
			monsterMelden(p, monster);
		}
		double nah = monster == null ? 99 : monster.distanceTo(p);
		if (monster != null && modus == 1) {
			// Du kämpfst: der Bot fasst nichts an, bis das Monster weg ist
			if (!wartetAufDich) {
				wartetAufDich = true;
				tastenLos(mc);
				if (phase == Phase.ABBAUEN) {
					mc.gameMode.stopDestroyBlock();
				}
			}
			p.sendOverlayMessage(Component.literal("Hol-Bot wartet: " + monster.getName().getString() + " in "
					+ (int) nah + " m").withStyle(ChatFormatting.GOLD));
			return;
		}
		if (wartetAufDich) {
			wartetAufDich = false;
			melden("Monster weg, ich mache weiter.", false);
			neuSuchen();
		}
		// Verteidigen: nur Monster, nie Spieler; Creeper und wenig Leben = weglaufen
		if (monster != null && modus == 3 && nah < 6 && !(monster instanceof Creeper) && p.getHealth() > 8
				&& kampfTicks < 20 * 30) {
			if (phase == Phase.ABBAUEN) {
				mc.gameMode.stopDestroyBlock();
				angefangen = false;
			}
			kampfTicks++;
			kaempfen(mc, p, monster);
			return;
		}
		if (monster == null) {
			kampfTicks = 0;
		}
		boolean fliehen = monster != null && (modus == 0 || (modus == 3 && nah < 8) ? nah < 8 || phase == Phase.FLIEHEN : nah < 3.5);
		if (fliehen) {
			if (phase != Phase.FLIEHEN) {
				vorFlucht = phase == Phase.ESSEN ? Phase.SUCHEN : phase;
				if (phase == Phase.ABBAUEN) {
					mc.gameMode.stopDestroyBlock();
				}
				phase = Phase.FLIEHEN;
				ticks = 0;
				p.sendOverlayMessage(Component.literal("Hol-Bot: " + monster.getName().getString() + "! Ich laufe weg.")
						.withStyle(ChatFormatting.RED));
			}
			fliehen(mc, p, monster);
			return;
		}
		if (phase == Phase.FLIEHEN) {
			tastenLos(mc);
			neuSuchen();
		}
		if (phase != Phase.ESSEN && p.getHealth() <= 10 && p.getFoodData().getFoodLevel() < 20 && Hand.nimm(HolBot::istEssen)) {
			tastenLos(mc);
			phase = Phase.ESSEN;
			ticks = 0;
			hungerVorher = p.getFoodData().getFoodLevel();
		}
		if (phase == Phase.ESSEN) {
			if (p.getFoodData().getFoodLevel() > hungerVorher || ticks > 60 || !istEssen(p.getMainHandItem())) {
				mc.options.keyUse.setDown(false);
				neuSuchen();
			} else {
				mc.options.keyUse.setDown(true);
			}
			return;
		}

		if (pause > 0) {
			pause--;
			tastenLos(mc);
			return;
		}

		// 2. Fertig? Sonst craften, was geht
		if (craftPause > 0) {
			craftPause--;
			return;
		}
		if (pickaxeStufe > 0) {
			if (besteSpitzhacke(p) >= pickaxeStufe && pickaxeStufe < pickaxeGewollt) {
				pickaxeStufe = pickaxeGewollt; // Holz ist fertig, jetzt Stein
				zielName = "Steinspitzhacke";
				sammelBlock = null;
			} else if (besteSpitzhacke(p) >= pickaxeStufe) {
				stoppen(mc, null);
				melden("Fertig: " + zielName + " ist im Inventar.", true);
				return;
			}
			if (phase == Phase.SUCHEN && pickaxeCraften(mc, p)) {
				return;
			}
		} else if (abgebaut >= sammelZiel) {
			stoppen(mc, null);
			melden("Fertig: " + abgebaut + "x " + sammelName + " abgebaut und eingesammelt.", true);
			return;
		}

		switch (phase) {
			case SUCHEN -> suchen(mc, p, level);
			case LAUFEN -> laufen(mc, p);
			case ABBAUEN -> abbauen(mc, p, level);
			case AUFSAMMELN -> aufsammeln(mc, p, level);
			default -> neuSuchen();
		}
	}

	private static void neuSuchen() {
		phase = Phase.SUCHEN;
		zielPunkt = null;
		angefangen = false;
		versatzFuer = -1;
		weg = List.of();
		block = null;
		ticks = 0;
		stecken = 0;
	}

	// ------------------------------------------------------------------ Pickaxe

	/** Craftet, was für die Spitzhacke schon geht. true = in diesem Tick etwas gemacht (oder Bot fertig/gestoppt). */
	private static boolean pickaxeCraften(Minecraft mc, LocalPlayer p) {
		int bretter = zaehlen(p, s -> s.is(ItemTags.PLANKS));
		int staemme = zaehlen(p, s -> s.is(ItemTags.LOGS));
		int stoecke = zaehlen(p, s -> s.is(Items.STICK));
		boolean stein = pickaxeStufe == 2;
		if (stein && besteSpitzhacke(p) < 1) {
			// Für Stein brauchst du erst eine Holzspitzhacke
			pickaxeStufe = 1;
			zielName = "Holzspitzhacke (danach Stein)";
			return false;
		}
		int brauchtBretter = (stein ? 0 : 3) + (stoecke < 2 ? 2 : 0);
		if (bretter < brauchtBretter && staemme > 0) {
			return craften(mc, p, brettVon(p), (int) Math.ceil((brauchtBretter - bretter) / 4.0) * 4);
		}
		if (bretter < brauchtBretter) {
			sammelBlock = s -> s.is(BlockTags.LOGS);
			sammelName = "Holz";
			return false; // weiter Holz suchen
		}
		if (stoecke < 2) {
			return craften(mc, p, "stick", 4);
		}
		if (!stein) {
			return craften(mc, p, "wooden_pickaxe", 1);
		}
		int steine = zaehlen(p, s -> s.is(ItemTags.STONE_TOOL_MATERIALS));
		if (steine >= 3) {
			return craften(mc, p, "stone_pickaxe", 1);
		}
		sammelBlock = s -> s.is(Blocks.STONE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.DEEPSLATE)
				|| s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.BLACKSTONE);
		sammelName = "Stein";
		return false;
	}

	private static String brettVon(LocalPlayer p) {
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(ItemTags.LOGS)) {
				String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()
						.replace("stripped_", "").replace("_log", "").replace("_wood", "").replace("_stem", "").replace("_hyphae", "");
				return id + "_planks";
			}
		}
		return "oak_planks";
	}

	private static boolean craften(Minecraft mc, LocalPlayer p, String item, int anzahl) {
		IntegratedServer server = mc.getSingleplayerServer();
		UUID id = p.getUUID();
		AutoCraften.Ergebnis e = server.submit(() -> AutoCraften.craften(server, id, item, anzahl)).join();
		if (e.anzahl() <= 0) {
			stoppen(mc, "Gestoppt: Craften ging nicht (" + e.text() + ")");
		} else {
			melden(e.text(), false);
			craftPause = 10;
		}
		return true;
	}

	/** 0 = keine, 1 = Holz/Gold, 2 = Stein oder besser. */
	private static int besteSpitzhacke(LocalPlayer p) {
		int beste = 0;
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(ItemTags.PICKAXES)) {
				beste = Math.max(beste, s.is(Items.WOODEN_PICKAXE) || s.is(Items.GOLDEN_PICKAXE) ? 1 : 2);
			}
		}
		return beste;
	}

	// ------------------------------------------------------------------ Suchen und Laufen

	private static void suchen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		if (sammelBlock == null) {
			return; // die Spitzhacke plant gerade um
		}
		BlockPos mitte = p.blockPosition();
		List<BlockPos> kandidaten = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(mitte.offset(-SUCH_RADIUS, -8, -SUCH_RADIUS), mitte.offset(SUCH_RADIUS, 8, SUCH_RADIUS))) {
			if (sammelBlock.test(level.getBlockState(pos)) && !UNERREICHBAR.contains(pos) && freiLiegend(level, pos)) {
				kandidaten.add(pos.immutable());
			}
		}
		if (kandidaten.isEmpty()) {
			stoppen(mc, "Gestoppt: Kein " + sammelName + " in der Nähe gefunden, an das ich drankomme.");
			return;
		}
		kandidaten.sort(Comparator.comparingDouble(b -> b.distSqr(mitte)));
		for (BlockPos ziel : kandidaten.subList(0, Math.min(6, kandidaten.size()))) {
			pause = Mensch.ticks(4, 16); // kurz "überlegen"
			gehBlick = (float) Mensch.zufall(5, 25);
			if (inReichweite(p, ziel)) {
				block = ziel;
				phase = Phase.ABBAUEN;
				ticks = 0;
				return;
			}
			List<BlockPos> w = wegFinden(level, stehPlatz(level, p), ziel);
			if (w != null) {
				block = ziel;
				weg = w;
				wegIndex = 0;
				phase = Phase.LAUFEN;
				ticks = 0;
				stecken = 0;
				letztePos = p.position();
				return;
			}
			UNERREICHBAR.add(ziel);
		}
		// Nichts davon erreichbar: nächstes Mal die nächsten probieren
		if (UNERREICHBAR.size() > 60) {
			stoppen(mc, "Gestoppt: Ich finde keinen Weg zu " + sammelName + ".");
		}
	}

	private static void laufen(Minecraft mc, LocalPlayer p) {
		if (block != null && inReichweite(p, block)) {
			tastenLos(mc);
			phase = Phase.ABBAUEN;
			ticks = 0;
			return;
		}
		if (wegIndex >= weg.size()) {
			neuSuchen();
			return;
		}
		BlockPos naechster = weg.get(wegIndex);
		if (versatzFuer != wegIndex) {
			versatz = Mensch.versatz(0.22);
			versatzFuer = wegIndex;
		}
		Vec3 ziel = Vec3.atBottomCenterOf(naechster).add(versatz);
		if (ziel.subtract(p.position()).horizontalDistance() < 0.45 && Math.abs(p.getY() - naechster.getY()) < 1.2) {
			wegIndex++;
			return;
		}
		gehe(mc, p, ziel, naechster.getY() > p.getY() + 0.5 || p.horizontalCollision, geradeAus());
		// Steckt er fest? Dann neuen Weg suchen
		if (ticks % 30 == 0) {
			if (p.position().distanceTo(letztePos) < 0.3 && ++stecken >= 3) {
				UNERREICHBAR.add(block);
				neuSuchen();
				return;
			}
			letztePos = p.position();
		}
		if (ticks > 20 * 40) {
			UNERREICHBAR.add(block);
			neuSuchen();
		}
	}

	private static void gehe(Minecraft mc, LocalPlayer p, Vec3 ziel, boolean springen) {
		gehe(mc, p, ziel, springen, false);
	}

	/** {@code huepfen}: auf geraden Stücken beim Sprinten springen, das ist schneller. */
	private static void gehe(Minecraft mc, LocalPlayer p, Vec3 ziel, boolean springen, boolean huepfen) {
		double dx = ziel.x - p.getX();
		double dz = ziel.z - p.getZ();
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		Mensch.drehen(p, yaw, gehBlick, phase == Phase.FLIEHEN ? 30F : 16F);
		// Erst ungefähr hindrehen, dann loslaufen (wie ein Mensch, nicht seitwärts)
		float abweichung = Math.abs(Mth.wrapDegrees(yaw - p.getYRot()));
		mc.options.keyUp.setDown(abweichung < 60F);
		// Sprinten, wenn er ungefähr geradeaus läuft und nicht zu hungrig ist
		boolean sprint = abweichung < 20F && p.getFoodData().getFoodLevel() > 6
				&& (phase == Phase.LAUFEN || phase == Phase.FLIEHEN) && ziel.subtract(p.position()).horizontalDistance() > 1.2;
		mc.options.keySprint.setDown(sprint);
		mc.options.keyJump.setDown(p.onGround() && (springen || (sprint && huepfen && Mensch.zufall(0, 1) < 0.8)));
	}

	/** Die nächsten Wegstücke sind flach und gerade: dann lohnt sich Sprint-Springen. */
	private static boolean geradeAus() {
		return geradeAus(wegIndex);
	}

	private static boolean geradeAus(int ab) {
		if (ab + 4 >= weg.size()) {
			return false;
		}
		BlockPos a = weg.get(ab);
		BlockPos b = weg.get(ab + 4);
		int dx = Integer.signum(b.getX() - a.getX());
		int dz = Integer.signum(b.getZ() - a.getZ());
		for (int i = ab; i < ab + 4; i++) {
			BlockPos x = weg.get(i);
			BlockPos y = weg.get(i + 1);
			if (x.getY() != y.getY() || (dx != 0 && dz != 0) || Integer.signum(y.getX() - x.getX()) != dx
					|| Integer.signum(y.getZ() - x.getZ()) != dz) {
				return false;
			}
		}
		return true;
	}

	/** Wehrt sich wie ein Mensch: hinschauen, Waffe nehmen, nur mit voll aufgeladenem Schlag zuschlagen. */
	private static void kaempfen(Minecraft mc, LocalPlayer p, Entity monster) {
		if (!Hand.nimm(st -> st.is(ItemTags.SWORDS))) {
			Hand.nimm(st -> st.is(ItemTags.AXES));
		}
		Vec3 ziel = monster.position().add(0, monster.getBbHeight() * Mensch.zufall(0.45, 0.8), 0);
		boolean drauf = Mensch.schauen(p, ziel, 24F);
		double d = p.distanceTo(monster);
		if (d > 2.6) {
			gehe(mc, p, monster.position(), p.horizontalCollision);
		} else {
			tastenLos(mc);
		}
		if (drauf && d <= p.entityInteractionRange() && p.hasLineOfSight(monster)
				&& p.getAttackStrengthScale(0.5F) >= Mensch.zufall(0.92, 1.0)) {
			mc.gameMode.attack(p, monster);
			p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
		}
	}

	// ------------------------------------------------------------------ Anzeige: was er gleich macht

	/** Zeigt den Plan: Weg (orange = sprinten), Ziel, Monster und oben einen Satz, was er gleich tut. */
	static void zeichnen(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc) {
		LocalPlayer p = mc.player;
		if (!aktiv || p == null || !Einstellungen.BOT_ZEIGEN.an()) {
			return;
		}
		net.minecraft.client.gui.Font font = mc.font;
		if (phase == Phase.LAUFEN && wegIndex < weg.size()) {
			Vec3 vorher = p.position().add(0, 0.05, 0);
			boolean sprintGezeigt = false;
			boolean sprungGezeigt = false;
			for (int i = wegIndex; i < Math.min(weg.size(), wegIndex + 40); i++) {
				BlockPos n = weg.get(i);
				Vec3 punkt = Vec3.atBottomCenterOf(n).add(0, 0.05, 0);
				boolean sprint = geradeAus(i);
				boolean hoch = i > 0 && n.getY() > weg.get(i - 1).getY();
				linie(g, mc, vorher, punkt, sprint ? 0xFFFFAA00 : 0xFF55FF55);
				if (hoch && !sprungGezeigt) {
					schild(g, mc, font, punkt.add(0, 0.7, 0), "Springen", 0xFFFFFF55);
					sprungGezeigt = true;
				}
				if (sprint && !sprintGezeigt) {
					schild(g, mc, font, punkt.add(0, 0.7, 0), "Sprinten", 0xFFFFAA00);
					sprintGezeigt = true;
				}
				vorher = punkt;
			}
		}
		if (block != null && (phase == Phase.LAUFEN || phase == Phase.ABBAUEN)) {
			HelferHud.markierung(g, mc, font, Vec3.atCenterOf(block), 0xFF55FFFF,
					phase == Phase.ABBAUEN ? "Baue ab" : "Ziel: " + sammelName, 64);
		}
		Entity m = naechstesMonster(p, 14);
		int modus = Einstellungen.BOT_MONSTER.wert();
		double nah = m == null ? 99 : m.distanceTo(p);
		String plan;
		if (m != null) {
			String name = m.getName().getString();
			String was = phase == Phase.FLIEHEN ? "Weglaufen" : wartetAufDich ? "Du kämpfst"
					: modus == 3 && !(m instanceof Creeper) && p.getHealth() > 8 ? (nah < 6 ? "Gleich angreifen" : "Angreifen, wenn näher")
					: modus == 0 || m instanceof Creeper ? (nah < 8 ? "Weglaufen" : "Weglaufen, wenn näher") : "Beobachten";
			HelferHud.markierung(g, mc, font, m.position().add(0, m.getBbHeight() / 2, 0), 0xFFFF5555, was + ": " + name, 64);
		}
		if (phase == Phase.ESSEN) {
			plan = "isst, weil das Leben niedrig ist";
		} else if (wartetAufDich && m != null) {
			plan = "wartet, du kämpfst gegen " + m.getName().getString();
		} else if (phase == Phase.FLIEHEN && m != null) {
			plan = "läuft weg vor " + m.getName().getString();
		} else if (m != null && modus == 3 && nah < 6 && !(m instanceof Creeper) && p.getHealth() > 8) {
			plan = "greift gleich " + m.getName().getString() + " an";
		} else if (pause > 0) {
			plan = "überlegt kurz …";
		} else {
			plan = switch (phase) {
				case LAUFEN -> "läuft zu " + sammelName + (block != null ? " (" + (int) Math.sqrt(block.distToCenterSqr(p.position())) + " m)" : "")
						+ (geradeAus() ? ", sprintet" : "");
				case ABBAUEN -> "baut " + sammelName + " ab";
				case AUFSAMMELN -> "sammelt auf";
				default -> pickaxeStufe > 0 ? "plant " + zielName : "sucht " + sammelName;
			};
		}
		g.centeredText(font, "Hol-Bot: " + plan, g.guiWidth() / 2, 52, 0xFFFFDD55);
	}

	private static void linie(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc, Vec3 a, Vec3 b, int farbe) {
		int schritte = Math.max(2, (int) (a.distanceTo(b) * 6));
		for (int i = 0; i <= schritte; i++) {
			double[] s = HelferHud.projizieren(g, mc, a.lerp(b, i / (double) schritte));
			if (s != null) {
				int x = (int) s[0];
				int y = (int) s[1];
				g.fill(x - 1, y - 1, x + 1, y + 1, farbe);
			}
		}
	}

	private static void schild(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc, net.minecraft.client.gui.Font font,
			Vec3 wo, String text, int farbe) {
		double[] s = HelferHud.projizieren(g, mc, wo);
		if (s != null) {
			g.centeredText(font, text, (int) s[0], (int) s[1] - 4, farbe);
		}
	}

	private static void monsterMelden(LocalPlayer p, Entity monster) {
		Component knoepfe = Component.empty();
		String[] befehle = {"weglaufen", "anhalten", "weiter", "verteidigen"};
		for (int i = 0; i < befehle.length; i++) {
			int nr = i;
			knoepfe = knoepfe.copy().append(Component.literal(" [" + MONSTER_MODI[i] + "]").withStyle(st -> st
					.withColor(nr == Einstellungen.BOT_MONSTER.wert() ? ChatFormatting.GREEN : ChatFormatting.AQUA)
					.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/holbot " + befehle[nr]))));
		}
		Skripte.nachricht(Component.literal("[Hol-Bot] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal("Achtung, " + monster.getName().getString() + " in " + (int) monster.distanceTo(p)
						+ " m! Was soll ich tun?").withStyle(ChatFormatting.YELLOW))
				.append(knoepfe));
	}

	private static void tastenLos(Minecraft mc) {
		mc.options.keyUp.setDown(false);
		mc.options.keyJump.setDown(false);
		mc.options.keySprint.setDown(false);
		mc.options.keyUse.setDown(false);
	}

	// ------------------------------------------------------------------ Abbauen und Aufsammeln

	private static void abbauen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		BlockState zustand = level.getBlockState(block);
		if (!sammelBlock.test(zustand)) {
			// Weg (abgebaut oder von jemand anderem): einsammeln
			abgebaut++;
			phase = Phase.AUFSAMMELN;
			ticks = 0;
			zielPunkt = null;
			angefangen = false;
			pause = Mensch.ticks(2, 9);
			return;
		}
		if (!inReichweite(p, block) || ticks > 20 * 20) {
			UNERREICHBAR.add(block);
			mc.gameMode.stopDestroyBlock();
			neuSuchen();
			return;
		}
		if (zielPunkt == null) {
			zielPunkt = Mensch.punktIn(block);
		}
		boolean drauf = Mensch.schauen(p, zielPunkt, 20F);
		if (!drauf && !angefangen) {
			return; // erst hinschauen, dann abbauen
		}
		besteWerkzeug(p, zustand);
		Direction seite = Direction.getApproximateNearest(p.getEyePosition().subtract(Vec3.atCenterOf(block)));
		if (!angefangen) {
			mc.gameMode.startDestroyBlock(block, seite);
			angefangen = true;
		} else {
			mc.gameMode.continueDestroyBlock(block, seite);
		}
		p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
	}

	private static void aufsammeln(Minecraft mc, LocalPlayer p, ClientLevel level) {
		ItemEntity item = level.getEntitiesOfClass(ItemEntity.class, new AABB(block).inflate(4), e -> e.isAlive())
				.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		if (item == null || ticks > 60) {
			tastenLos(mc);
			neuSuchen();
			return;
		}
		gehe(mc, p, item.position(), p.horizontalCollision);
	}

	private static void besteWerkzeug(LocalPlayer p, BlockState zustand) {
		Inventory inv = p.getInventory();
		float beste = inv.getSelectedItem().getDestroySpeed(zustand);
		int slot = -1;
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			float f = inv.getItem(i).getDestroySpeed(zustand);
			if (f > beste) {
				beste = f;
				slot = i;
			}
		}
		if (slot >= 0) {
			inv.setSelectedSlot(slot);
		} else if (beste <= 1F) {
			// Werkzeug liegt vielleicht im großen Inventar
			Hand.nimm(s -> s.getDestroySpeed(zustand) > 1F);
		}
	}


	// ------------------------------------------------------------------ Fliehen und Essen

	private static Entity naechstesMonster(LocalPlayer p, double abstand) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(abstand),
						e -> e instanceof Enemy && !(e instanceof net.minecraft.world.entity.player.Player) && e.isAlive())
				.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
	}

	private static void fliehen(Minecraft mc, LocalPlayer p, Entity monster) {
		Vec3 weg = p.position().subtract(monster.position());
		Vec3 ziel = p.position().add(weg.x, 0, weg.z);
		gehe(mc, p, ziel, p.horizontalCollision, true);
		if (ticks > 20 * 30) {
			stoppen(mc, "Gestoppt: Ein Monster lässt mich nicht in Ruhe. Pass auf dich auf!");
		}
	}

	private static boolean istEssen(ItemStack s) {
		return !s.isEmpty() && s.has(DataComponents.FOOD) && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE)
				&& !s.is(Items.POISONOUS_POTATO) && !s.is(Items.PUFFERFISH);
	}

	// ------------------------------------------------------------------ Hilfen

	private static int zaehlen(LocalPlayer p, Predicate<ItemStack> passt) {
		int n = 0;
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (passt.test(s)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static boolean inReichweite(LocalPlayer p, BlockPos pos) {
		return p.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= p.blockInteractionRange() - 0.5;
	}

	private static boolean frei(ClientLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return s.getCollisionShape(level, pos).isEmpty() && s.getFluidState().isEmpty() && !s.is(Blocks.FIRE)
				&& !s.is(Blocks.SWEET_BERRY_BUSH) && !s.is(Blocks.COBWEB) && !s.is(Blocks.POWDER_SNOW);
	}

	private static boolean begehbar(ClientLevel level, BlockPos fuss) {
		BlockState unten = level.getBlockState(fuss.below());
		return frei(level, fuss) && frei(level, fuss.above()) && !unten.getCollisionShape(level, fuss.below()).isEmpty()
				&& !unten.is(Blocks.MAGMA_BLOCK) && !unten.is(BlockTags.FIRE) && !unten.is(Blocks.CACTUS);
	}

	/** Liegt der Block frei (mindestens eine Seite ist Luft)? */
	private static boolean freiLiegend(ClientLevel level, BlockPos pos) {
		for (Direction d : Direction.values()) {
			if (level.getBlockState(pos.relative(d)).getCollisionShape(level, pos.relative(d)).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static BlockPos stehPlatz(ClientLevel level, LocalPlayer p) {
		BlockPos b = p.blockPosition();
		return begehbar(level, b) || !begehbar(level, b.above()) ? b : b.above();
	}

	/** Einfache A*-Suche über begehbare Blöcke: gehen, 1 hoch springen, bis 3 runter. */
	private static List<BlockPos> wegFinden(ClientLevel level, BlockPos start, BlockPos ziel) {
		PriorityQueue<long[]> offen = new PriorityQueue<>(Comparator.comparingLong(a -> a[1]));
		Map<Long, Long> herkunft = new HashMap<>();
		Map<Long, Integer> kosten = new HashMap<>();
		long s = start.asLong();
		kosten.put(s, 0);
		offen.add(new long[] {s, schaetzung(start, ziel)});
		int knoten = 0;
		while (!offen.isEmpty() && knoten++ < MAX_KNOTEN) {
			long jetzt = offen.poll()[0];
			BlockPos pos = BlockPos.of(jetzt);
			// Angekommen, wenn der Block von hier aus erreichbar ist
			if (Vec3.atBottomCenterOf(pos).add(0, 1.62, 0).distanceTo(Vec3.atCenterOf(ziel)) <= 3.8) {
				List<BlockPos> w = new ArrayList<>();
				Long k = jetzt;
				while (k != null) {
					w.add(BlockPos.of(k));
					k = herkunft.get(k);
				}
				Collections.reverse(w);
				return w;
			}
			int g = kosten.get(jetzt);
			for (BlockPos n : nachbarn(level, pos)) {
				long nl = n.asLong();
				int ng = g + 1 + Math.abs(n.getY() - pos.getY());
				if (ng < kosten.getOrDefault(nl, Integer.MAX_VALUE)) {
					kosten.put(nl, ng);
					herkunft.put(nl, jetzt);
					offen.add(new long[] {nl, ng + schaetzung(n, ziel)});
				}
			}
		}
		return null;
	}

	private static long schaetzung(BlockPos a, BlockPos b) {
		return Math.abs(a.getX() - b.getX()) + Math.abs(a.getY() - b.getY()) + Math.abs(a.getZ() - b.getZ());
	}

	private static List<BlockPos> nachbarn(ClientLevel level, BlockPos pos) {
		List<BlockPos> l = new ArrayList<>(4);
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos n = pos.relative(d);
			if (begehbar(level, n)) {
				l.add(n);
			} else if (frei(level, pos.above(2)) && begehbar(level, n.above())) {
				l.add(n.above());
			} else if (frei(level, n) && frei(level, n.above())) {
				for (int runter = 1; runter <= 3; runter++) {
					BlockPos u = n.below(runter);
					if (begehbar(level, u)) {
						l.add(u);
						break;
					}
					if (!frei(level, u)) {
						break;
					}
				}
			}
		}
		return l;
	}

	/** Block aus Name: Minecraft-Name, deutscher Name oder holz/stein. */
	private static Predicate<BlockState> blockFinden(String w) {
		if (w.matches("(holz|wood|log|logs|stamm|stämme|baumstamm|baumstämme)")) {
			return s -> s.is(BlockTags.LOGS);
		}
		if (w.matches("(stein|stone|bruchstein|cobblestone|cobble)")) {
			return s -> s.is(Blocks.STONE) || s.is(Blocks.COBBLESTONE);
		}
		String id = w.replace("minecraft:", "").replace(' ', '_');
		Block gefunden = null;
		Block enthalten = null;
		for (Block b : BuiltInRegistries.BLOCK) {
			String pfad = BuiltInRegistries.BLOCK.getKey(b).getPath();
			String name = b.getName().getString().toLowerCase(Locale.ROOT);
			if (pfad.equals(id) || name.equals(w)) {
				gefunden = b;
				break;
			}
			if (enthalten == null && w.length() >= 3 && (pfad.contains(id) || name.contains(w))) {
				enthalten = b;
			}
		}
		Block b = gefunden != null ? gefunden : enthalten;
		if (b == null || b == Blocks.AIR || b.defaultDestroyTime() < 0) {
			return null;
		}
		Item item = b.asItem();
		sammelName = item != Items.AIR ? new ItemStack(item).getHoverName().getString() : w;
		Block block = b;
		return s -> s.is(block);
	}
}
