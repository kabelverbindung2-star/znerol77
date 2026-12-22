package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Basen-Suche für den Hol-Bot ("!hol such base", seit 1.40.0). Nur in diesem Modus:
 * <ul>
 * <li>Läuft lange gerade Strecken, Base-ESP und Grab-Spuren sind dabei an. Unsichere Base: Meldung mit Koordinaten,
 * weitersuchen. Sichere Base: Bildschirm leuchtet, Ton, er gräbt sich ein und wartet, bis du übernimmst.</li>
 * <li>Unter 16 Essen dabei: nebenbei jagen. Monster: lieber weglaufen, nur wenn eins richtig nervt und er es schafft,
 * kämpfen. Schild kommt in die zweite Hand.</li>
 * <li>Anderer Spieler zu sehen: eingraben und schleichen (Name unsichtbar). Kommt er immer näher: ausloggen.</li>
 * <li>Kampf-Sperre: 20 s nach einem Schlag von/gegen einen Spieler (oder einer Chat-Meldung mit „combat“/„Kampf“) wird
 * nicht ausgeloggt (viele Server bestrafen das). Dann erst weglaufen, danach ausloggen.</li>
 * <li>Fast tot und es hilft nichts: ausloggen (auch hier erst nach der Kampf-Sperre).</li>
 * </ul>
 * Rüstung kaputt (gilt immer, wenn der Bot läuft): 10 s blaue Frage, „!hol nein“ = nicht anziehen, sonst zieht er
 * Ersatz-Rüstung an.
 */
final class BasenSuche {
	private static final Set<Long> GEMELDET = new HashSet<>();
	private static long kampfBis;
	private static String ausloggenGrund;
	private static boolean versteckt;
	private static boolean versteckWegenSpieler;
	private static long keinSpielerSeit;
	private static Player beobachtet;
	private static double abstandVorher = -1;
	private static int abstandTicks;
	private static long blitzBis;
	private static String blitzText = "";
	private static int blitzFarbe;
	private static int festgefahren;
	// Rüstungs-Frage
	private static final String[] RUESTUNG_VORHER = new String[4];
	private static long frageBis;
	private static boolean frageNein;

	private BasenSuche() {
	}

	/** Chat- und Leisten-Meldungen: „combat“/„Kampf“ = Kampf-Sperre verlängern. */
	static void anmelden() {
		net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((text, leiste) -> meldung(text));
		net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT.register((text, a, b, c, d) -> meldung(text));
	}

	private static void meldung(Component text) {
		if (!HolBot.basenModus()) {
			return;
		}
		String t = text.getString().toLowerCase(Locale.ROOT);
		if (t.contains("hol-bot") || t.contains("kampf-sperre") || t.contains("[helfer]") || t.contains("[base-esp]")) {
			return; // eigene Meldungen zählen nicht
		}
		if (t.contains("combat") || t.contains("kampf") || t.contains("pvp") || t.contains("combatlog") || t.contains("in fight")) {
			kampf();
		}
	}

	/** Ein Schlag von uns oder gegen uns mit einem Spieler: 20 s nicht ausloggen. */
	static void kampf() {
		kampfBis = Math.max(kampfBis, System.currentTimeMillis() + 20_000);
	}

	static boolean imKampf() {
		return System.currentTimeMillis() < kampfBis;
	}

	static void beginnen(Minecraft mc) {
		GEMELDET.clear();
		ausloggenGrund = null;
		versteckt = false;
		versteckWegenSpieler = false;
		beobachtet = null;
		abstandVorher = -1;
		festgefahren = 0;
		HelferState.baseEsp = true;
		HelferState.grabSpuren = true;
	}

	/** Nur "!hol nein": die Rüstungs-Frage ablehnen. true = es gab eine Frage. */
	static boolean nein() {
		if (System.currentTimeMillis() < frageBis) {
			frageNein = true;
			frageBis = 0;
			return true;
		}
		return false;
	}

	/** Kommt er nicht weiter (z. B. Spawn-Schutz): Bescheid sagen und umdrehen. true = umdrehen. */
	static boolean festgefahren() {
		festgefahren++;
		if (festgefahren == 3) {
			HolBot.melden("Ich komme hier nicht weiter (vielleicht Spawn-Schutz: nichts abbauen/bauen). Ich drehe um.", true);
		}
		return festgefahren >= 3;
	}

	static void weitergekommen() {
		festgefahren = 0;
	}

	private static void blitzen(String text, int farbe, long ms) {
		blitzText = text;
		blitzFarbe = farbe;
		blitzBis = System.currentTimeMillis() + ms;
	}

	/**
	 * Jeden Tick im Basen-Modus. true = der Tick ist erledigt (HolBot macht sonst nichts).
	 */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		// Kampf-Sperre: getroffen von einem Spieler?
		Player angreifer = BotKampf.angreifer(p); // einmal pro Tick fragen (zählt intern runter)
		if (p.hurtTime >= 9 && angreifer != null) {
			kampf();
		}

		// Ausloggen gewünscht: erst wenn die Kampf-Sperre vorbei ist; bis dahin weglaufen
		if (ausloggenGrund != null) {
			if (!imKampf()) {
				ausloggen(mc, ausloggenGrund);
				return true;
			}
			Entity gefahr = angreifer != null ? angreifer : naechsteGefahr(mc, p);
			HolBot.obenText(p, "Kampf-Sperre noch " + (kampfBis - System.currentTimeMillis()) / 1000 + " s – ich laufe weg", ChatFormatting.RED);
			if (gefahr != null) {
				HolBot.flieheVor(mc, p, gefahr);
				return true;
			}
			return false;
		}
		// Fast tot, wird weiter getroffen: raus
		if (p.getHealth() <= 4 && p.hurtTime > 0) {
			ausloggenGrund = "Fast tot (" + (int) p.getHealth() + " Leben).";
			HolBot.melden(ausloggenGrund + (imKampf() ? " Kampf-Sperre: erst weglaufen, dann ausloggen." : " Ich logge aus."), true);
			return true;
		}

		// Ein Spieler greift an: wehren (genug Leben) oder weglaufen
		if (angreifer != null && imKampf() && !Schutz.laeuft()) {
			if (p.getHealth() > 10) {
				HolBot.obenText(p, "wehrt sich gegen " + angreifer.getName().getString(), ChatFormatting.RED);
				BotKampf.tick(mc, p, angreifer);
			} else {
				HolBot.obenText(p, "läuft vor " + angreifer.getName().getString() + " weg", ChatFormatting.RED);
				HolBot.flieheVor(mc, p, angreifer);
			}
			return true;
		}
		// Andere Spieler
		Player s = naechsterSpieler(mc, p);
		long jetzt = System.currentTimeMillis();
		if (s != null) {
			keinSpielerSeit = jetzt;
			double d = s.distanceTo(p);
			if (!versteckt && !imKampf()) {
				HolBot.melden("Spieler " + s.getName().getString() + " in " + (int) d + " m. Ich verstecke mich.", true);
				verstecken(mc, p, true);
				beobachtet = s;
				abstandVorher = d;
				abstandTicks = 0;
				return true;
			}
			// Kommt er immer näher? (alle 5 s vergleichen)
			if (++abstandTicks >= 100) {
				abstandTicks = 0;
				if (abstandVorher > 0 && d < 24 && d < abstandVorher - 3) {
					ausloggenGrund = "Spieler " + s.getName().getString() + " kommt näher (" + (int) d + " m).";
					HolBot.melden(ausloggenGrund + (imKampf() ? " Kampf-Sperre: erst weglaufen." : " Ich logge aus."), true);
				}
				abstandVorher = d;
			}
		} else if (versteckWegenSpieler && jetzt - keinSpielerSeit > 60_000) {
			versteckWegenSpieler = false;
			versteckt = false;
			Schutz.aufmachen();
			HolBot.melden("Kein Spieler mehr zu sehen. Ich suche weiter.", false);
		}
		if (versteckt) {
			mc.options.keyShift.setDown(true); // schleichen: Name ist durch Wände nicht zu sehen
		}

		// Basen
		if (p.tickCount % 20 == 0 && !versteckt) {
			int sicher = Math.max(Einstellungen.BASE_PUNKTE.wert() * 2, 25);
			for (BaseEsp.Base b : BaseEsp.basen()) {
				long k = b.chunk().pack();
				if (!GEMELDET.add(k)) {
					continue;
				}
				String wo = (int) b.mitte().x + " " + (int) b.mitte().y + " " + (int) b.mitte().z;
				if (b.punkte() >= sicher) {
					HolBot.melden("SICHERE BASE gefunden bei " + wo + " (" + b.punkte() + " Punkte: " + b.inhalt() + "). Ich grabe mich "
							+ "ein und warte auf dich.", true);
					blitzen("BASE GEFUNDEN! " + wo, 0xFFFF55FF, 2500);
					mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
							net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(), 1.0F, 0.8F));
					verstecken(mc, p, false);
					return true;
				}
				HolBot.melden("Vielleicht eine Base bei " + wo + " (" + b.punkte() + " Punkte: " + b.inhalt() + "). Ich suche weiter.", false);
			}
		}
		return false;
	}

	private static void verstecken(Minecraft mc, LocalPlayer p, boolean wegenSpieler) {
		versteckt = true;
		versteckWegenSpieler = wegenSpieler;
		Sicht.loslassen(mc);
		HolBot.tastenLos(mc);
		if (Schutz.lochMoeglich(p) && Werkbank.hat(p, Werkbank::bauBlock)) {
			Schutz.starten(p, true);
		} else {
			HolBot.melden("Hier kann ich mich nicht eingraben. Ich bleibe schleichend stehen.", false);
		}
	}

	/** Versteckt und kein Loch möglich: einfach schleichend stehen bleiben. */
	static boolean wartetSchleichend() {
		return versteckt && !Schutz.laeuft();
	}

	private static Player naechsterSpieler(Minecraft mc, LocalPlayer p) {
		Player bester = null;
		for (Player s : mc.level.players()) {
			if (s != p && s.isAlive() && !s.isSpectator() && s.distanceTo(p) < 96 && (bester == null || s.distanceTo(p) < bester.distanceTo(p))) {
				bester = s;
			}
		}
		return bester;
	}

	private static Entity naechsteGefahr(Minecraft mc, LocalPlayer p) {
		Entity bester = null;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e != p && e.isAlive() && (e instanceof Player || e instanceof net.minecraft.world.entity.monster.Enemy) && e.distanceTo(p) < 24
					&& (bester == null || e.distanceTo(p) < bester.distanceTo(p))) {
				bester = e;
			}
		}
		return bester;
	}

	private static void ausloggen(Minecraft mc, String grund) {
		ausloggenGrund = null;
		HolBot.stoppen(mc, null);
		if (mc.hasSingleplayerServer() || mc.getConnection() == null) {
			HolBot.melden("(Einzelspieler: hier würde ich jetzt ausloggen) " + grund, true);
			return;
		}
		mc.getConnection().getConnection().disconnect(Component.literal("Saskia-Bot hat ausgeloggt: " + grund));
	}

	/** Schild aus dem Inventar in die zweite Hand (wenn die frei ist). */
	static void schildNehmen(Minecraft mc, LocalPlayer p) {
		if (!p.getOffhandItem().isEmpty() || mc.gui.screen() != null || p.containerMenu != p.inventoryMenu) {
			return;
		}
		for (int i = 0; i < 36; i++) {
			if (p.getInventory().getItem(i).is(Items.SHIELD)) {
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, i < 9 ? 36 + i : i, 40, ContainerInput.SWAP, p);
				HolBot.melden("Ich nehme den Schild in die zweite Hand.", false);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- Rüstung kaputt

	/** Gilt, solange der Bot läuft. true = er hat gerade angezogen (Tick erledigt). */
	static boolean ruestungTick(Minecraft mc, LocalPlayer p) {
		EquipmentSlot[] teile = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		String[] endungen = {"_helmet", "_chestplate", "_leggings", "_boots"};
		long jetzt = System.currentTimeMillis();
		if (frageBis > 0 && jetzt >= frageBis) {
			frageBis = 0;
			if (!frageNein) {
				HolBot.ruestungAnziehen(mc, p);
				return true;
			}
		}
		if (p.tickCount % 10 != 0) {
			return false;
		}
		for (int k = 0; k < 4; k++) {
			ItemStack an = p.getItemBySlot(teile[k]);
			String jetztId = an.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(an.getItem()).getPath();
			String vorher = RUESTUNG_VORHER[k];
			RUESTUNG_VORHER[k] = jetztId;
			if (vorher == null || vorher.isEmpty() || !jetztId.isEmpty() || frageBis > 0) {
				continue;
			}
			// gerade kaputt gegangen: Ersatz dabei?
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (!s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith(endungen[k])) {
					frageBis = jetzt + 10_000;
					frageNein = false;
					HolBot.melden("Rüstung kaputt! Ich ziehe in 10 s Ersatz an – schreib „!hol nein“, wenn nicht.", true);
					break;
				}
			}
		}
		return false;
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		long jetzt = System.currentTimeMillis();
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		if (jetzt < frageBis) {
			// blau leuchten mit Frage in der Mitte
			int puls = (int) (40 + 30 * Math.sin(jetzt / 200.0));
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), puls << 24 | 0x3366FF);
			g.centeredText(font, Component.literal("Ersatz-Rüstung anziehen?").withStyle(ChatFormatting.BOLD), cx, cy - 30, 0xFFFFFFFF);
			g.centeredText(font, "In " + ((frageBis - jetzt) / 1000 + 1) + " s ja – „!hol nein“ = nicht anziehen", cx, cy - 18, 0xFFBBDDFF);
		}
		if (jetzt < blitzBis) {
			float st = Math.min(1F, (blitzBis - jetzt) / 800F);
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (st * 70) << 24 | (blitzFarbe & 0xFFFFFF));
			g.centeredText(font, Component.literal(blitzText).withStyle(ChatFormatting.BOLD), cx, cy - 30, blitzFarbe);
		}
	}
}
