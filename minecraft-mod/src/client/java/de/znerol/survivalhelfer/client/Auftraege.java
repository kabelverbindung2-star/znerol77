package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.znerol.survivalhelfer.AutoBibliothekar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * Mehrere Aufträge nacheinander für den Hol-Bot: "!ki der Hol-Bot soll Mending holen und danach Netherit" oder
 * "!hol eisen 8 dann diamanten". Klare Sätze versteht das hier selbst, dafür muss keine KI laufen.
 */
final class Auftraege {
	private static final Deque<String> LISTE = new ArrayDeque<>();
	private static int pause;
	/** Gesuchte Verzauberung, solange er zum Lesepult läuft oder dort sucht. */
	private static String buch;
	private static BlockPos pult;
	private static boolean sucht;

	/** Was die Leute schreiben (auch vertippt) → englischer Name der Verzauberung. */
	private static final Map<String, String> BUECHER = new LinkedHashMap<>();

	static {
		BUECHER.put("mend\\w*|reparatur", "mending");
		BUECHER.put("effi[zc]\\w*", "efficiency");
		BUECHER.put("haltbarkeit|unbreaking", "unbreaking");
		BUECHER.put("glück|glueck|fortune", "fortune");
		BUECHER.put("behutsam\\w*|silk ?touch", "silk_touch");
		BUECHER.put("schärfe|schaerfe|sharp\\w*", "sharpness");
		BUECHER.put("plünderung|pluenderung|looting", "looting");
		BUECHER.put("federfall|feather ?fall\\w*", "feather_falling");
		BUECHER.put("schutz|protection", "protection");
		BUECHER.put("stärke|staerke|power", "power");
		BUECHER.put("unendlich\\w*|infinity", "infinity");
	}

	private Auftraege() {
	}

	static boolean leer() {
		return LISTE.isEmpty() && buch == null;
	}

	/** Der letzte Auftrag von dir: "!hol weiter" macht nach einem Stopp damit weiter. */
	static String zuletzt;

	static void merken(String befehl, String antwort) {
		if (antwort.contains("Stoppen: !hol stop")) { // nur, was wirklich läuft, keine Fragen und Einstellungen
			zuletzt = Stash.an || Haus.an && !Haus.zaubern && !Haus.bewohner ? "baue weiter" : befehl.replaceFirst("(?i) (?:neu|nochmal|von vorne)$", ""); // nicht noch einmal von vorn
		}
	}

	/** Als Nächstes dran, vor allem anderen auf der Liste. */
	static void zuerst(String befehl) {
		LISTE.addFirst(befehl);
		pause = 20;
	}

	static void leeren() {
		LISTE.clear();
		if (sucht && AutoBibliothekar.laeuft()) {
			Bibliothekar.starten(Minecraft.getInstance(), "stop", 0);
		}
		buch = null;
		sucht = false;
	}

	/** Teilt "a und danach b, dann c" in einzelne Aufträge. */
	static List<String> teilen(String text) {
		List<String> l = new ArrayList<>();
		for (String t : text.split("(?i)\\s*(?:;|,?\\s*\\bund\\s+(?:danach|dann|anschließend|später)\\b|,?\\s*\\b(?:danach|dann|anschließend)\\b|,)\\s*")) {
			if (!t.isBlank()) {
				l.add(t.strip());
			}
		}
		return l;
	}

	/** "eisen holen, danach eine Base bauen": mehrere Aufträge nacheinander, und jeder ist klar? */
	static boolean mehrere(String text) {
		String[] l = Reden.glatt(text).split("(?i),?\\s*\\b(?:und )?(?:danach|dann|anschließend)\\b\\s*");
		return l.length > 1 && java.util.Arrays.stream(l).allMatch(t -> !t.isBlank() && erkennen(t) != null);
	}

	/** Ein Teil in Alltagssprache → Befehl für den Hol-Bot, oder null, wenn er nicht klar ist. */
	static String erkennen(String teil) {
		String ausflug = Ausflug.erkennen(teil);
		if (ausflug != null) {
			return ausflug;
		}
		String w = " " + teil.toLowerCase(Locale.ROOT).replaceAll("[.!\"„“]", " ") + " ";
		Matcher m = Pattern.compile("\\b(\\d{1,3})\\b").matcher(w);
		String zahl = m.find() ? " " + m.group(1) : "";
		// "geh 300 Blöcke nach Westen", "lauf zu 100 -200"
		if (w.matches(".*\\b(?:geh|gehe|gehen|lauf|laufe|laufen|reise|flieg|fliege)\\b.*")) {
			Matcher ort = Pattern.compile("(-?\\d{1,8})[ ,/]+(?:(-?\\d{1,4})[ ,/]+)?(-?\\d{1,8})").matcher(w);
			if (ort.find()) {
				return "geh " + ort.group(1) + (ort.group(2) != null ? " " + ort.group(2) : "") + " " + ort.group(3);
			}
			Matcher weit = Pattern.compile("\\b(\\d{1,6})\\b").matcher(w), wohin = Pattern.compile("\\b(nord|süd|sued|ost|west)(?:en)?\\b").matcher(w);
			if (wohin.find()) {
				return "geh " + wohin.group(1) + (weit.find() ? " " + weit.group(1) : "");
			}
		}
		for (Map.Entry<String, String> e : BUECHER.entrySet()) {
			if (w.matches(".*\\b(?:" + e.getKey() + ")\\b.*")) {
				return "buch " + e.getValue() + zahl;
			}
		}
		if (w.matches(".*\\b(?:net+h?[eia]r+[ie]t\\w*|ancient\\w*|antiker? schrott)\\b.*")) {
			return "netherit" + zahl;
		}
		if (w.matches(".*\\b(?:schm[ie]l?z\\w*|brat\\w*|brät\\w*)\\b.*")) {
			return "schmelzen";
		}
		String ziel = w.matches(".*\\b(?:mach\\w*|bau\\w*|craft\\w*|hol\\w*|besorg\\w*|brauch\\w*|will|möchte|herstell\\w*|stell\\w*|schmied\\w*|gib)\\b.*") || w.strip().split("\\s+").length <= 2 ? Ziel.erkennen(w) : null;
		if (ziel != null) {
			return ziel;
		}
		String[][] worte = {
				{"diamant\\w*|diamond\\w*|dias?", "diamanten"}, {"eisen\\w*|iron", "eisen"}, {"gold\\w*", "gold"},
				{"kohle|coal", "kohle"}, {"holz|wood", "holz"}, {"steine?|bruchsteine?|cobble\\w*", "stein"},
				{"handel\\w*|trade\\w*|tausch\\w*|verkauf\\w*|smaragde?|emeralds?", "handeln"}, {"brot", "brot 16"}, {"essen|nahrung|futter|hunger", "essen 16"}, {"fleisch|jag\\w*", "jagen"}, {"farm\\w*|ernt\\w*|felde?r?", "farm"},
				{"verstau\\w*|einlager\\w*|kisten?|truhen?", "verstauen"}, {"holzwerkzeug|starter", "starter"},
				{"durchspiel\\w* (sicher|gründlich|langsam)", "durchspielen sicher"}, {"durchspiel\\w*|enderdrachen?|spiel\\w* (?:.* )?durch", "durchspielen"}, {"monster|zombies?|skelette?", "monster"},
				{"besser werden|immer besser", "besser"}};
		for (String[] x : worte) {
			if (w.matches(".*\\b(?:" + x[0] + ")\\b.*") && !w.matches(".*(spitzhacke|schwert|rüstung|axt|schaufel|pickaxe|haus|base|basis).*")) {
				return x[1] + (x[1].matches("handeln|farm|verstauen|starter|durchspielen.*|besser") ? "" : zahl);
			}
		}
		if (w.matches(".*(?:dorfbewohner|villager|händler).*") && w.matches(".*\\b(?:hol\\w*|bring\\w*|ran\\w*|her\\w*|nach hause|zum haus)\\b.*")) {
			return "haus bewohner";
		}
		if (w.matches(".*\\b(?:bau\\w*|mach\\w*|verbesser\\w*)\\b.*\\b(?:haus|hütte|base|basis)\\b.*") || w.matches(".*\\b(?:haus|hütte|base|basis)\\b.*\\b(?:bauen|baut|besser|schöner|verbessern)\\b.*") || w.matches(" haus (?!.*(?:neu|zauber|bewohner|villager|händler)).*")) {
			if (Stash.richtung(w) < 0) {
				return "base: " + teil.strip(); // unter der Erde: das ist nicht das Haus
			}
			return w.matches(".*\\b(?:besser|schöner|verbesser\\w*)\\b.*") ? "haus besser" : w.matches(".*\\bdorf\\b.*") && !Stash.ohneDorf(w) ? "haus dorf" : "haus";
		}
		if (w.matches(".*(?:zaubertisch|verzauber|enchant).*")) {
			return "haus zaubern";
		}
		if (w.matches(".*\\b(?:such\\w*|find\\w*)\\b.*\\bbase\\w*\\b.*")) {
			return "such base";
		}
		return null;
	}

	/** Für "!ki …": ist es ein klarer Auftrag an den Hol-Bot, gleich starten. null = die KI soll antworten. */
	static String ausSatz(Minecraft mc, String satz) {
		String s = Reden.glatt(satz).toLowerCase(Locale.ROOT);
		if (HolBot.beschaeftigt() && Reden.stopp(s)) {
			return HolBot.starten(mc, "stop"); // "!ki hör auf", während er arbeitet
		}
		// "Such ein Dorf", "kannst du im Fluss schwimmen?": das ist klar, auch ohne "Hol-Bot" davor
		if (teilen(s).size() == 1 && Ausflug.erkennen(s) != null) {
			return HolBot.starten(mc, Ausflug.erkennen(s));
		}
		if (s.contains("?") || s.matches("(?:wie|was|wo|wer|warum|wieso|wann|welche\\w*|kann|gibt|erklär\\w*)\\b.*")) {
			return null;
		}
		Matcher m = Pattern.compile("^.*?\\bhol[- ]?(?:bot|obt|both?)\\b(.*)$").matcher(s);
		String rest;
		if (m.matches()) {
			rest = m.group(1);
		} else if (s.matches("(?:bitte )?(?:hole?|besorge?|gehe?|laufe?|suche?|finde?|jage?|töte|ernte|farme?|handel|handle|baue?|sammel|sammle|brate?|schmelze?|schmilz|schmiede?|crafte?)\\b.*")
				&& !s.matches(".*(?:\\besp\\b|x-?ray|menü|kachel|karte|skript|einstell|waypoint|wegpunkt|\\bbild).*")) {
			rest = s;
		} else if (s.matches("(?:bitte )?(?:mache?|ich (?:brauche?|will|möchte)) (?:mir |uns |bitte |mal )*(?:eine?n? |die )?.*") && Ziel.erkennen(s) != null && s.split("\\s+").length <= 7
				&& !s.matches(".*(?:\\besp\\b|x-?ray|menü|kachel|karte|skript|einstell|anzeige|größer|kleiner|\\bhud\\b|\\ban$|\\baus$|\\bbild).*")) {
			rest = s; // "mach mir eine Eisenrüstung"
		} else {
			return null;
		}
		if (rest.matches("\\W*(?:soll |bitte )*(?:stopp?\\w*|anhalten|aufhören)\\W*") || Reden.stopp(rest)) {
			return HolBot.starten(mc, "stop");
		}
		if (!mehrere(rest)) {
			String base = Stash.befehl(mc, rest.replaceFirst("^\\W*", "")); // "baue eine Base unter der Erde": genauso wie mit !hol
			if (base != null) {
				return base;
			}
		}
		List<String> befehle = new ArrayList<>();
		for (String t : teilen(rest)) {
			// "eisen und holz" sind zwei Aufträge
			for (String u : t.split("\\s+und\\s+")) {
				String b = erkennen(u);
				if (b == null) {
					if (u.matches("\\W*(?:der |er |soll |bitte |mir |das |machen |holen |mal |jetzt )*\\W*")) {
						continue;
					}
					return null;
				}
				befehle.add(b);
			}
		}
		return befehle.isEmpty() ? null : starten(mc, befehle);
	}

	/** Für "!hol …" und das KI-Werkzeug "holen": einer oder mehrere Aufträge. */
	static String ausText(Minecraft mc, String text) {
		text = Reden.glatt(text);
		if (Reden.stopp(text)) {
			return HolBot.starten(mc, "stop");
		}
		List<String> teile = teilen(text);
		String[] und = text.split("(?i)\\s+und\\s+");
		if (teile.size() == 1 && und.length > 1 && !text.toLowerCase(Locale.ROOT).matches(".*(verstau|einlager|kiste|truhe|fass).*")
				&& java.util.Arrays.stream(und).allMatch(t -> erkennen(t) != null)) {
			teile = List.of(und); // "eisen und holz" sind zwei Aufträge
		}
		if (teile.size() <= 1) {
			String b = text.toLowerCase(Locale.ROOT).matches("(?:wie|was|wo|wer|warum|wieso|wann|welche\\w*)\\b.*") ? null : erkennen(text); // Fragen sind keine Aufträge
			boolean spitzhacke = text.toLowerCase(Locale.ROOT).matches(".*(spitzhacke|pickaxe).*");
			if (b != null && !spitzhacke && (b.startsWith("buch ") || b.startsWith("netherit"))) {
				return starten(mc, List.of(b));
			}
			if (b != null && b.startsWith("base: ")) {
				return Stash.befehl(mc, b.substring(6));
			}
			if (b != null && b.startsWith("geh ")) {
				return HolBot.starten(mc, b);
			}
			String direkt = HolBot.starten(mc, text);
			// "bau mir bitte ein Haus": den Satz kennt er so nicht, aber was gemeint ist, ist klar
			return b != null && !spitzhacke && direkt.startsWith("Diesen Block kenne ich nicht") ? HolBot.starten(mc, b) : direkt;
		}
		List<String> befehle = new ArrayList<>();
		for (String t : teile) {
			String b = erkennen(t);
			befehle.add(b != null ? b : t);
		}
		return starten(mc, befehle);
	}

	private static String starten(Minecraft mc, List<String> befehle) {
		if (!Erlaubt.hier(mc)) {
			return Erlaubt.warumNicht(mc);
		}
		if (mc.player.isCreative() || mc.player.isSpectator()) {
			return "Der Hol-Bot geht nur im Überleben-Modus.";
		}
		leeren();
		if (HolBot.beschaeftigt()) {
			HolBot.starten(mc, "stop");
		}
		LISTE.addAll(befehle);
		pause = 5;
		if (befehle.size() == 1) {
			return "Mache ich: " + schoen(befehle.get(0)) + ". Stoppen: !hol stop";
		}
		StringBuilder s = new StringBuilder("Mache ich nacheinander: ");
		for (int i = 0; i < befehle.size(); i++) {
			s.append(i > 0 ? ", " : "").append(i + 1).append(". ").append(schoen(befehle.get(i)));
		}
		return s.append(". Stoppen: !hol stop").toString();
	}

	private static String schoen(String b) {
		if (b.startsWith("buch ")) {
			return "Buch mit " + b.substring(5).replace("mending", "Reparatur (Mending)").replace('_', ' ');
		}
		if (b.startsWith("base: ")) {
			return "Base unter der Erde";
		}
		b = b.replaceFirst("^(eisen|diamant) ", "$1").replace("pickaxe", "spitzhacke").replace("sword", "schwert").replaceFirst("(?<!pick)axe$", "axt").replace("chestplate", "brustpanzer")
				.replace("leggings", "hose").replace("boots", "stiefel").replace("helmet", "helm").replace("ausrüstung", "-Ausrüstung");
		return b.isEmpty() ? b : Character.toUpperCase(b.charAt(0)) + b.substring(1);
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			LISTE.clear();
			zuletzt = null;
			buch = null;
			sucht = false;
			return;
		}
		if (leer() || !p.isAlive() || HolBot.beschaeftigt() || pause-- > 0) {
			return;
		}
		if (buch != null) {
			buchTick(mc, p);
			return;
		}
		String b = LISTE.poll();
		pause = 40;
		if (b.startsWith("buch ")) {
			pult = lesepult(mc, p);
			if (pult == null) {
				HolBot.melden("Für ein Buch brauche ich ein Dorf: Ich sehe hier kein Lesepult mit einem Dorfbewohner daneben "
						+ "(bis etwa 80 Blöcke). Diesen Auftrag überspringe ich.", true);
				return;
			}
			buch = b.substring(5);
			kaufVersuche = 0;
			sucht = false;
			if (p.getEyePosition().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(pult)) > 3.6) {
				HolBot.geheZu(pult, 1.8, "Lesepult");
			}
			return;
		}
		String antwort = b.startsWith("base: ") ? Stash.befehl(mc, b.substring(6)) : HolBot.starten(mc, b);
		HolBot.melden(antwort + (LISTE.isEmpty() ? "" : " Danach: " + schoen(LISTE.peek()) + "."), !HolBot.beschaeftigt());
	}

	private static void buchTick(Minecraft mc, LocalPlayer p) {
		pause = 20;
		if (!sucht) {
			if (p.getEyePosition().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(pult)) > 5) {
				HolBot.melden("Ich komme nicht zum Lesepult.", true);
				buch = null;
				return;
			}
			sucht = true;
			Bibliothekar.startenBei(mc, pult, buch);
			pause = 40;
			return;
		}
		if (AutoBibliothekar.laeuft()) {
			return;
		}
		if (AutoBibliothekar.gefunden() && kaufVersuche++ < 12) {
			pause = kaufen(mc, p);
			if (pause > 0) {
				return;
			}
		}
		buch = null; // ging es nicht, hat der Bibliothekar den Grund schon gemeldet
		sucht = false;
		pause = 40;
	}

	private static int kaufVersuche;
	private static int gewaehlt;

	/** Geht zum Dorfbewohner und kauft das Buch. Gibt zurück, wie viele Ticks zu warten ist, 0 = erledigt. */
	private static int kaufen(Minecraft mc, LocalPlayer p) {
		if (p.containerMenu instanceof MerchantMenu menu && mc.gui.screen() instanceof MerchantScreen) {
			if (gewaehlt == 2) {
				gewaehlt = 0;
				mc.gameMode.handleContainerInput(menu.containerId, 2, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p);
				p.closeContainer();
				HolBot.melden("Buch gekauft: " + schoen("buch " + buch) + ".", true);
				return 0;
			}
			for (int i = 0; i < menu.getOffers().size(); i++) {
				MerchantOffer o = menu.getOffers().get(i);
				var ench = o.getResult().get(DataComponents.STORED_ENCHANTMENTS);
				if (ench == null || ench.keySet().stream().noneMatch(h -> h.unwrapKey().map(k -> buch.startsWith(k.identifier().getPath())).orElse(false))) {
					continue;
				}
				int kostet = o.getCostA().getCount();
				if (Griff.zaehlen(p, s -> s.is(o.getCostA().getItem())) < kostet || !o.getCostB().isEmpty() && !Werkbank.hat(p, s -> s.is(o.getCostB().getItem()))) {
					p.closeContainer();
					HolBot.melden("Der Dorfbewohner verkauft das Buch für " + kostet + " Smaragde und ein normales Buch. So viel habe ich nicht dabei. "
							+ "Lass das Lesepult stehen, dann bleibt das Angebot.", true);
					return 0;
				}
				menu.setSelectionHint(i);
				menu.tryMoveItems(i);
				p.connection.send(new net.minecraft.network.protocol.game.ServerboundSelectTradePacket(i));
				gewaehlt = 2;
				return Mensch.ticks(12, 24);
			}
			return 15; // die Angebote kommen erst noch an
		}
		gewaehlt = 0;
		Villager v = mc.level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(24), x -> x.getUUID().equals(AutoBibliothekar.dorfbewohner()))
				.stream().findFirst().orElse(null);
		if (v == null) {
			return 0;
		}
		if (v.distanceTo(p) > 2.6F || !p.hasLineOfSight(v)) {
			HolBot.geheZu(v.blockPosition(), 1.6, "Dorfbewohner");
			return 5;
		}
		Mensch.schauen(p, v.getEyePosition(), 60F);
		mc.gameMode.interact(p, v, new net.minecraft.world.phys.EntityHitResult(v), net.minecraft.world.InteractionHand.MAIN_HAND);
		return 20;
	}

	/** Das nächste Lesepult mit einem Dorfbewohner daneben, in den geladenen Chunks. */
	private static BlockPos lesepult(Minecraft mc, LocalPlayer p) {
		BlockPos beste = null;
		double weit = Double.MAX_VALUE;
		int cx = p.chunkPosition().x(), cz = p.chunkPosition().z();
		for (int x = cx - 5; x <= cx + 5; x++) {
			for (int z = cz - 5; z <= cz + 5; z++) {
				if (!mc.level.hasChunk(x, z)) {
					continue;
				}
				for (BlockEntity e : mc.level.getChunk(x, z).getBlockEntities().values()) {
					if (e instanceof LecternBlockEntity && e.getBlockPos().distSqr(p.blockPosition()) < weit
							&& !mc.level.getEntitiesOfClass(Villager.class, new AABB(e.getBlockPos()).inflate(7), Villager::isAlive).isEmpty()) {
						weit = e.getBlockPos().distSqr(p.blockPosition());
						beste = e.getBlockPos().immutable();
					}
				}
			}
		}
		// Ganz in der Nähe die Blöcke selbst ansehen (nicht jedes Lesepult meldet sich beim Client als Block-Objekt)
		for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-16, -5, -16), p.blockPosition().offset(16, 5, 16))) {
			if (b.distSqr(p.blockPosition()) < weit && mc.level.getBlockState(b).is(net.minecraft.world.level.block.Blocks.LECTERN)
					&& !mc.level.getEntitiesOfClass(Villager.class, new AABB(b).inflate(7), Villager::isAlive).isEmpty()) {
				weit = b.distSqr(p.blockPosition());
				beste = b.immutable();
			}
		}
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("AUFTRAG Lesepult {} Dorfbewohner {}", beste, mc.level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(40)).size());
		}
		return beste;
	}
}
