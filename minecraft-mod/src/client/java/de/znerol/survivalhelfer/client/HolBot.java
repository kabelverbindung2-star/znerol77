package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import de.znerol.survivalhelfer.CraftPlan;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Hol-Bot: spielt wie ein Mensch. Sieht nur, was man wirklich sieht (kein X-Ray), craftet mit echten Klicks im
 * Inventar und an einer Werkbank, gräbt Treppen statt senkrecht, baut Lava und Löcher zu. Gegen Monster nur im
 * Modus Verteidigen, nie gegen Spieler. Drückst du selbst W/A/S/D/Leertaste/Shift, wartet er. Nur in der eigenen Welt.
 */
final class HolBot {
	private HolBot() {
	}

	private enum Phase { SUCHEN, LAUFEN, ABBAUEN, AUFSAMMELN, FLIEHEN, ESSEN, JAGEN, PFLANZEN, KISTE, GRABEN, TURM, ERHOLEN, REISEN }

	/** Was der Bot gerade erledigt. */
	private enum Art { SAMMELN, HERSTELLEN, ERZ, FARM, JAGEN, VERSTAUEN, SCHMELZEN, DUENGEN, RUECKWEG, BASEN, REISE, SCHRITT }

	/** Basen-Suche läuft ("!hol such base"), auch während er zwischendurch Essen jagt. */
	private static boolean basenLauf;
	private static int genervt;
	/** Basen-Suche: feste Richtung ("!hol such base west"), sonst null; basenWinkel = aktuelle Richtung (bleibt über Pausen). */
	private static Float basenRichtung;
	private static float basenWinkel;

	static boolean basenModus() {
		return aktiv && basenLauf;
	}

	static void flieheVor(Minecraft mc, LocalPlayer p, Entity e) {
		fliehen(mc, p, e);
	}

	static void ruestungAnziehen(Minecraft mc, LocalPlayer p) {
		anziehen(mc, p);
	}

	static void obenText(LocalPlayer p, String text, ChatFormatting farbe) {
		oben(p, text, farbe);
	}

	private static void basenStarten(boolean neu) {
		art = Art.BASEN;
		basenLauf = true;
		sammelBlock = null;
		sammelName = "Base";
		zielName = "Basen suchen";
		beginnen();
		if (neu) {
			BasenSuche.beginnen(Minecraft.getInstance());
		}
	}

	private static final int SUCH_RADIUS = 24;
	private static final int MAX_KNOTEN = 6000;
	/** Wie oft er weiterläuft, bevor er aufgibt (im Modus "Immer besser werden" viel weiter, ca. 900 Blöcke). */
	private static int maxErkunden() {
		return art == Art.BASEN ? 1_000_000 : fortschritt ? 30 : 12;
	}

	private static boolean aktiv;
	private static String zielName = "";
	private static Predicate<BlockState> sammelBlock;
	private static String sammelName = "";
	private static int sammelZiel;
	private static int abgebaut;
	/** Wird Stein gesucht? Dann gräbt er eine Treppe, wenn keiner zu sehen ist. */
	private static boolean steinSuche;

	private static Phase phase = Phase.SUCHEN;
	private static List<BlockPos> weg = List.of();
	private static int wegIndex;
	private static BlockPos block;
	private static int ticks;
	private static int stecken;
	private static Vec3 letztePos = Vec3.ZERO;
	private static final List<BlockPos> UNERREICHBAR = new ArrayList<>();

	static boolean unerreichbar(BlockPos b) {
		return UNERREICHBAR.contains(b);
	}
	private static int hungerVorher, hungerStopp = -100000;
	private static Phase nachEssen = Phase.SUCHEN;
	// Menschlich aussehen: Pausen, nicht genau die Mitte, leicht krumme Wege
	private static int pause;
	private static Vec3 zielPunkt;
	private static Vec3 wegVersatz = Vec3.ZERO;
	private static float gehBlick = 15F;
	static final String[] MONSTER_MODI = {"Weglaufen", "Anhalten, du kämpfst", "Weitermachen", "Verteidigen"};
	private static int kampfTicks;
	private static int fliehTicks;
	private static boolean unterbrochen;
	private static boolean wartetAufDich;
	// Aufträge
	private static Art art = Art.SAMMELN;
	private static boolean danachVerstauen;
	private static final Deque<Runnable> DANACH = new ArrayDeque<>();
	private static List<CraftPlan.Wunsch> wuensche = List.of();
	private static int craftFehler;
	private static Entity beute;
	private static boolean nebenJagd;
	private static int essenPruefen;
	private static int erlegt, letzteBeute;
	private static int jagdZiel;
	/** Jagt der Bot Monster statt Tiere ("!hol monster")? */
	private static boolean monsterJagd;
	private static boolean naechsteMonsterJagd;
	private static boolean nurHuehner, naechsteHuehner;
	private static boolean nurSchafe, naechsteSchafe;
	/** Jagt der Bot Spieler ("!hol pvp" / "!hol spieler Name")? Nur auf erlaubten Servern, nie Verbündete. */
	private static boolean spielerJagd;
	private static boolean naechsteSpielerJagd;
	/** Nur dieser Spieler (null = alle außer Verbündeten). */
	private static String spielerName;
	/** Modus "Immer besser werden" ("!hol besser"): plant nach jedem Auftrag selbst den nächsten, bis du stoppst. */
	private static boolean fortschritt;
	/** Ticks bis zum nächsten Schritt im Fortschritt-Modus (0 = nichts geplant). */
	private static int weiterIn;
	private static int totWarten;
	private static String fortSchritt = "";
	private static int runde;
	/** Gerade fehlgeschlagene Schritte: Name -> Spielzeit, ab der er es wieder versucht. */
	private static final Map<String, Long> GESPERRT = new HashMap<>();
	/** Wo er zuletzt war und wie wertvoll sein Zeug war (alle 20 Ticks gemerkt, für den Rückweg nach dem Tod). */
	private static BlockPos letzterOrt;
	private static int letzterWert;
	private static BlockPos todOrt;
	private static long todZeit;
	private static boolean rueckwegOffen;
	private static int rueckwegJagd, rueckwegFehler;
	private static double todWert = 20; // nach einem Neustart unbekannt: nicht für Steinwerkzeug aufgeben

	/** Der Weg zu seinen Sachen ging schief: true = er probiert es später noch einmal. */
	static boolean rueckwegNochmal() {
		return rueckwegOffen = todOrt != null && ++rueckwegFehler < 3;
	}

	static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> todWelt;

	/** Läuft starten() gerade aus dem Fortschritt-Modus heraus (dann den Modus nicht beenden)? */
	private static boolean intern;
	private static final java.util.Set<Integer> VERSCHONT = new java.util.HashSet<>();
	private static BlockPos pflanzOrt;
	private static Item saat;
	private static boolean geoeffnet;
	private static int verstaut;
	private static int klickPause;
	// Suchen, Erkunden, Graben
	private static int erkundet;
	private static boolean erkunden;
	private static float erkundWinkel;
	private static boolean grabenLaeuft;
	private static int grabHoehe;
	private static int hindernisse;
	private static BlockPos hindernis;
	// Mehr Mensch
	private static Vec3 schauPunkt;
	private static int sprintLaune;
	private static boolean sprintLust = true;
	private static int blickWechsel;
	private static boolean laubOk;
	private static int scrollZiel = -1;
	private static boolean scrollen;
	// Tastatur: du übernimmst
	private static int uebernahme;
	private static boolean uebernommen;
	// Notfall: hochbauen
	private static int turmStartY;
	private static int turmHoehe = 3;
	/** Steht er auf seinem Kampf-Turm (2–3 Blöcke hoch, Monster kommen nicht hoch)? Dann hier. */
	private static BlockPos turmPlatz;
	private static int turmLeer;
	/** So lange (Ticks) war oben kein Ziel mehr in Reichweite. */
	private static int turmNutzlos;
	private static int turmOhne;
	private static int turmZeit;
	private static int turmPause;

	static void anmelden() {
		net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((d, k) -> d.register(
				net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("holbot").then(
						net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument("was",
								com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
							antworten(starten(Minecraft.getInstance(),
									com.mojang.brigadier.arguments.StringArgumentType.getString(c, "was")));
							return 1;
						}))));
	}

	static boolean aktiv() {
		return aktiv;
	}

	/** Läuft er oder plant er gerade den nächsten Schritt? */
	static boolean beschaeftigt() {
		return aktiv || fortschritt && weiterIn > 0;
	}

	static void geheZu(BlockPos ziel, double nah, String name) {
		Reise.zu(ziel, nah);
		reiseStarten(name);
	}

	// ------------------------------------------------------------------ Start / Stopp

	/** "!hol …". Gibt false zurück, wenn die Nachricht übernommen wurde. */
	static boolean chat(String nachricht) {
		// "! baue", "!hole mir", "!holbot": auch so kommt es an, statt für alle im Chat zu landen
		String n = Reden.glatt(nachricht).replaceFirst("^!\\s+", "!").replaceFirst("(?i)^!(?:hole|hol-?bot)(?= |$)", "!hol").replaceFirst("(?<=\\w)[.!?]+$", "");
		String klein = n.toLowerCase(Locale.ROOT);
		if (klein.matches("!stopp?") && (beschaeftigt() || !Auftraege.leer())) {
			antworten(starten(Minecraft.getInstance(), "stop"));
			return false;
		}
		for (String kurz : new String[] {"!bau", "!baue", "!base", "!stash"}) {
			if (klein.equals(kurz) || klein.startsWith(kurz + " ")) {
				if (Reden.stopp(n.substring(1))) {
					antworten(starten(Minecraft.getInstance(), "stop")); // "!baue nicht weiter"
					return false;
				}
				String wort = klein.substring(1);
				boolean base = wort.matches(".*\\b(base|basis|stash|versteck|bunker)\\b.*") || wort.matches("(bau|baue)( bitte| jetzt)* weiter.*");
				if (!base && Stash.richtung(wort) >= 0 && (wort.matches(".*\\b(haus|hütte|zaubertisch)\\b.*") || Ziel.erkennen(wort) != null)) {
					Bericht.du("Du: " + n);
					String a = Auftraege.ausText(Minecraft.getInstance(), wort); // "!baue ein Haus" ist oben, auch auf einem Server
					Auftraege.merken(wort, a);
					antworten(a);
					return false;
				}
				Bericht.du("Du: " + n);
				String a = Stash.befehl(Minecraft.getInstance(), n.substring(1) + (kurz.startsWith("!bau") && !base ? " base" : klein.equals(kurz) ? " bauen" : ""));
				if (a != null) {
					Auftraege.merken(n.substring(1), a);
					antworten(a);
					return false;
				}
			}
		}
		for (String kurz : new String[] {"!farm", "!jagen", "!verstauen", "!haus"}) {
			if (klein.equals(kurz) || klein.startsWith(kurz + " ")) {
				String a = starten(Minecraft.getInstance(), n.substring(1));
				a = a.startsWith("Diesen Block kenne ich nicht") ? Auftraege.ausText(Minecraft.getInstance(), n.substring(1)) : a;
				Auftraege.merken(n.substring(1), a);
				antworten(a);
				return false;
			}
		}
		if (!n.regionMatches(true, 0, "!hol", 0, 4) || (n.length() > 4 && n.charAt(4) != ' ')) {
			return true;
		}
		String rest = n.substring(4).strip();
		Bericht.du("Du: !hol " + rest);
		if (rest.equalsIgnoreCase("nein")) {
			antworten(BasenSuche.nein() ? "Okay, ich ziehe die Ersatz-Rüstung nicht an." : "Gerade gibt es nichts, wozu ich nein sagen könnte.");
			return false;
		}
		if (Reden.stopp(rest)) {
			antworten(starten(Minecraft.getInstance(), "stop"));
			return false;
		}
		if (!beschaeftigt() && rest.toLowerCase(Locale.ROOT).matches("(?:(?:mach|mache|jetzt|bitte) )*(?:weiter|weiter ?machen)(?: bitte| jetzt)?")) {
			rest = Auftraege.zuletzt != null ? Auftraege.zuletzt : Haus.merk(Minecraft.getInstance()).mitte != null || Stash.merk(Minecraft.getInstance()).weit ? "baue weiter" : rest; // nach dem Stoppen: da weiter, wo er war
		}
		String base = Auftraege.mehrere(rest) ? null : Stash.befehl(Minecraft.getInstance(), rest);
		if (base != null) {
			Auftraege.merken(rest, base);
			antworten(base);
			return false;
		}
		String antwort = Reden.antwort(Minecraft.getInstance(), rest);
		if (antwort != null) {
			antworten(antwort);
			return false;
		}
		if (rest.isEmpty()) {
			antworten("Sag dazu, was ich holen soll, z. B. !hol durchspielen. Alle Befehle stehen in !c");
			return false;
		}
		String text = Auftraege.ausText(Minecraft.getInstance(), rest);
		if (text.startsWith("Diesen Block kenne ich nicht") && rest.split("\\s+").length >= 3) {
			Ki.fragen(Minecraft.getInstance(), "Der Hol-Bot soll das machen: " + rest); // einen ganzen Satz versteht die KI vielleicht
			return false;
		}
		Auftraege.merken(rest, text);
		antworten(text);
		return false;
	}

	/** Startet den Bot. {@code wunsch} z. B. "pickaxe", "steinpickaxe", "starter", "holz 10", "diamanten". */
	static String starten(Minecraft mc, String wunsch) {
		if (!Erlaubt.hier(mc)) {
			return Erlaubt.warumNicht(mc);
		}
		String w = wunsch.toLowerCase(Locale.ROOT).strip();
		if (!intern) {
			fortschritt = false;
			Durchspielen.an = false;
			Durchspielen.netherit = 0;
			Haus.an = false;
			Stash.aus();
			Essen.an = false;
			Ziel.an = false;
			weiterIn = 0;
		}
		Float richtungWort = null;
		java.util.regex.Matcher rm = java.util.regex.Pattern.compile("^(.*?) ?(nach )?(nordwesten|nordwest|nordosten|nordost|südwesten|südwest|"
				+ "südosten|südost|suedwest|suedost|northwest|northeast|southwest|southeast|westen|west|osten|ost|east|norden|nord|north|süden|süd|sued|south)$")
				.matcher(w);
		if (rm.matches() && rm.group(1).matches(".*bas.*")) {
			String r = rm.group(3);
			richtungWort = r.startsWith("nordw") || r.equals("northwest") ? 135F : r.startsWith("nordo") || r.equals("northeast") ? -135F
					: r.matches("(süd|sued)w.*|southwest") ? 45F : r.matches("(süd|sued)o.*|southeast") ? -45F
					: r.startsWith("west") ? 90F : r.startsWith("ost") || r.equals("east") ? -90F
					: r.startsWith("nord") || r.equals("north") ? 180F : 0F;
			w = rm.group(1).strip();
		}
		if (w.matches("((such|suche|find)e? ?(eine )?basen?|basen? ?(suchen|finden)|base|basen|bases?)")) {
			basenRichtung = richtungWort;
			basenWinkel = richtungWort != null ? richtungWort : (float) Mensch.zufall(0, 360);
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Im Kreativ-/Zuschauermodus suche ich keine Basen.";
			}
			basenStarten(true);
			return "Ich suche Basen" + (richtungWort != null ? " Richtung " + rm.group(3) : "") + ": lange Strecken laufen (Boot über Wasser), Base-ESP und Grab-Spuren sind an. Sichere Base: ich grabe mich ein "
					+ "und warte. Spieler in der Nähe: verstecken, kommt er näher: ausloggen (nicht in den 20 s nach einem Kampf). "
					+ "Stoppen: !hol stop";
		}
		String ausflug = Ausflug.starten(mc, w);
		if (ausflug != null) {
			return ausflug;
		}
		// "such Holz", "bring mir 10 Sand", "Kies suchen": nur das Wort selbst zählt
		w = w.replaceFirst("^(?:bitte )?(?:such|find|hol|besorg|sammel|sammle|bring)e? (?:mir |uns )?(?:mal |bitte |jetzt )*(?:ein paar |etwas |bisschen )?(?=\\S)", "")
				.replaceFirst("(?<=\\S) (?:suchen|finden|holen|besorgen|sammeln|abbauen)$", "");
		if (w.matches("(?:\\d+x? )?(?:wasser|water|lava)")) {
			return "Flüssigkeiten kann ich nicht abbauen. Zum Wasser gehen: !hol such wasser. Schwimmen: !hol schwimmen";
		}
		if (w.matches(".*\\b(handel\\w*|trade\\w*|verkauf\\w*|smaragde?|emeralds?)\\b.*") && !w.matches(".*(erz|block|ore).*")) {
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Der Hol-Bot geht nur im Überleben-Modus.";
			}
			Handel.beginnen(mc.player);
			return "Ich handle mit den Dorfbewohnern: verkaufe, was übrig ist (Weizen, Karotten, Stöcke …), und kaufe bessere Ausrüstung, Essen, Enderperlen und Pfeile. "
					+ "Stoppen: !hol stop";
		}
		if (w.matches("(das )?(spiel )?(durchspielen|durchzocken|beat|speedrun|enderdrache|drache|dragon)( (neu|nochmal|von vorne))?( (sicher|gründlich|langsam|mit rüstung))?")) {
			boolean gruendlich = w.matches(".*(sicher|gründlich|langsam|rüstung)");
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Der Hol-Bot geht nur im Überleben-Modus.";
			}
			if (w.matches(".*(neu|nochmal|von vorne).*")) {
				Durchspielen.vergessen(mc);
			} else if (Durchspielen.merk(mc).gewonnen && mc.level.dimension() != net.minecraft.world.level.Level.END) {
				return "Der Enderdrache ist hier schon besiegt, das Spiel ist durchgespielt! Mit \"!hol durchspielen neu\" fange ich noch einmal von vorne an.";
			}
			fortschritt = true;
			Durchspielen.an = true;
			Durchspielen.flott = !gruendlich;
			Fernwaffe.neuerLauf();
			GESPERRT.clear();
			runde = 0;
			weiterIn = 1;
			return (gruendlich ? "Modus \"Durchspielen\" mit voller Ausrüstung: " : "Modus \"Durchspielen\", so schnell es geht und nur mit dem Nötigsten (gründlich: !hol durchspielen sicher): ")
					+ "Ausrüstung, Netherportal, Lohenruten, Enderperlen, Enderaugen, Stronghold, Enderdrache. "
					+ "Ich bin bei " + Durchspielen.stand(mc, mc.player) + ". Sterbe ich oder stoppst du mich, geht es beim nächsten Mal da weiter. "
					+ "Stoppen: !hol stop";
		}
		if (w.matches("(ein |eine )?(haus|base bauen|baue? (eine? )?(base|haus)|haus bauen)( (besser|verbessern|schöner|neu|zaubern|verzaubern|zaubertisch|(dorf)?bewohner|villager|händler|((im|am|beim|neben dem|in einem|in ein) )?dorf( neu)?))?")) {
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Der Hol-Bot geht nur im Überleben-Modus.";
			}
			Haus.bewohner = w.matches(".*(bewohner|villager|händler)");
			boolean dorf = w.contains("dorf") && !Haus.bewohner;
			if (w.endsWith(" neu")) {
				Haus.vergessen(mc);
			} else if (dorf && Haus.merk(mc).mitte != null) {
				return "Du hast hier schon ein Haus. Mit \"!haus dorf neu\" baue ich ein neues neben einem Dorf, das alte bleibt stehen.";
			}
			Haus.dorf = dorf;
			if (dorf && Haus.merk(mc).dorf != null && !mc.player.blockPosition().closerThan(Haus.ort(Haus.merk(mc).dorf), 300)) {
				Haus.merk(mc).dorf = null; // das war ein anderes, weit weg
			}
			fortschritt = true;
			Haus.an = true;
			Haus.merk(mc).zuletzt = System.currentTimeMillis();
			Haus.speichern();
			Haus.feldLaeufe = 0;
			Haus.beetLaeufe = 0;
			hausFehler = 0;
			Haus.bauLaeufe = 0;
			Haus.ernten = 0;
			Haus.neuerLauf();
			Haus.besser = w.matches(".*(besser|verbessern|schöner)");
			Haus.zaubern = w.matches(".*(zaubern|zaubertisch)");
			Zaubern.zuTeuer = 0;
			Zaubern.verzaubert = 0;
			GESPERRT.clear();
			runde = 0;
			weiterIn = 1;
			if (Haus.zaubern) {
				return "Modus \"Haus zaubern\": Steht das Haus noch nicht, baue ich es zuerst. Dann hole ich alles für einen Zaubertisch (Leder, Zuckerrohr, "
						+ "Diamanten, Obsidian), Lapislazuli dazu, und verzaubere deine gute Ausrüstung. Das dauert. Stoppen: !hol stop";
			}
			if (Haus.bewohner) {
				return "Modus \"Dorfbewohner holen\": Steht das Haus noch nicht, baue ich es zuerst. Dann hole ich einen Dorfbewohner aus dem nächsten Dorf: Ich setze ihn in ein Boot und ziehe "
						+ "es an einer Leine nach Hause. Für die Leine brauche ich 5 Fäden. Das kann dauern. Stoppen: !hol stop";
			}
			if (Haus.dorf) {
				return "Modus \"Haus am Dorf\": Ich suche ein Dorf und baue mein Haus daneben. Die Häuser der Dorfbewohner lasse ich ganz. Das kann dauern. Stoppen: !hol stop";
			}
			if (Haus.besser) {
				return "Modus \"Haus besser\": Steht das Haus noch nicht, baue ich es zuerst. Danach Feld, Holzboden, Fackeln rundherum, Fenster, ein Bett, ein Gehege mit Kühen, (mit einem Eimer) ein Zuckerrohrbeet und, wenn schon ein Zaubertisch steht, jedes Mal bis zu 3 Bücherregale. "
						+ "Stoppen: !hol stop";
			}
			return "Modus \"Haus\": Ich hole Holz und Bruchstein, suche einen flachen Platz und baue ein Haus mit Dach, Tür, Kisten, Ofen und "
					+ "Fackeln, dazu ein Weizenfeld. Stoppst du mich, geht es beim nächsten !haus da weiter. Stoppen: !hol stop";
		}
		if (w.matches("(besser|immer besser|fortschritt|endlos|progress|auto)")) {
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Der Hol-Bot geht nur im Überleben-Modus.";
			}
			fortschritt = true;
			GESPERRT.clear();
			runde = 0;
			weiterIn = 1;
			return "Modus \"Immer besser werden\": Ich plane selbst – Holzwerkzeug, Essen, Steinwerkzeug, Eisen holen und "
					+ "schmelzen, Eisenrüstung und -werkzeug, Diamanten, Diamantausrüstung, danach immer weiter Vorräte. "
					+ "Klappt ein Schritt nicht, mache ich erst etwas anderes. Sterbe ich, fange ich neu an. Stoppen: !hol stop";
		}
		if (w.matches("netherit(e)?( \\d+)?")) {
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Der Hol-Bot geht nur im Überleben-Modus.";
			}
			int n = w.matches(".* \\d+") ? Integer.parseInt(w.replaceAll("\\D+", "")) : 1;
			fortschritt = true;
			Durchspielen.an = true;
			Durchspielen.netherit = Math.max(1, Math.min(9, n));
			GESPERRT.clear();
			runde = 0;
			weiterIn = 1;
			return "Ich hole Netherit (" + Durchspielen.netherit + " Barren = " + Durchspielen.netherit * 4 + " antiker Schrott): Ausrüstung bis zur "
					+ "Diamantspitzhacke, Netherportal, im Nether auf Höhe 15 graben, zurück, schmelzen, craften. Das dauert lange. Stoppen: !hol stop";
		}
		String hin = reiseBefehl(mc, w);
		if (hin != null) {
			return hin;
		}
		// "nicht kämpfen", "greif keine Monster an", "wehr dich nicht": das Gegenteil von angreifen
		boolean nichtKaempfen = w.matches(".*\\b(nicht|nie|keine?n?|ohne)\\b.*(kill|töte|toete|kämpf|kaempf|angreif|attack|wehr).*|.*(kill|töte|toete|kämpf|kaempf|greif|attack|wehr)\\w*( \\w+)? (nicht|nie|keine?n?)\\b.*");
		if (nichtKaempfen && w.matches(".*(monster|mobs?\\b|zombie|skelett|spinne|kämpf|kaempf|wehr).*")) {
			Einstellungen.BOT_MONSTER.setzen(0);
			return "Okay, ich kämpfe nicht. Bei Monstern laufe ich weg.";
		}
		// Spieler bekämpfen (PvP): "!hol pvp", "!hol spieler", "!hol spieler Steve", "!hol pvp 3"
		if (w.matches("(pvp|spieler|player|players|spieler töten|spieler toeten)( .*)?")) {
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Der Hol-Bot geht nur im Überleben-Modus.";
			}
			int n = 0;
			String name = null;
			for (String t : wunsch.strip().split("\\s+")) {
				if (t.matches("\\d{1,3}")) {
					n = Integer.parseInt(t);
				} else if (!t.toLowerCase(Locale.ROOT).matches("pvp|spieler|player|players|töten|toeten|kill")) {
					name = t;
				}
			}
			sammelBlock = null;
			DANACH.clear();
			danachVerstauen = false;
			steinSuche = false;
			naechsteSpielerJagd = true;
			spielerName = name;
			jagenStarten(n > 0 ? n : 3);
			return "Hol-Bot kämpft gegen " + (name != null ? name : "Spieler") + " (" + jagdZiel + "x). Verbündete und "
					+ "Kreativ-Spieler lasse ich in Ruhe. Bei wenig Leben esse ich Goldäpfel und nehme ein Totem. Stoppen: !hol stop";
		}
		// Was bei Monstern passieren soll (startet den Bot nicht)
		if (!nichtKaempfen && w.matches(".*(monster|mobs?\\b|zombie|skelett|spinne|kill|töte|toete|töten|toeten|kämpf|kaempf|hau drauf).*")) {
			if (mc.player.isCreative() || mc.player.isSpectator()) {
				return "Der Hol-Bot geht nur im Überleben-Modus.";
			}
			int n = 0;
			for (String t : w.split("\\s+")) {
				if (t.matches("\\d{1,3}")) {
					n = Integer.parseInt(t);
				}
			}
			sammelBlock = null;
			DANACH.clear();
			danachVerstauen = false;
			steinSuche = false;
			naechsteMonsterJagd = true;
			jagenStarten(n > 0 ? n : 5);
			return "Hol-Bot tötet " + jagdZiel + " Monster, die er sieht (Zombies, Skelette, Spinnen …). Creepern weiche ich aus, "
					+ "Endermen und Zombie-Piglins lasse ich in Ruhe. Bei wenig Leben laufe ich weg und esse. Stoppen: !hol stop";
		}
		if (!nichtKaempfen && w.matches(".*(angreif|greif|attack|verteidig|wehr).*")) {
			Einstellungen.BOT_MONSTER.setzen(3);
			return "Ich verteidige mich jetzt gegen Monster und schlage Spieler zurück, die mich angreifen. Vor Creepern und "
					+ "bei wenig Leben laufe ich weg.";
		}
		if (w.matches("(weglaufen|weg|flüchten|fluechten|fliehen|renn weg|lauf weg)")) {
			Einstellungen.BOT_MONSTER.setzen(0);
			return "Bei Monstern laufe ich weg.";
		}
		if (w.matches("(anhalten|warten|halt|stehen bleiben)")) {
			Einstellungen.BOT_MONSTER.setzen(1);
			return "Bei Monstern halte ich an, du kämpfst. Danach mache ich weiter. Ganz aufhören: !hol stop";
		}
		if (w.matches("(weiter|weitermachen|ignorieren|egal)")) {
			Einstellungen.BOT_MONSTER.setzen(2);
			return "Ich mache bei Monstern weiter und laufe nur weg, wenn eins ganz nah ist.";
		}
		if (w.equals("stop") || w.equals("stopp") || w.equals("aus")) {
			boolean liste = !Auftraege.leer();
			Auftraege.leeren();
			if (KreativBau.laeuft()) {
				KreativBau.stoppen(mc);
				return "Bauen gestoppt. Mit !baue eine Stash baut er eine neue.";
			}
			if (!aktiv && weiterIn > 0) {
				return "Modus \"Immer besser werden\" gestoppt.";
			}
			if (!aktiv) {
				return liste ? "Aufträge gestoppt." : "Der Hol-Bot läuft gerade nicht.";
			}
			Bericht.zuletzt(wasMachtEr());
			stoppen(mc, null);
			return "Hol-Bot gestoppt.";
		}
		if (mc.player.isCreative() || mc.player.isSpectator()) {
			return "Der Hol-Bot geht nur im Überleben-Modus.";
		}
		if (w.matches("(?:.* )?(schm[ie]l?z\\w*|brat\\w*|brät\\w*)(?: .*)?")) {
			LocalPlayer ich = mc.player;
			if (!Werkbank.hat(ich, Ofen::schmelzbar)) {
				return "Ich habe nichts dabei, was ich im Ofen schmelzen oder braten kann (rohes Eisen, Gold, Fleisch, Fisch).";
			}
			sammelBlock = null;
			DANACH.clear();
			danachVerstauen = false;
			if (!Werkbank.hat(ich, Ofen::brennstoff)) {
				Auftraege.zuerst("schmelzen");
				return "Mir fehlt etwas zum Heizen, ich hole erst Holz. " + starten(mc, "holz 4");
			}
			schmelzenMitOfen(ich);
			return "Hol-Bot schmilzt und brät alles, was er dabeihat. Stoppen: !hol stop";
		}
		// Einfaches Werkzeug: "steinschwert", "schaufel", "axt" (wenn er noch keine aus Stein hat)
		java.util.regex.Matcher einfach = java.util.regex.Pattern.compile("^(?:.* )?(stein|stone|holz|wooden)?[ _-]?(schwert|sword|axt|axe|schaufel|shovel|hacke|hoe)$").matcher(w);
		if (einfach.matches() && !w.matches(".*(eisen|iron|diam|gold|netherit|kupfer).*")) {
			String e = einfach.group(2), art = e.matches("schwert|sword") ? "_sword" : e.matches("axt|axe") ? "_axe" : e.matches("schaufel|shovel") ? "_shovel" : "_hoe";
			boolean holz = einfach.group(1) != null && einfach.group(1).matches("holz|wooden");
			if (einfach.group(1) != null || stufe(mc.player, art) < 2 || art.equals("_shovel") || art.equals("_hoe")) {
				sammelBlock = null;
				DANACH.clear();
				danachVerstauen = false;
				List<CraftPlan.Wunsch> l = new ArrayList<>();
				if (!holz && besteSpitzhacke(mc.player) < 1) {
					l.add(new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1));
				}
				Item i = BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace((holz ? "wooden" : "stone") + art));
				l.add(new CraftPlan.Wunsch(i, zaehlen(mc.player, s -> s.is(i)) + 1));
				herstellen(l, i.getName(i.getDefaultInstance()).getString());
				return "Hol-Bot macht: " + zielName + ". Stoppen: !hol stop";
			}
		}
		String zielBefehl = Ziel.erkennen(w);
		if (zielBefehl != null && !intern && !(zielBefehl.equals("pickaxe") && besteSpitzhacke(mc.player) < 2)) {
			String schon = Ziel.setzen(mc.player, zielBefehl);
			return schon != null ? schon : zielLos("Ich besorge: " + Ziel.name() + ". Alles, was ich dafür brauche (Werkzeug, Eisen, Ofen …), mache ich selbst.");
		}
		int anzahl = 0;
		for (String t : w.split("\\s+")) {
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
		sammelBlock = null;
		art = Art.SAMMELN;
		danachVerstauen = false;
		DANACH.clear();
		aufgabe = wunsch; // für "weitermachen" nach dem Bau einer neuen Spitzhacke
		steinSuche = false;
		if (w.matches(".*(verstau|einlager|kiste|truhe|fass).*")) {
			String ohne = w.replaceAll("\\b(und|dann|danach|in|die|der|eine|kiste|truhe|fass|verstauen|verstau|einlagern)\\b", " ")
					.replaceAll("\\s+", " ").strip();
			if (ohne.isEmpty()) {
				return verstauenStarten("Ich bringe deine gesammelten Sachen in die nächste Kiste oder das nächste Fass.");
			}
			danachVerstauen = true;
			w = ohne;
		}
		String danach = danachVerstauen ? " Danach bringe ich alles in die nächste Kiste." : "";
		LocalPlayer p = mc.player;
		if (w.matches(".*(starter|holztools|holzwerkzeug|holz werkzeug|holz-werkzeug).*")) {
			herstellen(List.of(new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1), new CraftPlan.Wunsch(Items.WOODEN_SWORD, 1),
					new CraftPlan.Wunsch(Items.WOODEN_AXE, 1), new CraftPlan.Wunsch(Items.WOODEN_SHOVEL, 1)), "Holzwerkzeug");
			if (!intern) {
				DANACH.add(HolBot::essenBesorgen); // im Modus "Immer besser werden" kommt erst das Steinwerkzeug
			}
			return "Hol-Bot macht Holzspitzhacke, -schwert, -axt und -schaufel (an einer Werkbank) und besorgt danach Essen."
					+ danach + " Stoppen: !hol stop";
		}
		if (w.matches(".*(farm|ernt|feld|acker).*")) {
			farmStarten(s -> s.getBlock() instanceof CropBlock c && c.isMaxAge(s), anzahl > 0 ? anzahl : 256);
			return "Hol-Bot erntet reifes Weizen, Karotten, Kartoffeln und Rote Bete und pflanzt neu. Ich springe nicht auf "
					+ "dem Acker." + danach + " Stoppen: !hol stop";
		}
		if (w.matches(".*(pickaxe|spitzhacke|picke|pickel|spitzhaue).*")) {
			if (w.matches(".*(eisen|iron|diamant|diamond|gold|netherit).*")) {
				return "Diese Spitzhacke kann ich nicht einzeln machen. Eisen und Diamant gehen (!hol eisenspitzhacke), für Netherit: !hol netherit 1.";
			}
			boolean stein = w.contains("stein") || w.contains("stone") || besteSpitzhacke(p) >= 1;
			List<CraftPlan.Wunsch> l = new ArrayList<>();
			l.add(new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1));
			if (stein) {
				l.add(new CraftPlan.Wunsch(Items.STONE_PICKAXE, 1));
			}
			if (besteSpitzhacke(p) >= 1) {
				l.remove(0); // Holz hast du schon
			}
			herstellen(l, stein ? "Steinspitzhacke" : "Holzspitzhacke");
			return "Hol-Bot macht eine " + zielName + " (Holz suchen, Werkbank, " + (stein ? "Stein holen, " : "") + "craften)."
					+ danach + " Stoppen: !hol stop";
		}
		if (w.matches(".*(diamant|diamond|dias).*")) {
			if (besteSpitzhacke(p) < 3) {
				return erstEisen(p, "Diamanten", wunsch);
			}
			erzStarten(true, anzahl);
			return "Hol-Bot gräbt eine Treppe bis Höhe -58 und sucht dort Diamanten. " + ehrlich("Diamanten", "die")
					+ danach + " Stoppen: !hol stop";
		}
		if (w.matches("gold(erz)?")) {
			if (besteSpitzhacke(p) < 3) {
				return erstEisen(p, "Gold", wunsch);
			}
			goldStarten(anzahl);
			return "Hol-Bot gräbt bis Höhe -16 und sucht dort Golderz. " + ehrlich("Erz", "das") + "" + danach + " Stoppen: !hol stop";
		}
		if (w.matches("(lapis(lazuli)?|redstone)(erz)?")) {
			boolean lapis = w.startsWith("lapis");
			if (besteSpitzhacke(p) < (lapis ? 2 : 3)) {
				if (!lapis) {
					return erstEisen(p, "Redstone", wunsch);
				}
				Auftraege.zuerst(wunsch);
				return "Für Lapislazuli brauche ich erst eine Steinspitzhacke. " + starten(mc, "steinpickaxe");
			}
			lapisStarten(lapis, anzahl);
			return "Hol-Bot gräbt bis Höhe " + grabHoehe + " und sucht dort " + sammelName + ". " + ehrlich("Erz", "das") + "" + danach + " Stoppen: !hol stop";
		}
		if (w.matches(".*(eisen|iron).*")) {
			int menge = anzahl;
			if (besteSpitzhacke(p) < 2) {
				List<CraftPlan.Wunsch> l = new ArrayList<>();
				if (besteSpitzhacke(p) < 1) {
					l.add(new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1));
				}
				l.add(new CraftPlan.Wunsch(Items.STONE_PICKAXE, 1));
				herstellen(l, "Steinspitzhacke (für Eisen)");
				DANACH.add(() -> erzStarten(false, menge));
				return "Für Eisen mache ich erst eine Steinspitzhacke, dann grabe ich bis Höhe 16 und mache Strip-Mining."
						+ danach + " Stoppen: !hol stop";
			}
			erzStarten(false, anzahl);
			return "Hol-Bot gräbt eine Treppe bis Höhe 16 und sucht Eisen, am liebsten in Höhlen. " + ehrlich("Eisen", "das")
					+ danach + " Stoppen: !hol stop";
		}
		if (w.matches(".*\\b(essen|nahrung|food|futter|brot|weizen)\\b.*") && (!w.contains("jag") || w.matches(".*\\b(nicht|keine?n?|ohne)\\b.*"))) {
			boolean brot = w.matches(".*\\b(brot|weizen)\\b.*");
			Essen.los(anzahl, brot);
			fortschritt = true;
			GESPERRT.clear();
			runde = 0;
			weiterIn = 1;
			return "Okay, ich hole " + (brot ? "Brot" : "Essen") + ": " + (brot ? "reifen Weizen und Heu" : "reife Felder, Heu, Melonen, Beeren und Tiere")
					+ ", und habe ich Knochen, ziehe ich selbst Weizen. " + (anzahl > 0 ? "Ich höre bei " + anzahl + " auf." : "Ich mache weiter, bis das Inventar voll ist oder du stoppst.")
					+ " Stoppen: !hol stop";
		}
		if (w.matches(".*(jag|fleisch|tiere).*")) {
			jagenStarten(anzahl > 0 ? anzahl : 3);
			return "Hol-Bot jagt " + jagdZiel + " Tiere (Kuh, Schwein, Schaf, Huhn, Hase). Babys und Tiere mit Namen lasse ich "
					+ "in Ruhe. Sehe ich keine, gehe ich nach oben und laufe herum." + danach + " Stoppen: !hol stop";
		}
		sammelName = w;
		Predicate<BlockState> pr = blockFinden(w);
		if (pr == null) {
			return "Diesen Block kenne ich nicht: " + wunsch + " (Minecraft-Name wie dirt, sand, oak_log oder holz, stein)";
		}
		sammelBlock = pr;
		steinSuche = w.matches("(stein|stone|bruchstein|cobblestone|cobble)");
		sammelZiel = Math.max(1, Math.min(256, anzahl > 0 ? anzahl : 16));
		zielName = sammelZiel + "x " + sammelName;
		beginnen();
		return "Hol-Bot holt " + zielName + "." + danach + " Bei Monstern: " + MONSTER_MODI[Einstellungen.BOT_MONSTER.wert()]
				+ " (ändern: Rechtsklick auf die Kachel). Stoppen: !hol stop";
	}

	private static String erstEisen(LocalPlayer p, String wofuer, String wunsch) {
		if (intern) {
			return "Für " + wofuer + " brauche ich eine Eisenspitzhacke.";
		}
		Ziel.eisenspitzhacke(p, wunsch);
		return zielLos("Für " + wofuer + " brauche ich eine Eisenspitzhacke. Die mache ich zuerst, danach hole ich " + wofuer + ".");
	}

	/** Plant wie bei "Immer besser werden", bis das {@link Ziel} erreicht ist. */
	private static String zielLos(String text) {
		fortschritt = true;
		GESPERRT.clear();
		runde = 0;
		weiterIn = 1;
		return text + " Das kann etwas dauern. Stoppen: !hol stop";
	}

	/** Alle Crafting-Rezepte: vom eingebauten Server, auf anderen Servern aus den Spieldateien. */
	private static Map<Item, java.util.List<net.minecraft.world.item.crafting.CraftingRecipe>> rezepte(Minecraft mc) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server != null) {
			return server.submit(() -> CraftPlan.rezepte(server)).join();
		}
		return CraftPlan.rezepteAusDateien(mc.level.registryAccess());
	}

	/** Für die KI: ein Item craften wie ein Mensch (Inventar oder Werkbank, Holz/Stein selbst holen). */
	static String craftenStarten(Minecraft mc, String name, int anzahl) {
		if (!Erlaubt.hier(mc)) {
			return Erlaubt.warumNicht(mc);
		}
		if (mc.player.isCreative() || mc.player.isSpectator()) {
			return "Craften wie ein Mensch geht nur im Überleben-Modus.";
		}
		Item item = CraftPlan.finden(rezepte(mc), name);
		if (item == null) {
			return "Kein Rezept gefunden für: " + name;
		}
		int n = Math.max(1, Math.min(64, anzahl));
		int schon = zaehlen(mc.player, s -> s.is(item));
		art = Art.SAMMELN;
		danachVerstauen = false;
		DANACH.clear();
		herstellen(List.of(new CraftPlan.Wunsch(item, schon + n)), n + "x " + itemName(item));
		return "Ich crafte jetzt " + zielName + " wie ein Mensch (Inventar oder Werkbank). Fehlt Holz oder Stein, hole ich es selbst.";
	}

	/** "!hol geh 100 -200", "!hol geh 100 64 -200" oder "!hol lauf nach westen 300". null = war kein Geh-Befehl. */
	private static String reiseBefehl(Minecraft mc, String w) {
		var m = java.util.regex.Pattern.compile("(?:flieg|fliege|geh|gehe|lauf|laufe|reise|goto)(?: (?:zu|nach|bis))? (.+)").matcher(w);
		if (!m.matches()) {
			return null;
		}
		if (mc.player.isCreative() || mc.player.isSpectator()) {
			return "Der Hol-Bot geht nur im Überleben-Modus.";
		}
		String rest = m.group(1).replace(',', ' ').replaceAll("\\s+", " ").strip();
		BlockPos hier = mc.player.blockPosition();
		var z = java.util.regex.Pattern.compile("(-?\\d{1,8}) (?:(-?\\d{1,4}) )?(-?\\d{1,8})").matcher(rest);
		if (z.matches()) {
			int x = Integer.parseInt(z.group(1)), zz = Integer.parseInt(z.group(3));
			if (z.group(2) != null) {
				int y = Integer.parseInt(z.group(2));
				Reise.zu(new BlockPos(x, y, zz), 1.5);
				reiseStarten(x + " " + y + " " + zz);
			} else {
				Reise.zuXZ(x, zz, 2);
				reiseStarten(x + " " + zz);
			}
		} else {
			var r = java.util.regex.Pattern.compile("(nord|norden|north|süd|süden|sued|sueden|south|ost|osten|east|west|westen)(?: (\\d{1,6}))?(?: ?(?:m|meter|blöcke|bloecke|blocks))?")
					.matcher(rest);
			if (!r.matches()) {
				return "Wohin? z. B. !hol geh 100 -200, !hol geh 100 64 -200 oder !hol geh westen 300";
			}
			int weit = r.group(2) == null ? 200 : Integer.parseInt(r.group(2));
			char c = r.group(1).charAt(0);
			int x = hier.getX() + (c == 'o' || c == 'e' ? weit : c == 'w' ? -weit : 0);
			int zz = hier.getZ() + (c == 's' ? weit : c == 'n' ? -weit : 0);
			Reise.zuXZ(x, zz, 3);
			reiseStarten(weit + " Blöcke nach " + r.group(1));
		}
		return "Ich gehe zu " + zielName + ". Ich laufe, springe, schwimme, baue Brücken und grabe mich durch, wenn es sein muss. "
				+ "Stoppen: !hol stop";
	}

	// ------------------------------------------------------------------ Einzelne Schritte (Durchspielen)

	/** Eine Aufgabe mit eigenem Ablauf. Kämpfen, Essen und Notfälle erledigt weiter der Bot selbst. */
	interface Schritt {
		/** null = läuft noch, "" oder ein Text = fertig, Text mit "!" vorne = ging nicht. */
		String tick(Minecraft mc, LocalPlayer p, ClientLevel level);

		/** Nach einem Kampf, Essen …: von hier neu planen. */
		/** Geht allem anderen vor (z. B. einer Gefahr ausweichen). true = hat gesteuert. */
		default boolean vorrang(Minecraft mc, LocalPlayer p) {
			return false;
		}

		default void unterbrochen() {
		}

		/** Für die Anzeige. */
		String was();

		/** Kämpft er bei diesem Schritt selbst (dann hält sich der Bot bei Monstern zurück)? */
		default boolean selbstKaempfen() {
			return false;
		}
	}

	private static Schritt schritt;

	/** Das kommt gleich nach dem laufenden Auftrag. */
	static void danach(Runnable r) {
		DANACH.add(r);
	}

	static void schrittStarten(String name, Schritt s) {
		art = Art.SCHRITT;
		schritt = s;
		sammelBlock = null;
		sammelName = name;
		steinSuche = false;
		zielName = name;
		beginnen();
	}

	/** Eine versteckte Base bauen ({@link Stash}). */
	static void baseStarten() {
		starten(Minecraft.getInstance(), "stop");
		fortschritt = true;
		Stash.an = true;
		GESPERRT.clear();
		runde = 0;
		weiterIn = 1;
	}

	/** Beim Einkaufen und Teleportieren klickt er selbst in den Menüs vom Server. */
	private static boolean serverMenue(Minecraft mc, LocalPlayer p) {
		if (!aktiv || art != Art.SCHRITT || !Stash.an && !(schritt instanceof Beute) || schritt == null || mc.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen) {
			return false;
		}
		if (!(schritt instanceof Einkauf) && !(schritt instanceof Beute) && !Stash.reist(schritt)) {
			return false;
		}
		schrittTick(mc, p);
		return true;
	}

	private static void schrittTick(Minecraft mc, LocalPlayer p) {
		String r = schritt.tick(mc, p, (ClientLevel) p.level());
		if (r == null || !aktiv || art != Art.SCHRITT) {
			return;
		}
		Reise.stopp();
		mc.options.keyShift.setDown(false);
		if (r.startsWith("GESCHAFFT!") || r.startsWith("SCHLUSS! ")) { // SCHLUSS: auch fertig, aber es hat nicht geklappt
			Durchspielen.an = false; // Spiel durchgespielt (oder Haus fertig): nichts mehr planen
			Haus.an = false;
			Stash.aus();
			Essen.an = false;
			Ziel.an = false;
			fortschritt = false;
			stoppen(mc, r.startsWith("SCHLUSS! ") ? r.substring(9) : r);
		} else if (r.startsWith("!")) {
			stoppen(mc, r.substring(1));
		} else {
			fertig(mc, r.isEmpty() ? "Geschafft: " + zielName : r);
		}
	}

	static void reiseStarten(String name) {
		art = Art.REISE;
		danachVerstauen = false;
		DANACH.clear();
		reiseZiel = Reise.ziel();
		sammelBlock = null;
		sammelName = "Ziel";
		steinSuche = false;
		zielName = name;
		beginnen();
	}

	private static Reise.Ziel reiseZiel;
	private static int nachtPause = -9999;

	private static void reisen(Minecraft mc, LocalPlayer p) {
		if (Reise.unterwegs()) {
			reiseZiel = Reise.ziel();
		} else if (reiseZiel != null && !reiseZiel.da(p.getBlockX(), p.getBlockY(), p.getBlockZ())) {
			Reise.starten(reiseZiel); // etwas anderes hat den Weg abgebrochen: das heißt nicht, dass er da ist
		}
		switch (Reise.tick(mc, p)) {
			case LAEUFT -> {
			}
			case DA -> {
				tastenLos(mc);
				fertig(mc, "Fertig: Ich bin da (" + zielName + ").");
			}
			case KEIN_WEG -> stoppen(mc, "Gestoppt: Ich finde keinen Weg zu " + zielName + (Reise.fehltBau
					? ". Mir fehlen Blöcke zum Bauen (z. B. Bruchstein oder Erde)." : "."));
		}
	}

	static void herstellen(List<CraftPlan.Wunsch> l, String name) {
		art = Art.HERSTELLEN;
		wuensche = new ArrayList<>(l);
		zielName = name;
		sammelBlock = null;
		sammelName = "";
		beginnen();
	}

	static void erzStarten(boolean diamant, int anzahl) {
		art = Art.ERZ;
		sammelBlock = diamant ? s -> s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE) || nebenbeiErz(s)
				: s -> s.is(Blocks.IRON_ORE) || s.is(Blocks.DEEPSLATE_IRON_ORE) || nebenbeiErz(s);
		sammelName = diamant ? "Diamanterz" : "Eisenerz";
		sammelZiel = Math.max(1, Math.min(64, anzahl > 0 ? anzahl : diamant ? 3 : 8));
		grabHoehe = diamant ? -58 : 16;
		zielName = sammelZiel + "x " + sammelName;
		beginnen();
	}

	/** So viel Kohle reicht: sechs Stück schmelzen 48 Eisen. Fürs Haus und Durchspielen mehr, wegen der Fackeln. */
	private static int kohleGenug() {
		return Haus.an || Stash.an ? 32 : Durchspielen.an && !Durchspielen.nurNoetig() ? 16 : 6;
	}

	/** Kohle nimmt er beim Graben nebenbei mit (zählt nicht zum Ziel), im Durchspielen-Modus auch Eisen auf Vorrat. */
	private static boolean nebenbeiErz(BlockState s) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || !fortschritt || "Kohleerz".equals(sammelName)) {
			return false;
		}
		if (Haus.an && Haus.zaubern && (s.is(Blocks.LAPIS_ORE) || s.is(Blocks.DEEPSLATE_LAPIS_ORE)) && zaehlen(p, x -> x.is(Items.LAPIS_LAZULI)) < 16) {
			return true;
		}
		// Gold für die Goldstiefel gleich mitnehmen, sonst muss er dafür später nochmal hinunter
		if (Durchspielen.an && (s.is(Blocks.GOLD_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE)) && besteSpitzhacke(p) >= 3
				&& zaehlen(p, x -> x.is(Items.RAW_GOLD) || x.is(Items.GOLD_INGOT)) < 4 && !Werkbank.hat(p, x -> x.is(Items.GOLDEN_BOOTS))) {
			return true;
		}
		return (s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE)) && zaehlen(p, x -> x.is(Items.COAL)) + serie < kohleGenug();
	}

	/** Kohle zum Schmelzen, wenn er schon unten ist. */
	static void kohleErz(int anzahl) {
		art = Art.ERZ;
		sammelBlock = s -> s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE);
		sammelName = "Kohleerz";
		sammelZiel = Math.max(1, anzahl);
		grabHoehe = Math.max(8, Minecraft.getInstance().player.getBlockY());
		zielName = sammelZiel + "x " + sammelName;
		beginnen();
	}

	/** Golderz: in der Oberwelt am häufigsten bei Höhe -16. */
	static void goldStarten(int anzahl) {
		art = Art.ERZ;
		sammelBlock = s -> s.is(Blocks.GOLD_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE);
		sammelName = "Golderz";
		sammelZiel = Math.max(1, Math.min(64, anzahl > 0 ? anzahl : 4));
		grabHoehe = -16;
		zielName = sammelZiel + "x " + sammelName;
		beginnen();
	}

	/** Lapis: am häufigsten bei Höhe 0, Redstone ganz unten. */
	static void lapisStarten(boolean lapis, int anzahl) {
		art = Art.ERZ;
		sammelBlock = lapis ? s -> s.is(Blocks.LAPIS_ORE) || s.is(Blocks.DEEPSLATE_LAPIS_ORE) : s -> s.is(Blocks.REDSTONE_ORE) || s.is(Blocks.DEEPSLATE_REDSTONE_ORE);
		sammelName = lapis ? "Lapiserz" : "Redstone-Erz";
		sammelZiel = Math.max(1, Math.min(64, anzahl > 0 ? anzahl : 4));
		grabHoehe = lapis ? 0 : -58;
		zielName = sammelZiel + "x " + sammelName;
		beginnen();
	}

	/** Antiker Schrott: im Nether am häufigsten bei Höhe 15. */
	static void schrottStarten(int anzahl) {
		art = Art.ERZ;
		sammelBlock = s -> s.is(Blocks.ANCIENT_DEBRIS);
		sammelName = "Antiker Schrott";
		sammelZiel = Math.max(1, anzahl);
		grabHoehe = 15;
		zielName = sammelZiel + "x " + sammelName;
		beginnen();
	}

	/** Für Federn. */
	static void huehnerStarten(int anzahl) {
		naechsteHuehner = true;
		jagenStarten(anzahl);
	}

	static void schafeStarten(int anzahl) {
		naechsteSchafe = true;
		jagenStarten(anzahl);
	}

	static void monsterStarten(int anzahl) {
		naechsteMonsterJagd = true;
		jagenStarten(anzahl);
	}

	static void jagenStarten(int anzahl) {
		art = Art.JAGEN;
		jagdZiel = Math.max(1, Math.min(32, anzahl));
		zielName = jagdZiel + (naechsteSpielerJagd ? " Spieler" : naechsteMonsterJagd ? " Monster" : " Tiere");
		sammelName = naechsteSpielerJagd ? "Spieler" : naechsteMonsterJagd ? "Monster" : "Tier";
		beginnen();
	}

	static void farmStarten(Predicate<BlockState> was, int anzahl) {
		art = Art.FARM;
		sammelBlock = was;
		sammelName = "reifes Getreide";
		sammelZiel = Math.max(1, Math.min(256, anzahl));
		zielName = "Ernte";
		beginnen();
	}

	/** Nach dem Holzwerkzeug: Brot (wenn reifer Weizen zu sehen ist) und Tiere jagen. */
	private static void essenBesorgen() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) {
			return;
		}
		int weizen = 0;
		BlockPos mitte = p.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(mitte.offset(-16, -4, -16), mitte.offset(16, 4, 16))) {
			BlockState s = p.level().getBlockState(pos);
			if (s.is(Blocks.WHEAT) && s.getBlock() instanceof CropBlock c && c.isMaxAge(s) && Sicht.sichtbar(p.level(), p, pos)) {
				weizen++;
			}
		}
		DANACH.addFirst(() -> jagenStarten(3));
		if (weizen + zaehlen(p, s -> s.is(Items.WHEAT)) >= 3) {
			DANACH.addFirst(() -> herstellen(List.of(new CraftPlan.Wunsch(Items.BREAD, zaehlen(p, s -> s.is(Items.BREAD)) + 1)), "Brot"));
			if (zaehlen(p, s -> s.is(Items.WHEAT)) < 3) {
				farmStarten(s -> s.is(Blocks.WHEAT) && s.getBlock() instanceof CropBlock c && c.isMaxAge(s), 3 - zaehlen(p, s -> s.is(Items.WHEAT)));
				melden("Hier wächst reifer Weizen: ich ernte 3 und backe Brot, danach jage ich.", false);
				return;
			}
		}
		DANACH.poll().run();
	}

	/** Seit wann der jetzige Teil-Auftrag läuft. */
	private static int begonnen;

	private static void beginnen() {
		begonnen = Minecraft.getInstance().player == null ? 0 : Minecraft.getInstance().player.tickCount;
		if (art == Art.ERZ) {
			grabHoehe = Zuschauen.hoehe(sammelName, grabHoehe);
		}
		monsterJagd = naechsteMonsterJagd;
		naechsteMonsterJagd = false;
		nurSchafe = naechsteSchafe;
		naechsteSchafe = false;
		nurHuehner = naechsteHuehner;
		naechsteHuehner = false;
		spielerJagd = naechsteSpielerJagd;
		naechsteSpielerJagd = false;
		abgebaut = 0;
		nachgezaehlt = 0;
		erzVorher = erzImRucksack(Minecraft.getInstance().player);
		letzterFund = -1;
		umgezogen = 0;
		erlegt = 0;
		verstaut = 0;
		craftFehler = 0;
		erkundet = 0;
		grabenLaeuft = false;
		ausgraben = false;
		hoehlenPlan = null;
		hoehlenLeer = 0;
		// (nur bei Erz: die Spitzhacke zwischendurch zählt nicht, sonst liefe er danach in dieselbe leere Höhle zurück)
		if (art == Art.ERZ && !java.util.Objects.equals(hoehlenFuer, sammelName) || System.currentTimeMillis() - hoehlenSeit > 20 * 60_000L) {
			// Neuer Auftrag. Zieht er beim selben nur um, weiß er noch, wo er überall schon geschaut hat
			hoehlenFuer = sammelName;
			hoehlenSeit = System.currentTimeMillis();
			HOEHLEN_WAR.clear();
			hoehlenZiel = null;
			HOEHLEN_WEG.clear();
			hoehlenLauf = 0;
			laufRichtung = null;
			flacheHoehlen = 0;
			hoehlenTiefste = 999;
			Gehoer.vergessen();
		}
		Flug.landen(); // fliegt er noch zum alten Ziel: hier runter
		nebenJagd = false;
		UNERREICHBAR.clear();
		VERSCHONT.clear();
		wartetAufDich = false;
		kampfTicks = 0;
		turmPlatz = null;
		fliehTicks = 0;
		grabFehler = 0;
		nachObenVersuche = 0;
		nachObenStarts = 0;
		trockenVersuche = 0;
		nachOben = false;
		neuSuchen();
		schlussText = null;
		aktiv = true;
		startSortieren = true; // sobald kein Fenster (z. B. der Chat) mehr offen ist
		if (Boolean.getBoolean("holbot.debug") && Minecraft.getInstance().level != null) {
			var r = CraftPlan.rezepteAusDateien(Minecraft.getInstance().level.registryAccess());
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HB dateirezepte={} holzspitzhacke={} brot={}", r.size(),
					r.containsKey(Items.WOODEN_PICKAXE), r.containsKey(Items.BREAD));
		}
	}

	/** Beim Start einmal die Hotbar ordnen: 1 Schwert, 2 Axt, 3 Spitzhacke, 8 Blöcke, 9 Wasser. */
	private static boolean startSortieren;
	private static boolean sortiertNur;

	private static String verstauenStarten(String text) {
		art = Art.VERSTAUEN;
		sammelBlock = s -> s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST) || s.is(Blocks.BARREL);
		sammelName = "Kiste";
		zielName = "Verstauen";
		danachVerstauen = false;
		beginnen();
		return text + " Werkzeug, Waffen, Rüstung, Essen, Eimer und Fackeln behalte ich.";
	}

	/** Der Name vom laufenden Schritt, so wie er auch im Bericht steht. */
	private static String auftragName() {
		return fortschritt ? fortSchritt : zielName;
	}

	/** Du hast ihn von diesem Stück weggebracht: bei diesem Auftrag nicht noch einmal versuchen. */
	static void auslassen(BlockPos b) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != null && sammelBlock != null && sammelBlock.test(level.getBlockState(b))) {
			UNERREICHBAR.add(b);
			Lernen.unerreicht(b);
		}
	}

	/** Auftrag erledigt: nächster Teil, verstauen oder fertig melden. */
	private static void fertig(Minecraft mc, String text) {
		Zuschauen.geschafft(auftragName());
		if (!DANACH.isEmpty()) {
			melden(text, false);
			DANACH.poll().run();
			return;
		}
		if (danachVerstauen) {
			melden(text + " Jetzt bringe ich alles in die Kiste.", true);
			verstauenStarten("");
			return;
		}
		// Zum Schluss die Hotbar ordnen (z. B. neue Steinspitzhacke auf Platz 3), dann fertig melden
		if (schlussText == null && mc.player != null && !blockiert(mc) && Werkbank.sortieren(mc.player)) {
			schlussText = text;
			return;
		}
		schlussText = null;
		stoppen(mc, null);
		melden(text, !fortschritt);
		if (fortschritt) {
			Gemerkt.geschafft(fortSchritt);
			Tempo.geschafft(fortSchritt);
			weiterIn = eilig() ? Mensch.ticks(3, 8) : Mensch.ticks(30, 70); // kurz durchatmen, dann der nächste Schritt
		}
	}

	/** Gesetzt, während er am Ende noch die Hotbar ordnet. */
	private static String schlussText;

	/** Wie oft er bei diesem Auftrag schon woanders neu angefangen hat. */
	private static int umgezogen;

	/**
	 * Ein klarer Auftrag ("!hol eisen 8") wird nicht nach dem ersten Problem aufgegeben: Er geht ein Stück weiter und macht dort weiter, wo er
	 * war. false = darf oder soll er hier nicht (Modus mit eigenem Plan, zu oft probiert, anderer Auftrag).
	 */
	private static boolean dranbleiben(String grund) {
		if (fortschritt || intern || umgezogen >= 8 || spielerJagd || monsterJagd || art != Art.ERZ && art != Art.SAMMELN && art != Art.JAGEN
				|| grund.matches(".*(Spitzhacke|gestorben|Fehler|Kreativ|Werkzeug).*")) {
			return false;
		}
		Art a = art;
		Predicate<BlockState> was = sammelBlock;
		String name = sammelName, ziel = zielName;
		int menge = sammelZiel, hoehe = grabHoehe, jagd = jagdZiel, hab = abgebaut, tot = erlegt, nr = umgezogen + 1, vorher = erzVorher;
		boolean stein = steinSuche;
		melden(grund.replace("Gestoppt: ", "") + " Ich gehe woanders hin und mache dort weiter.", false);
		Reise.stopp();
		Sicht.loslassen(Minecraft.getInstance());
		tastenLos(Minecraft.getInstance());
		DANACH.addFirst(() -> {
			art = a;
			sammelBlock = was;
			sammelName = name;
			zielName = ziel;
			sammelZiel = menge;
			grabHoehe = hoehe;
			jagdZiel = jagd;
			steinSuche = stein;
			beginnen();
			abgebaut = hab;
			erzVorher = vorher;
			erlegt = tot;
			umgezogen = nr;
		});
		schrittStarten("Umziehen", new Umziehen());
		return true;
	}

	static void stoppen(Minecraft mc, String grund) {
		if (aktiv && grund != null && grund.startsWith("Gestoppt: ") && dranbleiben(grund)) {
			return;
		}
		if (grund != null && grund.startsWith("Gestoppt")) {
			Bericht.fehler(fortschritt ? fortSchritt : zielName, grund.replaceFirst("^Gestoppt: ", ""));
		}
		aktiv = false;
		basenLauf = false;
		Boot.abbrechen(mc);
		Werkbank.abbrechen(mc);
		Ofen.abbrechen(mc);
		Schutz.abbrechen(mc);
		Duenger.abbrechen();
		Reise.stopp();
		Flug.stopp();
		mc.options.keyShift.setDown(false);
		if (fortschritt && grund != null && mc.level != null) {
			// Schritt ging nicht: eine Weile sperren und mit etwas anderem weitermachen
			GESPERRT.put(fortSchritt, mc.level.getGameTime() + Gemerkt.gingNicht(fortSchritt, 20 * (grund.contains("nur Luft") || grund.contains("Ofen ließ sich nicht hinstellen") ? 15 : Durchspielen.an ? 45 : 180)));
			weiterIn = 60;
			if (grund.startsWith("Gestoppt: ") && !grund.contains("gestorben") && !grund.contains("Fehler")) {
				grund = "Das ging gerade nicht (" + grund.substring(10).replaceAll("[.!]$", "") + "). Ich mache erst etwas anderes.";
			}
		}
		sortiertNur = false;
		Sicht.loslassen(mc);
		tastenLos(mc);
		if (phase == Phase.KISTE && mc.player != null && mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) {
			mc.player.closeContainer();
		}
		phase = Phase.SUCHEN;
		DANACH.clear();
		if (grund != null) {
			melden(grund, true);
		}
	}

	/** Antwort auf etwas, das du geschrieben hast: immer zeigen. */
	static void antworten(String text) {
		zeigen(text, false);
	}

	/** Zwischenmeldungen ({@code wichtig} = false) nur, wenn er sagen soll, was er macht. */
	static void melden(String text, boolean wichtig) {
		if (wichtig || Einstellungen.BOT_ANZEIGE.an()) {
			zeigen(text, wichtig);
		} else if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("Hol-Bot] (still) {}", text);
		}
	}

	private static void zeigen(String text, boolean wichtig) {
		Skripte.nachricht(Component.literal("[Hol-Bot] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(text).withStyle(wichtig ? ChatFormatting.YELLOW : ChatFormatting.WHITE)));
	}

	private static String zuletztOben = "";

	/** Kurz, was der Bot gerade macht (für das Bot-Fenster in der Freecam). */
	static String wasMachtEr() {
		return zuletztOben.isEmpty() ? "Hol-Bot" : zuletztOben;
	}

	static void oben(LocalPlayer p, String text, ChatFormatting farbe) {
		zuletztOben = text;
		if (Einstellungen.BOT_ANZEIGE.an()) {
			p.sendOverlayMessage(Component.literal("Hol-Bot: " + text).withStyle(farbe));
		}
	}

	/** Vom Bot selbst abgebaut (für das Zählen beim Graben). */
	static void blockAbgebaut(BlockState state) {
		if (!aktiv) {
			return;
		}
		boolean gesucht = sammelBlock != null && (art == Art.SAMMELN || art == Art.ERZ) && sammelBlock.test(state) && !(art == Art.ERZ && nebenbeiErz(state));
		// Was du holst, während du steuerst, zählt mit: sonst holt er danach noch einmal genauso viel
		if (gesucht && (phase == Phase.GRABEN || uebernahme > 0)) {
			abgebaut++;
			erzHatte += uebernahme > 0 ? 1 : 0; // dein Fund, nicht seiner (für Tempo)
		}
		Zuschauen.abgebaut(Minecraft.getInstance().player, gesucht);
	}

	// ------------------------------------------------------------------ Tastatur: du übernimmst

	static boolean physisch(Minecraft mc, KeyMapping k) {
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(k);
		if (key.getType() == InputConstants.Type.MOUSE) {
			return org.lwjgl.glfw.GLFW.glfwGetMouseButton(mc.getWindow().handle(), key.getValue()) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
		}
		return key.getType() == InputConstants.Type.KEYSYM && key.getValue() > 0
				&& InputConstants.isKeyDown(mc.getWindow(), key.getValue());
	}

	/** So weit (Grad) hast du die Maus gerade bewegt; klingt jeden Tick ab, damit ein Wackler am Tisch nicht zählt. */
	private static double maus;

	/** Deine eigene Mausbewegung (die vom Bot kommt hier nicht vorbei). */
	public static void mausBewegt(double dx, double dy) {
		maus = Math.min(40, maus + (Math.abs(dx) + Math.abs(dy)) * 0.15);
	}

	private static boolean duDrueckst(Minecraft mc) {
		if (Freecam.aktiv() && !Freecam.steuertFigur()) {
			return false; // mit Freecam steuerst du die Kamera, nicht die Figur
		}
		return mc.gui.screen() == null && (maus > 4 || physisch(mc, mc.options.keyAttack)) || physisch(mc, mc.options.keyUp) || physisch(mc, mc.options.keyDown) || physisch(mc, mc.options.keyLeft)
				|| physisch(mc, mc.options.keyRight) || physisch(mc, mc.options.keyJump) || physisch(mc, mc.options.keyShift)
				|| (mc.gui.screen() == null && physisch(mc, mc.options.keyUse)); // du isst oder benutzt selbst etwas
	}

	/** Alle Bewegungstasten so, wie du sie gerade wirklich drückst. */
	private static void tastenWieDu(Minecraft mc) {
		for (KeyMapping k : new KeyMapping[] {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight,
				mc.options.keyJump, mc.options.keyShift, mc.options.keySprint}) {
			k.setDown(physisch(mc, k));
		}
		mc.options.keyUse.setDown(physisch(mc, mc.options.keyUse));
		if (mc.gui.screen() == null) {
			mc.options.keyAttack.setDown(physisch(mc, mc.options.keyAttack));
		}
	}

	// ------------------------------------------------------------------ Jeden Tick

	private static boolean kante;

	/** So viele Ticks passt er nach dem Ende noch auf, dass er nicht von einer Kante rutscht. */
	private static int nachlauf;
	private static boolean geht;

	/** Steht er so weit über die Kante hinaus, dass unter seiner Mitte tief nichts oder Lava ist? */
	/** Solange ein Schritt das jeden Tick setzt, darf er über die Kante (Sprung ins Endportal). */
	static int springtHinein = -100;

	/** Unter seiner Mitte geht es tief hinunter: ihn trägt nur noch die Kante des Nachbarblocks. */
	static boolean haengtUeber(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		for (int i = 1; i <= 4; i++) {
			BlockPos b = BlockPos.containing(p.getX(), p.getY() + 0.1 - i, p.getZ());
			if (level.getBlockState(b).getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
				return true;
			}
			if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Der Bot ist genau an der Kante fertig geworden: schleichend zurück auf den Block, der ihn trägt. true = noch dabei. */
	private static boolean zurueckVonKante(Minecraft mc, LocalPlayer p) {
		boolean selbst = physisch(mc, mc.options.keyUp) || physisch(mc, mc.options.keyDown) || physisch(mc, mc.options.keyLeft) || physisch(mc, mc.options.keyRight)
				|| physisch(mc, mc.options.keyJump);
		Vec3 halt = null;
		if (p != null && p.isAlive() && !selbst && p.onGround() && !p.isInWater() && !p.getAbilities().flying && haengtUeber(p)) {
			ClientLevel level = (ClientLevel) p.level();
			for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-1, -1, -1), p.blockPosition().offset(1, -1, 1))) {
				Vec3 m = new Vec3(b.getX() + 0.5, p.getY(), b.getZ() + 0.5);
				if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty() && (halt == null || m.distanceToSqr(p.position()) < halt.distanceToSqr(p.position()))) {
					halt = m;
				}
			}
		}
		if (halt == null || nachlauf <= 0) {
			if (geht) {
				geht = false;
				tastenWieDu(mc);
			}
			return false;
		}
		geht = true;
		Vec3 zu = halt.subtract(p.position());
		Vec3 r = Vec3.directionFromRotation(0, p.getYRot());
		double vor = zu.x * r.x + zu.z * r.z, links = zu.x * r.z - zu.z * r.x;
		mc.options.keyShift.setDown(true);
		mc.options.keyUp.setDown(vor > 0.15);
		mc.options.keyDown.setDown(vor < -0.15);
		mc.options.keyLeft.setDown(links > 0.15);
		mc.options.keyRight.setDown(links < -0.15);
		return true;
	}

	/** Nach jedem Tick: rutscht er gerade (ohne festen Weg) auf einen Abgrund oder Lava zu, schleicht er. */
	private static void kante(Minecraft mc) {
		LocalPlayer p = mc.player;
		Endermen.tick(p);
		Mensch.wegschauen(p);
		if (aktiv) {
			nachlauf = 30;
		} else if (nachlauf > 0) {
			nachlauf--;
			if (zurueckVonKante(mc, p)) {
				return;
			}
		}
		if (aktiv && p != null && p.onGround() && uebernahme <= 0 && !mc.options.keyJump.isDown() && !Reise.unterwegs() && p.level().getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) {
			mc.options.keyShift.setDown(true); // auf Magma nur geduckt stehen, sonst verbrennt er sich die Füße
			kante = true;
			return;
		}
		if (!aktiv || p == null || uebernahme > 0 || Math.abs(p.tickCount - springtHinein) < 5 || !p.onGround() || p.isInWater() || p.getAbilities().flying || Stellung.rennt(p) && !Reise.unterwegs()) {
			return;
		}
		boolean kampf = BotKampf.gerade(p);
		if (Reise.unterwegs() && !kampf) {
			// Der Weg passt selbst auf. Nur wenn er an der Kante steht und noch überlegt, hält er sich fest
			if (!mc.options.keyUp.isDown() && !mc.options.keyJump.isDown() && !mc.options.keyShift.isDown() && !Reise.brueckt(p) && haengtUeber(p)) {
				kante = true;
				mc.options.keyShift.setDown(true);
			}
			return;
		}
		if (!kampf && geplantRunter(p)) {
			return; // der Weg führt genau hier hinunter: nicht schleichend an der Kante hängen bleiben
		}
		Vec3 v = new Vec3(p.getDeltaMovement().x, 0, p.getDeltaMovement().z);
		// Beim Hüpfen zählt, wohin er springt: Ist hinter der Stufe ein Loch, lieber nicht
		if (mc.options.keyJump.isDown() && mc.options.keyUp.isDown() && !spielerJagd && !rennt && phase != Phase.FLIEHEN) {
			Vec3 r = Vec3.directionFromRotation(0, p.getYRot());
			ClientLevel level = (ClientLevel) p.level();
			BlockPos stufe = BlockPos.containing(p.getX() + r.x * 0.8, p.getY() + 0.1, p.getZ() + r.z * 0.8);
			if (level.getBlockState(stufe).getCollisionShape(level, stufe).isEmpty() && abgrund(p, r)) {
				v = r;
			}
		}
		// Steht er schleichend an der Kante, ist er nicht schnell: dann zählt, wohin die Tasten ihn schieben.
		// Sonst ließe er das Schleichen los und fiele im nächsten Tick hinunter
		// Im Kampf zählen die Tasten immer: Wer sich auf einer schmalen Brücke mit gedrücktem W umdreht, läuft seitlich hinunter
		Vec3 schub = Vec3.ZERO;
		if (v.lengthSqr() <= 0.004 || kampf) {
			int vor = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
			int links = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
			if (vor != 0 || links != 0) {
				Vec3 r = Vec3.directionFromRotation(0, p.getYRot());
				schub = r.scale(vor).add(new Vec3(r.z, 0, -r.x).scale(links));
			}
			if (v.lengthSqr() <= 0.004) {
				v = schub;
			}
		}
		// Einem Schützen darf er im Kampf absichtlich hinterherspringen (höchstens fünf Blöcke)
		int tief = kampf ? 5 : 4;
		if (v.lengthSqr() > 0.004 && abgrund(p, v.normalize(), tief) || kampf && schub.lengthSqr() > 0.004 && abgrund(p, schub.normalize(), tief) || haengtUeber(p)) {
			kante = true;
			mc.options.keyShift.setDown(true);
			mc.options.keySprint.setDown(false);
			mc.options.keyJump.setDown(false);
		}
	}

	/** Sein nächster Wegpunkt liegt gleich vor ihm, höchstens vier Blöcke tiefer und auf festem, harmlosem Boden (ein halbes Herz, wenn überhaupt). */
	private static boolean geplantRunter(LocalPlayer p) {
		if (phase != Phase.LAUFEN || wegIndex >= weg.size() || p.getHealth() <= 6) {
			return false;
		}
		BlockPos n = weg.get(wegIndex);
		double tiefer = p.getY() - n.getY();
		if (tiefer < 0.9 || tiefer > 4.1 || Vec3.atBottomCenterOf(n).subtract(p.position()).horizontalDistance() > 1.6) {
			return false;
		}
		BlockState boden = p.level().getBlockState(n.below());
		return !boden.getCollisionShape(p.level(), n.below()).isEmpty() && !boden.is(Blocks.MAGMA_BLOCK) && !boden.is(Blocks.CACTUS) && !boden.is(Blocks.POINTED_DRIPSTONE)
				&& !p.level().getFluidState(n).is(net.minecraft.tags.FluidTags.LAVA);
	}

	private static String erzWo = "Gang";
	private static int erzHatte;

	/** Merkt sich, wofür die Zeit draufgeht, und bricht Unwichtiges ab, das viel länger dauert als sonst. */
	private static void zeitgefuehl(Minecraft mc, LocalPlayer p) {
		if (Schutz.laeuft()) {
			return; // im Loch auf den Morgen warten ist keine verlorene Zeit
		}
		String name = fortschritt ? fortSchritt : "";
		Tempo.tick(name);
		if (art == Art.ERZ && Stufen.durchWaende() == 0) {
			if (phase == Phase.GRABEN) {
				erzWo = "Gang";
			}
			Tempo.erz(sammelName, erzWo, 1, Math.max(0, abgebaut - erzHatte));
		}
		erzHatte = abgebaut;
		if (!name.isEmpty() && p.tickCount % 20 == 0 && BotKampf.ziel() == null && phase != Phase.FLIEHEN && beute == null
				&& (!name.equals("Essen für die Reise") || zaehlen(p, HolBot::istEssen) >= 8) && Tempo.aufgeben(name)) {
			stoppen(mc, "Das dauert mir zu lange (" + name + "). Ich mache ohne weiter und merke es mir.");
		}
	}

	static void tick(Minecraft mc) {
		maus *= 0.7;
		// Vor dem Tick loslassen, nicht danach: sonst ginge auch das Schleichen verloren, das der nächste Weg gerade selbst will
		if (kante) {
			kante = false;
			mc.options.keyShift.setDown(false);
		}
		fensterMerken(mc);
		LocalPlayer p = mc.player;
		if (p != null && beschaeftigt()) {
			Notizen.tick(mc, p);
			if (uebernahme <= 0) {
				Lernen.tick(mc, p);
			}
			if (aktiv && uebernahme <= 0) {
				zeitgefuehl(mc, p);
			}
			if (aktiv) {
				boolean sucht = art == Art.ERZ || art == Art.SAMMELN;
				Zuschauen.tick(mc, p, uebernahme > 0, auftragName(), sucht ? sammelName : null,
						art == Art.ERZ && Stufen.durchWaende() == 0 && hoeheLohnt(p.getBlockY()) ? grabHoehe : Integer.MIN_VALUE,
						sucht && (phase == Phase.ABBAUEN || phase == Phase.REISEN) ? block : null);
			}
		}
		float yaw = p == null ? 0 : p.getYRot(), pitch = p == null ? 0 : p.getXRot();
		tick0(mc);
		if (aktiv && uebernahme <= 0 && p != null && p == mc.player && p.isAlive() && !blockiert(mc) && !AutoMlg.beschaeftigt() && !Reise.imSprung(p)) {
			boolean stoss = BotKampf.stoss(mc, p, yaw, pitch);
			if (!stoss && !Schutz.laeuft() && turmPlatz == null && phase != Phase.TURM && !Stellung.rennt(p) && Pfeile.tick(mc, p)) {
				oben(p, "weicht einem Pfeil aus", ChatFormatting.AQUA);
			}
		}
		kante(mc);
		// Solange ein angefangener Block noch als "wird abgebaut" gilt, nimmt Minecraft kein Essen und keinen Schild an
		if (aktiv && uebernahme <= 0 && mc.gameMode != null && mc.gameMode.isDestroying() && mc.options.keyUse.isDown() && !mc.options.keyAttack.isDown()) {
			Sicht.loslassen(mc);
			mc.gameMode.stopDestroyBlock();
		}
		fensterDanach(mc);
	}

	/** Ist Monsterjagd der Auftrag? Dann geht er zu ihnen hin, statt zu warten. */
	static boolean jagtMonster() {
		return monsterJagd;
	}

	/** Läuft er gerade vor etwas weg? */
	static boolean flieht() {
		return phase == Phase.FLIEHEN || fluchtZiel != null;
	}

	/** Darf er dieses Monster hauen, ohne dass es schlimmer wird? */
	static boolean angreifbar(Entity e) {
		return kaempfbar(e) || e instanceof Creeper;
	}

	// ------------------------------------------------------------------ Weitermachen, während du ein Menü offen hast

	private static net.minecraft.client.gui.screens.Screen letztesFenster, deinMenue;
	private static int menueRuhe;
	/** Wann er zuletzt einen Block hinsetzen wollte (Millisekunden). */
	static long gesetztUm;

	/** Ein Fenster von dir (Client-Menü, Chat, Pause-Menü auf einem Server): dabei kann er weitermachen. */
	static boolean deinFenster(Minecraft mc) {
		var s = mc.gui.screen();
		return s != null && !(s instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)
				&& !(s instanceof net.minecraft.client.gui.screens.DeathScreen) && !mc.isPaused();
	}

	/** Ein Fenster, bei dem er warten muss (Kiste, Inventar, Einzelspieler-Pause). */
	private static boolean blockiert(Minecraft mc) {
		return mc.gui.screen() != null && !deinFenster(mc);
	}

	/** Kiste, Ofen, Werkbank oder Inventar offen? Nur so ein Fenster macht er zu, nie dein Menü. */
	static boolean behaelterOffen(Minecraft mc) {
		return mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>;
	}

	/**
	 * Er braucht selbst ein Fenster (Inventar, Werkbank, Ofen): dein Menü kurz weglegen, danach kommt es wieder.
	 * Beim Chat wartet er lieber, sonst wäre dein Text weg. false = noch warten.
	 */
	static boolean platzFuerFenster(Minecraft mc) {
		if (!deinFenster(mc)) {
			return true;
		}
		if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen) {
			return false;
		}
		deinMenue = mc.gui.screen();
		letztesFenster = null;
		mc.gui.setScreen(null);
		return true;
	}

	private static void fensterMerken(Minecraft mc) {
		if (deinFenster(mc)) {
			letztesFenster = mc.gui.screen();
			deinMenue = null;
		} else if (aktiv && behaelterOffen(mc) && letztesFenster != null) {
			deinMenue = letztesFenster instanceof net.minecraft.client.gui.screens.ChatScreen ? null : letztesFenster;
			letztesFenster = null;
		} else if (mc.gui.screen() == null) {
			letztesFenster = null;
		}
	}

	private static void fensterDanach(Minecraft mc) {
		if (deinMenue != null) {
			boolean braucht = aktiv && (Werkbank.laeuft() || Ofen.laeuft() || Ballast.laeuft() || phase == Phase.KISTE);
			menueRuhe = mc.gui.screen() != null || braucht ? 0 : menueRuhe + 1;
			if (mc.player == null || !mc.player.isAlive() || mc.gui.screen() == null && duDrueckst(mc)) {
				deinMenue = null; // du spielst schon wieder selbst
			} else if (menueRuhe > 12) {
				var m = deinMenue;
				deinMenue = null;
				menueRuhe = 0;
				mc.gui.setScreen(m);
			}
		}
		// Mit offenem Menü liest Minecraft die Tasten nicht: Rechtsklick (essen, Schild) selbst ausführen
		if (aktiv && mc.player != null && mc.gameMode != null && deinFenster(mc)) {
			if (mc.player.isUsingItem()) {
				if (!mc.options.keyUse.isDown()) {
					mc.gameMode.releaseUsingItem(mc.player);
				}
			} else if (mc.options.keyUse.isDown() && mc instanceof de.znerol.survivalhelfer.client.mixin.MinecraftAccessor a && a.survivalhelfer$getRightClickDelay() == 0) {
				a.survivalhelfer$rechtsklick();
			}
		}
	}

	private static void tick0(Minecraft mc) {
		Haus.kastenPruefen(mc);
		Dorf.tick(mc);
		if (!aktiv) {
			if (mc.player != null && mc.gameMode != null && Erlaubt.hier(mc)) {
				Flug.nachher(mc, mc.player);
			}
			fortschrittWarten(mc);
			return;
		}
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		BotKampf.aufraeumen(mc);
		if (p == null || level == null || mc.gameMode == null || !Erlaubt.hier(mc)) {
			aktiv = false;
			Werkbank.abbrechen(mc);
			sortiertNur = false;
			tastenLos(mc);
			return;
		}
		if (!p.isAlive()) {
			if (fortschritt && todOrt != null && Durchspielen.an && Durchspielen.merk(mc).tod != null && letzterWert < todWert) {
				rueckwegOffen = true; // auf dem Rückweg gestorben: die gute Ausrüstung liegt immer noch am alten Ort
				rueckwegJagd = 0;
			} else if (fortschritt && letzterOrt != null && letzterWert >= (Durchspielen.an ? 6 : 10)) {
				todWert = letzterWert;
				// Wertvolles Zeug (Diamant, Netherit, Totem, Verzaubertes): nach dem Wiederbeleben zurücklaufen
				todOrt = letzterOrt;
				todZeit = level.getGameTime();
				todWelt = level.dimension();
				rueckwegOffen = true;
				rueckwegJagd = 0;
				rueckwegFehler = 0;
				BlockPos nest = Durchspielen.an ? Durchspielen.ort(Durchspielen.merk(mc).spawner) : null;
				if (nest != null && todWelt == net.minecraft.world.level.Level.NETHER && nest.closerThan(todOrt, 26)) {
					// Mitten im Lohen-Nest: ohne Rüstung zurück wäre gleich der nächste Tod
					rueckwegOffen = false;
					melden("Meine Sachen liegen direkt am Lohen-Spawner. Ohne Rüstung hole ich sie nicht, ich rüste mich neu aus.", false);
				}
				Durchspielen.todMerken(mc, rueckwegOffen ? todOrt : null, todWelt, todZeit);
			}
			stoppen(mc, "Gestoppt: Du bist gestorben." + Lernen.nachTod());
			return;
		}
		// Du drückst selbst eine Bewegungstaste: nichts anfassen, nach dem Loslassen kurz warten und neu planen
		if (mc.gui.screen() == null && duDrueckst(mc)) {
			if (!uebernommen) {
				uebernommen = true;
				Bericht.du("Du hast selbst gesteuert, während ich: " + wasMachtEr());
				Sicht.loslassen(mc);
				Werkbank.abbrechen(mc);
				Reise.stopp(); // danach plant er von da aus, wo du ihn hinstellst
				sortiertNur = false;
			}
			tastenWieDu(mc);
			uebernahme = 60; // erst weitermachen, wenn du 3 Sekunden nichts mehr machst
			oben(p, "du steuerst, ich warte", ChatFormatting.AQUA);
			return;
		}
		if (uebernahme > 0) {
			if (Freecam.aktiv() && !Freecam.steuertFigur()) {
				tastenLos(mc); // du bist in die Freecam gegangen: W bewegt jetzt die Kamera, nicht mehr die Figur
				uebernahme = 1;
			} else {
				tastenWieDu(mc);
			}
			if (--uebernahme > 0) {
				return;
			}
			uebernommen = false;
			unterbrochen = true;
		}
		if (Flug.tick(mc, p)) {
			oben(p, Flug.was(), ChatFormatting.AQUA);
			unterbrochen = false;
			return;
		}
		if (Reise.unterwegs() && !basenLauf) {
			mc.options.keyShift.setDown(false); // Reise drückt sie gleich wieder, wenn er schleichen muss
		}
		if (Reise.springt(mc, p)) {
			return; // mitten im Sprung über eine Lücke
		}
		if (p.tickCount % 40 == 0) {
			tiefeMerken(p, (ClientLevel) p.level());
		}
		merkeAngreifer(p);
		grube(mc, p);
		Entity monster = naechstesMonster(p, 16);
		double nah = monster == null ? 99 : monster.distanceTo(p);
		if (verschuettet(mc, p)) {
			return;
		}
		if (nah > 1.5 && dornen(mc, p)) {
			return;
		}
		// Fällt er tief: Fenster zu, damit er Wasser setzen kann (AutoMlg), Sortieren später nachholen
		if (!p.onGround() && !p.isInWater() && p.fallDistance > 2.5F && Werkbank.laeuft()) {
			Werkbank.abbrechen(mc);
			startSortieren = startSortieren || sortiertNur;
			sortiertNur = false;
		}
		// Beim tiefen Fallen nichts steuern: AutoMlg dreht nach unten und setzt Wasser (oder Strauch/Leiter)
		if (!p.onGround() && !p.isInWater() && !p.onClimbable() && p.fallDistance > 3F || AutoMlg.beschaeftigt()) {
			tastenLos(mc);
			Sicht.loslassen(mc);
			return;
		}
		// Atemluft geht vor (außer in Lava)
		if (!p.isInLava() && Luft.tick(mc, p)) {
			if (behaelterOffen(mc)) {
				p.closeContainer();
			}
			Werkbank.abbrechen(mc);
			oben(p, "holt Luft", ChatFormatting.AQUA);
			unterbrochen = true;
			return;
		}
		if (!p.isInLava() && Schneeloch.tick(mc, p)) {
			if (behaelterOffen(mc)) {
				p.closeContainer();
			}
			Werkbank.abbrechen(mc);
			oben(p, "gräbt sich aus dem Pulverschnee", ChatFormatting.AQUA);
			unterbrochen = true;
			return;
		}
		if (LavaNot.loeschen(mc, p, level)) {
			if (behaelterOffen(mc)) {
				p.closeContainer();
			}
			Werkbank.abbrechen(mc);
			Sicht.loslassen(mc);
			mc.options.keyUse.setDown(false);
			oben(p, "löscht das Feuer", ChatFormatting.AQUA);
			unterbrochen = true;
			return;
		}
		if ((art == Art.ERZ || art == Art.SAMMELN || art == Art.HERSTELLEN || art == Art.SCHMELZEN) && phase != Phase.REISEN && phase != Phase.FLIEHEN && kampfTicks == 0
				&& !behaelterOffen(mc) && !Reise.unterwegs() && LavaNot.abdichten(mc, p, level)) {
			oben(p, "macht die Lava neben sich zu", ChatFormatting.AQUA);
			unterbrochen = true;
			return;
		}
		// In Lava: sofort heraus, alles andere ist egal
		boolean imFeuer = imFeuer(p) && !Stellung.steht(p); // in der Deckung löscht er es
		if (lavaRaus != null && !imFeuer && !p.isInLava() && (p.onGround() || --lavaZeit < 0)) {
			lavaRaus = null;
			tastenLos(mc);
		}
		if (p.isInLava() || imFeuer || lavaRaus != null) {
			if (behaelterOffen(mc)) {
				p.closeContainer();
			}
			Werkbank.abbrechen(mc);
			Sicht.loslassen(mc);
			tastenLos(mc);
			mc.options.keyUse.setDown(false);
			if (p.isInLava()) {
				lavaZeit = 30; // auch beim Sprung über den Rand weiter dorthin
				lavaRaus = p.blockPosition();
				inLava = 12;
			}
			if (inLava > 0 && !p.onGround() && !imFeuer || p.isInLava()) {
				inLava--;
				oben(p, LavaNot.tick(mc, p, level), ChatFormatting.RED);
				unterbrochen = true;
				return;
			}
			if (inLava > 0 || lavaRaus == null || imFeuer && p.tickCount % 10 == 0) {
				inLava = 0;
				LavaNot.vergessen();
				lavaRaus = Reise.rettung(level, p.blockPosition());
			}
			BlockPos raus = lavaRaus;
			oben(p, imFeuer && !p.isInLava() ? "geht aus dem Feuer" : "rettet sich aus der Lava", ChatFormatting.RED);
			if (raus != null) {
				gehe(mc, p, Vec3.atBottomCenterOf(raus), true);
			}
			mc.options.keyJump.setDown(p.isInLava());
			unterbrochen = true;
			return;
		}
		if (startSortieren && p.onGround() && !blockiert(mc) && !Werkbank.laeuft() && nah > 12 && p.hurtTime == 0) {
			startSortieren = false;
			if (Werkbank.sortieren(p, art != Art.HERSTELLEN && art != Art.SCHMELZEN)) {
				schlussText = null;
				sortiertNur = true;
			}
		}
		if (Ballast.laeuft()) {
			if (stoert(p, monster, nah, 6)) {
				Ballast.abbrechen(mc);
			} else {
				oben(p, "wirft Kram weg, das Inventar ist voll", ChatFormatting.YELLOW);
				Ballast.tick(mc, p);
				unterbrochen = true;
				return;
			}
		}
		if (Werkbank.laeuft()) {
			// Kommt ein Monster nah, Fenster zu und erst darum kümmern
			boolean geschlagen = p.hurtTime > 0 && !p.level().getEntities(p, p.getBoundingBox().inflate(4), e -> e instanceof Enemy && e.isAlive()).isEmpty();
			if ((stoert(p, monster, nah, 5) || geschlagen) && !Stellung.steht(p)) { // in der Deckung darf er kurz ins Inventar
				Werkbank.abbrechen(mc);
				sortiertNur = false;
			} else {
				tastenLos(mc);
				Boolean r = Werkbank.tick(mc, p);
				if (r != null && sortiertNur) {
					sortiertNur = false; // nur sortiert: einfach weitermachen
				} else if (r != null && schlussText != null) {
					fertig(mc, schlussText);
				} else if (r != null) {
					craftFertig(mc, r);
				}
				return;
			}
		}
		if (Duenger.laeuft()) {
			if (monster != null && nah < 6) {
				Duenger.abbrechen();
			} else {
				if (Duenger.tick(mc, p) != null) {
					fertig(mc, "Fertig: " + Duenger.gedüngt() + "x mit Knochenmehl gedüngt.");
				}
				return;
			}
		}
		if (Ofen.laeuft()) {
			if (stoert(p, monster, nah, 5)) {
				Ofen.abbrechen(mc); // erst um das Monster kümmern, danach neu anfangen
			} else {
				Boolean r = Ofen.tick(mc, p);
				if (Boolean.TRUE.equals(r)) {
					fertig(mc, Ofen.nebenher ? "Die Öfen laufen. Ich grabe so lange weiter."
							: Ofen.geschmolzen() > 0 ? "Fertig: " + Ofen.geschmolzen() + " Sachen im Ofen geschmolzen." : "Fertig: Es gab nichts zu schmelzen.");
				} else if (r != null) {
					stoppen(mc, "Gestoppt: " + Ofen.fehler());
				}
				return;
			}
		}
		if (behaelterOffen(mc) && !deinFenster(mc) && angegriffen(p)) {
			p.closeContainer(); // im Menü stehen bleiben, während einen etwas beißt, macht kein Mensch
			tastenLos(mc);
			return;
		}
		if (mc.gui.screen() != null) {
			if (Zaubern.fenster(mc, p) || Handel.fenster(mc, p) || serverMenue(mc, p)) {
				return;
			}
			if (phase == Phase.KISTE && mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> fenster) {
				ticks++;
				kisteAusraeumen(mc, p, fenster);
				return;
			}
			if (behaelterOffen(mc) && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) && System.currentTimeMillis() - gesetztUm < 900) {
				p.closeContainer(); // beim Bauen aus Versehen eine Werkbank oder Kiste aufgemacht
				return;
			}
			if (blockiert(mc)) {
				tastenLos(mc); // Kiste, Inventar oder Spiel angehalten: warten
				return;
			}
		}
		ticks++;
		if (BasenSuche.ruestungTick(mc, p)) {
			return;
		}
		if (fortschritt && p.tickCount % 40 == 0 && aufraeumen(mc, p) && (monster == null || nah > 10)) {
			return;
		}
		if (aktiv && ticks % 15 == 0) {
			BasenSuche.schildNehmen(mc, p); // Schild immer in die zweite Hand
		}
		if (basenLauf) {
			if (BasenSuche.tick(mc, p)) {
				Boot.abbrechen(mc);
				return;
			}
			if (!Boot.laeuft() && p.getVehicle() instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat) {
				Boot.weiterfahren(basenRichtung != null ? basenRichtung : basenWinkel);
			}
			if (Boot.laeuft()) {
				Boot.tick(mc, p);
				return;
			}
			if (BasenSuche.wartetSchleichend() && naechstesMonster(p, 6) == null) {
				tastenLos(mc);
				mc.options.keyShift.setDown(true);
				oben(p, "versteckt sich schleichend", ChatFormatting.AQUA);
				return;
			}
			// Hunger und nichts dabei: kurz jagen, dann weitersuchen
			if (art == Art.BASEN && ticks % 100 == 0 && p.getFoodData().getFoodLevel() <= 8 && !Werkbank.hat(p, HolBot::istEssen)
					&& !Schutz.laeuft()) {
				melden("Ich habe Hunger und nichts zu essen. Ich jage kurz, dann suche ich weiter.", false);
				jagenStarten(3);
				basenLauf = true;
				DANACH.addFirst(() -> basenStarten(false));
				return;
			}
		}
		// Großer Hunger und nichts zu essen dabei: Arbeit unterbrechen und zuerst Essen holen (ohne Sprint ist es gefährlich)
		if (fortschritt && (ticks % 100 == 0 || p.getHealth() <= 10 && ticks % 10 == 0) && !jagt() && art != Art.FARM && art != Art.RUECKWEG && !Schutz.laeuft()
				&& !fortSchritt.startsWith("Essen") && !fortSchritt.equals("Brot backen") // ist schon dabei
				&& (p.getFoodData().getFoodLevel() <= 6 || art == Art.ERZ && !Durchspielen.nurNoetig() && p.getHealth() <= 10 && p.getFoodData().getFoodLevel() < 18) // ohne Essen heilt er nicht mehr: so nicht weiter in die Höhle
				&& !Werkbank.hat(p, HolBot::notEssen) && !gesperrt(mc, "Essen") && Math.abs(p.tickCount - hungerStopp) > 20 * 60 // nicht alle fünf Sekunden wieder
				&& monster == null && p.hurtTime == 0 && !flieht()) { // nie mitten im Kampf: er stünde eine Sekunde still, da sprengte ihn der Creeper
			melden(p.getFoodData().getFoodLevel() <= 6 ? "Ich habe Hunger und nichts zu essen. Ich hole zuerst Essen." : "Ich habe wenig Leben und nichts zu essen. Ich hole zuerst Essen, dann geht es weiter.", false);
			hungerStopp = p.tickCount;
			stoppen(mc, null);
			weiterIn = 20;
			return;
		}
		if (Gemerkt.tick(mc, p) && (art == Art.SAMMELN || art == Art.ERZ) && abgebaut > 0) {
			abgebaut--; // kam wieder zurück, zählt nicht
		}
		if (ticks % 20 == 0) {
			mc.getFramerateLimitTracker().onInputReceived(); // sonst bremst Minecraft nach 1/10 Minuten ohne Maus auf 30/10 Bilder
		}
		if (ticks % 20 == 0 && p.isAlive()) {
			letzterOrt = p.blockPosition();
			letzterWert = wert(p);
		}

		// Eingegraben (zu viele Monster draußen): nur das, bis es Morgen ist
		if (Schutz.laeuft()) {
			Entity nahe = naechstesMonster(p, 3);
			if (Schutz.nochOffen(p) && (naechsterSchlaeger(p) < 3 || nahe != null && schiesst(nahe) && !(nahe instanceof net.minecraft.world.entity.monster.Witch) && p.hasLineOfSight(nahe))) {
				// Sie sind schneller da, als er gräbt: aufhören und richtig kämpfen (Turm, Schild), statt halb im Loch zu stehen
				Schutz.abbrechen(mc);
				turmPause = 0;
				neuSuchen();
				return;
			}
			if (nahe != null && p.hurtTime > 0 && p.hasLineOfSight(nahe)) {
				kaempfen(mc, p, nahe); // eins ist mit reingekommen (nicht eins, das oben auf dem Deckel steht: Gift tut auch so weh)
				return;
			}
			if (nahe != null && Math.abs(nahe.getY() - p.getY()) < 1.3 && nahe.position().subtract(p.position()).horizontalDistance() < 1 && p.hasLineOfSight(nahe)) {
				kaempfen(mc, p, nahe); // sitzt mit im Loch: nicht erst wieder graben oder essen, bis es das nächste Mal zuschlägt
				return;
			}
			if (!basenLauf && schuetzeDa(p) && Schutz.schild(mc, p)) {
				oben(p, "hält den Schild hoch", ChatFormatting.AQUA); // noch nicht zu: beim Graben trifft ihn sonst jeder Pfeil
				return;
			}
			oben(p, "hat sich eingegraben und wartet", ChatFormatting.AQUA);
			Boolean r = Schutz.tick(mc, p);
			if (basenLauf) {
				mc.options.keyShift.setDown(true); // schleichen: Name nicht durch Wände sichtbar
			}
			if (Boolean.TRUE.equals(r) && schuetzeDa(p)) {
				tastenLos(mc); // Lohen & Co. schießen ihn vom Turm: lieber am Boden weiterkämpfen
				neuSuchen();
			} else if (Boolean.TRUE.equals(r) && Schutz.tiefe() == 0) {
				tastenLos(mc); // das Loch war schon vorher da: einfach weitermachen
				neuSuchen();
			} else if (Boolean.TRUE.equals(r)) {
				turmStarten(mc, p, Schutz.tiefe(), "Ich baue mich wieder hoch."); // Deckel ist offen: wieder hochbauen
			} else if (r != null) {
				tastenLos(mc);
				neuSuchen();
			}
			return;
		}
		// Auf dem Turm steht er schon sicher: nicht durch ihn hindurch zu den Monstern hinuntergraben
		if (phase != Phase.TURM && turmPlatz == null && !monsterJagd && !spielerJagd && ticks % 20 == 0 && art != Art.SCHRITT
				&& fluchtZiel == null && Schutz.sollEingraben(p)) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			melden("Hier sind zu viele Monster. Ich grabe mich ein.", false);
			Schutz.starten(p);
			return;
		}
		// Die Suche nach einem Dorf dauert oft länger als einen Tag: Ohne gute Rüstung die Nacht im Loch abwarten statt draußen zu sterben
		if (phase == Phase.SUCHEN && art == Art.SCHRITT && schritt instanceof Ausflug.Suchen as && ticks % 20 == 0 && Math.abs(p.tickCount - nachtPause) > 20 * 15 && as.nachtWarten(p)) {
			nachtPause = p.tickCount;
			Sicht.loslassen(mc);
			Reise.stopp();
			tastenLos(mc);
			melden("Es wird Nacht. Ich grabe mich ein und suche morgen früh weiter.", true);
			Schutz.starten(p);
			return;
		}
		// Wütende Zombie-Piglins kommen immer als ganze Gruppe: nicht kämpfen, sofort hochbauen und oben warten, bis sie sich beruhigen
		if (!basenLauf && fortschritt && phase != Phase.TURM && turmPlatz == null && turmPause == 0 && !Stellung.steht(p) && p.onGround() && !p.isInWater()
				&& ticks % 3 == 0 && piglinWut(p, 12) >= 2 && Griff.zaehlen(p, Werkbank::bauBlock) >= 4) {
			turmStarten(mc, p, 4, "Die Zombie-Piglins sind wütend. Ich baue mich hoch und warte, bis sie sich beruhigen.");
			return;
		}
		// Ein wütender Enderman: erst zu Ende kämpfen, dann alles andere
		if (!basenLauf && phase != Phase.TURM && turmPlatz == null && !Stellung.steht(p) && (monsterJagd || fortschritt || Einstellungen.BOT_MONSTER.wert() == 3)
				&& EnderDuell.tick(mc, p)) {
			if (phase == Phase.ESSEN) {
				phase = Phase.SUCHEN;
			}
			oben(p, "kämpft gegen " + EnderDuell.wer, ChatFormatting.RED);
			unterbrochen = true;
			return;
		}
		if (phase != Phase.TURM) {
			Schutz.ausweichen(mc, p); // Pfeilen ausweichen
		}

		if (!basenLauf && fortschritt && phase != Phase.TURM && notfallEssen(mc, p, monster, nah)) {
			oben(p, "isst schnell, bevor der Schaden ihn umbringt", ChatFormatting.RED);
			unterbrochen = true;
			return;
		}
		// Von unten beschossen, und er steht an einer tiefen Kante: der nächste Pfeil stößt ihn hinunter, da hilft auch der Schild nicht
		if (!basenLauf && fortschritt && ecke == null && !monsterJagd && !spielerJagd && phase != Phase.TURM && p.onGround()) {
			BlockPos rand = kanteUnterBeschuss(p);
			if (rand != null && umDieEcke(mc, p, true)) {
				Reise.meiden(rand, 5, 20 * 60 * 2);
				unterbrochen = true;
				return;
			}
		}
		// Fast um die Ecke: durchlaufen. Wer für jeden Pfeil stehen bleibt, kommt nie aus der Schusslinie
		if (ecke != null && ecke.size() - eckeIndex <= 5 && umDieEcke(mc, p, false)) {
			unterbrochen = true;
			return;
		}
		// Anfliegende Feuerbälle und Pfeile mit dem Schild abfangen
		if (!basenLauf && !Stellung.eilig(p) && !Stellung.rennt(p) && Schutz.schild(mc, p)) {
			oben(p, "hält den Schild hoch", ChatFormatting.AQUA);
			return;
		}
		if (ecke != null && umDieEcke(mc, p, false)) {
			unterbrochen = true;
			return;
		}
		if (art == Art.SCHRITT && schritt != null && schritt.vorrang(mc, p)) {
			turmPlatz = null;
			if (phase == Phase.TURM || phase == Phase.ESSEN) {
				phase = Phase.SUCHEN;
			}
			unterbrochen = true;
			if (!Stellung.steht(p)) {
				oben(p, schritt.was(), ChatFormatting.RED);
			}
			return;
		}
		if (phase == Phase.TURM) {
			turm(mc, p);
			return;
		}
		if (turmPause > 0) {
			turmPause--;
		}
		if (turmPlatz != null) {
			if (turmKampf(mc, p)) {
				return;
			}
		} else if ((art == Art.SCHRITT || Durchspielen.an) && monster != null && turmPause == 0 && !(fluchtZiel != null && vorHorde(p)) && (!(schritt instanceof EndSchritte.Drache dr) || dr.turmErlaubt(p)) && turmSinnvoll(p, monster, nah)) {
			turmStarten(mc, p, p.level().getEntities(p, p.getBoundingBox().inflate(16), e -> e instanceof Enemy && e.isAlive()
					&& e.getBbHeight() > 2 && kaempfbar(e)).isEmpty() ? 2 : 3, null);
			return;
		}
		// Ein Creeper im Getümmel ist das Gefährlichste: zuerst um ihn kümmern, egal wer sonst noch zuschlägt
		if (!basenLauf && (monsterJagd || fortschritt || Einstellungen.BOT_MONSTER.wert() == 3) && creeperZuerst(mc, p)) {
			unterbrochen = true;
			return;
		}
		// Ertrunkene im tiefen Wasser: nicht kämpfen, sofort zum nächsten Land schwimmen
		if (!monsterJagd && !spielerJagd && Meer.tick(mc, p, level)) {
			oben(p, "schwimmt vor Ertrunkenen weg", ChatFormatting.RED);
			unterbrochen = true;
			return;
		}
		// Ohne Waffe oder schwach: richtig weg von dem Monster und woanders weitermachen (nicht 10 Blöcke und zurück)
		boolean enderNah = monster instanceof net.minecraft.world.entity.monster.EnderMan && nah < 6 && zornigerEnderman(p, 7) && p.getOffhandItem().is(Items.SHIELD)
				&& Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES)); // vor dem hilft Weglaufen nicht, er teleportiert hinterher
		if (!enderNah && fluchtTick(mc, p, level, monster, nah)) {
			unterbrochen = true;
			return;
		}
		// In der Höhle mehrere auf einmal: zurück, wo er herkam, statt mitten im Raum zu kämpfen
		Rueckzug.spur(p);
		if (!enderNah && !basenLauf && !monsterJagd && !spielerJagd && (monster != null || Rueckzug.laeuft()) && Rueckzug.tick(mc, p)) {
			oben(p, "zieht sich zurück", ChatFormatting.RED);
			unterbrochen = true;
			return;
		}
		// Im Spawn-Schutz geht nichts kaputt: erst hinaus
		if (!basenLauf && art != Art.RUECKWEG && phase != Phase.TURM && (monster == null || nah > 8) && schutzVerlassen(mc, p, level)) {
			return;
		}
		if ((monster == null || nah > 2) && Mauer.fertigmachen(mc, p)) {
			oben(p, "mauert den Gang zu", ChatFormatting.RED);
			return;
		}
		// 1. Sicherheit: Creeper und wenig Leben = weglaufen, sonst je nach Einstellung
		int modus = monsterJagd || spielerJagd || fortschritt ? 3 : Einstellungen.BOT_MONSTER.wert();
		if (basenLauf) {
			// Lieber weglaufen. Nervt eins richtig (verfolgt/trifft lange) und er schafft es, kämpft er.
			genervt = monster != null && nah < 8 ? genervt + (p.hurtTime > 0 ? 6 : 1) : Math.max(0, genervt - 2);
			int viele = level.getEntities(p, p.getBoundingBox().inflate(10), e -> e instanceof net.minecraft.world.entity.monster.Enemy
					&& e.isAlive()).size();
			// eher angreifen: nach ~2 s Nerven, bis 3 Monster, ab 4 Herzen (mit Waffe), nie gegen Creeper
			boolean schaffbar = viele <= 3 && p.getHealth() > 8 && !(monster instanceof Creeper)
					&& Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES));
			modus = genervt > 40 && schaffbar ? 3 : 0;
		}
		// Mit Schild und gutem Schwert ist ein einzelner Creeper kein Problem: schlagen, zurück, blocken
		// (auch ohne Schild: aus vollem Abstand schlagen, zurück, bis er sich beruhigt, wieder schlagen)
		boolean creeperKampf = monster instanceof Creeper && modus == 3 && p.getHealth() > 9 + Lernen.vorsicht(monster) && Lernen.vorsicht(monster) < 4
				&& Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES)) && nurEinCreeper(p) && p.hasLineOfSight(monster);
		boolean creeper = monster instanceof Creeper && nah < 7 && !creeperKampf;
		// Mit Schwert/Axt erst bei 3 Herzen schwach (vorher floh er schon bei 5 Herzen, auch vor einem einzelnen Zombie)
		boolean bewaffnet = Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES));
		boolean schwach = p.getHealth() <= (bewaffnet && (modus == 3) ? 6 : 10) + (monster != null && nah < 12 ? Lernen.vorsicht(monster) : 0);
		// Ein einzelner Zombie oder eine Spinne: Mit Schwert ist Zuschlagen sicherer als Weglaufen, jeder Treffer stößt sie zurück. Je öfter er
		// gestorben war, desto früher lief er sonst davon, und wehrte sich dann gar nicht mehr
		// Hat er es schon getroffen, bringt er es auch zu Ende: Beim Weglaufen schlägt es ihm sonst nur in den Rücken
		int getroffen = monster == null ? 0 : BotKampf.schlaegeAuf(p, monster);
		if (schwach && bewaffnet && modus == 3 && !basenLauf && p.getHealth() > (getroffen >= 2 ? 3 : 4) && monster != null && nah < 12 && kaempfbar(monster) && !stark(monster) && !schiesst(monster)
				&& !(monster instanceof net.minecraft.world.entity.monster.EnderMan) && monster.getBbHeight() < 2.1F && !grosserWuerfel(monster) && nahkaempferDa(p) <= 1 && !schuetzeDa(p) && (p.getHealth() > 6 || nah < (getroffen > 0 ? 8 : 3.5))) {
			schwach = false;
		}
		// Mehrere starke Gegner auf einmal (Witherskelette, Hoglins …): zurückziehen statt mittenrein
		int starke = fortschritt && monster != null && nah < 10 ? starkeNahe(p, 9) : 0;
		int wuerfel = fortschritt && monster != null && nah < 10 ? grosseWuerfel(p, 9) : 0;
		schwach |= starke >= 2 || wuerfel >= 3 || wuerfel == 2 && p.getHealth() <= 13;
		// Vor Lohen kann man nicht weglaufen, sie schießen hinterher und das Feuer brennt nach: früher in Deckung gehen
		boolean hexe = monster instanceof net.minecraft.world.entity.monster.Witch;
		boolean hoehle = level.dimension() == net.minecraft.world.level.Level.OVERWORLD && !level.canSeeSky(p.blockPosition());
		// Ohne Schild und Rüstung kostet jeder Pfeil vier Leben: in der Höhle nicht mit 12 Leben auf einen entfernten Schützen zulaufen
		boolean nackt = hoehle && nah > 6 && p.getArmorValue() < 10 && !p.getOffhandItem().is(Items.SHIELD);
		boolean beschuss = (fortschritt || hexe) && monster != null && p.getHealth() <= (nackt ? schuetzen(p) >= 2 ? 18 : 14 : 11) && schuetzeDa(p);
		schwach |= beschuss;
		// Ohne Rüstung in der Höhle gegen mehrere: mit fünf Herzen nicht mehr einen nach dem anderen annehmen
		schwach |= fortschritt && hoehle && monster != null && nah < 10 && p.getHealth() <= 10 && p.getArmorValue() < 6 && nahkaempferDa(p) >= 2;
		// Lohe, Witherskelett und Skelett zusammen: angeschlagen nicht mittendrin stehen bleiben (Wither und Feuer brennen noch nach)
		schwach |= fortschritt && monster != null && nah < 10 && p.getHealth() <= 13 && level.dimension() == net.minecraft.world.level.Level.NETHER && gemischt(p, 10) >= 1.5;
		// Schützen direkt vor ihm: Weglaufen bringt nur Pfeile in den Rücken. Zu Ende schlagen, sie halten vier Hiebe aus
		if (schwach && starke < 2 && wuerfel < 2 && modus == 3 && bewaffnet && !hexe && monster != null && nah < 3.2 && p.getHealth() > 4 && level.dimension() != net.minecraft.world.level.Level.NETHER
				&& monster instanceof net.minecraft.world.entity.monster.RangedAttackMob && schiesst(monster) && BotKampf.trefferPunkt(p, monster, p.entityInteractionRange()) != null) {
			schwach = false;
		}
		boolean pulk = modus == 3 && !basenLauf && monster != null && nah < 10 && !monsterJagd && !spielerJagd && Mauer.pulk(p);
		schwach |= pulk;
		// Vergiftet: das Gift nimmt noch viele Herzen, da darf kein Monster dazukommen. Früh eingraben und auskurieren
		var gift = p.getEffect(net.minecraft.world.effect.MobEffects.POISON);
		schwach |= gift != null && gift.getDuration() > 100 && monster != null && nah < 12 && p.getHealth() <= 14
				&& !(hexe && nah < 3.5 && p.getHealth() > 7);
		// Weglaufen vor einer Hexe kostet nur Leben, sie wirft hinterher: hin und schnell erschlagen
		schwach &= !(modus == 3 && hexeAngreifen(p, monster, nah));
		// Lange vergiftet und gerade keiner dran: nicht weiterlaufen (Gift und der nächste Zombie zusammen waren tödlich), sondern eingraben und essen
		if (gift != null && modus == 3 && !basenLauf && !monsterJagd && !spielerJagd && !Schutz.laeuft() && p.getHealth() < 15
				&& p.getHealth() - gift.getDuration() / (double) Math.max(1, 25 >> gift.getAmplifier()) < 6 && gift.getDuration() > 60
				&& naechsterSchlaeger(p) > 5 && !(hexe && nah < 9) && p.onGround() && !p.isInWater() && !Lage.gefangen(p)
				&& level.getGameTime() >= giftPause && Werkbank.hat(p, Werkbank::bauBlock) && Schutz.lochMoeglich(p) && Lage.tiefe(p) >= 0) {
			giftPause = level.getGameTime() + 200;
			if (behaelterOffen(mc)) {
				p.closeContainer();
			}
			Werkbank.abbrechen(mc);
			Sicht.loslassen(mc);
			tastenLos(mc);
			unterbrochen = true;
			Schutz.startenKurz(p, Lage.tiefe(p));
			return;
		}
		if (monster != null && modus == 1 && !creeper && !schwach && nah < 10) {
			if (!wartetAufDich) {
				wartetAufDich = true;
				Sicht.loslassen(mc);
				tastenLos(mc);
			}
			oben(p, "wartet, du kämpfst (" + monster.getName().getString() + " in " + (int) nah + " m)", ChatFormatting.GOLD);
			return;
		}
		if (wartetAufDich) {
			wartetAufDich = false;
			unterbrochen = true;
		}
		if (schwach && modus == 3 && nah < 3.5 && zornigerEnderman(p, 4)) {
			kaempfen(mc, p, monster); // vor Endermen kann man nicht weglaufen, sie teleportieren: mit dem Schild weiterkämpfen
			return;
		}
		boolean fliehGrund = creeper || schwach || modus == 0 || modus == 2;
		double fliehAb = phase == Phase.FLIEHEN || beschuss ? 16 : creeper ? 7 : schwach ? 10 : modus == 2 ? 3.5 : 8;
		if (monster != null && fliehGrund && nah < fliehAb) {
			if (phase != Phase.FLIEHEN) {
				Sicht.loslassen(mc);
				phase = Phase.FLIEHEN;
				fliehTicks = 0;
				oben(p, monster.getName().getString() + "! Ich laufe weg.", ChatFormatting.RED);
			}
			fliehTicks++;
			if (fliehTicks == 1 && pulk && hoehle) {
				Rueckzug.gruppeMeiden(monster.blockPosition());
			}
			kampfUm = p.tickCount;
			boolean allein = modus == 3 && !basenLauf && !monsterJagd && !spielerJagd;
			// Eine ganze Gruppe im engen Gang: zwei Blöcke davor. Steht schon einer in der Lücke, erst zurückschlagen
			if (allein && pulk && !creeper && Mauer.moeglich(p, monster)) {
				unterbrochen = true;
				if (Mauer.tick(mc, p, monster, nah)) {
					oben(p, "mauert den Gang zu", ChatFormatting.RED);
					Reise.meiden(monster.blockPosition(), 9, 20 * 60 * 3);
				} else {
					kaempfen(mc, p, monster);
				}
				return;
			}
			// Schützen in der Höhle: ins Blaue laufen bringt nur Pfeile in den Rücken, und jede Sekunde anders ist am schlimmsten. Also um die
			// nächste Ecke, sonst einen Block dazwischen, sonst stehen bleiben und mit dem Schild kämpfen
			boolean steht = p.tickCount < stellenBis && stellenBis - p.tickCount <= 30;
			if (allein && hoehle && !creeper && !hexe && !Lage.gefangen(p) && (steht || schuetzeDa(p))) {
				if (umDieEcke(mc, p, true)) {
					unterbrochen = true;
					return;
				}
				if (nah > 3 && Mauer.schussfang(mc, p, schuetze(p))) {
					if (fliehTicks == 1) {
						Reise.meiden(monster.blockPosition(), 8, 20 * 60 * 2);
					}
					oben(p, "setzt einen Block gegen die Pfeile", ChatFormatting.RED);
					unterbrochen = true;
					return;
				}
				if (bewaffnet && nah < 5 && starke < 2 && wuerfel < 2) {
					if (!steht) {
						stellenBis = p.tickCount + 30;
					}
					oben(p, "kämpft gegen " + monster.getName().getString(), ChatFormatting.RED);
					unterbrochen = true;
					kaempfen(mc, p, monster);
					return;
				}
			}
			if (allein && !creeper && (fliehTicks % 5 == 1) && verschanzen(mc, p)) {
				return;
			}
			if (allein && !creeper && hinausbauen(mc, p)) {
				oben(p, "baut sich aus dem Loch", ChatFormatting.RED);
				return;
			}
			// Im Loch und ein Schütze (Lohe), an den er nicht herankommt: nicht im Feuer stehen bleiben, sondern tiefer graben und Deckel drauf
			if (Lage.gefangen(p) && schwach && schiesst(monster) && p.onGround() && BotKampf.trefferPunkt(p, monster, p.entityInteractionRange()) == null
					&& Werkbank.hat(p, Werkbank::bauBlock) && Schutz.lochMoeglich(p) && Lage.tiefe(p) >= 0) {
				Sicht.loslassen(mc);
				tastenLos(mc);
				Schutz.startenKurz(p, Lage.tiefe(p));
				return;
			}
			if (Lage.gefangen(p)) {
				// Eingebaut oder im Loch: Weglaufen geht nicht. Nicht so tun, als ob, sondern zuhauen
				oben(p, "kommt hier nicht weg und kämpft gegen " + monster.getName().getString(), ChatFormatting.RED);
				unterbrochen = true;
				kaempfen(mc, p, monster);
				return;
			}
			// Enger Gang: hinter sich zumauern
			if (allein && schwach && !creeper && Mauer.tick(mc, p, monster, nah)) {
				oben(p, "mauert den Gang zu", ChatFormatting.RED);
				return;
			}
			// Unter der Erde ist kein Platz zum Hochbauen: eingraben, zumachen, essen und erholen. Nur, wo die Wände ringsum dicht sind (am Rand
			// einer Kante schießen sie ihn auch im Loch), und unter Beschuss nur mit Schild oder genug Leben: das Graben dauert zwei Pfeile lang
			if (allein && schwach && !creeper && (fliehTicks > 30 && nah > 2.5 || beschuss) && naechsterSchlaeger(p) > 4.5 && zeitZumGraben(p, Lage.tiefe(p)) && (hexe || !level.canSeeSky(p.blockPosition())) && p.onGround() && !p.isInWater()
					&& Werkbank.hat(p, Werkbank::bauBlock) && Schutz.lochMoeglich(p) && Lage.tiefe(p) >= 0
					&& (!beschuss || hexe || nah > 4 && (p.getHealth() > 9 || p.getOffhandItem().is(Items.SHIELD)))) {
				Sicht.loslassen(mc);
				tastenLos(mc);
				Schutz.startenKurz(p, Lage.tiefe(p));
				return;
			}
			// Weglaufen hilft nicht: hochbauen
			if (schwach && turmPause == 0 && fliehTicks > (monster instanceof net.minecraft.world.entity.monster.EnderMan || umzingelt(p) ? 3 : 100) && (nah < 6 || p.hurtTime > 0 || umzingelt(p)) && !grosserWuerfel(monster) && !schuetzeDa(p) && Werkbank.hat(p, Werkbank::bauBlock)) {
				if (!platzNachOben(p, 3)) { // niedriger Gang: da stünde er nur wehrlos herum
					unterbrochen = true;
					kaempfen(mc, p, monster);
					return;
				}
				turmStarten(mc, p, platzNachOben(p, 4) ? 4 : 3, "Weglaufen hilft nicht, ich baue mich hoch."); // auf drei Blöcken trifft ihn einer, der gerade springt
				return;
			}
			fliehen(mc, p, monster);
			return;
		}
		if (phase == Phase.FLIEHEN) {
			gejagtUm = p.tickCount;
			tastenLos(mc);
			fliehTicks = 0;
			unterbrochen = true;
			// Ohne Essen und mit leerem Magen heilt nichts: dann nicht nach jeder Flucht drei Sekunden dastehen, der Vorsprung ist wertvoller
			boolean heilbar = p.getFoodData().getFoodLevel() >= 18 || Werkbank.hat(p, HolBot::istEssen);
			phase = schwach && heilbar ? Phase.ERHOLEN : Phase.SUCHEN;
			if (modus == 3 && !monsterJagd && !spielerJagd && !basenLauf && monster == null && p.getHealth() <= 12 && zumachen(mc, p)) {
				return; // sonst liefe er angeschlagen gleich wieder hinein
			}
		}
		// Monster-Jagd: ein Monster in der Nähe wird gleich das Ziel (dann zählt es auch)
		if (monsterJagd && monster != null && phase != Phase.JAGEN && phase != Phase.ERHOLEN && !schwach && nah < 12
				&& jagbar(monster) && p.hasLineOfSight(monster)) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			beute = monster;
			phase = Phase.JAGEN;
			ticks = 0;
			unterbrochen = false;
		}
		// Verteidigen: nur Monster, nie Spieler. Fliehende Monster sprintend verfolgen.
		if (monster != null && modus == 3 && !weiterlaufen(p, monster, nah) && !(monsterJagd && phase == Phase.JAGEN) && !schwach && nah < angriffAb(p, monster) && (kampfTicks < 20 * 30 || art == Art.SCHRITT || p.hurtTime > 0) && sieht(p, monster)
				&& !(p.isInWater() && !p.onGround() && !monsterJagd && !Lage.gefangen(p) && !(monster instanceof net.minecraft.world.entity.monster.Witch && nah < 8)) // im tiefen Wasser nur wegstoßen und weiterschwimmen
				&& !(monster instanceof net.minecraft.world.entity.monster.Blaze && art == Art.SCHRITT && nah > 5 && !(schritt instanceof NetherSchritte.Lohen))) {
			if (kampfTicks == 0) {
				Sicht.loslassen(mc);
			}
			kampfTicks++;
			unterbrochen = true;
			if (!monsterJagd && !(monster instanceof Creeper) && hinausbauen(mc, p)) {
				oben(p, "baut sich aus dem Loch", ChatFormatting.RED);
				return;
			}
			kaempfen(mc, p, monster);
			return;
		}
		if (modus == 3 && !monsterJagd && !basenLauf && nachsetzen(mc, p, level, monster)) {
			return;
		}
		// Zurückschlagen: ein Spieler hat uns gerade geschlagen (nur im Verteidigen-Modus, nie Verbündete)
		net.minecraft.world.entity.player.Player gegner = modus == 3 ? BotKampf.angreifer(p) : null;
		if (gegner != null && !(spielerJagd && phase == Phase.JAGEN) && p.getHealth() > 4) {
			if (kampfTicks == 0) {
				Sicht.loslassen(mc);
			}
			kampfTicks++;
			unterbrochen = true;
			oben(p, "kämpft gegen " + gegner.getName().getString(), ChatFormatting.RED);
			BotKampf.tick(mc, p, gegner);
			return;
		}
		if (monster == null) {
			kampfTicks = 0;
		}
		if (monster == null && unterbrochen && aufDerHut(mc, p)) {
			return;
		}
		if (unterbrochen) {
			unterbrochen = false;
			tastenLos(mc);
			Graben.neuPlanen();
			Reise.neuPlanen();
			if (art == Art.SCHRITT && schritt != null) {
				schritt.unterbrochen();
			}
			if (phase != Phase.ERHOLEN) {
				neuSuchen();
			}
		}
		// 2. Essen
		int essen = p.getFoodData().getFoodLevel();
		boolean hunger = (p.getHealth() <= 10 && essen < 20) || essen <= 13 || p.getHealth() <= 15 && essen < 18
				|| fortschritt && p.getHealth() < 18 && essen < 18 && p.level().dimension() == net.minecraft.world.level.Level.NETHER && Durchspielen.essen(p) > 3 || (phase == Phase.ERHOLEN && essen < 20);
		// Im Modus "Immer besser werden": Hauptsache überleben – im Notfall auch Verrottetes Fleisch, Spinnenaugen, Goldäpfel
		essbar = Werkbank.hat(p, HolBot::istEssen) ? HolBot::istEssen
				: fortschritt && essen <= 6 ? HolBot::notEssen
				: fortschritt && p.getHealth() <= 6 ? s -> notEssen(s) && !s.is(Items.SPIDER_EYE) : heilEssen(p); // das Gift nähme ihm die letzten Herzen
		// Unter Beschuss wird das Essen nie fertig (der Schild muss immer wieder hoch): erst aus der Schusslinie
		if ((hunger || phase == Phase.ESSEN) && Werkbank.hat(p, essbar) && ausDerSchusslinie(mc, p)) {
			if (phase == Phase.ESSEN) {
				phase = nachEssen;
			}
			oben(p, "läuft aus der Schusslinie, bevor er isst", ChatFormatting.AQUA);
			unterbrochen = true;
			return;
		}
		if (phase != Phase.ESSEN && phase != Phase.KISTE && hunger && Werkbank.hat(p, essbar) && !(turmPlatz == null && zornigerEnderman(p, 14))) {
			if (nimm(p, essbar)) {
				Sicht.loslassen(mc);
				tastenLos(mc);
				nachEssen = phase == Phase.ERHOLEN ? Phase.ERHOLEN : Phase.SUCHEN;
				phase = Phase.ESSEN;
				ticks = 0;
				hungerVorher = p.getFoodData().getFoodLevel();
			}
			return;
		}
		if (phase == Phase.ESSEN) {
			if (p.getFoodData().getFoodLevel() > hungerVorher || ticks > 60 || !essbar.test(p.getMainHandItem())) {
				mc.options.keyUse.setDown(false);
				neuSuchen();
				phase = nachEssen;
			} else {
				Sicht.essen(mc, p);
			}
			return;
		}
		// Im Nether nie halb verletzt weitergehen: erst in Ruhe erholen (satt genug, sonst heilt er nicht)
		if (fortschritt && phase == Phase.SUCHEN && monster == null && p.hurtTime == 0 && p.getHealth() <= 16 && p.onGround()
				&& p.level().dimension() == net.minecraft.world.level.Level.NETHER && p.getFoodData().getFoodLevel() >= 18
				&& Math.abs(p.tickCount - letzteErholung) > 20 * 60) {
			letzteErholung = p.tickCount;
			Sicht.loslassen(mc);
			tastenLos(mc);
			phase = Phase.ERHOLEN;
			ticks = 0;
		}
		// In der Höhle ohne gute Rüstung genauso: mit halbem Leben nicht weitersuchen, sondern kurz zumachen und heilen
		// Auch mitten auf dem Weg zum nächsten Erz: der Kampf lässt den alten Weg stehen, und auf dem liefe er sonst gleich wieder in die Gruppe
		boolean unterwegsZumErz = phase == Phase.SUCHEN || phase == Phase.REISEN || phase == Phase.LAUFEN || phase == Phase.GRABEN;
		if (fortschritt && art == Art.ERZ && unterwegsZumErz && monster == null && p.hurtTime == 0 && p.getHealth() <= 10 && p.getArmorValue() < 12
				&& (p.getFoodData().getFoodLevel() >= 18 || Werkbank.hat(p, heilEssen(p))) && Math.abs(p.tickCount - letzteErholung) > 20 * 15 && unterErde(p)) {
			letzteErholung = p.tickCount;
			if (zumachen(mc, p)) {
				if (phase != Phase.SUCHEN) {
					neuSuchen();
				}
				return;
			}
		}
		if (phase == Phase.ERHOLEN) {
			erholen(mc, p, monster);
			return;
		}

		if (pause > 0) {
			pause--;
			tastenLos(mc);
			if (schauPunkt != null) {
				Mensch.schauen(p, schauPunkt, 3F); // sich ruhig kurz umschauen
			}
			return;
		}
		schauPunkt = null;

		// 3. Fertig?
		if (art == Art.SAMMELN && abgebaut >= sammelZiel && phase != Phase.AUFSAMMELN) {
			Sicht.loslassen(mc);
			fertig(mc, "Fertig: " + abgebaut + "x " + sammelName + " abgebaut und eingesammelt.");
			return;
		} else if (art == Art.ERZ && abgebaut >= sammelZiel && phase != Phase.AUFSAMMELN && phase != Phase.ABBAUEN) {
			Sicht.loslassen(mc);
			if (liegenGeblieben(p)) {
				return;
			}
			fertig(mc, "Fertig: " + abgebaut + "x " + sammelName + " abgebaut. Ich stehe jetzt unten im Gang.");
			return;
		} else if (art == Art.FARM && abgebaut >= sammelZiel && phase == Phase.SUCHEN) {
			fertig(mc, "Fertig: " + abgebaut + " Pflanzen geerntet und neu gepflanzt.");
			return;
		} else if (art == Art.JAGEN && !nebenJagd && "Essen für die Reise".equals(fortSchritt) && phase != Phase.SUCHEN && p.tickCount % 20 == 0 && beute == null
				&& Math.abs(p.tickCount - letzteBeute) > 20 * 25 && Durchspielen.genugGejagt(p)) {
			Durchspielen.jagdReicht = true;
			fertig(mc, "Hier sind keine Tiere mehr. Das Fleisch reicht für die Reise.");
			return;
		} else if (art == Art.ERZ && nebenherLaeuft && fortschritt && (phase == Phase.SUCHEN || phase == Phase.REISEN || phase == Phase.GRABEN) && p.onGround() && !monsterNah(p)
				&& (Ofen.zurueck(p) || !Ofen.etwasDrin(p)) && !erstNoch(p)) {
			nebenherLaeuft = false;
			Reise.stopp();
			Sicht.loslassen(mc);
			tastenLos(mc);
			fertig(mc, "Das Eisen in den Öfen ist gleich fertig. Ich gehe zurück.");
			return;
		} else if (art == Art.ERZ && fortschritt && "Kohleerz".equals(sammelName) && "Brennstoff".equals(fortSchritt) && abgebaut == 0 && Math.abs(p.tickCount - begonnen) > 20 * 35
				&& (phase == Phase.SUCHEN || phase == Phase.REISEN || phase == Phase.GRABEN) && p.onGround() && !monsterNah(p)) {
			// Wegen einem Stück Kohle nicht minutenlang graben: oben steht Holz, das findet er sicher
			Reise.stopp();
			Sicht.loslassen(mc);
			tastenLos(mc);
			GESPERRT.put("Brennstoff", mc.level.getGameTime() + 20 * 180);
			fertig(mc, "Hier ist keine Kohle zu sehen. Ich hole lieber Holz.");
			return;
		} else if (art == Art.ERZ && fortschritt && phase == Phase.SUCHEN && abgebaut > 0 && !gesperrt(mc, "Eisen schmelzen") && schildZuerst(p) && unterErde(p) && !monsterNah(p)
				&& (zaehlen(p, s -> s.is(Items.RAW_IRON)) >= 4 || !hilfsPicke(p) || letzterFund < 0 || Math.abs(p.tickCount - letzterFund) > 20 * 15)) { // gleich noch drei für die Spitzhacke, wenn sie daneben liegen
			fertig(mc, "Das erste Eisen. Damit baue ich mir einen Schild, dann geht es weiter.");
		} else if (art == Art.ERZ && fortschritt && phase == Phase.SUCHEN && "Eisenerz".equals(sammelName) && !nebenherLaeuft && abgebaut > 0 && !gesperrt(mc, "Eisen schmelzen")
				&& panzerZuerst(p) && !monsterNah(p) && p.onGround()) {
			fertig(mc, "Das reicht für die erste Rüstung. Die mache ich mir gleich hier unten.");
		} else if (art == Art.ERZ && fortschritt && (phase == Phase.SUCHEN || phase == Phase.REISEN) && "Eisenerz".equals(sammelName) && letzterFund >= 0 && Math.abs(p.tickCount - letzterFund) > 20 * 35
				&& zaehlen(p, s -> s.is(Items.RAW_IRON)) >= schmelzAb(p) && !monsterNah(p) && p.onGround()) {
			Reise.stopp();
			tastenLos(mc);
			fertig(mc, "Hier ist gerade kein Eisen mehr. Aus den " + zaehlen(p, s -> s.is(Items.RAW_IRON)) + " mache ich erst einmal, was geht.");
		} else if (art == Art.SAMMELN && fortschritt && "Holz".equals(fortSchritt) && phase == Phase.SUCHEN && p.onGround() && bretterWert(p) >= 12 && schwertZuerst(p) && !monsterNah(p)) {
			fertig(mc, "Das Holz reicht für ein Schwert. Das mache ich mir jetzt zuerst.");
			return;
		} else if (art == Art.JAGEN && Haus.an && Haus.nurSchafe && erlegt >= jagdZiel && jagdZiel < 10 && phase == Phase.SUCHEN && Haus.wolleFehlt(p) > 0) {
			jagdZiel = Math.min(10, erlegt + Haus.wolleFehlt(p)); // verschiedene Farben: gleich hier weiter, nicht erst heim und noch einmal los
		} else if (art == Art.JAGEN && erlegt >= jagdZiel && phase == Phase.SUCHEN) {
			fertig(mc, spielerJagd ? "Fertig: " + erlegt + "x gegen Spieler gewonnen." : monsterJagd ? "Fertig: " + erlegt + " Monster getötet." : "Fertig: " + tiere(erlegt) + " gejagt und das Essen eingesammelt.");
			return;
		}
		// 4. Wenig Essen dabei? Nebenbei ein sichtbares Tier jagen
		if (!jagt() && art != Art.VERSTAUEN && phase == Phase.SUCHEN && --essenPruefen <= 0) {
			essenPruefen = 100;
			// Im Modus "Immer besser werden" nur bei Hunger nebenbei jagen, nicht ständig
			int vorrat = basenLauf ? 16 : art == Art.SCHRITT && schritt instanceof Ausflug.Suchen as && as.tier() ? 0 // er soll das Tier nur finden
					: fortschritt || art == Art.SCHRITT && schritt instanceof Ausflug.Weg ? (p.getFoodData().getFoodLevel() <= 10 ? 1 : 0) : Einstellungen.BOT_ESSEN.wert() == 0 ? 0 : Einstellungen.BOT_ESSEN.wert() + Lernen.mehrEssen();
			if (vorrat > 0 && zaehlen(p, HolBot::istEssen) < vorrat) {
				Entity tier = level.getEntities(p, p.getBoundingBox().inflate(20), e -> jagbar(e) && p.hasLineOfSight(e)).stream()
						.min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
				if (tier != null) {
					nebenJagd = true;
					melden("Ich habe wenig Essen dabei, ich jage kurz " + tier.getName().getString() + ".", false);
				}
			}
		}

		if (Boolean.getBoolean("holbot.debug") && p.tickCount % 20 == 0) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HB phase={} pos={} block={} weg={}/{} next={} hind={} up={} jump={} attack={} cross={}",
					phase, p.blockPosition(), block, wegIndex, weg.size(), wegIndex < weg.size() ? weg.get(wegIndex) : null,
					hindernis, mc.options.keyUp.isDown(), mc.options.keyJump.isDown(), mc.options.keyAttack.isDown(),
					Sicht.fadenkreuz(p) == null ? null : Sicht.fadenkreuz(p).getBlockPos());
			if (p.tickCount % 200 == 0) {
				StringBuilder hb = new StringBuilder();
				for (int i = 0; i < 9; i++) {
					hb.append(i + 1).append('=').append(p.getInventory().getItem(i).getItem()).append(' ');
				}
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HB leiste {} gewählt={} leben={} essen={}", hb,
						p.getInventory().getSelectedSlot() + 1, p.getHealth(), p.getFoodData().getFoodLevel());
			}
		}
		switch (phase) {
			case SUCHEN -> {
				if (jagt()) {
					beuteSuchen(mc, p, level);
				} else if (art == Art.HERSTELLEN) {
					herstellenSuchen(mc, p, level);
				} else if (art == Art.SCHMELZEN) {
					tastenLos(mc);
					Ofen.starten();
				} else if (art == Art.RUECKWEG) {
					rueckwegSuchen(mc, p, level);
				} else if (art == Art.DUENGEN) {
					tastenLos(mc);
					Duenger.starten();
				} else if (art == Art.REISE) {
					reisen(mc, p);
				} else if (art == Art.SCHRITT) {
					schrittTick(mc, p);
				} else if (art == Art.BASEN) {
					tastenLos(mc);
					erkunden(mc, p, level);
				} else {
					suchen(mc, p, level);
				}
			}
			case LAUFEN -> laufen(mc, p, level);
			case ABBAUEN -> abbauen(mc, p, level);
			case AUFSAMMELN -> aufsammeln(mc, p, level);
			case JAGEN -> jagen(mc, p, level);
			case PFLANZEN -> pflanzen(mc, p, level);
			case KISTE -> kisteOeffnen(mc, p);
			case GRABEN -> graben(mc, p, level);
			case REISEN -> unterwegsSchauen(mc, p, level);
			default -> neuSuchen();
		}
	}

	// ------------------------------------------------------------------ Modus "Immer besser werden"

	/** Wie wertvoll das Zeug ist: Diamant-/Netherit-Sachen, Diamanten, Totems, Verzaubertes. Eisen und Holz zählen nicht. */
	private static int wert(LocalPlayer p) {
		int w = 0;
		java.util.List<ItemStack> alle = new ArrayList<>();
		for (int i = 0; i < 36; i++) {
			alle.add(p.getInventory().getItem(i));
		}
		for (net.minecraft.world.entity.EquipmentSlot e : net.minecraft.world.entity.EquipmentSlot.values()) {
			alle.add(p.getItemBySlot(e));
		}
		for (ItemStack s : alle) {
			if (s.isEmpty()) {
				continue;
			}
			String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
			if (id.startsWith("netherite")) {
				w += 20;
			} else if (id.startsWith("diamond_")) {
				w += 8;
			} else if (s.is(Items.DIAMOND)) {
				w += 2 * s.getCount();
			} else if (s.is(Items.TOTEM_OF_UNDYING)) {
				w += 6;
			}
			if (s.isEnchanted()) {
				w += 4;
			}
			if (Durchspielen.an) {
				// Beim Durchspielen ist auch das viel Arbeit
				w += id.startsWith("iron_") && s.getMaxStackSize() == 1 ? 4 : s.is(Items.IRON_INGOT) || s.is(Items.RAW_IRON) ? s.getCount()
						: s.is(Items.BLAZE_ROD) || s.is(Items.ENDER_EYE) ? 4 * s.getCount() : s.is(Items.ENDER_PEARL) || s.is(Items.OBSIDIAN) ? 3 * s.getCount() : 0;
			}
		}
		return w;
	}

	private static void rueckwegStarten() {
		art = Art.RUECKWEG;
		zielName = "Rückweg zu meinen Sachen";
		sammelBlock = null;
		sammelName = "meine Sachen";
		beginnen();
	}

	/** Zum Todesort laufen (lange Strecke in Etappen), dort alles einsammeln. Sachen verschwinden nach 5 Minuten. */
	private static void rueckwegSuchen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		if (todOrt == null || level.getGameTime() - todZeit > 20 * 60 * 5) {
			rueckwegOffen = false;
			fertig(mc, "Zu spät: Meine Sachen sind schon verschwunden (nach 5 Minuten). Ich fange neu an.");
			return;
		}
		double d = Math.sqrt(p.blockPosition().distSqr(todOrt));
		if (d < 5) {
			if (rueckwegOffen) {
				rueckwegOffen = false;
				block = todOrt;
				phase = Phase.AUFSAMMELN;
				ticks = 0;
				melden("Hier bin ich gestorben. Ich sammle meine Sachen ein.", false);
			} else {
				fertig(mc, "Fertig: Ich habe meine Sachen wieder eingesammelt.");
			}
			return;
		}
		oben(p, "läuft zu seinen Sachen zurück (" + (int) d + " m)", ChatFormatting.AQUA);
		if (d < 40) {
			List<BlockPos> w = wegFinden(level, stehPlatz(level, p), todOrt);
			if (w != null) {
				wegStarten(p, w);
				erkunden = true;
				return;
			}
		}
		erkundet = 0; // beim Rückweg kein Aufgeben wegen "zu oft umgeschaut"
		erkunden(mc, p, level);
	}

	private static void schmelzenStarten() {
		art = Art.SCHMELZEN;
		zielName = "Schmelzen";
		sammelBlock = null;
		sammelName = "";
		beginnen();
		Ofen.starten();
	}

	/** Läuft, solange der Bot zwischen zwei Schritten wartet: nach dem Tod wiederbeleben, dann den nächsten Schritt. */
	private static void fortschrittWarten(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (!fortschritt || p == null || mc.level == null || !Erlaubt.hier(mc)) {
			return;
		}
		if (!p.isAlive()) {
			if (++totWarten % 60 == 20) {
				p.respawn(); // wie "Wiederbeleben" drücken
			}
			weiterIn = 100;
			return;
		}
		totWarten = 0;
		// Zwischen zwei Schritten im Wasser: oben bleiben, nicht absinken
		if (weiterIn > 0 && p.isInWater() && !blockiert(mc)) {
			mc.options.keyJump.setDown(weiterIn > 1);
		}
		if (weiterIn > 0 && --weiterIn == 0) {
			if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen) {
				mc.gui.setScreen(null);
			}
			if (blockiert(mc)) {
				weiterIn = 40; // du hast ein Fenster offen: warten
				return;
			}
			fortschrittWeiter(mc, p);
		}
	}

	record Teil(Item item, int kosten) {
	}

	static final Teil[] EISEN = {new Teil(Items.IRON_PICKAXE, 3), new Teil(Items.IRON_SWORD, 2),
			new Teil(Items.IRON_CHESTPLATE, 8), new Teil(Items.IRON_LEGGINGS, 7), new Teil(Items.IRON_HELMET, 5),
			new Teil(Items.IRON_BOOTS, 4), new Teil(Items.IRON_AXE, 3)};
	static final Teil[] DIAMANT = {new Teil(Items.DIAMOND_PICKAXE, 3), new Teil(Items.DIAMOND_SWORD, 2),
			new Teil(Items.DIAMOND_CHESTPLATE, 8), new Teil(Items.DIAMOND_LEGGINGS, 7), new Teil(Items.DIAMOND_HELMET, 5),
			new Teil(Items.DIAMOND_BOOTS, 4), new Teil(Items.DIAMOND_AXE, 3)};

	/** Braucht Stöcke oder Bretter. */
	private static final Predicate<Item> HOLZTEIL = i -> {
		String id = BuiltInRegistries.ITEM.getKey(i).getPath();
		return id.endsWith("_pickaxe") || id.endsWith("_sword") || id.endsWith("_axe") || id.equals("shield");
	};

	private static String endung(Item i) {
		String id = BuiltInRegistries.ITEM.getKey(i).getPath();
		return id.indexOf('_') < 0 ? "_" + id : id.substring(id.indexOf('_')); // z. B. Schild, Eimer
	}

	/** Holz/Gold/Leder 1, Stein/Kupfer/Kette 2, Eisen 3, Diamant 4, Netherit 5. */
	static int stufeVon(ItemStack s) {
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		Minecraft mc = Minecraft.getInstance();
		if (id.equals("golden_boots") && Durchspielen.an && mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.NETHER) {
			return 9; // im Nether lassen ihn Piglins damit in Ruhe
		}
		return id.startsWith("netherite") ? 5 : id.startsWith("diamond") ? 4 : id.startsWith("iron") ? 3
				: id.startsWith("stone") || id.startsWith("copper") || id.startsWith("chainmail") ? 2 : 1;
	}

	/** Beste Stufe einer Sorte (z. B. "_sword"), im Inventar oder angezogen. */
	static int stufe(LocalPlayer p, String endung) {
		int beste = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (!s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith(endung)) {
				beste = Math.max(beste, stufeVon(s));
			}
		}
		for (net.minecraft.world.entity.EquipmentSlot e : net.minecraft.world.entity.EquipmentSlot.values()) {
			ItemStack s = p.getItemBySlot(e);
			if (!s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith(endung)) {
				beste = Math.max(beste, stufeVon(s));
			}
		}
		return beste;
	}

	/** Bessere Rüstung aus dem Inventar anziehen (Shift-Klick), die alte kommt ins Inventar. */
	private static void anziehen(Minecraft mc, LocalPlayer p) {
		if (blockiert(mc) || !p.containerMenu.getCarried().isEmpty() || p.containerMenu != p.inventoryMenu) {
			return;
		}
		net.minecraft.world.entity.EquipmentSlot[] teile = {net.minecraft.world.entity.EquipmentSlot.HEAD,
				net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS,
				net.minecraft.world.entity.EquipmentSlot.FEET};
		String[] endungen = {"_helmet", "_chestplate", "_leggings", "_boots"};
		for (int k = 0; k < 4; k++) {
			ItemStack an = p.getItemBySlot(teile[k]);
			int jetzt = an.isEmpty() ? 0 : stufeVon(an);
			int beste = -1;
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (!s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith(endungen[k]) && stufeVon(s) > jetzt) {
					beste = i;
					jetzt = stufeVon(s);
				}
			}
			if (beste < 0) {
				continue;
			}
			int id = p.inventoryMenu.containerId;
			if (!an.isEmpty()) {
				mc.gameMode.handleContainerInput(id, 5 + k, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p); // alte ausziehen
			}
			mc.gameMode.handleContainerInput(id, beste < 9 ? 36 + beste : beste, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p);
			melden("Ich ziehe " + itemName(p.getItemBySlot(teile[k]).getItem()) + " an.", false);
		}
	}

	private static boolean tierZuSehen(LocalPlayer p) {
		return !p.level().getEntities(p, p.getBoundingBox().inflate(24, 10, 24), e -> e instanceof net.minecraft.world.entity.animal.Animal
				&& jagbar(e) && p.hasLineOfSight(e)).isEmpty();
	}

	static boolean gesperrt(Minecraft mc, String name) {
		Long bis = GESPERRT.get(name);
		return bis != null && mc.level.getGameTime() < bis;
	}

	/** Der Schritt hat jetzt eine andere Aufgabe als die, die eben nicht ging: gleich noch einmal erlauben. */
	static void entsperren(String name) {
		GESPERRT.remove(name);
	}

	/** Schaut, was fehlt, und startet den nächsten sinnvollen Schritt. */
	private static void fortschrittWeiter(Minecraft mc, LocalPlayer p) {
		anziehen(mc, p);
		runde++;
		List<Object[]> plan = new ArrayList<>(); // {Name, Befehl (String) oder Runnable}
		int[] tod = Durchspielen.an ? Durchspielen.merk(mc).tod : null;
		if (todOrt == null && tod != null) { // Spiel zwischendurch neu gestartet
			todOrt = new BlockPos(tod[0], tod[1], tod[2]);
			todWelt = tod[3] == 1 ? net.minecraft.world.level.Level.NETHER : net.minecraft.world.level.Level.OVERWORLD;
			todZeit = tod[4] * 20L;
			rueckwegOffen = true;
		}
		// Sachen altern nur, solange jemand in der Nähe ist. Liegen sie tief unten, braucht er zuerst wieder Werkzeug
		boolean tief = todOrt != null && todWelt == net.minecraft.world.level.Level.OVERWORLD && todOrt.getY() < 52;
		int[] tor = Durchspielen.merk(mc).portalOben;
		// Im Nether altern sie nicht, solange keiner da ist. Ohne Rüstung dorthin zurück wäre gleich der nächste Tod: erst neu ausrüsten
		boolean drueben = todWelt == net.minecraft.world.level.Level.NETHER;
		tief |= todOrt != null && todWelt == net.minecraft.world.level.Level.NETHER && tor != null && tor[1] < 52;
		if (rueckwegOffen && todOrt != null && todWelt == mc.level.dimension() && !p.blockPosition().closerThan(todOrt, 1500)) {
			rueckwegOffen = false; // viel zu weit: neu besorgen geht schneller
			melden("Meine Sachen liegen zu weit weg. Ich besorge alles neu.", false);
		}
		if (rueckwegOffen && todOrt != null && (drueben || mc.level.getGameTime() - todZeit < 20 * 60 * 40)
				&& (!drueben || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD || Durchspielen.nurNoetig() && stufe(p, "_pickaxe") >= 2 || p.getArmorValue() >= 12 && stufe(p, "_sword") >= 3)
				&& (!tief || stufe(p, "_pickaxe") >= 2 && (stufe(p, "_sword") >= 2 || stufe(p, "_axe") >= 2))) {
			if (tief && stufe(p, "_pickaxe") == 2 && zaehlen(p, s -> s.is(Items.STONE_PICKAXE)) < 3) {
				plan.add(new Object[] {"Ersatz-Spitzhacken", (Runnable) () -> herstellen(
						List.of(new CraftPlan.Wunsch(Items.STONE_PICKAXE, 3)), "Ersatz-Spitzhacken")});
			}
			// Mit leerem Magen und ohne Rüstung in den Nether wäre gleich der nächste Tod. Die Sachen altern dort nicht, solange keiner da ist
			if (todWelt == net.minecraft.world.level.Level.NETHER && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD
					&& (zaehlen(p, s -> istEssen(s)) < 8 || p.getHealth() < 10 && p.getFoodData().getFoodLevel() < 18) && rueckwegJagd < 3) {
				plan.add(new Object[] {"Essen für den Rückweg", (Runnable) () -> {
					rueckwegJagd++;
					jagenStarten(7);
				}});
			}
			BlockPos ort = todOrt;
			plan.add(new Object[] {"Rückweg zu meinen Sachen", (Runnable) () -> {
				rueckwegOffen = false;
				schrittStarten("Rückweg zu meinen Sachen", new Durchspielen.Zurueck(ort, todWelt));
			}});
		}
		BlockPos ruine = Durchspielen.an ? Beute.naechste(p) : null;
		if (ruine != null && plan.isEmpty() && Durchspielen.merk(mc).portalOben == null) {
			plan.add(new Object[] {"Kiste der Portal-Ruine", (Runnable) () -> schrittStarten("Kiste der Portal-Ruine", new Beute(ruine))});
		}
		boolean nurDurchspielen = Durchspielen.an && Durchspielen.planen(mc, p, plan) || Haus.an && Haus.planen(mc, p, plan) || Stash.an && Stash.planen(mc, p, plan) || Essen.an && Essen.planen(mc, p, plan) || Ziel.an && Ziel.planen(mc, p, plan);
		// Erst holen, was noch in seinem Ofen liegt, sonst sucht er dasselbe Eisen noch einmal
		if (Ofen.etwasDrin(p) && !rueckwegOffen) {
			if (gesperrt(mc, OFEN_LEEREN)) {
				Ofen.vergessen(); // kam nicht hin
			} else if (Ofen.nebenher && !Ofen.zurueck(p) && nebenherGraben(mc, p)) {
				nebenherLaeuft = true;
				plan.add(0, new Object[] {EISEN_HOLEN, "eisen " + nebenherMenge});
			} else {
				plan.add(0, new Object[] {OFEN_LEEREN, (Runnable) HolBot::schmelzenStarten});
			}
			Ofen.nebenher = false; // nur einmal: kommt er früher zurück, wartet er am Ofen
		}
		int picke = nurDurchspielen ? 0 : stufe(p, "_pickaxe");
		if (!nurDurchspielen) {
			normalerPlan(mc, p, plan, picke);
		} else if (steinpickenNoetig(p)) {
			plan.add(0, steinpicken()); // sonst hört das Graben gleich wieder auf und er plant immer dasselbe
		}
		ausfuehren(mc, plan);
	}

	private static int diaGesucht = -10000;
	private static boolean diaNah;

	/** Nur mit "Voll Cheats": Liegt in der Nähe Diamanterz? */
	private static boolean diaInDerNaehe(LocalPlayer p) {
		if (Math.abs(p.tickCount - diaGesucht) > 100) {
			diaGesucht = p.tickCount;
			diaNah = !Griff.sofort(p, 4, 1, s -> s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE), (w, x) -> !UNERREICHBAR.contains(x)).isEmpty();
		}
		return diaNah;
	}

	private static final String OFEN_LEEREN = "Ofen ausräumen";
	private static final String EISEN_HOLEN = "Eisen holen";
	/** Er ist gerade unterwegs zu Erz ganz in der Nähe und braucht es noch: das nimmt er mit, die Öfen laufen nicht weg. Höchstens 40 Sekunden lang. */
	private static boolean erstNoch(LocalPlayer p) {
		if (phase != Phase.REISEN || block == null || abgebaut >= sammelZiel || p.getHealth() < 12 || !block.closerThan(p.blockPosition(), 14)
				|| !sammelBlock.test(p.level().getBlockState(block))) {
			return false;
		}
		if (nochVon != begonnen) {
			nochVon = begonnen;
			nochSeit = p.tickCount;
		}
		return Math.abs(p.tickCount - nochSeit) < 20 * 40;
	}

	private static int nochVon = -1, nochSeit;
	private static int nebenherMenge;
	private static boolean nebenherLaeuft;

	/** Fehlt noch Eisen, obwohl die Öfen voll sind, und ist er schon unten? Dann gräbt er weiter, solange es schmilzt. */
	static boolean nebenherGraben(Minecraft mc, LocalPlayer p) {
		if (!fortschritt || !Ziel.an && !Durchspielen.an || Haus.an || Stash.an || !unterErde(p) || p.getHealth() < 12 || stufe(p, "_pickaxe") < 2
				|| p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || gesperrt(mc, EISEN_HOLEN) || steinpickenNoetig(p) && !eisenpickeHaelt(p, 90)) {
			return false;
		}
		if (!p.getOffhandItem().is(Items.SHIELD) && !Werkbank.hat(p, s -> s.is(Items.SHIELD))) {
			return false; // auf das Eisen für den Schild wartet er: ohne ihn geht er sowieso nicht in die Höhlen
		}
		List<Object[]> l = new ArrayList<>();
		metallPlanen(mc, p, l, EISEN, 3, Items.IRON_INGOT, "Eisen", true);
		for (Object[] s : l) {
			if (EISEN_HOLEN.equals(s[0]) && s[1] instanceof String t) {
				nebenherMenge = Integer.parseInt(t.substring(6).trim());
				return true;
			}
		}
		return false;
	}

	/** Eine Spitzhacke (mindestens Eisen), die noch so viele Blöcke aushält: für die Minute am Ofen braucht er keine neue aus Stein. */
	private static boolean eisenpickeHaelt(LocalPlayer p, int bloecke) {
		return Werkbank.hat(p, s -> (s.is(Items.IRON_PICKAXE) || s.is(Items.DIAMOND_PICKAXE) || s.is(Items.NETHERITE_PICKAXE)) && s.getMaxDamage() - s.getDamageValue() >= bloecke);
	}

	/** Der Plan von "Immer besser werden": Werkzeug, Essen, Eisen, Diamanten, dann Vorräte. */
	private static Object[] essenHolen(Minecraft mc, LocalPlayer p) {
		Object[] o = Essen.nebenbei(mc, p, 250, tierZuSehen(p));
		return o == null ? new Object[] {"Essen", "jagen 3"} : o;
	}

	private static void normalerPlan(Minecraft mc, LocalPlayer p, List<Object[]> plan, int picke) {
		int essen = zaehlen(p, HolBot::istEssen);
		int roh = zaehlen(p, s -> s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN) || s.is(Items.MUTTON)
				|| s.is(Items.RABBIT) || s.is(Items.COD) || s.is(Items.SALMON));
		boolean brennstoff = Werkbank.hat(p, Ofen::brennstoff);
		int bretter = zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + zaehlen(p, s -> s.is(ItemTags.PLANKS));
		int bruch = zaehlen(p, s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE));
		// Mit dem Holzschwert hält er bis zum Steinschwert durch. Nicht erst, wenn er schon einmal weglaufen musste: Er sieht sie ja kommen
		boolean schwert = schwertZuerst(p, 5) || p.getHealth() < 16 && ohneWaffe(p) && schlaegerInSicht(p);
		// Hat er schon Bruchstein, geht es gleich mit einer Steinspitzhacke weiter
		boolean gleichStein = picke < 1 && bruch >= 3 && bretter >= 6;
		if (picke < 1 && !gleichStein) {
			// Rohes Eisen und Kohle dabei: das wird auch ohne Spitzhacke noch etwas
			if (zaehlen(p, s -> s.is(Items.RAW_IRON)) >= 4 && brennstoff && bruch >= 8 && Werkbank.hat(p, s -> s.is(Items.CRAFTING_TABLE))) {
				plan.add(new Object[] {"Eisen schmelzen", (Runnable) () -> schmelzenMitOfen(p)});
			}
			if (zaehlen(p, s -> s.is(Items.IRON_INGOT)) >= 4 && (bretter >= 4 || Werkbank.hat(p, s -> s.is(Items.CRAFTING_TABLE)))) {
				metallPlanen(mc, p, plan, EISEN, 3, Items.IRON_INGOT, "Eisen", true);
			}
			// Zum schnellen Durchspielen nur die Spitzhacke, der Rest wird gleich aus Stein
			// Gleich genug Holz auf einmal, dann muss er nicht zweimal zum Baum: Werkbank, Spitzhacken, Stöcke und etwas zum Schmelzen
			int holzZiel = Durchspielen.nurNoetig() ? 28 : 40;
			if (Ziel.an && !Durchspielen.nurNoetig()) {
				// Für eine ganze Rüstung muss viel Eisen in den Ofen: vier Stämme mehr kosten hier eine Viertelminute, unten fehlt das Holz am Ende
				int eisen = 0;
				for (Teil t : EISEN) {
					eisen += stufe(p, endung(t.item())) < 3 && Ziel.brauche(t.item()) ? t.kosten() : 0;
				}
				holzZiel += Math.clamp(eisen * 2 / 3 - 6 * zaehlen(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)), 0, 16);
			}
			// Mit leerem Magen kann er nicht rennen und heilt nicht: dann zuerst essen, auch ohne Werkzeug
			if (p.getFoodData().getFoodLevel() <= 6 && !Werkbank.hat(p, HolBot::notEssen)) {
				plan.add(essenHolen(mc, p));
			}
			// Eben verjagt worden und Holz für ein Schwert dabei: das kommt noch vor dem Essen
			if (schwert && bretterWert(p) >= 12) {
				plan.add(0, new Object[] {"Holzschwert", (Runnable) () -> herstellen(List.of(new CraftPlan.Wunsch(Items.WOODEN_SWORD, 1), new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1)), "Holzschwert")});
			}
			if (bretterWert(p) < 12) {
				plan.add(new Object[] {"Holz", "holz " + (holzZiel - bretter + 3) / 4});
			}
			// Nur die Spitzhacke, der Rest wird gleich aus Stein oder Eisen
			plan.add(new Object[] {"Holzspitzhacke", (Runnable) () -> herstellen(schwert ? List.of(new CraftPlan.Wunsch(Items.WOODEN_SWORD, 1), new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1))
					: List.of(new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1)), schwert ? "Holzschwert und Spitzhacke" : "Holzspitzhacke")});
		}
		// Das Metall für ein bestimmtes Teil ist schon da: gleich schmelzen und bauen, ohne Umwege
		// (Ist nur die Steinspitzhacke hin und Stein und Holz da, zuerst schnell eine neue, dann ist er beim Schmelzen nicht ohne)
		if (Ziel.an && (picke >= 2 || picke == 1 && (bruch < 3 || bretter < 1)) && Ziel.metallDa(p, 3)) {
			metallPlanen(mc, p, plan, EISEN, 3, Items.IRON_INGOT, "Eisen", true);
		}
		if (Ziel.an && picke >= 1 && Ziel.metallDa(p, 4)) {
			metallPlanen(mc, p, plan, DIAMANT, 4, Items.DIAMOND, "Diamant", false);
		}
		// Essen erst, wenn wirklich fast nichts mehr da ist und der Hunger sinkt (Werkzeug ist wichtiger)
		boolean essenNoetig = essen == 0 && (p.getFoodData().getFoodLevel() <= (Durchspielen.nurNoetig() && unterErde(p) ? 10 : 14) || p.getHealth() <= 12 && p.getFoodData().getFoodLevel() < 18) || p.getFoodData().getFoodLevel() <= 6 && essen < 2;
		List<CraftPlan.Wunsch> stein = new ArrayList<>();
		if (picke < 2) {
			stein.add(new CraftPlan.Wunsch(Items.STONE_PICKAXE, 1));
		}
		if (stufe(p, "_sword") < 2 && !Durchspielen.nurNoetig()) { // zum schnellen Durchspielen reicht die Axt, die haut sogar stärker zu
			stein.add(schwert ? 0 : stein.size(), new CraftPlan.Wunsch(Items.STONE_SWORD, 1));
		}
		if (stufe(p, "_axe") < 2 && Durchspielen.nurNoetig()) { // sonst reicht das Schwert, die Axt macht er später aus Eisen
			stein.add(new CraftPlan.Wunsch(Items.STONE_AXE, 1));
		}
		if (essenNoetig && p.getFoodData().getFoodLevel() <= 6) {
			plan.add(essenHolen(mc, p)); // großer Hunger geht vor
		}
		if (schwert && picke >= 1 && bruch < 5 && bretterWert(p) >= 8) {
			// Die Spitzhacke hat er schon, aber noch keinen Stein: bis dahin nicht mit bloßen Händen vor ihnen herlaufen
			plan.add(0, new Object[] {"Holzschwert", (Runnable) () -> herstellen(List.of(new CraftPlan.Wunsch(Items.WOODEN_SWORD, 1)), "Holzschwert")});
		}
		if ((picke >= 1 || gleichStein) && !stein.isEmpty()) {
			plan.add(new Object[] {"Steinwerkzeug", (Runnable) () -> herstellen(stein, "Steinwerkzeug")});
		}
		if (essenNoetig) {
			plan.add(essenHolen(mc, p));
			if (roh > 0 && brennstoff) {
				plan.add(new Object[] {"Fleisch braten", (Runnable) () -> schmelzenMitOfen(p)});
			}
		}
		// Vordenken: Kohle braucht er später fürs Schmelzen. Sieht er welche, baut er sie gleich ab.
		if (picke >= 1 && zaehlen(p, s -> s.is(Items.COAL)) < 6 && !sichtbareKohle(p).isEmpty()) {
			plan.add(new Object[] {KOHLE_NEBENBEI, "kohle " + (6 - zaehlen(p, s -> s.is(Items.COAL)))});
		}
		// Schafe zu sehen und noch kein Bett: Wolle gleich mitnehmen. Mit Bett sind die Nächte ungefährlich, und es kommen keine Phantome
		if (Durchspielen.an && stufe(p, "_sword") >= 1 && Nachtlager.schafe(p)) {
			plan.add(new Object[] {"Wolle fürs Bett", (Runnable) () -> schafeStarten(3)});
		}
		// Bevor es lange unter die Erde geht: genug Essen und Holz (für Stöcke, Werkbank) mitnehmen
		if (picke >= 2 && (picke < 4 || stufe(p, "_chestplate") < 3)
				&& p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) - p.getY() < 16
				&& p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) {
			// Nicht planlos Tiere suchen: nur, wenn welche zu sehen sind; tagsüber ohne jedes Essen auch mal suchen
			// (Unten lassen auch Zombies etwas fallen, und verhungern kann er erst nach langer Zeit.)
			if (essen < 5) {
				Object[] holen = Essen.nebenbei(mc, p, essen > 0 ? 0 : p.getFoodData().getFoodLevel() <= 14 ? 160 : 60, tierZuSehen(p));
				if (holen != null) {
					plan.add(holen);
				}
			}
			int holzHat = zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + zaehlen(p, s -> s.is(ItemTags.PLANKS));
			if (holzHat < (Durchspielen.nurNoetig() || zaehlen(p, s -> s.is(Items.COAL)) >= 4 ? 12 : 16)) {
				// Ohne Kohle auch gleich genug zum Schmelzen: von ganz unten wieder nach Holz hochlaufen kostet zehn Minuten
				plan.add(new Object[] {"Holz für unterwegs", "holz " + (32 - holzHat + 3) / 4});
			}
			// Eine zweite Spitzhacke nur, wenn er unterwegs keine machen könnte (mit Werkbank reicht dafür ein Stamm)
			if (picke == 2 && !Durchspielen.nurNoetig() && holzHat < (Werkbank.hat(p, s -> s.is(Items.CRAFTING_TABLE)) ? 4 : 8) && zaehlen(p, s -> s.is(Items.STONE_PICKAXE)) < 2) {
				plan.add(new Object[] {"Ersatz-Spitzhacken", (Runnable) () -> herstellen(
						List.of(new CraftPlan.Wunsch(Items.STONE_PICKAXE, 2)), "Ersatz-Spitzhacken")});
			}
		}
		if (steinpickenNoetig(p)) {
			plan.add(0, steinpicken()); // zuerst: Sonst hört das Graben gleich wieder auf, und er plant jede Sekunde dasselbe
		}
		// Eisen: was fehlt noch, was kann ich schon bauen?
		if (picke >= 3 && !Durchspielen.an && Stufen.voll() && zaehlen(p, s -> s.is(Items.RAW_IRON)) < 5 && diaInDerNaehe(p)) {
			metallPlanen(mc, p, plan, DIAMANT, 4, Items.DIAMOND, "Diamant", false); // er weiß, wo welche liegen: gleich hin, solange er unten ist
		}
		if (picke >= 2) {
			metallPlanen(mc, p, plan, EISEN, 3, Items.IRON_INGOT, "Eisen", true);
		}
		if (picke >= 3 && (!Durchspielen.nurNoetig() || gesperrt(mc, "Netherportal gießen"))) {
			metallPlanen(mc, p, plan, DIAMANT, 4, Items.DIAMOND, "Diamant", false);
		}
		// Alles da: immer weiter Vorräte sammeln
		int frei = 0;
		for (int i = 0; i < 36; i++) {
			if (p.getInventory().getItem(i).isEmpty()) {
				frei++;
			}
		}
		if (frei < 5) {
			plan.add(new Object[] {"Verstauen", "verstauen"});
		}
		// Knochen -> Knochenmehl -> Getreide schneller reif machen, dann ernten
		int knochen = zaehlen(p, s -> s.is(Items.BONE));
		if (knochen > 0) {
			plan.add(new Object[] {"Knochenmehl", (Runnable) () -> herstellen(
					List.of(new CraftPlan.Wunsch(Items.BONE_MEAL, zaehlen(p, s -> s.is(Items.BONE_MEAL)) + knochen * 3)), "Knochenmehl")});
		}
		if (zaehlen(p, s -> s.is(Items.BONE_MEAL)) > 0 && Duenger.unreif(p, 16) != null) {
			plan.add(new Object[] {"Düngen", (Runnable) () -> {
				art = Art.DUENGEN;
				zielName = "Düngen";
				sammelBlock = null;
				sammelName = "";
				beginnen();
				Duenger.starten();
				DANACH.add(() -> farmStarten(st -> st.getBlock() instanceof CropBlock c && c.isMaxAge(st), 32));
			}});
		}
		if (roh >= 4 && brennstoff) {
			plan.add(new Object[] {"Fleisch braten", (Runnable) () -> schmelzenMitOfen(p)});
		}
		// Vorräte: Essen nur, wenn wenig da ist
		String[] vorrat = picke >= 3 ? (essen < 8 ? new String[] {"eisen 8", "holz 16", "jagen 4", "diamanten 3"}
				: new String[] {"eisen 8", "holz 16", "diamanten 3"})
				: (essen < 8 ? new String[] {"holz 16", "eisen 6", "jagen 4"} : new String[] {"holz 16", "eisen 6"});
		if (Ziel.an && unterErde(p)) {
			// Er ist schon unten und braucht Eisen: nicht für Holz wieder ganz hinauf
			java.util.Arrays.sort(vorrat, java.util.Comparator.comparing((String v) -> !v.startsWith("eisen")));
			runde = 0;
		}
		for (int i = 0; i < vorrat.length; i++) {
			String v = vorrat[(runde + i) % vorrat.length];
			plan.add(new Object[] {"Vorrat " + v, v});
		}
	}

	/** Welchen Schritt er zuletzt angefangen hat, wann, und wie oft schon direkt hintereinander. */
	private static String schleifeName = "";
	private static long schleifeUm;
	private static int schleifeMal;

	/** Den ersten Schritt starten, der nicht gerade gesperrt ist. */
	private static void ausfuehren(Minecraft mc, List<Object[]> plan) {
		Bambus.vorher(mc.player, plan);
		for (Object[] schritt : plan) {
			String name = (String) schritt[0];
			if (gesperrt(mc, name)) {
				continue;
			}
			// Fängt er zum sechsten Mal in wenigen Sekunden dasselbe an, hört es jedes Mal sofort wieder auf: dann ist erst etwas anderes dran
			long jetzt = mc.level.getGameTime();
			schleifeMal = name.equals(schleifeName) && Math.abs(jetzt - schleifeUm) < 60 ? schleifeMal + 1 : 0;
			schleifeName = name;
			schleifeUm = jetzt;
			if (schleifeMal >= 5 && plan.size() > 1) {
				schleifeMal = 0;
				GESPERRT.put(name, jetzt + 20 * 30);
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("Hol-Bot: {} hört immer sofort wieder auf, erst etwas anderes", name);
				continue;
			}
			fortSchritt = name;
			nebenherLaeuft &= name.equals(EISEN_HOLEN);
			Bericht.schritt(name);
			if (name.equals("Steinwerkzeug")) {
				String gesehen = Notizen.plan(mc, mc.player);
				Bericht.du(gesehen);
				melden(gesehen, false);
			}
			melden((Durchspielen.an ? "Durchspielen " + Durchspielen.stand(mc, mc.player) : Haus.an ? "Haus" : Stash.an ? "Base" : Essen.an ? "Essen" : Ziel.an ? Ziel.name() : "Immer besser werden") + " – nächster Schritt: " + name, false);
			intern = true;
			try {
				if (schritt[1] instanceof Runnable r) {
					DANACH.clear();
					danachVerstauen = false;
					r.run();
				} else {
					String antwort = starten(mc, (String) schritt[1]);
					if (!aktiv) {
						// ging gar nicht erst los (z. B. "Für Diamanten brauche ich …"): sperren, gleich das Nächste
						GESPERRT.put(name, mc.level.getGameTime() + Gemerkt.gingNicht(name, 20 * 180));
						melden(antwort, false);
						continue;
					}
				}
			} finally {
				intern = false;
			}
			return;
		}
		if (!plan.isEmpty()) {
			// Alles hier schon vergeblich probiert: nicht dasselbe nochmal, sondern in eine andere Gegend gehen
			for (Object[] schritt : plan) {
				GESPERRT.remove((String) schritt[0]);
			}
			if (Stash.mittendrin(mc)) {
				melden("Hier klappt gerade nichts. Ich warte kurz und versuche es noch einmal.", false);
				weiterIn = 20 * 15;
				return;
			}
			fortSchritt = "Umziehen";
			melden("Hier klappt gerade nichts. Ich gehe in eine andere Gegend und versuche es dort.", false);
			schrittStarten("Umziehen", new Umziehen());
			return;
		}
		weiterIn = 20 * 10; // gerade geht nichts: gleich nochmal schauen
	}

	/** Ein gutes Stück weiter weg gehen, dahin, wo er noch nicht war. */
	private static final class Umziehen implements Schritt {
		private static float kurs = Float.NaN;
		private int ticks, versuche;
		private boolean nass, land;

		/** Das nächste trockene Stück Land in den geladenen Chunks (oder null). */
		private static BlockPos landInSicht(ClientLevel level, BlockPos hier) {
			for (int r = 8; r <= 176; r += 8) {
				BlockPos beste = null;
				for (int x = -r; x <= r; x += 8) {
					for (int z = -r; z <= r; z += Math.abs(x) == r ? 8 : 2 * r) {
						int bx = hier.getX() + x, bz = hier.getZ() + z;
						int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
						BlockPos b = new BlockPos(bx, y, bz);
						if (y > level.getMinY() + 1 && y >= level.getSeaLevel() && level.getFluidState(b.below()).isEmpty()
								&& (beste == null || b.distSqr(hier) < beste.distSqr(hier))) {
							beste = b;
						}
					}
				}
				if (beste != null) {
					return beste;
				}
			}
			return null;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (++ticks > (nass ? 20 * 300 : 20 * 90)) {
				return "Hier versuche ich es nochmal.";
			}
			nass |= p.isInWater();
			// Im Meer: hält er unterwegs Ausschau nach Land und schwimmt dorthin
			if (nass && !land && ticks % 40 == 1) {
				BlockPos l = landInSicht(level, p.blockPosition());
				if (l != null) {
					land = true;
					Reise.zu(l, 2);
				}
			}
			if (!Reise.unterwegs()) {
				float w = Gemerkt.richtung(level, p, true, null);
				if (Float.isNaN(w)) { // überall Wasser: in einer Richtung bleiben, sonst schwimmt er im Kreis
					w = Float.isNaN(kurs) ? (float) Mensch.zufall(0, 360) : kurs;
				}
				kurs = w;
				Vec3 z = p.position().add(Vec3.directionFromRotation(0, w).scale(Flug.weite(p, 110)));
				Reise.zuOben(p, (int) z.x, (int) z.z, 10);
			}
			Reise.Stand s = Reise.tick(mc, p);
			if (s != Reise.Stand.LAEUFT) {
				land = false;
			}
			if (s == Reise.Stand.DA && p.isInWater()) {
				return null; // noch kein Land: weiter
			}
			if (s == Reise.Stand.DA || s == Reise.Stand.KEIN_WEG && ++versuche >= 4) {
				Reise.stopp();
				return "Hier versuche ich es nochmal.";
			}
			return null;
		}

		@Override
		public String was() {
			return "geht in eine andere Gegend";
		}
	}

	private static final String KOHLE_NEBENBEI = "Kohle (fürs Schmelzen später)";

	private static List<BlockPos> sichtbareKohle(LocalPlayer p) {
		List<BlockPos> l = new ArrayList<>();
		BlockPos fuss = p.blockPosition();
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-12, -6, -12), fuss.offset(12, 6, 12))) {
			BlockState s = p.level().getBlockState(b);
			if ((s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE)) && Sicht.sichtbar(p.level(), p, b)) {
				l.add(b.immutable());
				if (l.size() >= 1) {
					break;
				}
			}
		}
		return l;
	}

	/** Eisen- oder Diamant-Ausrüstung: bauen, was geht; sonst schmelzen oder Erz holen. */
	private static void metallPlanen(Minecraft mc, LocalPlayer p, List<Object[]> plan, Teil[] teile, int stufe, Item metall,
			String name, boolean eisen) {
		List<Teil> fehlt = new ArrayList<>();
		for (Teil t : teile) {
			if (stufe(p, endung(t.item())) < stufe && (Ziel.brauche(t.item()) || t.item() == Items.IRON_PICKAXE && hilfsPicke(p)) && !(Durchspielen.nurNoetig() && (!endung(t.item()).equals("_pickaxe") || eisen && Durchspielen.ohneEisenpicke()))) {
				fehlt.add(t);
			}
		}
		if (eisen && ohnePanzer(p) && !Durchspielen.nurNoetig()) { // in der Höhle zuerst, was ihn am Leben hält
			fehlt.sort(java.util.Comparator.comparingInt(t -> t.item() == Items.IRON_CHESTPLATE ? 0 : t.item() == Items.IRON_LEGGINGS ? 1 : 2));
		}
		// Zum Durchspielen zählt zuerst die Diamantspitzhacke: die ersten Diamanten nicht für ein Schwert ausgeben
		if (!eisen && Durchspielen.an && fehlt.stream().anyMatch(t -> t.item() == Items.DIAMOND_PICKAXE)) {
			fehlt.removeIf(t -> t.item() != Items.DIAMOND_PICKAXE);
		}
		if (eisen && (Ziel.brauche(Items.SHIELD) || schildZuerst(p)) && !Werkbank.hat(p, s -> s.is(Items.SHIELD)) && !p.getOffhandItem().is(Items.SHIELD)) {
			fehlt.add(schildZuerst(p) ? 0 : Math.min(fehlt.size(), 1), new Teil(Items.SHIELD, 1));
		}
		if (eisen && Ziel.brauche(Items.BUCKET) && !Werkbank.hat(p, s -> s.is(Items.BUCKET) || s.is(Items.WATER_BUCKET))) {
			fehlt.add(new Teil(Items.BUCKET, 3));
		}
		if (fehlt.isEmpty()) {
			return;
		}
		if (eisen && zaehlen(p, s -> s.is(Items.IRON_NUGGET)) >= 9) {
			plan.add(Durchspielen.klumpen(p));
		}
		int hab = zaehlen(p, s -> s.is(metall));
		int brauche = 0;
		List<CraftPlan.Wunsch> bauen = new ArrayList<>();
		int rest = hab;
		for (Teil t : fehlt) {
			brauche += t.kosten();
			// Auf die Rüstung sparen: Axt und Eimer erst, wenn davor nichts mehr fehlt
			boolean spaeter = (t.item() == Items.BUCKET || endung(t.item()).equals("_axe")) && brauche > hab;
			if (t.kosten() <= rest && !spaeter) {
				rest -= t.kosten();
				bauen.add(new CraftPlan.Wunsch(t.item(), 1));
			}
		}
		// Kein Holz für Stöcke? Dann zuerst die Rüstung, dafür braucht es keins
		if (zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + zaehlen(p, s -> s.is(ItemTags.PLANKS)) + zaehlen(p, s -> s.is(Items.STICK)) < 6
				&& bauen.stream().anyMatch(w -> !HOLZTEIL.test(w.item()))) {
			bauen.removeIf(w -> HOLZTEIL.test(w.item()));
		}
		if (!bauen.isEmpty()) {
			plan.add(new Object[] {name + "-Ausrüstung", (Runnable) () -> herstellen(bauen, name + "-Ausrüstung")});
		}
		int fehltMetall = brauche - hab - (eisen ? zaehlen(p, s -> s.is(Items.RAW_IRON)) + Ofen.imFeuer : 0);
		if (eisen && Durchspielen.an && fehltMetall > 0) {
			// Gleich mit: Feuerzeug und zwei Ersatz-Schilde, sonst sucht er später nochmal extra. Aber nur, was er nicht schon hat
			int schilde = zaehlen(p, x -> x.is(Items.SHIELD)) + (p.getOffhandItem().is(Items.SHIELD) ? 1 : 0);
			fehltMetall += (Durchspielen.zuenden(p) ? 0 : 1) + (Durchspielen.nurNoetig() ? 0 : Math.max(0, 2 - Math.max(0, schilde - 1)));
		}
		Object[] holen = fehltMetall <= 0 ? null : new Object[] {name + " holen", (eisen ? "eisen " : "diamanten ") + Math.max(eisen ? 3 : 1, Math.min(fehltMetall, 24))};
		// Nicht wegen zwei Stück Eisen die Öfen aufstellen: erst mehr sammeln
		boolean zuWenig = hab + zaehlen(p, s -> s.is(Items.RAW_IRON)) < Math.min(schmelzAb(p), brauche); // daraus wird noch kein Teil
		if (eisen && holen != null && (stufe(p, "_pickaxe") >= 3 || zuWenig && stufe(p, "_pickaxe") >= 2 || Durchspielen.nurNoetig() && Durchspielen.ohneEisenpicke()) && zaehlen(p, s -> s.is(Items.RAW_IRON)) < 12 && !schildZuerst(p)) {
			plan.add(holen);
			holen = null;
		}
		if (eisen && zaehlen(p, s -> s.is(Items.RAW_IRON)) > 0) {
			int rohEisen = zaehlen(p, s -> s.is(Items.RAW_IRON));
			if (Ofen.feuer(p) < rohEisen * 0.75) { // reicht nicht für alles: zuerst Kohle (hier unten) oder Holz
				if (stufe(p, "_pickaxe") >= 1 && unterErde(p)) {
					plan.add(new Object[] {"Brennstoff", (Runnable) () -> kohleErz(rohEisen / 8 + 1)});
				}
				plan.add(new Object[] {"Brennstoff aus Holz", "holz 6"});
			}
			if (Werkbank.hat(p, Ofen::brennstoff)) {
				plan.add(new Object[] {"Eisen schmelzen", (Runnable) () -> schmelzenMitOfen(p)});
			} else {
				plan.add(new Object[] {"Brennstoff", "holz 6"});
			}
		}
		if (holen != null) {
			plan.add(holen);
		}
	}

	/** Fehlt noch viel Eisen, lohnt sich zuerst eine Eisenspitzhacke: Damit gräbt er ein Fünftel schneller, und sie hält doppelt so lange. */
	private static boolean hilfsPicke(LocalPlayer p) {
		if (!fortschritt || !Ziel.an || Haus.an || Stash.an || Durchspielen.an || Stufen.voll() || Ziel.brauche(Items.IRON_PICKAXE) || stufe(p, "_pickaxe") >= 3) {
			return false;
		}
		int offen = -zaehlen(p, s -> s.is(Items.RAW_IRON) || s.is(Items.IRON_INGOT));
		for (Teil t : EISEN) {
			offen += stufe(p, endung(t.item())) < 3 && Ziel.brauche(t.item()) ? t.kosten() : 0;
		}
		return offen >= 12;
	}

	/** Erstes Eisen: nur schmelzen, was gleich gebraucht wird (Schild, Eisenspitzhacke). Jedes Stück mehr sind zehn Sekunden Herumstehen. */
	private static int nurFuerSchild(LocalPlayer p) {
		int roh = zaehlen(p, s -> s.is(Items.RAW_IRON));
		if (!fortschritt || !schildZuerst(p) || Werkbank.hat(p, s -> s.is(Items.IRON_INGOT))) {
			return Integer.MAX_VALUE;
		}
		int offen = Ziel.brauche(Items.BUCKET) && !Werkbank.hat(p, s -> s.is(Items.BUCKET) || s.is(Items.WATER_BUCKET)) ? 3 : 0;
		for (Teil t : EISEN) {
			offen += stufe(p, endung(t.item())) < 3 && Ziel.brauche(t.item()) ? t.kosten() : 0;
		}
		int jetzt = 1;
		if (stufe(p, "_pickaxe") < 3 && Ziel.brauche(Items.IRON_PICKAXE)) {
			jetzt += 3;
			offen -= 3;
		} else if (hilfsPicke(p)) {
			jetzt += 3;
		}
		// Reicht der Rest schon für das nächste Teil, lohnt es sich, gleich alles zu schmelzen
		return roh > jetzt && (offen <= 0 || roh - jetzt < Math.min(8, offen)) ? jetzt : Integer.MAX_VALUE;
	}

	/** Nach dem Ofen craftet er gleich am selben Platz weiter: so lange bleibt die Werkbank stehen. */
	static boolean werkbankBleibt(LocalPlayer p) {
		return fortschritt && art == Art.HERSTELLEN && !Haus.an && !Stash.an && (zielName.endsWith("Ofen") || zielName.endsWith("Öfen"))
				&& Werkbank.hat(p, s -> s.is(Items.RAW_IRON));
	}

	/** Schmelzen; fehlt ein Ofen (auch keiner in der Nähe), erst einen bauen. */
	static void schmelzenMitOfen(LocalPlayer p) {
		Ofen.nurFuerSchild(p, nurFuerSchild(p), fortschritt && schildZuerst(p) && !Werkbank.hat(p, s -> s.is(Items.IRON_INGOT)));
		int da = zaehlen(p, s -> s.is(Items.FURNACE)), dabei = da;
		BlockPos fuss = p.blockPosition();
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-6, -3, -6), fuss.offset(6, 3, 6))) {
			if (p.level().getBlockState(b).is(Blocks.FURNACE)) {
				da++;
			}
		}
		da = Math.max(da, dabei + Ofen.bekannte(p)); // vorhin schon einen hingestellt: dahin zurück
		// Viel zu schmelzen: mehrere Öfen, wenn genug Stein übrig ist
		int soll = Ofen.wieViele(p), stein = (zaehlen(p, s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS)) - (Durchspielen.nurNoetig() || unterErde(p) ? 6 : 24)) / 8;
		if (unterErde(p) && stufe(p, "_pickaxe") >= 1 && Ofen.sachen(p) >= 6) {
			// Hier ist überall Stein, aber acht Stück abbauen dauert auch zehn Sekunden: dafür lohnt sich nur ein zweiter oder dritter Ofen
			stein = Math.max(stein, (Ofen.sachen(p) >= 12 ? 3 : 2) - da);
		}
		int mehr = Math.max(da == 0 ? 1 : 0, Math.min(soll - da, stein));
		if (Haus.an && da > 0 && zaehlen(p, Ofen::schmelzbar) < 14) {
			mehr = 0; // für die paar Sachen reicht der Ofen im Haus, ein zweiter steht nur im Weg
		}
		CraftPlan.Wunsch bretter = Ofen.bretter(p);
		if (mehr <= 0 && bretter == null) {
			schmelzenStarten();
		} else {
			List<CraftPlan.Wunsch> l = new ArrayList<>();
			if (mehr > 0) {
				l.add(new CraftPlan.Wunsch(Items.FURNACE, dabei + mehr));
			}
			if (bretter != null) {
				l.add(bretter);
			}
			herstellen(l, mehr <= 0 ? "Bretter zum Verbrennen" : mehr > 1 ? mehr + " Öfen" : "Ofen");
			DANACH.add(HolBot::schmelzenStarten);
		}
	}

	/** Um das Monster eine Weile einen Bogen machen. Plünderer schießen weit und ziehen zu mehreren herum: dort lange nicht mehr hin. */
	private static void meideMonster(LocalPlayer p, Entity monster, int radius, boolean horde) {
		boolean pluenderer = monster instanceof net.minecraft.world.entity.monster.illager.Pillager && !Werkbank.hat(p, s -> s.is(Items.IRON_SWORD) || s.is(Items.DIAMOND_SWORD));
		Gemerkt.meide(p, monster.blockPosition(), pluenderer ? 55 : radius, 20 * (pluenderer ? 240 : horde ? 90 : 45));
	}

	private static boolean jagt() {
		return art == Art.JAGEN || nebenJagd;
	}

	private static void neuSuchen() {
		serie = 0;
		serieOrt = null;
		if (phase == Phase.REISEN) {
			Reise.stopp();
		}
		Sicht.wegVergessen();
		phase = Phase.SUCHEN;
		zielPunkt = null;
		weg = List.of();
		block = null;
		ticks = 0;
		stecken = 0;
		geoeffnet = false;
		hindernis = null;
		erkunden = false;
	}

	/** Kurz überlegen und sich dabei manchmal umschauen. */
	private static void ueberlegen(LocalPlayer p, int von, int bis) {
		if (eilig()) { // beim Durchspielen steht er nicht herum
			pause = Mensch.ticks(0, 2);
			schauPunkt = null;
			return;
		}
		pause = Mensch.ticks(von / 3, bis / 3);
		schauPunkt = null;
		if (von >= 12 && Mensch.chance(0.3)) { // nur, wenn er irgendwo neu ankommt, nicht nach jedem Block
			Entity e = p.level().getEntities(p, p.getBoundingBox().inflate(12), x -> x.isAlive() && !(x instanceof ItemEntity) && p.hasLineOfSight(x))
					.stream().findAny().orElse(null);
			schauPunkt = e != null && Mensch.chance(0.6) ? e.getEyePosition() : Mensch.umschauPunkt(p);
		}
	}

	// ------------------------------------------------------------------ Herstellen (Werkzeug, Brot, KI-Craften)

	private static void herstellenSuchen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		String was = herstellenPlanen(mc, p, true);
		switch (was) {
			case "craft" -> {
			}
			case "fertig" -> fertig(mc, "Fertig: " + zielName + " ist im Inventar.");
			case "holz" -> {
				brauchtNoch = fehlend(mc, p, ItemTags.LOGS, Items.OAK_LOG);
				sammelBlock = s -> s.is(BlockTags.LOGS);
				sammelName = "Holz";
				steinSuche = false;
				suchen(mc, p, level);
			}
			case "stein" -> {
				brauchtNoch = fehlend(mc, p, ItemTags.STONE_CRAFTING_MATERIALS, Items.COBBLESTONE);
				sammelBlock = s -> s.is(Blocks.STONE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.DEEPSLATE)
						|| s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.BLACKSTONE);
				sammelName = "Stein";
				steinSuche = true;
				suchen(mc, p, level);
			}
			case "spitzhacke" -> {
				List<CraftPlan.Wunsch> l = new ArrayList<>(wuensche);
				l.add(0, new CraftPlan.Wunsch(Items.WOODEN_PICKAXE, 1));
				wuensche = l;
			}
			default -> stoppen(mc, "Gestoppt: " + was);
		}
	}

	/** So viel Holz oder Stein fehlt ihm für seine Wünsche noch. */
	private static int brauchtNoch;
	private static int gerechnet, gerechnetHat;

	private static int fehlend(Minecraft mc, LocalPlayer p, net.minecraft.tags.TagKey<Item> art, Item sorte) {
		int hat = zaehlen(p, s -> s.is(art));
		if (hat == gerechnetHat && Math.abs(p.tickCount - gerechnet) < 40) {
			return brauchtNoch;
		}
		gerechnet = p.tickCount;
		gerechnetHat = hat;
		Map<Item, Integer> inv = new HashMap<>();
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (!s.isEmpty()) {
				inv.merge(s.getItem(), s.getCount(), Integer::sum);
				if (s.is(art)) {
					sorte = s.getItem();
				}
			}
		}
		if (sorte != Items.COBBLESTONE) {
			inv.merge(Items.COBBLESTONE, 64, Integer::sum); // fehlender Stein kommt danach dran
		}
		var rez = rezepte(mc);
		int viel = 0;
		Map<Item, Integer> alles = new HashMap<>(inv);
		alles.merge(sorte, 64, Integer::sum);
		int geht = CraftPlan.planen(rez, alles, wuensche).geschafft();
		for (viel = 1; viel < 24; viel++) {
			Map<Item, Integer> m = new HashMap<>(inv);
			m.merge(sorte, viel, Integer::sum);
			if (CraftPlan.planen(rez, m, wuensche).geschafft() >= geht) {
				break;
			}
		}
		return viel;
	}

	/** Inventar fast voll? Dann Kram wegwerfen. true = hat damit angefangen. */
	private static boolean aufraeumen(Minecraft mc, LocalPlayer p) {
		if (!fortschritt || phase == Phase.TURM || !p.onGround() && !p.isInWater() || blockiert(mc) || !Ballast.noetig(p)) {
			return false;
		}
		Ballast.starten(mc, p);
		return true;
	}

	/**
	 * Was fehlt für die Wünsche? "craft" (Werkbank gestartet), "fertig", "holz", "stein", "spitzhacke" (für Stein
	 * erst eine Holzspitzhacke) oder ein Fehlertext.
	 */
	private static String herstellenPlanen(Minecraft mc, LocalPlayer p, boolean starten) {
		Map<Item, Integer> inv = new HashMap<>();
		Item holzArt = Items.OAK_LOG;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (!s.isEmpty()) {
				inv.merge(s.getItem(), s.getCount(), Integer::sum);
				if (s.is(ItemTags.LOGS)) {
					holzArt = s.getItem();
				}
			}
		}
		Item holz = holzArt;
		List<CraftPlan.Wunsch> w = wuensche;
		if (Werkbank.gemerkte(p) != null && w.stream().noneMatch(x -> x.item() == Items.CRAFTING_TABLE)) {
			inv.merge(Items.CRAFTING_TABLE, 1, Integer::sum); // seine steht noch hier: keine neue machen
		}
		var rez = rezepte(mc);
		CraftPlan.Plan jetzt = CraftPlan.planen(rez, inv, w);
		Map<Item, Integer> mitHolz = new HashMap<>(inv);
		mitHolz.merge(holz, 64, Integer::sum);
		Map<Item, Integer> mitStein = new HashMap<>(mitHolz);
		mitStein.merge(Items.COBBLESTONE, 64, Integer::sum);
		CraftPlan.Plan[] r = {jetzt, CraftPlan.planen(rez, mitHolz, w), CraftPlan.planen(rez, mitStein, w)};
		if (r[0].geschafft() == w.size() && r[0].schritte().isEmpty()) {
			return "fertig";
		}
		if (r[0].geschafft() < w.size() && r[1].geschafft() > r[0].geschafft()) {
			return "holz";
		}
		// Erst den ganzen Stein holen, dann alles auf einmal craften: sonst stellt er die Werkbank zweimal hin
		if (r[0].geschafft() < w.size() && r[2].geschafft() > r[0].geschafft() && besteSpitzhacke(p) >= 1 && r[1].geschafft() == r[0].geschafft()) {
			return "stein";
		}
		if (!r[0].schritte().isEmpty()) {
			if (starten && aufraeumen(mc, p)) {
				return "craft"; // erst Platz schaffen, sonst fällt etwas herunter
			}
			if (starten) {
				Werkbank.craften(r[0].schritte());
				oben(p, "craftet " + r[0].schritte().size() + " Schritt(e)", ChatFormatting.YELLOW);
			}
			return "craft";
		}
		if (r[2].geschafft() > r[0].geschafft()) {
			return besteSpitzhacke(p) >= 1 ? "stein" : "spitzhacke";
		}
		if ("Brot".equals(zielName)) {
			return "fertig"; // zwischendurch schon gegessen
		}
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HERSTELLEN geht nicht: {} aus {}", w, inv);
		}
		return "Ich weiß nicht, wie ich " + itemName(w.get(r[0].geschafft()).item()) + " herstellen soll. Mir fehlen Zutaten, "
				+ "die ich nicht selbst holen kann.";
	}

	private static void craftFertig(Minecraft mc, boolean ok) {
		tastenLos(mc);
		if (!ok) {
			if (++craftFehler >= 3) {
				stoppen(mc, "Gestoppt: " + Werkbank.fehler());
				return;
			}
			melden(Werkbank.fehler() + " Ich versuche es nochmal.", false);
		}
		neuSuchen();
		ueberlegen(Minecraft.getInstance().player, 3, 10);
	}

	/** 0 = keine, 1 = Holz/Gold, 2 = Stein/Kupfer, 3 = Eisen, 4 = Diamant, 5 = Netherit. */
	private static int besteSpitzhacke(LocalPlayer p) {
		int beste = 0;
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(ItemTags.PICKAXES)) {
				beste = Math.max(beste, Werkbank.stufe(s));
			}
		}
		return beste;
	}

	private static String itemName(Item item) {
		return item.getDefaultInstance().getHoverName().getString();
	}

	// ------------------------------------------------------------------ Suchen, Erkunden, Graben

	/** Blöcke, die man von hier sieht (nächste zuerst, höchstens {@code max}). */
	private static boolean nass(ClientLevel level, BlockPos b) {
		for (Direction d : Direction.values()) {
			if (level.getFluidState(b.relative(d)).is(net.minecraft.tags.FluidTags.WATER)) {
				return true;
			}
		}
		return false;
	}

	/** Direkt daneben oder darüber ist Lava: abgebaut würde sie herauslaufen. */
	private static boolean anLava(ClientLevel level, BlockPos b) {
		for (Direction d : Direction.values()) {
			if (d != Direction.DOWN && level.getFluidState(b.relative(d)).is(net.minecraft.tags.FluidTags.LAVA)) {
				return true;
			}
		}
		return false;
	}

	private static List<BlockPos> sichtbareZiele(ClientLevel level, LocalPlayer p, int radius, int max) {
		BlockPos mitte = p.blockPosition();
		List<BlockPos> kandidaten = new ArrayList<>();
		boolean duenn = duennerBoden(p);
		for (BlockPos pos : BlockPos.betweenClosed(mitte.offset(-radius, -8, -radius), mitte.offset(radius, 8, radius))) {
			if (sammelBlock.test(level.getBlockState(pos)) && !UNERREICHBAR.contains(pos)
					// Auf einer Brücke nicht den Block abbauen, auf dem er steht
					&& !(duenn && pos.getY() < mitte.getY() && Math.abs(pos.getX() - mitte.getX()) < 2 && Math.abs(pos.getZ() - mitte.getZ()) < 2)
					// Das eigene Feld ernten und die eigenen Kisten benutzen darf er
					&& !(art == Art.FARM || art == Art.VERSTAUEN ? Gemerkt.schutz(pos.getX(), pos.getZ()) : Gemerkt.schutz(pos)) && !(art != Art.VERSTAUEN && Gemerkt.gemieden(pos)) && freiLiegend(level, pos)
					&& (art == Art.VERSTAUEN || !anLava(level, pos) && !Lernen.meiden(pos))) {
				kandidaten.add(pos.immutable());
			}
		}
		if (steinSuche) {
			kandidaten.removeIf(b -> nass(level, b)); // Stein gibt es überall: dafür nicht tauchen, lieber an Land eine Treppe graben
		}
		// Trockenes zuerst: unter Wasser gräbt man langsam und bekommt keine Luft
		kandidaten.sort(Comparator.comparingDouble(b -> b.distSqr(mitte) + (nass(level, b) ? 900 : 0)));
		List<BlockPos> sichtbar = new ArrayList<>();
		int geprueft = 0;
		for (BlockPos pos : kandidaten) {
			if (geprueft++ > 400 || sichtbar.size() >= max) {
				break;
			}
			if (art == Art.ERZ && !inReichweite(p, pos)) {
				continue; // beim Strip-Mining nur, was direkt am Gang liegt (nicht in Höhlen gehen)
			}
			// Kisten kennst du ja; alles andere nur, wenn man es wirklich sieht
			if (art == Art.VERSTAUEN || art == Art.ERZ && AUFGEDECKT.contains(pos) || Sicht.sichtbar(level, p, pos)) {
				sichtbar.add(pos);
			}
		}
		return sichtbar;
	}

	private static void suchen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		if (sammelBlock == null) {
			return;
		}
		List<BlockPos> ziele = sichtbareZiele(level, p, art == Art.ERZ ? 5 : SUCH_RADIUS, 6);
		if (ziele.isEmpty()) {
			if (art == Art.FARM) {
				fertig(mc, abgebaut > 0 ? "Fertig: " + abgebaut + " Pflanzen geerntet und neu gepflanzt. Mehr ist noch nicht reif."
						: "Hier sehe ich nichts Reifes. Versuch es später nochmal.");
			} else if (art == Art.VERSTAUEN) {
				stoppen(mc, "Gestoppt: Keine Kiste oder kein Fass in der Nähe, an das ich drankomme.");
			} else if (art == Art.ERZ && vordenken(p, level)) {
				return;
			} else if (art == Art.ERZ || steinSuche) {
				grabenStarten(mc, p);
			} else if (fortschritt && KOHLE_NEBENBEI.equals(fortSchritt)) {
				// Die Kohle nimmt er nur mit, weil er gerade welche sieht: dafür nicht weiter durch die Gegend laufen
				if (abgebaut > 0) {
					fertig(mc, "Fertig: Die Kohle hier habe ich.");
				} else {
					stoppen(mc, "Gestoppt: An die Kohle komme ich nicht heran.");
				}
			} else if (sammelName.equals("Holz") && ausgrabenStarten(mc, p, level)) {
				erkundet = 0; // Bäume gibt es nur oben
			} else if (erkundet < maxErkunden()) {
				erkunden(mc, p, level);
			} else if (ausgrabenStarten(mc, p, level)) {
				erkundet = 0; // erst nach oben, dort nochmal suchen
			} else if (abgebaut > 0 && art == Art.SAMMELN && !dranbleiben("Hier ist nichts mehr.")) {
				fertig(mc, "Nur " + abgebaut + "x " + sammelName + " gefunden. Ich habe mich überall umgeschaut, mehr ist hier nicht.");
			} else if (art != Art.SCHRITT) {
				stoppen(mc, "Gestoppt: Ich habe mich " + maxErkunden() + "-mal umgeschaut und kein " + sammelName + " gefunden.");
			}
			return;
		}
		erkundet = 0;
		for (BlockPos ziel : ziele) {
			ueberlegen(p, 4, 16); // kurz "überlegen"
			gehBlick = (float) Mensch.zufall(5, 25);
			if (inReichweite(p, ziel) && !(steinSuche && p.isInWater())) {
				block = ziel;
				phase = art == Art.VERSTAUEN ? Phase.KISTE : Phase.ABBAUEN;
				ticks = 0;
				hindernisse = 0;
				return;
			}
			List<BlockPos> w = wegFinden(level, stehPlatz(level, p), ziel);
			// Außen um den ganzen See herum? Dann lieber gerade hinüber
			boolean umweg = w != null && steinSuche && w.size() > 15 + 2.5 * Math.sqrt(ziel.distSqr(p.blockPosition()));
			if (w != null && !umweg) {
				wegStarten(p, w);
				block = ziel;
				return;
			}
			if (art != Art.FARM && ziel.equals(ziele.get(0))) {
				// Ohne Graben kommt er nicht hin: der neue Wegfinder darf ein bisschen graben und bauen
				Reise.zu(ziel, 3.4, steinSuche);
				Reise.hoechstens(umweg ? 160 : 60);
				block = ziel;
				erkunden = false;
				phase = Phase.REISEN;
				ticks = 0;
				return;
			}
			UNERREICHBAR.add(ziel);
			Lernen.unerreicht(ziel);
		}
		if (UNERREICHBAR.size() > 60) {
			stoppen(mc, "Gestoppt: Ich finde keinen Weg zu " + sammelName + ".");
		}
	}

	private static void wegStarten(LocalPlayer p, List<BlockPos> w) {
		weg = w;
		wegIndex = 0;
		phase = Phase.LAUFEN;
		ticks = 0;
		stecken = 0;
		letztePos = p.position();
		wegVersatz = Vec3.ZERO; // direkter Weg, kein Schlenker
	}

	/** Nichts zu sehen: in eine neue Richtung laufen und sich dort umschauen. */
	private static void erkunden(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (art == Art.RUECKWEG && todOrt != null) {
			// Zurück zu den Sachen: immer Richtung Todesort
			erkundWinkel = (float) Math.toDegrees(Math.atan2(-(todOrt.getX() + 0.5 - p.getX()), todOrt.getZ() + 0.5 - p.getZ()));
		} else if (art == Art.BASEN) {
			erkundWinkel = basenRichtung != null ? basenRichtung : basenWinkel; // Richtung bleibt (auch nach Pausen)
			if (Boot.bootDa(level, p) && Boot.wasserVorne(level, p, erkundWinkel)) {
				Boot.starten(erkundWinkel);
				return;
			}
		} else if (erkundet == 0) {
			float w = Gemerkt.richtung(level, p, sammelName.equals("Holz"), null);
			erkundWinkel = Float.isNaN(w) ? (float) Mensch.zufall(0, 360) : w;
			insel = Float.isNaN(w);
			if (insel && Boot.bootDa(level, p) && Boot.wasserVorne(level, p, erkundWinkel)) {
				melden("Hier ist rundum Wasser. Ich fahre mit dem Boot weiter.", false);
				Boot.starten(erkundWinkel);
				return;
			}
		} else if (!Reise.unterwegs()) {
			// Nicht aufs Meer hinaus: führt die Richtung ins Wasser, eine bessere nehmen
			Vec3 r = Vec3.directionFromRotation(0, erkundWinkel);
			float w = Gemerkt.richtung(level, p, sammelName.equals("Holz"), r);
			if (!Float.isNaN(w)) {
				erkundWinkel = w;
			}
		}
		erkundet++;
		if ((art != Art.BASEN || p.isInWater()) && !Reise.unterwegs() && erkundenWeit(p)) {
			return;
		}
		// Lange geradeaus in EINE Richtung (wie ein Mensch, der etwas sucht); nur abbiegen, wenn es nicht weitergeht
		for (float abweichung : new float[] {0F, 20F, -20F, 45F, -45F, 90F, -90F, 160F}) {
			float winkel = erkundWinkel + abweichung;
			Vec3 richtung = Vec3.directionFromRotation(0, winkel);
			for (int weite : art == Art.BASEN ? new int[] {48, 32, 24, 16} : new int[] {32, 24, 16}) {
				BlockPos ziel = BlockPos.containing(p.position().add(richtung.scale(weite)));
				for (int dy = 6; dy >= -8; dy--) {
					BlockPos z = ziel.atY(p.getBlockY() + dy);
					if (!begehbar(level, z)) {
						continue;
					}
					// Holz und Tiere gibt es nicht in Höhlen: oben bleiben
					if (art != Art.ERZ && !steinSuche && level.canSeeSky(p.blockPosition()) && !level.canSeeSky(z)) {
						break;
					}
					List<BlockPos> w = wegFinden(level, stehPlatz(level, p), z);
					if (w != null && w.size() > 4) {
						wegStarten(p, w);
						erkunden = true;
						erkundWinkel = winkel; // in der neuen Richtung bleiben
						if (art == Art.BASEN) {
							// feste Richtung: nur kurz ausweichen, danach wieder zurück auf Kurs
							basenWinkel = basenRichtung != null ? basenRichtung : winkel;
							BasenSuche.weitergekommen();
							oben(p, "sucht Basen (Strecke " + erkundet + ")", ChatFormatting.YELLOW);
						} else {
							oben(p, "sieht kein " + sammelName + ", schaut sich weiter um (" + erkundet + "/" + maxErkunden() + ")",
									ChatFormatting.YELLOW);
						}
						return;
					}
					break;
				}
			}
		}
		if (ausgrabenStarten(mc, p, level)) {
			return; // unter der Erde und kein Weg: nach oben graben
		}
		if (art == Art.BASEN && BasenSuche.festgefahren()) {
			if (basenRichtung == null) {
				basenWinkel += 180; // hier geht es nicht weiter: umdrehen
			} else {
				erkundWinkel += Mensch.chance(0.5) ? 90 : -90; // feste Richtung: seitlich drumherum versuchen
			}
		}
		ueberlegen(p, 15, 30); // hier kommt man nicht weg: wenigstens umschauen
	}

	private static int reiseFehler;
	/** Rundum nur Wasser (beim letzten Umschauen). */
	private static boolean insel;

	private static int uferStuecke;

	/** Weit in eine Richtung laufen (mit {@link Reise}), ohne etwas kaputt zu machen. false = lieber der alte Weg. */
	private static boolean erkundenWeit(LocalPlayer p) {
		if (reiseFehler >= 4) {
			reiseFehler = 0;
			return false;
		}
		if (art != Art.RUECKWEG && Ufer.dort(sammelBlock) && p.level() instanceof ClientLevel level) {
			BlockPos ufer = Ufer.naechstes(level, p);
			if (ufer != null) {
				Ufer.abhaken(ufer);
				if (++uferStuecke % 4 != 0 && erkundet > 1) {
					erkundet--; // am Ufer sind es kurze Stücke: dranbleiben, solange es weitergeht
				}
				Vec3 hin = Vec3.atCenterOf(ufer).subtract(p.position());
				erkundWinkel = (float) Math.toDegrees(Math.atan2(-hin.x, hin.z));
				Reise.zuXZ(ufer.getX(), ufer.getZ(), 4);
				Reise.nurLaufen();
				Reise.hoechstens(260);
				phase = Phase.REISEN;
				erkunden = true;
				ticks = 0;
				oben(p, "sieht kein " + sammelName + ", sucht am Wasser weiter (" + erkundet + "/" + maxErkunden() + ")", ChatFormatting.YELLOW);
				return true;
			}
		}
		Vec3 r = Vec3.directionFromRotation(0, erkundWinkel);
		int weit = art == Art.RUECKWEG && todOrt != null ? (int) Math.min(80, Math.sqrt(p.blockPosition().distSqr(todOrt))) : Mensch.ticks(55, 80);
		Reise.zuXZ((int) (p.getX() + r.x * weit), (int) (p.getZ() + r.z * weit), 4);
		if (art != Art.RUECKWEG && reiseFehler % 2 == 0) { // sitzt er in einer Grube fest, darf er beim nächsten Mal auch graben
			Reise.nurLaufen();
		}
		Reise.hoechstens(260 + 700 * Gemerkt.abgesucht(p));
		phase = Phase.REISEN;
		erkunden = true;
		ticks = 0;
		oben(p, "sieht kein " + sammelName + ", schaut sich weiter um (" + erkundet + "/" + maxErkunden() + ")", ChatFormatting.YELLOW);
		return true;
	}

	/** Zum Ziel, das ohne Graben nicht erreichbar ist (oder beim Umschauen): laufen und dabei die Augen offen halten. */
	private static void unterwegsSchauen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (nachOben && phase != Phase.REISEN) {
			nachOben = false;
		}
		if (ticks % 10 == 0) {
			wegMerken(p);
		}
		if (erkunden && !(nachOben && unterErde(p)) && ticks % 20 == 0 && (jagt() ? sichtbaresTier(p) != null
				: sammelBlock != null && !sichtbareZiele(level, p, 16, 1).isEmpty())) {
			erkundet = Math.max(0, erkundet - 1);
			Reise.stopp();
			tastenLos(mc);
			neuSuchen();
			return;
		}
		if (!erkunden && block != null && (sammelBlock == null || !sammelBlock.test(level.getBlockState(block)))) {
			Reise.stopp(); // der Block ist schon weg
			neuSuchen();
			return;
		}
		if (laufAn && flacheHoehlen <= FLACH && ticks % 10 == 0 && Durchspielen.naechsteHoehle(mc, p, grabHoehe, false) != null) {
			laufAn = false; // unterwegs eine Höhle gesehen: gleich hin
			Reise.stopp();
			tastenLos(mc);
			neuSuchen();
			return;
		}
		Reise.Stand s = Reise.tick(mc, p);
		if (s == Reise.Stand.LAEUFT) {
			return;
		}
		laufAn = false;
		Reise.stopp();
		tastenLos(mc);
		if (erkunden) {
			hoehlenZiel = null; // angekommen, oder es geht dort nicht hin
			if (s == Reise.Stand.KEIN_WEG) {
				besteMal = 99; // zu Fuß kommt er nicht in die Höhle, die er kennt: nicht achtmal dasselbe versuchen
				if (nachOben) {
					nachObenVersuche++;
				}
				reiseFehler++;
				erkundet = Math.max(1, erkundet);
				erkundWinkel += Mensch.chance(0.5) ? 70 : -70; // hier geht es nicht weiter: andere Richtung
			} else {
				reiseFehler = 0;
			}
			neuSuchen();
			if (s == Reise.Stand.DA) {
				ueberlegen(p, 8, 20);
			}
		} else if (s == Reise.Stand.DA && block != null && inReichweite(p, block)) {
			phase = art == Art.VERSTAUEN ? Phase.KISTE : Phase.ABBAUEN;
			ticks = 0;
			hindernisse = 0;
		} else {
			if (block != null) {
				UNERREICHBAR.add(block);
				Lernen.unerreicht(block);
			}
			neuSuchen();
		}
	}

	/** Wirklich unter der Erde, nicht nur unter einem Baum oder Dach. */
	static boolean unterErde(LocalPlayer p) {
		BlockPos hier = p.blockPosition();
		// Im Fluss oder See getaucht: über dem Wasser ist gleich der Himmel, das ist nicht unter der Erde
		for (int i = 0; i < 30 && p.level().getFluidState(hier).is(net.minecraft.tags.FluidTags.WATER); i++) {
			hier = hier.above();
		}
		if (p.level().canSeeSky(hier)) {
			return false;
		}
		int drunter = 0;
		for (int[] d : new int[][] {{0, 0}, {4, 0}, {-4, 0}, {0, 4}, {0, -4}}) {
			if (p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX() + d[0],
					p.getBlockZ() + d[1]) > p.getY() + 1.5) {
				drunter++;
			}
		}
		return drunter >= 4;
	}

	/** Unter der Erde (kein Himmel zu sehen): eine Treppe nach oben graben, oben weitersuchen. */
	private static boolean ausgrabenStarten(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (phase != Phase.GRABEN) {
			ausgraben = false; // beim Hochgraben unterbrochen (gegessen, gekämpft): wieder damit anfangen
		}
		if (!unterErde(p) || ausgraben || Stash.mittendrin(mc) && besteSpitzhacke(p) >= 1) {
			return false; // aus der großen Halle klettert er nicht durch die eigene Decke hinaus
		}
		// Zuerst mit der Wegfindung (durch Höhlen, graben, hochbauen), das geht auch ohne Spitzhacke
		if (nachObenVersuche < 3 && ++nachObenStarts < 15) {
			BlockPos platz = null;
			for (int i = 0; i < 338 && (i != 169 || platz == null); i++) { // erst nah, dann doppelt so weit (über ihm kann das Meer sein)
				{
					int schritt = i < 169 ? 4 : 9, x = p.getBlockX() + (i % 13 - 6) * schritt, z = p.getBlockZ() + (i / 13 % 13 - 6) * schritt;
					BlockPos b = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
					if (level.getFluidState(b.below()).isEmpty() && (platz == null || b.distSqr(p.blockPosition()) < platz.distSqr(p.blockPosition()))) {
						platz = b;
					}
				}
			}
			if (platz != null) {
				Sicht.loslassen(mc);
				tastenLos(mc);
				Reise.zu(platz, 3);
				phase = Phase.REISEN;
				erkunden = true;
				nachOben = true;
				ticks = 0;
				if (nachObenStarts == 1) {
					melden("Hier unten finde ich das nicht. Ich gehe nach oben und suche dort weiter.", false);
				}
				return true;
			}
		}
		if (besteSpitzhacke(p) < 1) {
			return false;
		}
		int oben = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				p.getBlockX(), p.getBlockZ());
		Sicht.loslassen(mc);
		tastenLos(mc);
		Graben.starten(p, Math.max(oben, p.getBlockY() + 2));
		grabenLaeuft = true;
		ausgraben = true;
		phase = Phase.GRABEN;
		ticks = 0;
		melden("Hier unten sehe ich nichts und komme nicht weg. Ich grabe mich nach oben und suche dort weiter.", false);
		return true;
	}

	private static int grabFehler;
	private static BlockPos lavaRaus;
	private static int lavaZeit;
	private static int nachObenVersuche;
	private static int nachObenStarts;
	private static boolean nachOben;
	/** Gräbt er sich gerade nach oben (Ausgraben)? */
	private static boolean ausgraben;

	/** Der letzte Befehl (z. B. "stein 64"), um nach einer neuen Spitzhacke weiterzumachen. */
	private static String aufgabe;

	/** Kann er diesen Block mit etwas aus dem Inventar so abbauen, dass er etwas bekommt? */
	private static boolean werkzeugDa(LocalPlayer p, BlockState s) {
		if (!s.requiresCorrectToolForDrops()) {
			return true;
		}
		for (int i = 0; i < 36; i++) {
			ItemStack st = p.getInventory().getItem(i);
			if (!st.isEmpty() && st.isCorrectToolForDrops(s)) {
				return true;
			}
		}
		return false;
	}

	/** Keine passende Spitzhacke (kaputt gegangen oder nie gehabt): erst eine bauen, dann weitermachen. */
	private static void spitzhackeFehlt(Minecraft mc, LocalPlayer p, BlockState s) {
		Sicht.loslassen(mc);
		tastenLos(mc);
		if (fortschritt) {
			stoppen(mc, null); // der Planer baut zuerst Werkzeug
			weiterIn = 20;
			melden("Ich habe keine passende Spitzhacke mehr. Ich baue zuerst eine.", false);
			return;
		}
		Item pick = new ItemStack(Items.WOODEN_PICKAXE).isCorrectToolForDrops(s) && zaehlen(p, x -> x.is(ItemTags.STONE_TOOL_MATERIALS)) < 3 ? Items.WOODEN_PICKAXE
				: new ItemStack(Items.STONE_PICKAXE).isCorrectToolForDrops(s) ? Items.STONE_PICKAXE : Items.IRON_PICKAXE;
		String weiter = aufgabe;
		herstellen(List.of(new CraftPlan.Wunsch(pick, zaehlen(p, x -> x.is(pick)) + 1)), itemName(pick));
		if (weiter != null) {
			DANACH.addFirst(() -> starten(mc, weiter));
		}
		melden("Ohne passende Spitzhacke bekomme ich hier nichts. Ich baue erst eine " + itemName(pick) + ", dann mache ich weiter.", false);
	}

	/** Höhlen, in denen er bei dieser Aufgabe schon war. */

	/**
	 * Erz suchen: eine Höhle in der Nähe (offen erreichbar, ohne Himmel, etwas tiefer, viel Luft) ist schneller als
	 * graben. Höchstens 6 Höhlen pro Aufgabe, jede nur einmal.
	 */
	private static Hoehlen.Plan hoehlenPlan;
	private static int hoehlenIndex;
	private static BlockPos erzGesagt;
	private static int hoehlenLeer;
	private static BlockPos hoehlenOrt;

	/** Ist um ihn herum viel mehr Luft als in seinem eigenen Gang? */
	static boolean offeneHoehle(ClientLevel level, BlockPos fuss) {
		int luft = 0;
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-3, 0, -3), fuss.offset(3, 2, 3))) {
			luft += level.getBlockState(b).isAir() ? 1 : 0;
		}
		return luft > 50;
	}
	private static final Set<BlockPos> HOEHLEN_WAR = new HashSet<>();
	/** Dorthin ist er in der Höhle gerade unterwegs. Kommt ein Kampf oder ein Erz dazwischen, geht er danach dort weiter. */
	private static BlockPos hoehlenZiel;
	private static boolean hoehlenZielBauen;
	private static int hoehlenZielNeu;
	private static long hoehlenZielSeit;
	/** Wo er bei der Suche nach Erz schon vorbeigekommen ist: Dort hat er sich im Gehen umgesehen, also schaut er zuerst woanders. */
	private static final Set<BlockPos> HOEHLEN_WEG = new HashSet<>();

	private static void wegMerken(LocalPlayer p) {
		BlockPos hier = p.blockPosition();
		if (art == Art.ERZ && HOEHLEN_WEG.size() < 300 && HOEHLEN_WEG.stream().noneMatch(w -> w.closerThan(hier, 4))) {
			HOEHLEN_WEG.add(hier);
		}
	}

	/** Die Suche nach einem Höhleneingang an der Oberfläche: wie viele Strecken er schon gelaufen ist, wohin, und wo er überall schon geschaut hat. */
	private static int hoehlenLauf;
	private static Vec3 laufRichtung;
	private static boolean laufAn;
	private static String hoehlenFuer;
	private static long hoehlenSeit;
	/** So viele Plätze in Höhlen hat er schon angeschaut, die weit über der Erz-Höhe liegen und auch nicht nach unten führen. */
	private static int flacheHoehlen;
	private static int hoehlenTiefste = 999;

	/** So viele Stellen sieht er sich in einer Höhle an, die zu weit oben liegt und nicht tiefer führt. */
	private static final int FLACH = 2;

	/**
	 * Gibt es dieses Erz auf dieser Höhe überhaupt oft genug? Eisen: unter 42 und ganz oben in den Bergen. Gemessen in den eigenen Läufen: in Höhlen
	 * auf Höhe 50 bis 70 drei Stück in neun Minuten, unter Höhe 40 fünf bis fünfzehn in der Minute.
	 */
	private static boolean hoeheLohnt(int y) {
		return grabHoehe >= 40 || y <= grabHoehe + ("Eisenerz".equals(sammelName) ? 26 : 40) || "Eisenerz".equals(sammelName) && y >= 95;
	}
	private static final List<BlockPos> LAUF_WAR = new ArrayList<>();
	private static int laufZuletzt;
	/** Er schaut nur kurz vom Graben auf (nicht: kommt aus einer Höhle zurück). */
	private static boolean ausTreppe;

	/**
	 * In einer Höhle liegt das Erz offen an der Wand, beim Graben sieht er nur die paar Blöcke um seinen Gang. Also läuft er oben erst ein Stück
	 * herum und schaut nach einem Eingang, am liebsten dort, wo es bergig ist. true = er läuft los.
	 */
	private static boolean hoehleSuchen(LocalPlayer p, ClientLevel level) {
		if (Math.abs(p.tickCount - laufZuletzt) > 20 * 60 * 8) {
			LAUF_WAR.clear();
		}
		if (ausTreppe) {
			ausTreppe = false; // er gräbt schon: für die Suche oben nicht die ganze Treppe wieder hinauf
			return false;
		}
		int strecken = Tempo.hoehleBesser(sammelName) < 0.7F ? 2 : Zuschauen.lieberHoehle(sammelName) ? 8 : 4;
		if (hoehlenLauf >= strecken || flacheHoehlen > FLACH || LAUF_WAR.size() > 30 || p.isInWater()
				|| unterErde(p) && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) - p.getY() > (p.getY() > grabHoehe + 30 ? 32 : 14) || !hoehlenErlaubt(p, level)
				|| !level.isBrightOutside() && stufe(p, "_chestplate") < 3) {
			return false;
		}
		BlockPos hier = p.blockPosition(), ziel = null;
		LAUF_WAR.add(hier);
		laufZuletzt = p.tickCount;
		double best = -1e9;
		for (int i = 0; i < 16; i++) {
			double w = i * Math.PI / 8;
			Vec3 r = new Vec3(Math.cos(w), 0, Math.sin(w));
			int x = hier.getX() + (int) (r.x * 44), z = hier.getZ() + (int) (r.z * 44);
			if (!level.hasChunkAt(new BlockPos(x, 64, z))) {
				continue;
			}
			double k = laufRichtung == null ? 0 : 10 * r.dot(laufRichtung);
			int vorher = hier.getY();
			for (int d = 8; d <= 60; d += 4) {
				int bx = hier.getX() + (int) (r.x * d), bz = hier.getZ() + (int) (r.z * d);
				if (!level.hasChunkAt(new BlockPos(bx, 64, bz))) {
					break;
				}
				int h = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
				k += Math.min(6, Math.abs(h - vorher)); // Hänge und Löcher: dort sind die Eingänge
				k -= level.getFluidState(new BlockPos(bx, h - 1, bz)).isEmpty() ? 0 : 6;
				vorher = h;
			}
			k -= Math.max(0, vorher - hier.getY() - 6) * 1.5; // nicht auf den Berg: das dauert, und wieder hinunter muss er auch
			for (BlockPos war : LAUF_WAR) {
				double d = Math.hypot(war.getX() - x, war.getZ() - z);
				k -= d < 40 ? (40 - d) * 1.2 : 0;
			}
			if (k > best && level.getFluidState(new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z)).isEmpty()) {
				best = k;
				ziel = new BlockPos(x, 0, z);
				laufRichtung = r;
			}
		}
		if (ziel == null) {
			return false;
		}
		if (hoehlenLauf++ == 0) {
			melden("Ich suche zuerst eine Höhle, da liegt das Erz offen. Graben kann ich danach immer noch.", false);
		}
		Reise.zuXZ(ziel.getX(), ziel.getZ(), 6);
		Reise.hoechstens(130);
		laufAn = true;
		grabenLaeuft = false;
		erkunden = true;
		hoehlenLeer = 0;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	private static boolean hoehlenErlaubt(LocalPlayer p, ClientLevel level) {
		return !Regeln.gilt(Regeln.KEINE_HOEHLEN) && level.dimension() == net.minecraft.world.level.Level.OVERWORLD && !(Durchspielen.an && !hoehlenBereit(p));
	}

	/** So lange gräbt er schon ohne Brustpanzer nach Erz (Ticks). */
	private static int pech;
	private static boolean hoehleDran;

	/** Noch keine Rüstung, aber genug Roheisen für Brustpanzer und Hose (angeschlagen und ohne Essen reicht der Brustpanzer): nicht erst alles sammeln. */
	private static boolean panzerZuerst(LocalPlayer p) {
		if (!ohnePanzer(p) || Durchspielen.nurNoetig() || Haus.an || Stash.an || !Ziel.brauche(Items.IRON_CHESTPLATE)) {
			return false;
		}
		int eisen = zaehlen(p, s -> s.is(Items.RAW_IRON));
		return eisen >= (schlapp(p) ? schmelzAb(p) : 15);
	}

	/** Angeschlagen und nichts, womit er heilen könnte. */
	private static boolean schlapp(LocalPlayer p) {
		return p.getHealth() <= 13 && p.getFoodData().getFoodLevel() < 18 && !Werkbank.hat(p, HolBot::istEssen);
	}

	/** Ab so viel Roheisen lohnt sich das Aufstellen der Öfen: Jede Runde kostet eine gute Minute. */
	private static int schmelzAb(LocalPlayer p) {
		return schlapp(p) && stufe(p, "_pickaxe") < 3 ? 8 : 12;
	}

	/** Unter der Erde und fast ohne Rüstung. */
	private static boolean ohnePanzer(LocalPlayer p) {
		return p.getArmorValue() < 6 && unterErde(p) && !Werkbank.hat(p, s -> s.is(Items.IRON_CHESTPLATE));
	}

	private static boolean schildZuerst(LocalPlayer p) {
		// Ohne Rüstung hält er in einer Höhle zwei Skelette nicht aus: der Schild kostet eine halbe Minute und ein Eisen
		return !Durchspielen.nurNoetig() && !Stufen.voll() && !Haus.an && !Stash.an && !p.getOffhandItem().is(Items.SHIELD) && !Werkbank.hat(p, s -> s.is(Items.SHIELD))
				&& zaehlen(p, s -> s.is(Items.RAW_IRON) || s.is(Items.IRON_INGOT)) > 0 && Werkbank.hat(p, Ofen::brennstoff)
				&& zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + zaehlen(p, s -> s.is(ItemTags.PLANKS)) >= 8;
	}

	/** Mit Brustpanzer immer. Ohne nur mit Schwert, Leben und Essen: In Höhlen findet er viel schneller Eisen, aber dort sind auch Monster. */
	static boolean hoehlenBereit(LocalPlayer p) {
		return stufe(p, "_chestplate") >= 3 || (stufe(p, "_sword") >= 2 || stufe(p, "_axe") >= 2) && p.getHealth() >= 15
				&& (p.getFoodData().getFoodLevel() > 12 || Werkbank.hat(p, HolBot::istEssen));
	}

	/** Nur mit "Voll Cheats": das nächste Erz hinter der Wand (oder null). Mit "Etwas Cheats" gräbt er sich nicht zu Erz, das er nicht sieht. */
	private static BlockPos erzDurchWand(LocalPlayer p) {
		if (!Stufen.voll() || sammelBlock == null) {
			return null;
		}
		List<BlockPos> l = Griff.sofort(p, Stufen.durchWaende() / 16 + 1, 80, s -> sammelBlock.test(s) && !nebenbeiErz(s), (w, x) -> !UNERREICHBAR.contains(x));
		if (l.isEmpty()) {
			return null;
		}
		// Nicht stur das nächste einzelne Stück: eine große Ader etwas weiter weg bringt mehr, als für jedes Stück neu zu graben
		int brauche = art == Art.ERZ ? Math.max(1, sammelZiel - abgebaut) : 1;
		BlockPos beste = l.get(0);
		double best = Double.MAX_VALUE;
		for (BlockPos b : l) {
			int n = 0;
			for (BlockPos c : l) {
				n += c.closerThan(b, 3.2) ? 1 : 0;
			}
			double k = (6 + Math.sqrt(b.distSqr(p.blockPosition()))) / Math.min(n, brauche);
			if (k < best) {
				best = k;
				beste = b;
			}
		}
		return beste;
	}

	/** Voll: auf dem kürzesten Weg, auch gegraben. Etwas: nur zu Fuß. Geht das nicht, sucht er ganz normal weiter. */
	private static void zurBestenHoehle(BlockPos b) {
		Reise.zu(b, 2);
		if (Stufen.voll()) {
			Reise.hoechstens(420);
		} else {
			Reise.nurLaufen();
		}
	}

	/** Nur mit Cheats: auf dem kürzesten Weg zum nächsten Erz, auch durch den Stein. false = keins bekannt. */
	private static boolean direktHin(LocalPlayer p) {
		BlockPos durch = erzDurchWand(p);
		if (durch == null) {
			return false;
		}
		Herkunft.merken(sammelName, "Mit Cheats: Ich weiß, welches Erz in der Nähe hinter der Wand liegt.");
		// Mit Cheats weiß er, wo es liegt: auf dem kürzesten Weg hin
		Reise.zu(durch, 2.5);
		Reise.hoechstens(400);
		block = durch;
		grabenLaeuft = false;
		erkunden = false;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	/**
	 * Erst denken, dann graben: Durch welche Höhle kommt er zu Fuß an Erz? Dorthin geht er. Gibt es keine offene Höhle, gräbt er sich zur
	 * nächsten durch. false = keine Höhle in der Nähe, dann eben selbst graben.
	 */
	private static boolean vordenken(LocalPlayer p, ClientLevel level) {
		laufAn = false;
		// Mit Cheats: zuerst die beste Höhle im Umkreis, dort liegt viel Erz auf einmal offen
		if (Stufen.voll() && direktHin(p)) { // er weiß, wo das nächste liegt: auf dem kürzesten Weg hin
			return true;
		}
		boolean besteDran = besteHoehle != null && besteGenommen && besteHoehle.ziel != null && besteFuer == sammelBlock && besteHoehle.in(level) && besteMal < 8;
		if (besteDran && besteHoehle.ziel.closerThan(p.blockPosition(), 12)) {
			besteMal = 99; // angekommen
			besteDran = false;
		}
		if (besteDran && Stufen.durchWaende() > 0 && hoehlenErlaubt(p, level)) {
			// Unterwegs nur kurz etwas mitgenommen oder gekämpft: weiter zu derselben Höhle, nicht ständig umentscheiden
			besteMal++;
			zurBestenHoehle(besteHoehle.ziel);
			grabenLaeuft = false;
			erkunden = true;
			hoehlenLeer = 0;
			phase = Phase.REISEN;
			ticks = 0;
			return true;
		}
		if (Stufen.durchWaende() > 0 && hoehlenErlaubt(p, level) && (besteHoehle == null || !besteHoehle.in(level) || !besteHoehle.von().closerThan(p.blockPosition(), 48) || besteFuer != sammelBlock)) {
			besteHoehle = new BesteHoehle(p, Stufen.durchWaende() + 32, grabHoehe, sammelBlock, BESTE_WAR);
			besteFuer = sammelBlock;
			besteGenommen = false;
		}
		if (besteHoehle != null && besteFuer == sammelBlock && Stufen.durchWaende() > 0 && !besteGenommen) {
			if (!besteHoehle.fertig) {
				return true;
			}
			besteGenommen = true;
			besteMal = 0;
			BlockPos b = besteHoehle.ziel;
			if (BESTE_WAR.size() > 60) {
				BESTE_WAR.clear();
			}
			if (b != null) {
				BESTE_WAR.add(b);
				String wo = (int) Math.sqrt(b.distSqr(p.blockPosition())) + " Blöcke weg, Höhe " + b.getY() + ", " + besteHoehle.erze + "x " + sammelName + " offen an der Wand";
				melden("Die beste Höhle im Umkreis: " + wo + ". Da gehe ich hin.", false);
				Herkunft.merken("Höhle auf Höhe " + b.getY(), "Mit Cheats: Ich habe durch den Boden alle Höhlen im Umkreis von " + (Stufen.durchWaende() + 32) + " Blöcken verglichen. Das war die beste (" + wo + ").");
				zurBestenHoehle(b);
				grabenLaeuft = false;
				erkunden = true;
				hoehlenLeer = 0;
				phase = Phase.REISEN;
				ticks = 0;
				return true;
			}
		}
		if (direktHin(p)) {
			return true;
		}
		erzWo = "Höhle";
		if (zurueckInTiefe(p, level)) {
			return true;
		}
		// In einer Höhle, die noch nicht abgesucht ist: erst hier weiter, nicht für ein einzelnes Erz quer durch den Berg graben
		boolean hoehleOffen = unterErde(p) && hoehlenLeer < 14 && hoehlenErlaubt(p, level) && Hoehlen.geraeumig(level, p.blockPosition());
		if (hoehlenPlan == null && zumGemerkten(p, level, hoehleOffen ? 35 : 90)) {
			return true;
		}
		if (hoehlenLeer >= 14 || !hoehlenErlaubt(p, level)) {
			return false;
		}
		// Nach jedem Erz von hier aus neu rechnen: sonst läuft er quer durch die Höhle und wieder zurück
		if (hoehlenPlan == null || hoehlenIndex > 0) {
			wegMerken(p);
			hoehlenPlan = new Hoehlen.Plan(p, stehPlatz(level, p), sammelBlock, grabHoehe, HOEHLEN_WAR, HOEHLEN_WEG);
			hoehlenIndex = 0;
		}
		if (!hoehlenPlan.fertig()) {
			return true;
		}
		while (hoehlenIndex < hoehlenPlan.funde.size()) {
			Hoehlen.Fund f = hoehlenPlan.funde.get(hoehlenIndex++);
			BlockPos b = f.erz();
			if (!sammelBlock.test(level.getBlockState(b)) || UNERREICHBAR.contains(b)) {
				continue;
			}
			hoehlenLeer = 0;
			Reise.zu(f.steh(), 0.9);
			Reise.nurLaufen();
			block = b;
			Herkunft.merken(sammelName + " auf Höhe " + b.getY(), "Ich stand in einer Höhle und habe es offen an der Wand gesehen.");
			erkunden = false;
			phase = Phase.REISEN;
			ticks = 0;
			return true;
		}
		BlockPos ziel = hoehlenPlan.tief, drueben = hoehlenPlan.weiter;
		hoehlenPlan = null;
		BlockPos altes = hoehlenZiel;
		hoehlenZiel = null;
		if (altes != null && ++hoehlenZielNeu <= 3 && System.currentTimeMillis() - hoehlenZielSeit < 90_000 && unterErde(p) && !Reise.gemieden(altes)
				&& !altes.closerThan(p.blockPosition(), 7) && altes.closerThan(p.blockPosition(), 60)) {
			// Unterwegs kam etwas dazwischen: Da war er noch gar nicht. Erst dorthin, nicht in die andere Richtung und später wieder zurück
			hoehlenZiel = altes;
			Reise.zu(altes, hoehlenZielBauen ? 2 : 1.5);
			if (hoehlenZielBauen) {
				Reise.hoechstens(220);
			} else {
				Reise.nurLaufen();
			}
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Höhlen: weiter zum alten Ziel {}", altes);
			}
			grabenLaeuft = false;
			erkunden = true;
			phase = Phase.REISEN;
			ticks = 0;
			return true;
		}
		ausTreppe &= ziel == null;
		if (drueben != null && Reise.gemieden(drueben)) {
			drueben = null; // da hat er gerade eine ganze Gruppe gesehen
		}
		if (ziel == null && drueben != null && hoeheLohnt(drueben.getY()) && hoehlenBereit(p) && zaehlen(p, Werkbank::bauBlock) >= 12) {
			// Zu Fuß ist hier alles abgesucht. Über den Abgrund geht es weiter: In Höhlen findet er viel schneller Eisen, als wenn er selbst gräbt
			ausTreppe = false;
			hoehlenLeer++;
			HOEHLEN_WAR.add(drueben);
			hoehlenZielMerken(drueben, true);
			melden("Da drüben geht die Höhle weiter. Ich baue mir einen Weg dorthin.", false);
			Reise.zu(drueben, 2);
			Reise.hoechstens(220);
			grabenLaeuft = false;
			erkunden = true;
			phase = Phase.REISEN;
			ticks = 0;
			return true;
		}
		if (ziel != null && !hoeheLohnt(ziel.getY()) && ziel.getY() > hoehlenTiefste - 3 && ++flacheHoehlen > FLACH) {
			ziel = null; // hier oben liegt kaum etwas, und tiefer kommt er auch nicht: nicht ewig herumlaufen
		} else if (ziel != null) {
			hoehlenTiefste = Math.min(hoehlenTiefste, ziel.getY());
		}
		hoehlenLeer++;
		if (ziel == null) {
			if (unterErde(p)) {
				tiefe = null; // hier unten ist alles abgesucht: nicht noch einmal herkommen
				Durchspielen.hoehleLeer(Minecraft.getInstance(), p.blockPosition());
			}
			for (BlockPos w : HOEHLEN_WAR) {
				Durchspielen.hoehleLeer(Minecraft.getInstance(), w);
			}
		}
		if (ziel == null && hoehleOffen && zumGemerkten(p, level, 90)) {
			return true;
		}
		BlockPos gemerkt = ziel == null ? Durchspielen.naechsteHoehle(Minecraft.getInstance(), p, grabHoehe, false) : null;
		if (gemerkt != null && (hoeheLohnt(gemerkt.getY()) || flacheHoehlen <= FLACH)) {
			Durchspielen.naechsteHoehle(Minecraft.getInstance(), p, grabHoehe, true);
		} else {
			gemerkt = null;
		}
		if (gemerkt != null) {
			melden("Ich habe vorhin eine Höhle gesehen. Da gehe ich jetzt hin und suche Erz.", false);
			Herkunft.merken("Höhle auf Höhe " + gemerkt.getY(), "Ich habe vorher selbst in das dunkle Loch hineingeschaut und mir die Stelle gemerkt. Von allen gemerkten war das die beste: nah, tief und groß.");
			Reise.zu(gemerkt, 1.3);
			Reise.hoechstens(260);
			grabenLaeuft = false;
			erkunden = true;
			phase = Phase.REISEN;
			ticks = 0;
			return true;
		}
		if (ziel == null && azalee(p, level)) {
			return true;
		}
		if (ziel == null && hoehleSuchen(p, level)) {
			return true;
		}
		if (ziel == null) {
			hoehlenLeer = 99;
			hoehlenOrt = p.blockPosition();
			return false;
		}
		HOEHLEN_WAR.add(ziel);
		hoehlenZielMerken(ziel, false);
		if (HOEHLEN_WAR.size() == 1) {
			melden("Da ist eine Höhle. Ich schaue dort nach Erz.", false);
		}
		Reise.zu(ziel, 1.5);
		Reise.nurLaufen();
		grabenLaeuft = false;
		erkunden = true;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	/** Die tiefe Höhle, in der er zuletzt nach Erz gesucht hat und noch nicht fertig war. */
	private static BlockPos tiefe;
	private static ClientLevel tiefeWelt;
	private static int tiefeMal;

	private static void tiefeMerken(LocalPlayer p, ClientLevel level) {
		if (art != Art.ERZ || !fortschritt || !"Eisenerz".equals(sammelName) || !p.onGround() || p.getBlockY() > grabHoehe + 26 || grabHoehe >= 40
				|| level.dimension() != net.minecraft.world.level.Level.OVERWORLD || !unterErde(p) || !Hoehlen.geraeumig(level, p.blockPosition())) {
			return;
		}
		tiefe = p.blockPosition();
		tiefeWelt = level;
		tiefeMal = 0;
	}

	/** Er war zwischendurch oben (Essen, Holz) und die Höhle von vorhin war noch nicht abgesucht: geradewegs zurück, nicht oben eine neue suchen. */
	private static boolean zurueckInTiefe(LocalPlayer p, ClientLevel level) {
		if (tiefe == null || !fortschritt || tiefeWelt != level || !"Eisenerz".equals(sammelName) || !hoehlenErlaubt(p, level) || !hoehlenBereit(p) || Reise.gemieden(tiefe)
				|| p.getBlockY() < tiefe.getY() + 15 || Math.hypot(tiefe.getX() - p.getX(), tiefe.getZ() - p.getZ()) > 130) {
			return false;
		}
		if (++tiefeMal > 5) { // da kommt er nicht mehr hin
			tiefe = null;
			return false;
		}
		if (tiefeMal == 1) {
			melden("Ich gehe zurück in die Höhle von vorhin. Da unten war ich noch nicht fertig.", false);
			Herkunft.merken("Höhle auf Höhe " + tiefe.getY(), "Da war ich vorhin schon selbst und hatte noch nicht alles abgesucht.");
		}
		Reise.zu(tiefe, 3);
		grabenLaeuft = false;
		erkunden = true;
		hoehlenLeer = 0;
		hoehlenPlan = null;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	private static void hoehlenZielMerken(BlockPos ziel, boolean bauen) {
		hoehlenZiel = ziel;
		hoehlenZielBauen = bauen;
		hoehlenZielNeu = 0;
		hoehlenZielSeit = System.currentTimeMillis();
	}

	/** Zu einem Erz, das er vorhin gesehen hat (höchstens so weit weg). false = keins. */
	private static boolean zumGemerkten(LocalPlayer p, ClientLevel level, double weit) {
		BlockPos erz = Durchspielen.gemerktesErz(level, p, sammelBlock, weit);
		if (erz == null || UNERREICHBAR.contains(erz) || Reise.gemieden(erz)) {
			return false;
		}
		if (!erz.equals(erzGesagt)) { // nach einer kurzen Unterbrechung nicht noch einmal dasselbe sagen
			erzGesagt = erz;
			melden("Ich habe vorhin " + sammelName + " gesehen. Das hole ich jetzt.", false);
		}
		Herkunft.merken(sammelName + " auf Höhe " + erz.getY(), "Das habe ich vorher im Vorbeigehen selbst gesehen und mir gemerkt.");
		Reise.zu(erz, 2.5);
		Reise.hoechstens(220);
		block = erz; // oben an der Wand: dort gleich abbauen, nicht erst wieder suchen
		grabenLaeuft = false;
		erkunden = false;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	/** Nur mit Cheats: die Suche nach der besten Höhle, und wo er deshalb schon war. */
	private static BesteHoehle besteHoehle;
	private static Object besteFuer;
	private static boolean besteGenommen;
	private static int besteMal;
	private static final List<BlockPos> BESTE_WAR = new ArrayList<>();

	private static BlockPos azalee;
	private static int azaleeStufe;

	/** Ein Azaleenbaum steht immer über einer Üppigen Höhle: Er gräbt sich neben dem Stamm hinunter, bis er drin ist. true = er ist unterwegs. */
	private static boolean azalee(LocalPlayer p, ClientLevel level) {
		if (azalee == null) {
			azalee = Gesehen.AZALEEN.stream().filter(b -> b.closerThan(p.blockPosition(), 90)).min(Comparator.comparingDouble(b -> b.distSqr(p.blockPosition()))).orElse(null);
			if (azalee == null) {
				return false;
			}
			azaleeStufe = 0;
			melden("Da steht ein Azaleenbaum. Darunter ist immer eine Höhle, da grabe ich mich hinunter.", false);
			Herkunft.merken("Höhle unter dem Azaleenbaum", "Azaleenbäume wachsen nur über Üppigen Höhlen. Ich habe den Baum gesehen und unter ihm gegraben.");
		}
		boolean drin = unterErde(p) && Hoehlen.geraeumig(level, p.blockPosition());
		if (drin || ++azaleeStufe > 9 || azaleeStufe > 1 && p.getY() < -30) {
			BlockPos b = azalee;
			Gesehen.AZALEEN.removeIf(x -> x.closerThan(b, 24));
			azalee = null;
			return false;
		}
		int boden = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, azalee.getX() + 3, azalee.getZ());
		Reise.zu(new BlockPos(azalee.getX() + (azaleeStufe & 1) * 3, azaleeStufe == 1 ? boden : Math.min(boden, p.getBlockY()) - 10, azalee.getZ()), azaleeStufe == 1 ? 4 : 2.5);
		Reise.hoechstens(260);
		ausTreppe = azaleeStufe > 1;
		grabenLaeuft = false;
		erkunden = true;
		hoehlenLeer = 0;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	private static String ehrlich(String was, String das) {
		return Stufen.durchWaende() > 0 ? "Mit Cheats weiß ich, was hinter den Wänden liegt." : "Nur " + was + ", " + das + " ich wirklich sehe.";
	}

	private static int trockenVersuche;

	/** Der nächste Platz an der Oberfläche ohne Wasser in der Nähe (er selbst, wenn es hier schon trocken ist), null = keiner. */
	static BlockPos trockenerPlatz(ClientLevel level, BlockPos fuss) {
		for (int r = 0; r <= 40; r += 5) {
			for (int w = 0; w < (r == 0 ? 1 : 12); w++) {
				int x = fuss.getX() + (int) (Math.cos(w * Math.PI / 6) * r), z = fuss.getZ() + (int) (Math.sin(w * Math.PI / 6) * r);
				boolean trocken = true;
				for (int dx = -6; dx <= 6 && trocken; dx += 3) {
					for (int dz = -6; dz <= 6 && trocken; dz += 3) {
						int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
						trocken = level.getFluidState(new BlockPos(x + dx, y - 1, z + dz)).isEmpty();
					}
				}
				if (trocken) {
					return r == 0 ? fuss : new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				}
			}
		}
		return null;
	}

	/** Nicht am Wasser anfangen zu graben, sonst läuft die Treppe voll. true = er geht erst ein Stück weg. */
	private static boolean insTrockene(LocalPlayer p) {
		if (unterErde(p) || trockenVersuche >= 4) {
			return false;
		}
		BlockPos t = trockenerPlatz((ClientLevel) p.level(), p.blockPosition());
		if (t == null && p.isInWater()) {
			return dranbleiben("Hier ist nur Wasser."); // erst an Land
		}
		if (t == null || t.equals(p.blockPosition())) {
			return false;
		}
		trockenVersuche++;
		Reise.zu(t, 2);
		Reise.hoechstens(120);
		erkunden = true;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	/** Steht er auf etwas Dünnem, unter dem es tief hinuntergeht? */
	private static boolean duennerBoden(LocalPlayer p) {
		return duennerBoden(p, p.blockPosition());
	}

	private static boolean duennerBoden(LocalPlayer p, BlockPos hier) {
		int luft = 0;
		for (int i = 1; i <= 12; i++) {
			BlockPos b = hier.below(i);
			if (!frei((ClientLevel) p.level(), b) || !p.level().getFluidState(b).isEmpty()) {
				luft = 0;
			} else if (++luft >= 4) {
				return i <= 7;
			}
		}
		return false;
	}

	private static int bodenSeit = -100000, bodenVersuche;

	/** Steht er hoch über dem Boden (Baumkrone, Brücke): zu einer festen Stelle in der Nähe hinunter, dort gräbt er dann. */
	private static boolean aufDenBoden(LocalPlayer p) {
		if (Math.abs(p.tickCount - bodenSeit) > 20 * 60) {
			bodenVersuche = 0;
		}
		if (++bodenVersuche > 3) {
			return false;
		}
		bodenSeit = p.tickCount;
		boolean hoehle = unterErde(p);
		BlockPos best = hoehle ? hoehlenBoden(p) : null;
		double kurz = 1e9;
		for (int dx = -14; dx <= 14 && !hoehle; dx++) {
			for (int dz = -14; dz <= 14; dz++) {
				int x = p.getBlockX() + dx, z = p.getBlockZ() + dz;
				int y = p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				double d = dx * dx + dz * dz + bodenVersuche * Mensch.zufall(0, 20);
				if (y >= p.getBlockY() || d >= kurz) {
					continue;
				}
				boolean fest = true;
				for (int i = 1; i <= 4 && fest; i++) {
					BlockState s = p.level().getBlockState(new BlockPos(x, y - i, z));
					fest = s.getFluidState().isEmpty() && s.isSolid() && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES);
				}
				if (fest && d >= 6 && !duennerBoden(p, new BlockPos(x, y, z))) { // nicht gleich neben sich, da ist es genauso dünn
					kurz = d;
					best = new BlockPos(x, y, z);
				}
			}
		}
		if (best == null) {
			return false;
		}
		Reise.zu(best, 1.6);
		Reise.hoechstens(300);
		erkunden = true;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	/** Auf der eigenen Brücke in einer Höhle: die nächste Stelle, die er sieht und unter der es fest ist (oder null). */
	private static BlockPos hoehlenBoden(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		List<BlockPos> l = new ArrayList<>();
		BlockPos hier = p.blockPosition();
		for (BlockPos b : BlockPos.betweenClosed(hier.offset(-14, -14, -14), hier.offset(14, 3, 14))) {
			if (!frei(level, b) || !frei(level, b.above()) || !level.getFluidState(b).isEmpty() || !level.getFluidState(b.above()).isEmpty()) {
				continue;
			}
			boolean fest = true;
			for (int i = 1; i <= 4 && fest; i++) {
				BlockState s = level.getBlockState(b.below(i));
				fest = s.getFluidState().isEmpty() && s.isSolid();
			}
			if (fest && b.distSqr(hier) >= 6 && !duennerBoden(p, b)) {
				l.add(b.immutable());
			}
		}
		l.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(hier)));
		for (int i = 0; i < Math.min(l.size(), 150); i++) {
			if (Sicht.sichtbar(level, p, l.get(i).below())) {
				return l.get(i);
			}
		}
		return null;
	}

	private static int talUm = -100000, talMal;

	/**
	 * In der Mesa ist über Höhe 74 alles aus Terrakotta: Von einem Berg aus gräbt er dort zwei Minuten lang, bis Stein kommt. Dann geht er lieber
	 * erst ins Tal oder aus der Mesa heraus. true = er ist unterwegs.
	 */
	private static boolean insTal(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		BlockPos hier = p.blockPosition();
		if (art == Art.ERZ || unterErde(p) || hier.getY() < 80 || !mesa(level, hier)) {
			return false;
		}
		if (Math.abs(p.tickCount - talUm) > 20 * 240) {
			talMal = 0;
		}
		if (talMal >= 3) {
			return false;
		}
		// In Sekunden gerechnet: gehen, und dann pro Block nach unten etwa vier
		double best = 4.0 * (hier.getY() - 74) + 40 - 20;
		BlockPos ziel = null;
		for (int x = -90; x <= 90; x += 6) {
			for (int z = -90; z <= 90; z += 6) {
				BlockPos b = hier.offset(x, 0, z);
				if (!level.hasChunkAt(b)) {
					continue;
				}
				int h = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ());
				b = b.atY(h);
				if (h < level.getSeaLevel() - 1 || !level.getFluidState(b.below()).isEmpty()) {
					continue;
				}
				double k = Math.hypot(x, z) / 3.5 + Math.max(0, h - hier.getY()) * 1.5 + (mesa(level, b) ? 4.0 * Math.max(0, h - 74) + 40 : 16);
				if (k < best) {
					best = k;
					ziel = b;
				}
			}
		}
		if (ziel == null) {
			return false;
		}
		talUm = p.tickCount;
		talMal++;
		melden("Hier ist alles aus Terrakotta. Zum Stein ist es von weiter unten viel kürzer, ich gehe erst dorthin.", false);
		Sicht.loslassen(Minecraft.getInstance());
		tastenLos(Minecraft.getInstance());
		Reise.zu(ziel, 2.5); // mit Höhe: sonst bleibt er oben an der Kante stehen, vier Blöcke neben dem Tal
		Reise.hoechstens(200);
		erkunden = true;
		phase = Phase.REISEN;
		ticks = 0;
		return true;
	}

	private static boolean mesa(ClientLevel level, BlockPos b) {
		return level.getBiome(b).is(net.minecraft.tags.BiomeTags.IS_BADLANDS);
	}

	/** Wo er zuletzt im Zickzack hinunter angefangen hat: ging es dort nicht, nimmt er die Treppe. */
	private static BlockPos abstiegOrt;

	/** Von wo aus er sich zuletzt schräg nach oben gegraben hat, und in welche Richtung. */
	private static BlockPos aufstiegOrt;
	private static double aufstiegWinkel;

	private static void grabenStarten(Minecraft mc, LocalPlayer p) {
		Graben.gespuer = art == Art.ERZ ? sammelBlock : null;
		if (besteSpitzhacke(p) < 1) {
			stoppen(mc, "Gestoppt: Zum Graben brauche ich eine Spitzhacke (!hol pickaxe).");
			return;
		}
		if (!grabenLaeuft && insTrockene(p)) {
			return;
		}
		// Unterwegs unterbrochen (Werkzeug bauen, Kampf): nicht gleich wieder an derselben schlechten Stelle graben
		if (!grabenLaeuft && grabWeg != null && Math.abs(p.tickCount - grabWegZeit) < 20 * 120 && grabWeg.closerThan(p.blockPosition(), 9)
				&& grabWegStarts++ < 4) {
			grabWinkel = Mensch.zufall(0, Math.PI * 2);
			grabenWoanders(mc, p, mc.level);
			return;
		}
		grabWegStarts = 0;
		if (!grabenLaeuft && duennerBoden(p)) {
			// Auf einer Brücke oder Plattform in der Luft: wer hier nach unten gräbt, fällt. Oben auf einem Baum: erst hinunter auf den Boden
			if (aufDenBoden(p)) {
				return;
			}
			stoppen(mc, "Gestoppt: Unter mir ist nur Luft, hier grabe ich nicht nach unten.");
			return;
		}
		if (!grabenLaeuft && insTal(p)) {
			return;
		}
		// Tief unter der guten Höhe (aus einer Höhle heraus): hier liegt kaum Eisen. Schräg nach oben graben, dabei sucht er genauso wie im geraden Gang
		if (!grabenLaeuft && art == Art.ERZ && "Eisenerz".equals(sammelName) && unterErde(p) && p.getBlockY() < grabHoehe - 14 && !p.isInWater()
				&& (aufstiegOrt == null || !aufstiegOrt.closerThan(p.blockPosition(), 6))) {
			if (aufstiegOrt == null || !aufstiegOrt.closerThan(p.blockPosition(), 40)) {
				aufstiegWinkel = Mensch.zufall(0, Math.PI * 2);
				melden("Hier unten gibt es kaum Eisen. Ich grabe mich schräg nach oben.", false);
			}
			aufstiegOrt = p.blockPosition();
			int hoch = Math.min(12, grabHoehe - p.getBlockY());
			Reise.zu(p.blockPosition().offset((int) Math.round(Math.cos(aufstiegWinkel) * (hoch + 2)), hoch, (int) Math.round(Math.sin(aufstiegWinkel) * (hoch + 2))), 2.5);
			Reise.hoechstens(400);
			ausTreppe = true;
			erkunden = true;
			phase = Phase.REISEN;
			ticks = 0;
			return;
		}
		// Schnelles Durchspielen: im engen Zickzack hinunter bis zur Erz-Höhe, das ist fast doppelt so schnell wie die lange Treppe
		if (!grabenLaeuft && art == Art.ERZ && Durchspielen.nurNoetig() && p.getBlockY() > grabHoehe + 8 && (abstiegOrt == null || !abstiegOrt.closerThan(p.blockPosition(), 6))) {
			abstiegOrt = p.blockPosition();
			melden("Ich grabe mich im Zickzack hinunter bis Höhe " + grabHoehe + ".", false);
			Reise.zu(new BlockPos(p.getBlockX() + (Mensch.chance(0.5) ? 2 : -2), Math.max(grabHoehe, p.getBlockY() - 24), p.getBlockZ()), 1.6);
			Reise.hoechstens(500);
			hoehlenLeer = 99;
			hoehlenOrt = p.blockPosition();
			ausTreppe = true;
			erkunden = true;
			phase = Phase.REISEN;
			ticks = 0;
			return;
		}
		if (!grabenLaeuft) {
			grabenLaeuft = true;
			Graben.starten(p, art == Art.ERZ ? Math.min(grabHoehe, p.getBlockY()) : p.getBlockY() - 48);
			schachtOben = null;
			if (art == Art.HERSTELLEN && schachtStarten(p)) {
				melden("Ich grabe kurz gerade nach unten und hole mir ein paar Steine.", false);
				phase = Phase.GRABEN;
				ticks = 0;
				return;
			}
			melden(art == Art.ERZ ? "Ich grabe eine Treppe nach unten bis Höhe " + grabHoehe + ", dann gerade Gänge."
					: "Ich sehe keinen Stein. Ich grabe eine Treppe nach unten (nicht senkrecht).", false);
		} else {
			Graben.neuPlanen();
		}
		phase = Phase.GRABEN;
		ticks = 0;
	}

	/** Steinschacht: Hier oben hat er angefangen (null = kein Schacht). Und wo es zuletzt nicht ging. */
	private static BlockPos schachtOben, schachtNicht;
	private static int schachtZeit;

	/** Für ein paar Steine lohnt keine Treppe: gerade hinunter, Steine nehmen, mit der Erde wieder hoch. false = hier lieber nicht. */
	private static boolean schachtStarten(LocalPlayer p) {
		BlockPos f = p.blockPosition();
		if (unterErde(p) || p.isInWater() || p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || schachtNicht != null && schachtNicht.closerThan(f, 6)
				|| brauchtNoch > 24 || Haus.an || Stash.an) {
			return false;
		}
		schachtOben = f;
		schachtZeit = 0;
		return true;
	}

	/** true = arbeitet noch im Schacht. false = der Schacht ist zu Ende (fertig, zu tief, Wasser): weiter wie sonst. */
	private static boolean schacht(Minecraft mc, LocalPlayer p, ClientLevel level) {
		BlockPos f = new BlockPos(schachtOben.getX(), p.getBlockY(), schachtOben.getZ());
		int tief = schachtOben.getY() - f.getY();
		if (tief < 0 || tief > 9 || ++schachtZeit > 20 * 45 || p.isInWater() || !f.closerThan(p.blockPosition(), 1.1)) {
			schachtNicht = schachtOben;
			schachtOben = null;
			return false;
		}
		Graben.was = "holt schnell ein paar Steine";
		tastenLos(mc);
		if (!p.onGround()) {
			Sicht.loslassen(mc);
			return true;
		}
		if (p.position().subtract(Vec3.atBottomCenterOf(f)).horizontalDistance() > 0.22) {
			Mensch.halten(mc, p, Vec3.atBottomCenterOf(f)); // in die Mitte, sonst steht er auf zwei Blöcken
			return true;
		}
		// Erst die Steine ringsum, die er von hier sieht: dafür muss er hinterher nicht höher bauen
		for (int dy = 0; dy <= 1; dy++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = f.above(dy).relative(d);
				if (sammelBlock.test(level.getBlockState(b)) && !anFluessigkeit(level, b) && Sicht.abbauen(mc, p, b, 22F) == Sicht.LAEUFT) {
					return true;
				}
			}
		}
		BlockPos u = f.below();
		int luft = 0;
		for (int i = 2; i <= 5; i++) {
			luft += frei(level, f.below(i)) ? 1 : 0;
		}
		if (luft >= 3 || anFluessigkeit(level, u) || !level.getFluidState(u.below()).isEmpty() || level.getBlockState(u).getDestroySpeed(level, u) < 0
				|| Sicht.abbauen(mc, p, u, 22F) != Sicht.LAEUFT) {
			schachtNicht = schachtOben; // Höhle, Wasser oder Lava darunter: hier lieber die Treppe
			schachtOben = null;
			return false;
		}
		return true;
	}

	private static boolean anFluessigkeit(ClientLevel level, BlockPos b) {
		for (Direction d : Direction.values()) {
			if (!level.getFluidState(b.relative(d)).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** Ein Programmfehler: alles loslassen. Im Modus "immer besser" mit dem nächsten Schritt neu anfangen, sonst anhalten. */
	static void nachFehler(Minecraft mc) {
		if (mc.player == null) {
			aktiv = false;
			return;
		}
		Sicht.loslassen(mc);
		Reise.stopp();
		mc.options.keyUse.setDown(false);
		mc.options.keyShift.setDown(false);
		if (Fangnetz.fehler("Hol-Bot") > 8) {
			fortschritt = false;
			Durchspielen.an = false;
		}
		if (aktiv) {
			stoppen(mc, fortschritt ? null : "Gestoppt: In mir ist ein Fehler passiert.");
		}
		tastenLos(mc);
		weiterIn = 60;
	}

	private static boolean nurEinCreeper(LocalPlayer p) {
		int creeper = 0, andere = 0;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(10, 4, 10))) {
			if (e instanceof Creeper && e.isAlive()) {
				creeper++;
			} else if (e instanceof Enemy && e.isAlive() && p.hasLineOfSight(e)) {
				andere++;
			}
		}
		return creeper <= 2 && andere <= 3;
	}

	/** Eine einzelne Hexe in der Nähe und ein Schwert dabei: angreifen ist sicherer als weglaufen. */
	private static long giftPause;

	private static boolean hexeAngreifen(LocalPlayer p, Entity monster, double nah) {
		if (monster instanceof net.minecraft.world.entity.monster.Witch && nah < 12 && p.hasLineOfSight(monster)
				&& Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES)) && !Lage.gefangen(p)) {
			// Verlangsamt kommt er nicht weg, und sie wirft bis 10 Blöcke weit: dann erst recht hin. Sonst, wenn höchstens eins dabeisteht
			boolean langsam = p.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS);
			int dabei = p.level().getEntities(p, p.getBoundingBox().inflate(6), e -> e != monster && e instanceof Enemy && e.isAlive() && !schiesst(e) && p.hasLineOfSight(e)).size();
			return langsam ? dabei <= 2 : dabei <= 1 && (nah < 6 || p.getHealth() > 6);
		}
		return monster instanceof net.minecraft.world.entity.monster.Witch && nah < 9 && p.hasLineOfSight(monster) && !Lage.gefangen(p)
				&& Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES))
				&& p.level().getEntities(p, p.getBoundingBox().inflate(8), e -> e != monster && e instanceof Enemy && e.isAlive() && p.hasLineOfSight(e)).isEmpty();
	}

	/** Unter freiem Himmel und so viele Nahkämpfer in Sicht, dass Kämpfen dumm wäre: die sind langsamer als er, also weglaufen. */
	private static boolean horde(LocalPlayer p) {
		if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || !p.level().canSeeSky(p.blockPosition())
				|| p.getFoodData().getFoodLevel() <= 6 || Lage.gefangen(p)) {
			return false;
		}
		int n = 0;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(16, 8, 16), e -> e instanceof Enemy && e.isAlive() && kaempfbar(e) && !schiesst(e))) {
			n += p.hasLineOfSight(e) ? 1 : 0;
		}
		return n >= 5;
	}

	/** Bis dahin zählt er die Verfolger auch dann noch als Pulk, wenn er gerade nicht alle sieht. */
	private static int hordeBis = -1;

	private static int hordeGesagt = -9999;

	private static boolean vorHorde(LocalPlayer p) {
		return p.tickCount < hordeBis && hordeBis - p.tickCount <= 200;
	}

	private static int verfolger(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(24, 12, 24), e -> e instanceof Enemy && e.isAlive() && kaempfbar(e) && !schiesst(e)).size();
	}

	private static BlockPos fluchtZiel;
	private static int fluchtSeit;
	private static int fluchtFehler;

	/** Weit weg laufen, ohne stehen zu bleiben, und um das Monster danach einen Bogen machen. true = er ist gerade unterwegs. */
	private static boolean fluchtTick(Minecraft mc, LocalPlayer p, ClientLevel level, Entity monster, double nah) {
		// Hexen werfen hinterher: lieber eingraben als weglaufen
		if (basenLauf || monsterJagd || spielerJagd || art == Art.SCHRITT && schritt != null && !(schritt instanceof Umziehen) && p.getHealth() > 8 && fluchtZiel == null && !horde(p)
				|| level.dimension() != net.minecraft.world.level.Level.OVERWORLD || turmPlatz != null
				|| monster instanceof net.minecraft.world.entity.monster.Witch && fluchtZiel == null && (Schutz.lochMoeglich(p) || hexeAngreifen(p, monster, nah)) || phase == Phase.TURM || p.isInWater() && fluchtZiel == null) {
			fluchtZiel = null;
			return false;
		}
		boolean bewaffnet = Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES));
		if (fluchtZiel == null) {
			double ab = monster instanceof Creeper ? 6.5 : monster instanceof net.minecraft.world.entity.monster.RangedAttackMob ? 12 : 4.5;
			boolean horde = monster != null && (nah < 13 && horde(p) || vorHorde(p) && nah < 22 && verfolger(p) >= 3 && !Lage.gefangen(p));
			if (horde) {
				hordeBis = p.tickCount + 200;
			}
			boolean noetig = monster != null && (horde || (!bewaffnet || p.getHealth() <= 7) && nah < ab)
					&& (kaempfbar(monster) || monster instanceof Creeper) && level.canSeeSky(p.blockPosition());
			if (!noetig || p.tickCount - fluchtSeit < 40 && fluchtFehler > 2 || Lage.gefangen(p)) {
				if (noetig && Lage.gefangen(p) && !(monster instanceof Creeper) && (verschanzen(mc, p) || hinausbauen(mc, p))) {
					return true;
				}
				return false; // im Loch kann er nicht weglaufen, da muss er sich wehren
			}
			if (!horde && verschanzen(mc, p)) {
				return true;
			}
			Vec3 weg = p.position().subtract(monster.position());
			if (horde) {
				// Von allen weg, nicht nur vom nächsten; der nächste zählt am meisten
				weg = Vec3.ZERO;
				for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(16, 8, 16), x -> x instanceof Enemy && x.isAlive())) {
					Vec3 v = p.position().subtract(e.position());
					weg = weg.add(v.scale(1 / Math.max(1, v.lengthSqr())));
				}
				if (p.tickCount - hordeGesagt > 400 || p.tickCount < hordeGesagt) {
					hordeGesagt = p.tickCount;
					melden("Das sind zu viele Monster. Ich laufe weg.", false);
				}
			}
			weg = new Vec3(weg.x, 0, weg.z);
			float w = Gemerkt.richtung(level, p, true, weg.lengthSqr() < 0.01 ? null : weg.normalize());
			if (Float.isNaN(w)) {
				return false;
			}
			Vec3 z = p.position().add(Vec3.directionFromRotation(0, w).scale(40));
			fluchtZiel = BlockPos.containing(z);
			fluchtSeit = p.tickCount;
			meideMonster(p, monster, horde ? 26 : 18, horde);
			Sicht.loslassen(mc);
			tastenLos(mc);
			block = null;
			Reise.zuXZ(fluchtZiel.getX(), fluchtZiel.getZ(), 6);
			Reise.nurLaufen();
		}
		if (monster != null && nah < 5 && Lage.gefangen(p)) {
			fluchtZiel = null;
			fluchtSeit = p.tickCount;
			fluchtFehler = 3;
			Reise.stopp();
			tastenLos(mc);
			return false;
		}
		if (p.tickCount % 10 == 0 && monster != null && nah > 3 && !vorHorde(p) && verschanzen(mc, p)) {
			fluchtZiel = null;
			Reise.stopp();
			return true;
		}
		oben(p, "geht dem Monster aus dem Weg und macht woanders weiter", ChatFormatting.AQUA);
		int seit = p.tickCount - fluchtSeit;
		boolean abgehaengt = seit > 60 && (monster == null || nah > 22);
		Reise.Stand s = abgehaengt || seit > 20 * 14 ? Reise.Stand.DA : Reise.tick(mc, p);
		if (s == Reise.Stand.LAEUFT) {
			if ("überlegt den Weg".equals(Reise.was()) && monster != null && nah < 6) {
				Vec3 weg = p.position().subtract(monster.position());
				Vec3 r = sichereFlucht(p, new Vec3(weg.x, 0, weg.z));
				if (r != null) { // schon loslaufen, während er noch plant
					rennt = true;
					gehe(mc, p, p.position().add(r.scale(6)), p.horizontalCollision, true);
					rennt = false;
				}
			}
			return true;
		}
		fluchtFehler = s == Reise.Stand.KEIN_WEG ? fluchtFehler + 1 : 0;
		fluchtSeit = p.tickCount;
		fluchtZiel = null;
		Reise.stopp();
		tastenLos(mc);
		if (monster != null) {
			meideMonster(p, monster, vorHorde(p) ? 26 : 16, vorHorde(p));
		}
		return false;
	}

	/**
	 * Im Loch, und die Monster sind schon mit drin: springen und Blöcke unter sich setzen, bis er oben ist. Unten kommen sie
	 * nicht mehr an ihn heran. true = hat damit angefangen.
	 */
	private static boolean monsterNah(LocalPlayer p) {
		return !p.level().getEntities(p, p.getBoundingBox().inflate(4), e -> e instanceof Enemy && e.isAlive()).isEmpty();
	}

	private static boolean hinausbauen(Minecraft mc, LocalPlayer p) {
		if (!p.onGround() || p.isInWater() || p.tickCount - hinausgebaut < 80 && p.tickCount >= hinausgebaut || !Lage.gefangen(p) || schuetzeDa(p)) {
			return false;
		}
		boolean waffe = Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES));
		int drin = 0;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(5), x -> x instanceof Enemy && x.isAlive() && kaempfbar(x))) {
			if (e.getY() > p.getY() + 1.4) {
				return false; // oben am Rand wartet noch eins: da käme er ihm genau entgegen
			}
			double weg = e.position().subtract(p.position()).horizontalDistance();
			boolean zurueckgestossen = !waffe && e instanceof net.minecraft.world.entity.LivingEntity l && l.hurtTime > 0;
			if (weg < (zurueckgestossen ? 1.1 : 2.2)) {
				return false; // zu nah: es steht im Weg, der Block ließe sich nicht setzen. Dann lieber zuhauen
			}
			drin++;
		}
		if (drin == 0 || waffe && drin == 1 && p.getHealth() > 9 || waffe && p.getHealth() > 14) {
			return false; // das schafft er auch so
		}
		ClientLevel level = (ClientLevel) p.level();
		BlockPos f = p.blockPosition();
		int hoch = 0;
		// So hoch, dass er über den Rand sieht (mindestens drei, dann reicht kein Zombie mehr hinauf)
		for (int i = 1; i <= 6; i++) {
			if (!frei(level, f.above(i + 1))) {
				return false;
			}
			boolean wand = false;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				wand |= !frei(level, f.above(i - 1).relative(d));
			}
			hoch = i;
			if (!wand && i >= 3) {
				break;
			}
		}
		if (zaehlen(p, Werkbank::bauBlock) < hoch) {
			return false;
		}
		hinausgebaut = p.tickCount;
		turmStarten(mc, p, hoch, null);
		return true;
	}

	/** Wann ihn zuletzt ein Monster verjagt hat. */
	private static int gejagtUm = -100000;

	/** Mit bloßen Händen, angeschlagen und eben noch gejagt: dann zählt zuerst ein Schwert, nicht der ganze Holzvorrat. */
	private static boolean schwertZuerst(LocalPlayer p) {
		return schwertZuerst(p, 1);
	}

	private static boolean schwertZuerst(LocalPlayer p, int minuten) {
		return p.getHealth() < 16 && Math.abs(p.tickCount - gejagtUm) < 20 * 60 * minuten && !Werkbank.hat(p, s -> s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES));
	}

	private static boolean ohneWaffe(LocalPlayer p) {
		return !Werkbank.hat(p, s -> s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES));
	}

	/** Sieht er in der Nähe ein Monster, das auf ihn losgehen könnte? */
	private static boolean schlaegerInSicht(LocalPlayer p) {
		return !p.level().getEntities(p, p.getBoundingBox().inflate(16, 8, 16), e -> e instanceof Enemy && e.isAlive() && kaempfbar(e) && !schiesst(e) && p.hasLineOfSight(e)).isEmpty();
	}

	/** Bretter, Stämme und was daraus schon geworden ist (Werkbank, Stöcke): zwölf reichen für Werkbank, Schwert und Spitzhacke. */
	private static int bretterWert(LocalPlayer p) {
		return zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + zaehlen(p, s -> s.is(ItemTags.PLANKS)) + (Werkbank.hat(p, s -> s.is(Items.CRAFTING_TABLE)) ? 4 : 0)
				+ Math.min(4, zaehlen(p, s -> s.is(Items.STICK))) / 2;
	}

	/** Hat er Eisen dabei, das er im Loch schmelzen und zu Rüstung machen kann? */
	static boolean kannDrinArbeiten(Minecraft mc, LocalPlayer p) {
		if (fortschritt && schwertZuerst(p) && bretterWert(p) >= 12) {
			gejagtUm = p.tickCount;
			return true;
		}
		return fortschritt && Ziel.an && (zaehlen(p, s -> s.is(Items.RAW_IRON)) >= 4 && !gesperrt(mc, "Eisen schmelzen") || zaehlen(p, s -> s.is(Items.IRON_INGOT)) >= 4 && !gesperrt(mc, "Eisen-Ausrüstung"));
	}

	private static int hinausgebaut = -9999;
	private static int verschanzt = -9999;

	/**
	 * Mit ein paar Blöcken in Sicherheit: Loch über dem Kopf zumachen oder in eine Ecke laufen und den Rest zubauen. Drinnen isst
	 * und erholt er sich. true = hat damit angefangen.
	 */
	private static boolean verschanzen(Minecraft mc, LocalPlayer p) {
		if (p.tickCount - verschanzt < 60 && p.tickCount >= verschanzt || !p.onGround() || p.isInWater() || schuetzeDa(p) && !Lage.gefangen(p)) {
			return false;
		}
		int bloecke = zaehlen(p, Werkbank::bauBlock);
		if (bloecke == 0) {
			return false;
		}
		if (Lage.gefangen(p)) {
			// Ist schon eins mit im Loch, hilft kein Deckel
			for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(4, 1, 4), x -> x instanceof Enemy && x.isAlive())) {
				if (e.getY() < p.getY() + 1.4 && p.hasLineOfSight(e)) {
					return false;
				}
			}
			int t = Lage.tiefe(p);
			if (t != 0) {
				// In einem breiteren Loch geht Zumauern in einer Ecke schneller als tiefer graben
				List<BlockPos> ecke = Lage.unterschlupf(p, bloecke);
				if (ecke != null) {
					Sicht.loslassen(mc);
					tastenLos(mc);
					verschanzt = p.tickCount;
					Schutz.startenEcke(p, ecke);
					return true;
				}
			}
			if (t < 0 || t > 0 && !Schutz.lochMoeglich(p)) {
				return false;
			}
			// Graben dauert: nur, wenn er fertig ist, bevor das erste Monster herunterspringt
			for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(12), x -> x instanceof Enemy && x.isAlive())) {
				if (t > 0 && (e.distanceTo(p) - 1.5) / 0.2 < 12 + t * 16) {
					return false;
				}
			}
			Sicht.loslassen(mc);
			tastenLos(mc);
			verschanzt = p.tickCount;
			Schutz.startenKurz(p, t);
			return true;
		}
		List<BlockPos> weg = Lage.unterschlupf(p, bloecke);
		if (weg == null) {
			return false;
		}
		Sicht.loslassen(mc);
		tastenLos(mc);
		verschanzt = p.tickCount;
		Schutz.startenEcke(p, weg);
		return true;
	}

	private static List<BlockPos> ecke;
	private static int eckeIndex, eckeUm, eckeSeit, eckeVorher = -9999;
	/** Bis dahin kämpft er weiter, statt schon wieder wegzulaufen. */
	private static int stellenBis;

	/** Der nächste Schütze, der ihn sieht. */
	private static Entity schuetze(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(16), e -> e instanceof Enemy && e.isAlive() && schiesst(e) && p.hasLineOfSight(e)).stream()
				.min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
	}

	/**
	 * Dorthin laufen, wo ihn kein Schütze mehr sieht, und dort zumachen. Einmal entschieden, läuft er auch hin. {@code neu}: darf er eine
	 * neue Ecke suchen? true = läuft gerade.
	 */
	/** So viele Monster, die von nahem zuschlagen, sieht er gerade in seiner Nähe. */
	private static int nahkaempferDa(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(12, 6, 12), e -> e instanceof Enemy && e.isAlive() && kaempfbar(e) && !schiesst(e) && p.hasLineOfSight(e)).size();
	}

	/** So viele Schützen sehen ihn gerade. */
	private static int schuetzen(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(16, 8, 16), e -> e instanceof Enemy && e.isAlive() && schiesst(e) && p.hasLineOfSight(e)).size();
	}

	/** Wo er beim Weglaufen zuletzt vorankam und seit wann, und wann er zuletzt dabei hängen blieb. */
	private static Vec3 eckeOrt = Vec3.ZERO;
	private static int eckeStand, eckeKlemmt = -1000;
	/** An welcher Stelle er zuletzt vor einem Schützen ausgewichen ist, seit wann und wie oft. */
	private static BlockPos eckeStelle = BlockPos.ZERO;
	private static int eckeStelleSeit = -1000, eckeMal;

	private static boolean umDieEcke(Minecraft mc, LocalPlayer p, boolean neu) {
		if (ecke != null && Math.abs(p.tickCount - eckeUm) > 40) {
			ecke = null; // dazwischen war lange etwas anderes
		}
		if (ecke == null) {
			if (!neu || p.tickCount - eckeVorher < 40 && eckeVorher - p.tickCount < 100) {
				return false;
			}
			eckeVorher = p.tickCount;
			Entity s = schuetze(p);
			ecke = s == null ? null : Lage.versteck(p, p.getFoodData().getFoodLevel() > 6 ? 11 : 5);
			if (ecke == null) {
				return false;
			}
			Reise.meiden(s.blockPosition(), 8, 20 * 60 * 2); // sonst geht er danach denselben Weg zurück
			// Schon das dritte Mal an derselben offenen Stelle beschossen: da geht er nicht noch einmal vorbei, sondern sucht sich einen anderen Weg
			if (Math.abs(p.tickCount - eckeStelleSeit) > 20 * 20 || !eckeStelle.closerThan(p.blockPosition(), 5)) {
				eckeStelle = p.blockPosition();
				eckeMal = 0;
			}
			eckeStelleSeit = p.tickCount;
			if (++eckeMal >= 3) {
				// Nur die Stelle zu meiden reicht nicht: Der Weg zum selben Ziel führt wieder hier vorbei. Also ein anderes Ziel
				if (eckeMal == 3) {
					melden("Da schießt immer wieder einer herein. Ich suche mir einen anderen Weg.", false);
				}
				Reise.meiden(p.blockPosition(), 3, 20 * 90);
				if (Reise.zielPunkt != null && !Reise.zielPunkt.closerThan(p.blockPosition(), 4)) {
					Reise.meiden(Reise.zielPunkt, 6, 20 * 90);
				}
			}
			Sicht.loslassen(mc);
			tastenLos(mc);
			eckeIndex = 0;
			eckeSeit = p.tickCount;
			eckeOrt = p.position();
			eckeStand = p.tickCount;
		}
		eckeUm = p.tickCount;
		if (eckeOrt.distanceToSqr(p.position()) > 0.36) {
			eckeOrt = p.position();
			eckeStand = p.tickCount;
		}
		if (p.tickCount - eckeStand > 12 || p.onGround() && ecke.get(Math.min(eckeIndex + 1, ecke.size() - 1)).getY() > p.getY() + 1.3) {
			// Kommt nicht weiter (abgerutscht, der nächste Schritt ist jetzt zu hoch): nicht im Schussfeld gegen die Wand laufen. Beim zweiten Mal lieber kämpfen
			ecke = null;
			tastenLos(mc);
			boolean nochmal = Math.abs(p.tickCount - eckeKlemmt) > 100;
			eckeKlemmt = p.tickCount;
			eckeVorher = nochmal ? p.tickCount - 40 : p.tickCount + 60;
			return false;
		}
		for (int k = ecke.size() - 1; k > eckeIndex; k--) {
			if (Vec3.atBottomCenterOf(ecke.get(k)).subtract(p.position()).horizontalDistance() < 0.6 && Math.abs(ecke.get(k).getY() - p.getY()) < 1.2) {
				eckeIndex = k;
			}
		}
		boolean da = eckeIndex == ecke.size() - 1 && Vec3.atBottomCenterOf(ecke.getLast()).subtract(p.position()).horizontalDistance() < 0.35;
		boolean zischt = !p.level().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(4.5), c -> c.isAlive() && c.getSwelling(1F) > 0.2F).isEmpty();
		if (da || zischt || p.isInWater() || p.tickCount - eckeSeit > 100) {
			ecke = null;
			tastenLos(mc);
			return da && zumachen(mc, p);
		}
		// Auf geraden Stücken weiter voraus zielen, sonst sprintet er nicht
		int k = Math.min(eckeIndex + 1, ecke.size() - 1);
		BlockPos a = ecke.get(eckeIndex), b = ecke.get(k);
		while (k + 1 < ecke.size() && ecke.get(k + 1).equals(ecke.get(k).offset(b.getX() - a.getX(), 0, b.getZ() - a.getZ())) && a.getY() == b.getY()) {
			k++;
		}
		oben(p, "läuft aus der Schusslinie", ChatFormatting.RED);
		renne(mc, p, Vec3.atBottomCenterOf(ecke.get(k)), p.horizontalCollision);
		return true;
	}

	/** Angeschlagen in der Höhle, und gerade schießt keiner: ringsum zumachen, drinnen essen und erholen. true = hat damit angefangen. */
	private static boolean zumachen(Minecraft mc, LocalPlayer p) {
		if (p.getHealth() > 14 || !p.onGround() || p.isInWater() || p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || p.level().canSeeSky(p.blockPosition())
				|| p.getFoodData().getFoodLevel() < 18 && !Werkbank.hat(p, heilEssen(p))) { // hungrig und ohne Essen heilt er auch drinnen nicht
			return false;
		}
		if (verschanzen(mc, p)) {
			return true;
		}
		int t = schuetzeDa(p) || naechsterSchlaeger(p) < 4.5 || !Werkbank.hat(p, Werkbank::bauBlock) || !Schutz.lochMoeglich(p) ? -1 : Lage.tiefe(p);
		if (t < 0 || !zeitZumGraben(p, t)) {
			return false;
		}
		Sicht.loslassen(mc);
		tastenLos(mc);
		Schutz.startenKurz(p, t);
		return true;
	}

	/** Ist er mit Graben und Deckel fertig, bevor der nächste Verfolger da ist? Sonst springen sie ihm ins Loch hinterher. */
	private static boolean zeitZumGraben(LocalPlayer p, int tiefe) {
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(16, 6, 16), x -> x instanceof Enemy && x.isAlive() && (kaempfbar(x) || x instanceof Creeper) && !schiesst(x) && p.hasLineOfSight(x))) {
			if ((e.distanceTo(p) - 1.5) / 0.2 < 12 + Math.max(0, tiefe) * 16) {
				return false;
			}
		}
		return true;
	}

	private static BlockPos hinaus;

	/** Er steht in einem Bereich, in dem Blöcke wiederkommen: hinausgehen, bevor er irgendetwas abbaut. */
	private static boolean schutzVerlassen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (!Gemerkt.schutz(p.getBlockX(), p.getBlockZ())) {
			if (hinaus != null) {
				hinaus = null;
				Reise.stopp();
				neuSuchen();
			}
			return false;
		}
		if (hinaus == null) {
			hinaus = Gemerkt.hinaus(level, p);
			if (hinaus == null) {
				return false;
			}
			Sicht.loslassen(mc);
			tastenLos(mc);
			block = null;
			Reise.zuXZ(hinaus.getX(), hinaus.getZ(), 4);
		}
		oben(p, "geht aus dem Spawn-Schutz heraus", ChatFormatting.AQUA);
		if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
			hinaus = null; // andere Richtung versuchen
			Reise.stopp();
		}
		return true;
	}

	private static boolean rennt;

	/** Wie gehe, aber so schnell es geht: schnell umdrehen und sprinten. */
	static void renne(Minecraft mc, LocalPlayer p, Vec3 ziel, boolean springen) {
		rennt = true;
		try {
			gehe(mc, p, ziel, springen);
		} finally {
			rennt = false;
		}
	}

	/** Ab wann er sich um ein Monster kümmert: Schützen früh, andere erst, wenn sie nah sind; beim Schwimmen nur, wenn sie zubeißen. */
	private static final long[] TREFFER = new long[2];
	private static int hurtVorher;

	/**
	 * Schnelles Durchspielen: Unterwegs kämpft er nicht jedes Monster tot. Ist eins ganz nah, gibt er ihm einen Schlag im Sprint (das stößt
	 * es weg) und läuft weiter. Nur wenn er so zweimal kurz nacheinander getroffen wird oder festsitzt, kämpft er richtig. true = weiterlaufen.
	 */
	private static boolean weiterlaufen(LocalPlayer p, Entity monster, double nah) {
		long jetzt = p.level().getGameTime();
		if (p.hurtTime > hurtVorher) {
			TREFFER[0] = TREFFER[1];
			TREFFER[1] = jetzt;
		}
		hurtVorher = p.hurtTime;
		if (!Durchspielen.an || !Durchspielen.flott || Durchspielen.netherit > 0 || monsterJagd || !Reise.unterwegs() || p.isInWater()
				|| phase != Phase.REISEN && !(art == Art.SCHRITT && !(schritt instanceof NetherSchritte.Lohen) && !(schritt instanceof NetherSchritte.Perlen))
				|| jetzt - TREFFER[0] < 100 || jetzt - TREFFER[1] < 100 && TREFFER[0] > jetzt - 200 || Lage.gefangen(p)) {
			return false;
		}
		return nah > 3.2 || p.getAttackStrengthScale(0) < 0.92F;
	}

	private static double angriffAb(LocalPlayer p, Entity e) {
		if (monsterJagd) {
			return 12;
		}
		if (p.isInWater() || e.isInWater()) {
			return 3.5;
		}
		return e instanceof net.minecraft.world.entity.monster.RangedAttackMob || kampfTicks > 0 ? 12 : art == Art.SCHRITT ? 9 : 6.5;
	}

	/** Creeper ganz nah und noch andere Monster da: wegstoßen, solange er ruhig ist, und wegrennen, sobald er zischt. */
	private static boolean creeperZuerst(Minecraft mc, LocalPlayer p) {
		Creeper c = null;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(6), x -> x instanceof Creeper && x.isAlive())) {
			Creeper x = (Creeper) e;
			if (e.distanceTo(p) < (x.getSwelling(1F) > 0.05F ? 5.5 : 4.2) && p.hasLineOfSight(e) && (c == null || e.distanceTo(p) < c.distanceTo(p))) {
				c = x;
			}
		}
		if (c == null) {
			return false;
		}
		boolean zuendet = c.getSwelling(1F) > 0.2F;
		boolean waffe = Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES));
		if (zuendet || !waffe || p.getHealth() <= 9) {
			Vec3 weg = p.position().subtract(c.position());
			Vec3 richtung = sichereFlucht(p, new Vec3(weg.x, 0, weg.z));
			if (richtung == null) {
				kaempfen(mc, p, c);
				return true;
			}
			richtung = freieFlucht(p, richtung);
			oben(p, "Creeper! Weg hier", ChatFormatting.RED);
			Sicht.loslassen(mc);
			mc.options.keyUse.setDown(false);
			rennt = true;
			gehe(mc, p, p.position().add(richtung.scale(4)), p.horizontalCollision, true);
			rennt = false;
			return true;
		}
		oben(p, "kämpft gegen Creeper", ChatFormatting.RED);
		kaempfen(mc, p, c);
		return true;
	}

	/** Ist in dieser Richtung gleich eine Wand, läuft er schräg daran vorbei, statt davor zu hüpfen, bis der Creeper da ist. */
	private static Vec3 freieFlucht(LocalPlayer p, Vec3 richtung) {
		var k = p.getBoundingBox().deflate(0.02);
		boolean kopfFrei = p.level().noCollision(p, k.move(0, 1, 0));
		for (int grad : new int[] {0, 45, -45, 75, -75}) {
			Vec3 r = richtung.yRot((float) Math.toRadians(grad)), weit = r.normalize().scale(0.7);
			if (p.level().noCollision(p, k.move(weit)) || kopfFrei && p.level().noCollision(p, k.move(weit.x, 1.02, weit.z))) {
				Vec3 s = grad == 0 ? r : sichereFlucht(p, r);
				if (s != null) {
					return s;
				}
			}
		}
		return richtung;
	}

	/** Steht er mit einem Stück vom Körper im Feuer? */
	private static boolean imFeuer(LocalPlayer p) {
		if (p.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE)) {
			return false;
		}
		var k = p.getBoundingBox().deflate(0.01);
		for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(k.minX, k.minY, k.minZ), BlockPos.containing(k.maxX, k.minY + 1, k.maxZ))) {
			if (p.level().getBlockState(b).is(BlockTags.FIRE)) {
				return true;
			}
		}
		return false;
	}

	/** Nur noch die Eisenspitzhacke da, aber alles für neue aus Stein dabei? */
	private static final String STEINPICKEN = "Steinspitzhacken (schonen die aus Eisen)";

	private static Object[] steinpicken() {
		return new Object[] {STEINPICKEN, (Runnable) () -> herstellen(List.of(new CraftPlan.Wunsch(Items.STONE_PICKAXE, Durchspielen.an ? 2 : 1)), Durchspielen.an ? "Steinspitzhacken" : "Steinspitzhacke")}; // eine hält 131 Blöcke
	}

	static boolean steinpickenNoetig(LocalPlayer p) {
		if (Stash.ohneSteinpicken(Minecraft.getInstance())) {
			return false;
		}
		int stufe = stufe(p, "_pickaxe");
		return (stufe == 3 && (Durchspielen.an || !frischeEisenpicke(p)) || stufe < 2 && Durchspielen.an && Durchspielen.zuenden(p) || stufe == 2 && Durchspielen.an && Durchspielen.ohneEisenpicke())
				&& zaehlen(p, s -> s.is(Items.STONE_PICKAXE)) < (stufe == 2 ? 2 : 1)
				&& zaehlen(p, s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) >= 6
				&& zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + zaehlen(p, s -> s.is(ItemTags.PLANKS)) >= 4;
	}

	private static boolean hausWeg;
	private static int hausFehler;

	private static void graben(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (besteSpitzhacke(p) < 1) { // beim Graben kaputt gegangen
			spitzhackeFehlt(mc, p, Blocks.STONE.defaultBlockState());
			return;
		}
		// Nicht im eigenen Haus oder direkt davor graben, sonst fällt die Tür heraus: erst ein Stück weggehen
		BlockPos hinausHaus = hausFehler < 3 ? Haus.hinausZumGraben(mc, p) : null;
		if (hinausHaus != null || hausWeg) {
			if (hinausHaus == null) {
				hausWeg = false;
				Reise.stopp();
				tastenLos(mc);
				Graben.neuPlanen();
				return;
			}
			if (!hausWeg || !Reise.unterwegs()) {
				Sicht.loslassen(mc);
				hausWeg = true;
				Reise.zuXZ(hinausHaus.getX(), hinausHaus.getZ(), 6);
			}
			oben(p, "geht vom Haus weg", ChatFormatting.AQUA);
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				hausFehler++;
				hausWeg = false;
				Reise.stopp();
			}
			return;
		}
		if (fortschritt && ticks % 40 == 7 && p.onGround() && steinpickenNoetig(p) && !gesperrt(mc, STEINPICKEN)) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			stoppen(mc, null); // kurz neue bauen, dann geht es hier weiter
			weiterIn = 12;
			return;
		}
		// Es wird Nacht, und er ist draußen unterwegs: schlafen, danach geht es hier weiter
		if (fortschritt && Durchspielen.an && ticks % 40 == 17 && p.onGround() && (art == Art.JAGEN || art == Art.SAMMELN || art == Art.SCHRITT && !(schritt instanceof Nachtlager))
				&& Nachtlager.lohnt(mc, p)) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			stoppen(mc, null);
			weiterIn = 12;
			return;
		}
		// Kein Bett: Nachts oben herumzulaufen kostet zu oft das Leben. Loch, Deckel drauf, essen und auf den Morgen warten
		if (fortschritt && Durchspielen.an && ticks % 40 == 27 && !monsterJagd && !Fernwaffe.nutztNacht(p)
				&& (art == Art.JAGEN || art == Art.SAMMELN || art == Art.SCHRITT && !(schritt instanceof Nachtlager)) && Schutz.nachtAbwarten(p)) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			Reise.stopp();
			melden("Es ist Nacht, und ich habe kein Bett. Ich grabe mich ein und warte.", false);
			Schutz.starten(p);
			return;
		}
		// Die Steinspitzhacke ist zerbrochen: nicht mit der aus Holz weitergraben, damit bekommt er kein Eisen
		if (fortschritt && art == Art.ERZ && ticks % 40 == 7 && p.onGround() && besteSpitzhacke(p) == 1 && !gesperrt(mc, "Steinwerkzeug")
				&& zaehlen(p, s -> s.is(ItemTags.STONE_TOOL_MATERIALS)) >= 6
				&& zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + zaehlen(p, s -> s.is(ItemTags.PLANKS)) >= 4) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			stoppen(mc, null);
			weiterIn = 12;
			return;
		}
		if (art == Art.ERZ && hoehlenLeer == 99 && p.onGround() && ticks % 10 == 3 && hoehlenOrt != null
				&& (Math.abs(hoehlenOrt.getY() - p.getBlockY()) >= 12 || !hoehlenOrt.closerThan(p.blockPosition(), 40)
				|| !hoehlenOrt.closerThan(p.blockPosition(), 8) && offeneHoehle(level, p.blockPosition()))) {
			hoehlenLeer = 0; // ein Stück weiter (oder in eine Höhle durchgebrochen): nochmal schauen
			ausTreppe = unterErde(p);
			Sicht.loslassen(mc);
			tastenLos(mc);
			phase = Phase.SUCHEN;
			return;
		}
		// Hinter der Wand ist etwas zu hören: Da ist eine Höhle, also dorthin statt weiter geradeaus
		if (art == Art.ERZ && !ausgraben && p.onGround() && ticks % 10 == 6 && hoehlenErlaubt(p, level)) {
			BlockPos laut = Gehoer.hoehle(p);
			if (laut != null && (hoeheLohnt(laut.getY()) || flacheHoehlen <= FLACH && laut.getY() < p.getBlockY() - 6)) {
				melden("Ich höre etwas hinter dem Stein. Da ist eine Höhle, ich grabe mich hin.", false);
				Herkunft.merken("Höhle auf Höhe " + laut.getY(), "Ich habe Monster oder Fledermäuse hinter dem Stein gehört. Wo die sind, muss es hohl sein.");
				Sicht.loslassen(mc);
				tastenLos(mc);
				Reise.zu(laut, 2.5);
				Reise.hoechstens(160);
				hoehlenLeer = 0;
				hoehlenPlan = null;
				grabenLaeuft = false;
				erkunden = true;
				phase = Phase.REISEN;
				ticks = 0;
				return;
			}
		}
		if (ticks % 10 == 0) {
			if (art == Art.ERZ) {
				List<BlockPos> erz = sichtbareZiele(level, p, 5, 1);
				if (!erz.isEmpty()) {
					Sicht.loslassen(mc);
					tastenLos(mc);
					block = erz.get(0);
					phase = Phase.ABBAUEN;
					ticks = 0;
					hindernisse = 0;
					melden((nebenbeiErz(level.getBlockState(block)) ? itemName(level.getBlockState(block).getBlock().asItem()) : sammelName) + " gesehen!", false);
					Herkunft.merken((nebenbeiErz(level.getBlockState(block)) ? itemName(level.getBlockState(block).getBlock().asItem()) : sammelName) + " auf Höhe " + block.getY(), "Ich habe es beim Graben oder Laufen selbst gesehen.");
					return;
				}
			} else if (art == Art.HERSTELLEN && !ausgraben && (ticks % 40 == 0 || schachtOben != null) && !"stein".equals(herstellenPlanen(mc, p, false))) {
				Sicht.loslassen(mc);
				tastenLos(mc);
				neuSuchen();
				return;
			}
		}
		if (art == Art.ERZ && !ausgraben && ticks % 60 == 59 && erzDurchWand(p) != null) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			neuSuchen();
			return;
		}
		boolean ohne = fortschritt && stufe(p, "_chestplate") < 3;
		if (!ohne && art == Art.ERZ && !ausgraben && Zuschauen.lieberHoehle(sammelName) && hoehlenBereit(p)) {
			// Von dir abgeschaut: nicht endlos im Gang bleiben, sondern zwischendurch wieder nach einer Höhle schauen
			if (++pech > Tempo.geduld(sammelName, 20 * 60 * 3)) {
				pech = 0;
				hoehlenLeer = 0;
				hoehlenPlan = null;
				Sicht.loslassen(mc);
				tastenLos(mc);
				phase = Phase.SUCHEN;
				return;
			}
		} else if (!ohne) {
			pech = 0;
			hoehleDran = false;
		} else if (++pech > Tempo.geduld(sammelName, 20 * 60 * 3) && !hoehleDran && art == Art.ERZ && hoehlenBereit(p)) {
			hoehleDran = true;
			melden("Hier ist kaum Eisen. Ich gehe jetzt in eine Höhle.", false);
			hoehlenLeer = 0;
			hoehlenPlan = null;
			Sicht.loslassen(mc);
			tastenLos(mc);
			phase = Phase.SUCHEN;
			return;
		}
		// Kaum Eisen hier und noch kein Schild: ein Stück reicht dafür, und mit Schild kann er in die Höhlen gehen
		if (ohne && art == Art.ERZ && pech % 60 == 0 && !gesperrt(mc, "Eisen schmelzen") && schildZuerst(p)) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			fertig(mc, "Ich baue mir zuerst einen Schild, dann schaue ich in die Höhlen.");
			return;
		}
		if (schachtOben != null && art == Art.HERSTELLEN && !ausgraben) {
			if (schacht(mc, p, level)) {
				return;
			}
			Sicht.loslassen(mc);
			tastenLos(mc);
			Graben.neuPlanen();
			melden("Ich sehe keinen Stein. Ich grabe eine Treppe nach unten (nicht senkrecht).", false);
		}
		Graben.vorsichtig = ohne && !hoehlenBereit(p);
		String r = Graben.tick(mc, p, art == Art.ERZ && !ausgraben);
		if (ausgraben && "OBEN".equals(r)) {
			ausgraben = false;
			grabenLaeuft = false;
			erkundet = 0;
			Sicht.loslassen(mc);
			tastenLos(mc);
			melden("Ich bin oben, ich suche weiter.", false);
			neuSuchen();
			return;
		}
		if (r != null && (fortschritt || art == Art.ERZ && unterErde(p)) && !r.equals("TIEFE") && ++grabFehler <= 5) {
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE neu: graben ging nicht: {}", r);
			}
			// Hier geht es nicht (auf einem Baum, am Wasser, lauter Höhlen): ein Stück weiter weg nochmal
			grabWeg = p.blockPosition();
			grabWegZeit = p.tickCount;
			grabWinkel = Mensch.zufall(0, Math.PI * 2);
			grabenWoanders(mc, p, level);
			return;
		}
		if (r != null) {
			Sicht.loslassen(mc);
			stoppen(mc, r.equals("TIEFE") ? "Gestoppt: Ich habe tief gegraben und nicht genug Stein gefunden." : "Gestoppt: " + r);
		}
	}

	private static BlockPos grabWeg;
	private static int grabWegZeit, grabWegStarts;
	private static double grabWinkel;

	/** Von der Stelle weg, an der das Graben nicht ging; jedes Mal weiter. */
	private static void grabenWoanders(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Sicht.loslassen(mc);
			tastenLos(mc);
			double w = grabWinkel;
			int weit = 14 + 10 * grabFehler;
			int x = (int) (grabWeg.getX() + Math.cos(w) * weit), z = (int) (grabWeg.getZ() + Math.sin(w) * weit);
			int y = unterErde(p) ? p.getBlockY() - 2 : level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			grabenLaeuft = false;
			ausgraben = false;
			if (unterErde(p)) {
				// die Höhe ist fast egal, Hauptsache weg vom Wasser. Erst ab dem dritten Mal auch weit hinauf
				Reise.zuXZ(x, z, 4, grabFehler <= 2 ? p.getBlockY() + 6 : 9999);
				Reise.hoechstens(150 + 60 * grabFehler);
			} else {
				Reise.zu(new BlockPos(x, y, z), 3);
				Reise.hoechstens(150);
			}
			erkunden = true;
			phase = Phase.REISEN;
			ticks = 0;
	}

	// ------------------------------------------------------------------ Laufen

	private static BlockPos vergeblich;
	private static int vergeblichZahl;
	private static int nachruecken;
	private static int laubTicks;

	private static void laufen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (jagt() && !erkunden) {
			if (beute == null || !beute.isAlive() || block == null || beute.blockPosition().distManhattan(block) > 4) {
				neuSuchen(); // Tier ist weitergelaufen: neuen Weg planen
				return;
			}
			if (p.distanceTo(beute) < 6 && p.hasLineOfSight(beute)) {
				phase = Phase.JAGEN;
				ticks = 0;
				return;
			}
		} else if (block != null && !erkunden && inReichweite(p, block)) {
			tastenLos(mc);
			phase = art == Art.VERSTAUEN ? Phase.KISTE : Phase.ABBAUEN;
			ticks = 0;
			hindernisse = 0;
			return;
		}
		// Beim Erkunden immer wieder schauen, ob jetzt etwas zu sehen ist
		if (erkunden && ticks % 20 == 0 && (jagt() ? sichtbaresTier(p) != null : sammelBlock != null
				&& !sichtbareZiele(level, p, 16, 1).isEmpty())) {
			erkundet = Math.max(0, erkundet - 1);
			neuSuchen();
			return;
		}
		// Schon erreichte (oder überholte) Wegpunkte überspringen
		while (wegIndex < weg.size()) {
			BlockPos n = weg.get(wegIndex);
			double d = Vec3.atBottomCenterOf(n).subtract(p.position()).horizontalDistance();
			if (d < 0.6 && Math.abs(p.getY() - n.getY()) < 1.2) {
				wegIndex++;
			} else {
				// Abgekürzt: der nächste Punkt weiter hinten, der schon näher ist und gerade erreichbar
				int weiter = -1;
				for (int k = Math.min(weg.size() - 1, wegIndex + 12); k > wegIndex && weiter < 0; k--) {
					if (Vec3.atBottomCenterOf(weg.get(k)).subtract(p.position()).horizontalDistance() < d && Reise.gerader(level, p.position(), weg.get(k))) {
						weiter = k;
					}
				}
				if (weiter < 0) {
					break;
				}
				wegIndex = weiter;
			}
		}
		if (wegIndex >= weg.size()) {
			tastenLos(mc);
			boolean warErkunden = erkunden;
			if (!warErkunden && block != null && !jagt() && !weg.isEmpty()) {
				// Am Ende des Weges reicht der Arm knapp nicht: noch genau in die Mitte vom letzten Block gehen
				Vec3 mitte = Vec3.atBottomCenterOf(weg.get(weg.size() - 1));
				if (mitte.subtract(p.position()).horizontalDistance() > 0.15 && ++nachruecken < 30) {
					gehe(mc, p, mitte, false);
					return;
				}
				nachruecken = 0;
				vergeblichZahl = block.equals(vergeblich) ? vergeblichZahl + 1 : 1;
				vergeblich = block;
				if (vergeblichZahl >= 3) {
					UNERREICHBAR.add(block); // von hier geht es nie: ein anderes Ziel nehmen
					Lernen.unerreicht(block);
				}
			}
			neuSuchen();
			if (warErkunden) {
				ueberlegen(p, 12, 30); // angekommen: umschauen
				if (schauPunkt == null) {
					schauPunkt = Mensch.umschauPunkt(p);
				}
			}
			return;
		}
		BlockPos naechster = weg.get(wegIndex);
		// Laub im Weg? Dann kurz wegmachen, wie ein Mensch es auch tun würde
		// (die ganze Spalte von Kopfhöhe bis zum Wegpunkt, z. B. beim Runterspringen aus einem Baum, und die Decke beim Hochspringen)
		BlockPos laub = null;
		for (int y = Math.max(p.getBlockY(), naechster.getY()) + 1; y >= naechster.getY() && laub == null; y--) {
			BlockPos b = new BlockPos(naechster.getX(), y, naechster.getZ());
			if (istLaub(level, b)) {
				laub = b;
			}
		}
		if (laub == null && naechster.getY() > p.getBlockY() && istLaub(level, p.blockPosition().above(2))) {
			laub = p.blockPosition().above(2);
		}
		if (laub != null && inReichweite(p, laub)) {
			laubTicks = laub.equals(hindernis) ? laubTicks + 1 : 0;
			if (ticks > 20 * 40 || laubTicks > 20 * 6) { // ein Blatt ist sonst in einer Sekunde weg
				laubTicks = 0;
				Sicht.loslassen(mc);
				Sicht.wegVergessen();
				festgefahren();
				return;
			}
			tastenLos(mc);
			Sicht.durch(mc, p, laub, 20F, b -> istLaub(level, b));
			hindernis = laub;
			letztePos = p.position();
			return;
		}
		if (hindernis != null) {
			Sicht.loslassen(mc);
			hindernis = null;
		}
		// Weich auf einen Punkt 2–3 Wegpunkte voraus zielen, solange der Weg dahin gerade und frei ist
		int zielIndex = wegIndex;
		if (naechster.getY() == p.getBlockY() || Math.abs(p.getY() - naechster.getY()) < 0.6) {
			for (int k = wegIndex + 1; k <= Math.min(weg.size() - 1, wegIndex + 12); k++) {
				if (Reise.gerader(level, p.position(), weg.get(k))) {
					zielIndex = k; // quer hin statt Block für Block
				}
			}
		}
		Vec3 ziel = Vec3.atBottomCenterOf(weg.get(zielIndex)).add(zielIndex == weg.size() - 1 ? Vec3.ZERO : wegVersatz);
		// Manchmal kurz zögern und schauen, wie ein Mensch
		if (Mensch.chance(0.002)) {
			ueberlegen(p, 5, 14);
			return;
		}
		gehe(mc, p, ziel, zielIndex == wegIndex && naechster.getY() > p.getY() + 0.5 || p.horizontalCollision, geradeAus());
		Lage.rankeRunter(mc, p, naechster.getY());
		// Steckt er fest? Dann neuen Weg suchen
		if (ticks % 30 == 0) {
			if (p.position().distanceTo(letztePos) < 0.3 && ++stecken >= 3) {
				festgefahren();
				return;
			}
			letztePos = p.position();
		}
		if (ticks > 20 * 40) {
			festgefahren();
		}
	}

	private static void festgefahren() {
		if (jagt() && beute != null) {
			VERSCHONT.add(beute.getId());
		}
		if (block != null) {
			UNERREICHBAR.add(block);
			Lernen.unerreicht(block);
		}
		neuSuchen();
	}

	static void gehe(Minecraft mc, LocalPlayer p, Vec3 ziel, boolean springen) {
		gehe(mc, p, ziel, springen, false);
	}

	/** {@code huepfen}: auf geraden Stücken beim Sprinten springen, das ist schneller. */
	private static void gehe(Minecraft mc, LocalPlayer p, Vec3 ziel, boolean springen, boolean huepfen) {
		double dx = ziel.x - p.getX();
		double dz = ziel.z - p.getZ();
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		boolean flucht = phase == Phase.FLIEHEN || rennt;
		if (!flucht && --blickWechsel <= 0) {
			gehBlick = (float) Mensch.zufall(6, 24); // mal auf den Boden, mal nach vorn schauen
			blickWechsel = Mensch.ticks(40, 110);
		}
		if (--sprintLaune <= 0) {
			sprintLust = true; // gleichmäßig sprinten, kein An und Aus
			sprintLaune = Mensch.ticks(40, 120);
		}
		if (!flucht && !springen && dx * dx + dz * dz < 0.6 && p.onGround() && !p.isInWater()) {
			// Nur noch ein kleiner Schritt (z. B. zu einem Item): dafür dreht man den Kopf nicht
			Mensch.drehenWeich(p, p.getYRot(), gehBlick, 12F);
			if (dx * dx + dz * dz > 0.006) {
				Mensch.schritt(mc, p, yaw);
			} else {
				tastenLos(mc); // steht genau richtig
			}
			mc.options.keySprint.setDown(false);
			mc.options.keyJump.setDown(false);
			return;
		}
		Mensch.drehenWeich(p, yaw, flucht ? 5F : gehBlick, flucht ? 28F : 13F);
		// Erst ungefähr hindrehen, dann loslaufen (wie ein Mensch, nicht seitwärts)
		float abweichung = Math.abs(Mth.wrapDegrees(yaw - p.getYRot()));
		if (dx * dx + dz * dz > 0.36) {
			Mensch.laufTasten(mc, p, yaw);
		} else {
			mc.options.keyUp.setDown(abweichung < 55F);
			mc.options.keyLeft.setDown(false);
			mc.options.keyRight.setDown(false);
		}
		boolean sprint = abweichung < 60F && p.getFoodData().getFoodLevel() > 6 && (sprintLust || flucht)
				&& (phase == Phase.LAUFEN || flucht) && ziel.subtract(p.position()).horizontalDistance() > 1.2;
		mc.options.keySprint.setDown(sprint);
		// Auf dem Acker nicht hüpfen, sonst wird das Feld zertrampelt
		boolean acker = art == Art.FARM && !flucht;
		// Nur hüpfen, wenn über dem Kopf Platz ist (im Gang stößt man sich sonst nur den Kopf)
		boolean kopfFrei = frei((ClientLevel) p.level(), p.blockPosition().above(2));
		mc.options.keyJump.setDown(p.isInWater()
				|| p.onGround() && springen && (!p.horizontalCollision || Lage.stufeVor(p, new Vec3(dx, 0, dz))) || sprint && !acker && kopfFrei && sprintSprung(p, ziel, abweichung));
	}

	/** Sprint-Springen: auf freien, geraden Strecken schneller als nur sprinten. Nicht vor Kanten, Lava oder unter Decken. */
	static boolean sprintSprung(LocalPlayer p, Vec3 ziel, float abweichung) {
		Vec3 d = new Vec3(ziel.x - p.getX(), 0, ziel.z - p.getZ());
		if (!p.onGround() || !p.isSprinting() || abweichung > 10F || d.length() < 5.5 || p.isInWater() || p.isShiftKeyDown()
				|| p.getFoodData().getFoodLevel() <= 8 || p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return false;
		}
		Vec3 r = d.normalize();
		ClientLevel level = (ClientLevel) p.level();
		int y = p.getBlockY();
		for (double t = 0; t <= 5; t += 0.8) {
			BlockPos b = BlockPos.containing(p.getX() + r.x * t, y, p.getZ() + r.z * t);
			// Kopffreiheit und ebener Boden bis zur Landung
			if (!frei(level, b.above(2)) || !frei(level, b.above()) || !frei(level, b) || frei(level, b.below())
					|| level.getBlockState(b.below()).is(Blocks.FARMLAND) || !level.getFluidState(b.below()).isEmpty()) {
				return false;
			}
		}
		return true;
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

	// ------------------------------------------------------------------ Kämpfen, Fliehen, Hochbauen

	/**
	 * Wehrt sich wie ein Mensch: Schwert (Platz 1) nehmen, hinlaufen (sprintend, wenn es wegläuft), zum Schlagen
	 * springen und im Fallen mit voll aufgeladenem Schlag treffen (kritischer Treffer).
	 */
	/** Monster, an die er nicht herankommt (und sie nicht an ihn): eine Weile nicht beachten. */
	private static final Map<Integer, Long> IGNORIERT = new HashMap<>();
	/** Welches Monster seit wann wo nur herumsteht. */
	private static int stehtWer = -1, stehtSeit;
	private static Vec3 stehtWo = Vec3.ZERO;
	private static int ohneTreffer, kampfZuletzt;
	private static int inLava;
	private static int letzteErholung = -9999;

	/** Würde ein Rechtsklick mit der Haupthand etwas tun (Block setzen, essen)? Dann hebt er damit keinen Schild. */
	static boolean handBenutzbar(LocalPlayer p) {
		ItemStack s = p.getMainHandItem();
		return s.getItem() instanceof net.minecraft.world.item.BlockItem || istEssen(s) || s.is(Items.BOW) || s.is(Items.WATER_BUCKET) || s.is(Items.BUCKET)
				|| s.is(Items.FLINT_AND_STEEL) || s.is(Items.ENDER_PEARL) || s.is(Items.ENDER_EYE);
	}

	private static boolean ignoriert(Entity e) {
		Long bis = IGNORIERT.get(e.getId());
		if (bis == null || e.level().getGameTime() >= bis) {
			return false;
		}
		// Egal ist es nur, solange keiner an den anderen herankommt. Steht es jetzt vor ihm oder schlägt es zu, zählt es sofort wieder: Sonst
		// wehrt er sich nur in der halben Sekunde nach jedem Treffer und isst dazwischen, bis er tot ist
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null && e.distanceTo(p) < 5 && (p.hurtTime > 0 && e.distanceTo(p) < 4 || BotKampf.trefferPunkt(p, e, p.entityInteractionRange()) != null)) {
			IGNORIERT.remove(e.getId());
			return false;
		}
		return true;
	}

	/** Mit wem er zuletzt gekämpft hat, wo er ihn zuletzt gesehen hat und wie lange er schon auf ihn wartet. */
	private static Entity kampfWer;
	private static Vec3 kampfWo = Vec3.ZERO;
	private static int hutSeit = -100000, hutTicks;

	/**
	 * Der Gegner ist eben erst hinter einer Kante verschwunden: einen Augenblick mit dem Schwert in der Hand stehen bleiben und dorthin schauen.
	 * Sonst wechselt er mehrmals in der Sekunde zwischen Schwert und Spitzhacke hin und her.
	 */
	private static boolean aufDerHut(Minecraft mc, LocalPlayer p) {
		int weg = p.tickCount - kampfZuletzt;
		if (kampfWer == null || !kampfWer.isAlive() || kampfWer.isRemoved() || weg < 0 || weg > 14 || IGNORIERT.containsKey(kampfWer.getId())
				|| kampfWo.distanceTo(p.getEyePosition()) > 7 || !p.onGround() || p.isInWater() || p.hurtTime > 0) {
			return false;
		}
		if (Math.abs(p.tickCount - hutSeit) > 20 * 12) {
			hutSeit = p.tickCount;
			hutTicks = 0;
		}
		if (++hutTicks > 50) {
			return false; // kommt immer wieder und geht: dann eben weitermachen
		}
		tastenLos(mc);
		Mensch.schauen(p, kampfWo, 14F);
		return true;
	}

	static void kaempfen(Minecraft mc, LocalPlayer p, Entity monster) {
		kampfUm = p.tickCount;
		kampfWer = monster;
		kampfWo = monster.getEyePosition();
		if (Math.abs(p.tickCount - kampfZuletzt) > 60) {
			ohneTreffer = 0; // ein neuer Kampf
		}
		kampfZuletzt = p.tickCount;
		ohneTreffer = p.hurtTime > 0 || monster instanceof net.minecraft.world.entity.LivingEntity l && l.hurtTime > 0 ? 0 : ohneTreffer + 1;
		// Nah dran, aber keiner kommt an den anderen heran (es steht unter der Kante): nicht eine Viertelminute hinunterstarren
		boolean patt = ohneTreffer > 20 * 5 && monster instanceof net.minecraft.world.entity.monster.zombie.Zombie && monster.distanceTo(p) < 6
				&& BotKampf.trefferPunkt(p, monster, p.entityInteractionRange()) == null && !monsterJagd;
		// Es steht nur da (der Creeper oben auf dem Absatz, der keinen Weg herunter findet): nicht mit erhobenem Schild danebenstehen und warten
		if (stehtWer != monster.getId() || monster.position().distanceToSqr(stehtWo) > 0.5) {
			stehtWer = monster.getId();
			stehtWo = monster.position();
			stehtSeit = p.tickCount;
		}
		patt |= !monsterJagd && !schiesst(monster) && Math.abs(p.tickCount - stehtSeit) > 20 * 3 && ohneTreffer > 20 * 3 && monster.distanceTo(p) > 3.2 && Math.abs(monster.getY() - p.getY()) > 1.5
				&& !(monster instanceof Creeper c && c.getSwelling(1F) > 0.05F) && BotKampf.trefferPunkt(p, monster, p.entityInteractionRange()) == null;
		if (ohneTreffer > 20 * 15 || patt) {
			ohneTreffer = 0;
			if (IGNORIERT.size() > 200) {
				IGNORIERT.clear();
			}
			IGNORIERT.put(monster.getId(), p.level().getGameTime() + 20 * 40);
			Sicht.loslassen(mc);
			tastenLos(mc);
			return;
		}
		BotKampf.tick(mc, p, monster);
	}

	/**
	 * Monster, gegen die man kämpfen kann. Nicht: Endermen (außer wütend), Zombie-Piglins (die ganze Gruppe wird
	 * wütend), Warden, Ghast (fliegt), Shulker.
	 */
	static boolean kaempfbar(Entity e) {
		if (e instanceof net.minecraft.world.entity.monster.EnderMan m) {
			return Endermen.boese(m);
		}
		// Mit Gold an greifen Piglins nicht an: dann in Ruhe lassen (außer er wurde doch wütend)
		if (e instanceof net.minecraft.world.entity.monster.piglin.Piglin pi && goldAn(Minecraft.getInstance().player)) {
			return pi.isAggressive() && pi.distanceTo(Minecraft.getInstance().player) < 6 || pi.isAggressive() && Minecraft.getInstance().player.hurtTime > 0;
		}
		if (e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) {
			return false; // den übernimmt der Schritt "Enderdrache"
		}
		return !(e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin
				|| e instanceof net.minecraft.world.entity.monster.warden.Warden
				|| e instanceof net.minecraft.world.entity.monster.Guardian // im Wasser hat er keine Chance: weiterschwimmen
				|| e instanceof net.minecraft.world.entity.monster.Ghast
				|| e instanceof net.minecraft.world.entity.monster.Shulker);
	}

	/** Sieht er es, oder kommt er wenigstens an die Füße (Monster am Rand vom Loch)? */
	private static boolean sieht(LocalPlayer p, Entity e) {
		return p.hasLineOfSight(e) || e.distanceTo(p) < 5 && BotKampf.trefferPunkt(p, e, p.entityInteractionRange()) != null;
	}

	/** Zombies und Creeper, die tief unter ihm stehen, kommen nicht (gleich) hoch: nicht zu ihnen hinunterspringen. */
	private static boolean tiefUnten(LocalPlayer p, Entity e) {
		if (p.tickCount < grubeBis && p.getY() - e.getY() > 2.2 && e.distanceTo(p) > 3.5) {
			return true; // in die Grube mit den vielen Monstern springt er nicht hinein
		}
		double dx = e.getX() - p.getX(), dz = e.getZ() - p.getZ();
		return p.getY() - e.getY() > 3.2 && dx * dx + dz * dz < 64 && p.onGround()
				&& (e instanceof net.minecraft.world.entity.monster.zombie.Zombie || e instanceof Creeper);
	}

	private static boolean verschuettet;
	private static int halbDrin, verschuettetSeit;

	/** Das freie Feld direkt neben ihm (Füße und Kopf frei, höchstens zwei Blöcke tief), oder null. */
	private static BlockPos nebenanFrei(LocalPlayer p) {
		BlockPos fuss = p.blockPosition();
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos n = fuss.relative(d);
			if (p.level().getBlockState(n).getCollisionShape(p.level(), n).isEmpty() && p.level().getFluidState(n).isEmpty()
					&& p.level().getBlockState(n.above()).getCollisionShape(p.level(), n.above()).isEmpty()) {
				for (BlockPos u = n.below(); u.getY() >= n.getY() - 3; u = u.below()) {
					if (!p.level().getFluidState(u).isEmpty() || p.level().getBlockState(u).is(Blocks.MAGMA_BLOCK)) {
						break;
					}
					if (!p.level().getBlockState(u).getCollisionShape(p.level(), u).isEmpty()) {
						return n;
					}
				}
			}
		}
		return null;
	}

	/** Kies oder Sand ist ihm auf den Kopf gerutscht: Er bekommt keine Luft. Sofort weghauen, bis der Kopf frei ist, alles andere wartet. */
	private static boolean verschuettet(Minecraft mc, LocalPlayer p) {
		BlockPos kopf = BlockPos.containing(p.getEyePosition());
		BlockState s = p.level().getBlockState(kopf);
		if (!s.isSuffocating(p.level(), kopf) || s.getDestroySpeed(p.level(), kopf) < 0 || Gemerkt.schutz(kopf)) {
			if (verschuettet) {
				verschuettet = false;
				Sicht.loslassen(mc);
			}
			// Nur am Rand: Der Kopf steckt halb im Kies nebenan. Ein kleiner Schritt in die Mitte genügt
			if (p.isInWall() && p.onGround() && !behaelterOffen(mc) && ++halbDrin < 30) {
				tastenLos(mc);
				Mensch.halten(mc, p, Vec3.atBottomCenterOf(p.blockPosition()));
				unterbrochen = true;
				return true;
			}
			halbDrin = p.isInWall() ? halbDrin : 0;
			return false;
		}
		if (!verschuettet) {
			verschuettet = true;
			verschuettetSeit = p.tickCount;
			Sicht.loslassen(mc);
			Werkbank.abbrechen(mc);
			Ofen.abbrechen(mc);
			if (behaelterOffen(mc)) {
				p.closeContainer();
			}
		}
		tastenLos(mc);
		oben(p, "gräbt sich den Kopf frei", ChatFormatting.RED);
		unterbrochen = true;
		// Von oben rutscht oft noch mehr nach: Ist daneben Platz, einfach zur Seite gehen, statt den ganzen Haufen über sich wegzuschaufeln
		BlockPos frei = p.tickCount - verschuettetSeit > 8 && p.tickCount - verschuettetSeit < 50 ? nebenanFrei(p) : null;
		if (frei != null) {
			Sicht.loslassen(mc);
			Mensch.halten(mc, p, Vec3.atBottomCenterOf(frei));
			return true;
		}
		Sicht.abbauen(mc, p, kopf, 26F);
		return true;
	}

	private static BlockPos dornenOrt;
	private static int dornenTicks;

	/** Er steckt in einem Beerenstrauch: Der bremst und piekst bei jedem Schritt. Weghauen (ein Schlag), statt darin zu kämpfen oder zu sammeln. */
	private static boolean dornen(Minecraft mc, LocalPlayer p) {
		BlockPos b = dornenOrt != null && strauch(p, dornenOrt) && dornenOrt.closerThan(p.blockPosition(), 2.5) ? dornenOrt : null;
		if (b == null && !behaelterOffen(mc)) {
			var kasten = p.getBoundingBox();
			for (BlockPos x : BlockPos.betweenClosed(BlockPos.containing(kasten.minX, kasten.minY, kasten.minZ), BlockPos.containing(kasten.maxX, kasten.minY + 1, kasten.maxZ))) {
				if (strauch(p, x) && !Gemerkt.schutz(x)) {
					b = x.immutable();
					break;
				}
			}
		}
		if (b == null || ++dornenTicks > 60) { // geht nicht: dann eben weiterlaufen
			dornenOrt = null;
			dornenTicks = b == null ? 0 : dornenTicks > 160 ? 0 : dornenTicks;
			return false;
		}
		if (dornenOrt == null) {
			Sicht.loslassen(mc);
			dornenOrt = b;
		}
		tastenLos(mc);
		oben(p, "haut den Beerenstrauch weg", ChatFormatting.AQUA);
		unterbrochen = true;
		if (Sicht.abbauen(mc, p, b, 26F) == Sicht.NICHT_ZU_SEHEN) {
			dornenTicks = 60;
		}
		return true;
	}

	private static boolean strauch(LocalPlayer p, BlockPos b) {
		return p.level().getBlockState(b).is(Blocks.SWEET_BERRY_BUSH);
	}

	private static int grubeBis;

	/** Warten unter ihm mehrere Monster? Dann springt er auch im Kampf nicht hinunter (wird er getroffen, zählt der Schütze da unten als Gegner). */
	static boolean ueberGrube(LocalPlayer p) {
		return p.tickCount < grubeBis && grubeBis - p.tickCount <= 100;
	}

	/** Unter ihm warten mehrere Monster (Höhle, Schlucht) und er hat kaum Rüstung: nicht hinunter, sondern außen herum und woanders suchen. */
	private static void grube(Minecraft mc, LocalPlayer p) {
		if (grubeBis > p.tickCount + 200) {
			grubeBis = 0; // neue Welt, neue Zeitrechnung
		}
		if (p.tickCount % 5 != 0 || monsterJagd || spielerJagd || basenLauf || !p.onGround() || p.getArmorValue() >= 12 || p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return;
		}
		Vec3 summe = Vec3.ZERO;
		int n = 0, schuetzen = 0;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(14, 11, 14), x -> x instanceof Enemy && x.isAlive() && p.getY() - x.getY() > 2.2
				&& (kaempfbar(x) || x instanceof Creeper) && p.hasLineOfSight(x))) {
			summe = summe.add(e.position());
			n++;
			schuetzen += schiesst(e) ? 1 : 0;
		}
		if (n < 3 && !(n == 2 && schuetzen > 0)) {
			return;
		}
		boolean neu = p.tickCount >= grubeBis;
		grubeBis = p.tickCount + 100;
		if (art != Art.ERZ) {
			return; // bei anderer Arbeit nur nicht im Kampf hineinspringen
		}
		BlockPos mitte = BlockPos.containing(summe.scale(1.0 / n));
		if (neu && !Reise.gemieden(mitte)) {
			Reise.meiden(mitte, 16, 20 * 60 * 3); // auch das Erz auf der anderen Seite des Raums: der Weg dorthin führt mitten durch
			melden("Da unten sind " + n + " Monster auf einmal. Ohne Rüstung gehe ich da nicht hinein.", false);
			if (phase == Phase.REISEN || phase == Phase.LAUFEN || phase == Phase.SUCHEN) {
				Sicht.loslassen(mc);
				tastenLos(mc);
				neuSuchen();
			}
		}
	}

	/** Wie weit ist das nächste Monster weg, das von nahem zuschlägt? Graben dauert, so lange darf keins da sein. */
	private static double naechsterSchlaeger(LocalPlayer p) {
		double d = 99;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(8), x -> x instanceof Enemy && x.isAlive() && (kaempfbar(x) || x instanceof Creeper) && !schiesst(x) && p.hasLineOfSight(x))) {
			d = Math.min(d, e.distanceTo(p));
		}
		return d;
	}

	private static int tierId = -1;
	private static long tierBis;

	/** Eisbär, Wolf, Biene, Lama: greifen nur an, wenn sie wütend sind. Wer ihn eben gebissen hat, zählt eine Weile als Gegner. */
	private static void merkeAngreifer(LocalPlayer p) {
		var q = p.hurtTime > 0 ? p.getLastDamageSource() : null;
		if (q != null && q.getEntity() instanceof net.minecraft.world.entity.LivingEntity e && !(e instanceof Enemy)
				&& !(e instanceof net.minecraft.world.entity.player.Player)) {
			tierId = e.getId();
			tierBis = p.level().getGameTime() + 20 * 12;
		}
	}

	private static boolean boesesTier(LocalPlayer p, Entity e) {
		return e.getId() == tierId && p.level().getGameTime() < tierBis;
	}

	/** Hat ihn gerade etwas getroffen, das noch in der Nähe ist? */
	private static boolean angegriffen(LocalPlayer p) {
		var q = p.hurtTime > 0 ? p.getLastDamageSource() : null;
		return q != null && q.getEntity() != null && q.getEntity() != p && q.getEntity().isAlive() && q.getEntity().distanceTo(p) < 16;
	}

	private static Entity naechstesMonster(LocalPlayer p, double abstand) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(abstand),
						e -> (e instanceof Enemy || boesesTier(p, e)) && !(e instanceof net.minecraft.world.entity.player.Player) && e.isAlive()
								&& !(p.hurtTime == 0 && (ignoriert(e) || tiefUnten(p, e)))
								&& (kaempfbar(e) || e instanceof Creeper || e.distanceTo(p) < 3 && p.hurtTime > 0)
								// Nur Monster, die ich sehe (oder die mich gerade schlagen). Durch Erde/Wände kommt keins zu mir.
								&& (sieht(p, e) || (p.hurtTime > 0 && e.distanceTo(p) < 4)))
				.stream().min(Comparator.comparingDouble(e -> vorzug(p, e))).orElse(null);
	}

	/** Entfernung, bei Lohen aber mit Treue: bei der bleiben, die er gerade angreift, und angeschlagene zuerst erledigen. */
	private static double vorzug(LocalPlayer p, Entity e) {
		double d = e.distanceTo(p);
		if (e instanceof net.minecraft.world.entity.monster.Blaze b) {
			double hoch = Math.max(0, e.getY() - p.getEyeY() - 0.8);
			d = Math.max(0.1, d + 2 * hoch - (d < 6 ? (20 - b.getHealth()) / 7 : 0) - (d < 6 && e == BotKampf.ziel() ? 1.5 : 0));
		}
		return d;
	}

	/** Wo er das Monster, mit dem er gerade gekämpft hat, zuletzt gesehen hat, und wann. */
	private static Entity verloren;
	private static Vec3 verlorenOrt;
	private static int verlorenZeit;

	/**
	 * Tritt ein nahes Monster mitten im Kampf hinter eine Ecke, arbeitet ein Mensch nicht einfach weiter: Es kommt gleich wieder heraus und schießt.
	 * Er behält die Waffe in der Hand, schaut dorthin, wo er es zuletzt gesehen hat, und geht einem Schützen dorthin nach (höchstens drei Sekunden).
	 */
	private static boolean nachsetzen(Minecraft mc, LocalPlayer p, ClientLevel level, Entity monster) {
		if (monster != null) {
			if (sieht(p, monster) && monster.distanceTo(p) < 6 && kaempfbar(monster) && !(monster instanceof Creeper) && !(monster instanceof net.minecraft.world.entity.monster.EnderMan)
					&& (monster == BotKampf.ziel() || p.hurtTime > 0)) {
				verloren = monster;
				verlorenOrt = monster.position();
				verlorenZeit = p.tickCount;
			}
			return false;
		}
		int her = p.tickCount - verlorenZeit;
		if (verloren == null || her < 0 || her > 60 || !verloren.isAlive() || verloren.isRemoved() || verlorenOrt.distanceTo(p.position()) > 7 || p.getHealth() <= 8 || ohneWaffe(p)
				|| p.isInWater() || p.isInLava() || !p.onGround() && her > 5) {
			verloren = null;
			return false;
		}
		if (her <= 1) {
			Sicht.loslassen(mc);
		}
		tastenLos(mc);
		unterbrochen = true;
		oben(p, "wartet, wo " + verloren.getName().getString() + " herauskommt", ChatFormatting.RED);
		BotKampf.waffeNehmen(p, verloren);
		if (schiesst(verloren) && verlorenOrt.subtract(p.position()).horizontalDistance() > 0.8 && Reise.gerader(level, p.position(), BlockPos.containing(verlorenOrt))) {
			gehe(mc, p, verlorenOrt, true);
		} else {
			Mensch.schauen(p, verlorenOrt.add(0, 1.4, 0), 16F);
		}
		return true;
	}

	/** Kommen mindestens drei von so vielen Seiten, dass nirgends eine Lücke zum Weglaufen bleibt? Dann dreht er sich sonst nur unentschlossen im Kreis. */
	private static boolean umzingelt(LocalPlayer p) {
		double[] w = p.level().getEntities(p, p.getBoundingBox().inflate(9, 3, 9), x -> x instanceof Enemy && x.isAlive() && kaempfbar(x) && !schiesst(x) && p.hasLineOfSight(x)).stream()
				.mapToDouble(x -> Math.toDegrees(Math.atan2(x.getZ() - p.getZ(), x.getX() - p.getX()))).sorted().toArray();
		if (w.length < 3) {
			return false;
		}
		double luecke = w[0] + 360 - w[w.length - 1];
		for (int k = 1; k < w.length; k++) {
			luecke = Math.max(luecke, w[k] - w[k - 1]);
		}
		return luecke < 150;
	}

	/** Weg vom Monster: sprinten und springen (auch unter niedrigen Decken, das ist schneller). */
	private static Vec3 fluchtStelle;
	private static int fluchtStelleUm;

	private static void fliehen(Minecraft mc, LocalPlayer p, Entity monster) {
		Vec3 weg = p.position().subtract(monster.position());
		Vec3 richtung = sichereFlucht(p, new Vec3(weg.x, 0, weg.z));
		// Kommt er seit einer Sekunde nicht vom Fleck und einer steht direkt vor ihm? Dann ist Weglaufen nur noch Stillhalten
		if (fluchtStelle == null || p.position().distanceToSqr(fluchtStelle) > 1 || p.tickCount - fluchtStelleUm > 100 || p.tickCount < fluchtStelleUm) {
			fluchtStelle = p.position();
			fluchtStelleUm = p.tickCount;
		}
		boolean haengt = p.tickCount - fluchtStelleUm > 20 && monster.distanceTo(p) < 3.5 && !(monster instanceof Creeper);
		if (richtung == null || haengt) {
			// Eingegraben, überall Wand: Weglaufen geht nicht, also wehren
			kaempfen(mc, p, monster);
			return;
		}
		Vec3 ziel = p.position().add(richtung.scale(4));
		gehe(mc, p, ziel, p.horizontalCollision, true);
		if (fliehTicks > 20 * 40) {
			stoppen(mc, "Gestoppt: Ein Monster lässt mich nicht in Ruhe. Pass auf dich auf!");
		}
	}

	/**
	 * Eine Fluchtrichtung ohne Abgrund und ohne Lava: zuerst direkt weg vom Monster, sonst schräg (bis zur Seite).
	 * Ein Mensch rennt auch nicht blind eine Klippe runter.
	 */
	private static Vec3 sichereFlucht(LocalPlayer p, Vec3 weg) {
		Vec3 basis = weg.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, p.getYRot()) : weg.normalize();
		List<Entity> feinde = p.level().getEntities(p, p.getBoundingBox().inflate(12, 5, 12), e -> e instanceof Enemy && e.isAlive() && (kaempfbar(e) || e instanceof Creeper)
				&& p.hasLineOfSight(e));
		Vec3 beste = null;
		double wenig = Double.MAX_VALUE;
		for (int winkel : new int[] {0, 30, -30, 60, -60, 90, -90, 120, -120}) {
			Vec3 d = basis.yRot((float) Math.toRadians(winkel));
			if (!fluchtSicher(p, d)) {
				continue;
			}
			double kante = Rand.entlang(p, d); // ein Schlag von der Seite, und er fliegt hinunter: lieber dort lang, wo ringsum Boden ist
			if (feinde.size() < 2) {
				if (kante == 0) {
					return d;
				}
				if (kante + Math.abs(winkel) * 0.002 < wenig) {
					wenig = kante + Math.abs(winkel) * 0.002;
					beste = d;
				}
				continue;
			}
			// Mehrere: nicht vor dem einen weg und dem nächsten in die Arme, sondern dorthin, wo am wenigsten sind
			double gefahr = Math.abs(winkel) * 0.0015 + kante * 0.25;
			for (Entity e : feinde) {
				double nah = Double.MAX_VALUE;
				for (int k = 2; k <= 6; k += 2) {
					nah = Math.min(nah, e.position().distanceToSqr(p.getX() + d.x * k, e.getY(), p.getZ() + d.z * k));
				}
				gefahr += 1 / Math.max(1, nah);
			}
			if (p.tickCount - fluchtUm >= 0 && p.tickCount - fluchtUm < 10 && fluchtHin.dot(d) > 0.85) {
				gefahr *= 0.8; // nicht jeden Augenblick anders
			}
			if (gefahr < wenig) {
				wenig = gefahr;
				beste = d;
			}
		}
		if (beste != null) {
			fluchtHin = beste;
			fluchtUm = p.tickCount;
		}
		return beste; // null = kein Weg frei
	}

	private static Vec3 fluchtHin = Vec3.ZERO;
	private static int fluchtUm = -1000;

	/** Kann er vier Blöcke in diese Richtung wirklich laufen? Schritt für Schritt: höchstens eine Stufe hinauf, drei hinunter. */
	static boolean fluchtSicher(LocalPlayer p, Vec3 d) {
		ClientLevel level = (ClientLevel) p.level();
		int y = p.getBlockY();
		BlockPos vorher = p.blockPosition();
		for (int k = 1; k <= 4; k++) {
			BlockPos b = BlockPos.containing(p.getX() + d.x * k, y, p.getZ() + d.z * k);
			if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty()) {
				// Stufe hinauf: über ihm und über der Stufe muss Platz sein, sonst ist es eine Wand
				if (!frei(level, vorher.above(2)) || !Lage.stufe(level, b) || !frei(level, b.above()) || !frei(level, b.above(2))) {
					return false;
				}
				y++;
				b = b.above();
			} else if (!frei(level, b) || !frei(level, b.above())) {
				return false;
			}
			boolean boden = false;
			for (int t = 1; t <= 4 && !boden; t++) {
				BlockPos u = b.below(t);
				BlockState st = level.getBlockState(u);
				if (st.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) || st.is(BlockTags.FIRE)) {
					return false;
				}
				if (!st.getCollisionShape(level, u).isEmpty()) {
					boden = true;
					y = u.getY() + 1;
				}
			}
			if (!boden) {
				return false; // tiefer als 3 Blöcke
			}
			vorher = new BlockPos(b.getX(), y, b.getZ());
		}
		return true;
	}

	/**
	 * Lohnt sich der Kampf-Turm? Gegen starke Nahkämpfer (Hoglin, Wither-Skelett, wütender Enderman, Brutalo, Verwüster)
	 * und gegen mehrere auf einmal, solange noch Zeit zum Hochbauen ist. Nicht, wenn jemand schießt.
	 */
	private static boolean stark(Entity e) {
		return e instanceof net.minecraft.world.entity.monster.hoglin.Hoglin || e instanceof net.minecraft.world.entity.monster.Zoglin
				|| e instanceof net.minecraft.world.entity.monster.skeleton.WitherSkeleton || e instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute
				|| e instanceof net.minecraft.world.entity.monster.Ravager;
	}

	/** Große Schleim- und Magmawürfel: sie springen auch auf einen Turm und stoßen ihn herunter. */
	private static int grosseWuerfel(LocalPlayer p, double weite) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(weite, 5, weite), e -> e.isAlive() && grosserWuerfel(e)).size();
	}

	private static boolean grosserWuerfel(Entity e) {
		return e instanceof Enemy && e.getBbHeight() > 0.9 && (e.getType() == net.minecraft.world.entity.EntityTypes.MAGMA_CUBE
				|| e.getType() == net.minecraft.world.entity.EntityTypes.SLIME);
	}

	private static int starkeNahe(LocalPlayer p, double weite) {
		int n = 0;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(weite, 4, weite), e -> stark(e) && e.isAlive())) {
			if (kaempfbar(e) && p.hasLineOfSight(e)) {
				n++;
			}
		}
		return n;
	}

	/** Wie viele gefährliche Gegner ihn sehen: Lohen und starke zählen ganz, andere Schützen halb. */
	private static double gemischt(LocalPlayer p, double weite) {
		double n = 0;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(weite, 5, weite), e -> e instanceof Enemy && e.isAlive() && (stark(e) || schiesst(e)))) {
			if (kaempfbar(e) && p.hasLineOfSight(e)) {
				n += stark(e) || e instanceof net.minecraft.world.entity.monster.Blaze ? 1 : 0.5;
			}
		}
		return n;
	}

	private static int notEssenTicks;

	/**
	 * Wither oder Gift frisst die letzten Herzen auf, und mit leerem Bauch heilt er nicht: sofort essen, solange keiner direkt vor ihm steht.
	 * Satt heilt er schneller, als der Wither ihm nimmt.
	 */
	private static boolean notfallEssen(Minecraft mc, LocalPlayer p, Entity monster, double nah) {
		var wither = p.getEffect(net.minecraft.world.effect.MobEffects.WITHER);
		boolean not = p.getHealth() <= 9 && wither != null && wither.getDuration() > 30 && p.getFoodData().getFoodLevel() < 20;
		if (!not || monster != null && nah < (notEssenTicks > 0 ? 2 : 3.2) || notEssenTicks > 60 || !Werkbank.hat(p, HolBot::istEssen)) {
			if (notEssenTicks > 0) {
				mc.options.keyUse.setDown(false);
			}
			notEssenTicks = not && notEssenTicks > 60 ? notEssenTicks + 1 : 0;
			if (notEssenTicks > 100) {
				notEssenTicks = 0;
			}
			return false;
		}
		if (notEssenTicks == 0) {
			Sicht.loslassen(mc);
			tastenLos(mc);
		}
		if (nimm(p, HolBot::istEssen)) {
			notEssenTicks++;
			Sicht.essen(mc, p);
		}
		return true;
	}

	/** Ein Fernkämpfer sieht ihn: oben auf einem Turm wäre er nur eine Zielscheibe. */
	private static int schussSeit = -9999;

	/** Schießt gerade einer auf ihn, an den er nicht herankommt? Dann weglaufen, bis der ihn nicht mehr sieht. true = läuft gerade. */
	private static boolean ausDerSchusslinie(Minecraft mc, LocalPlayer p) {
		if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || basenLauf || turmPlatz != null || Stellung.steht(p) || Lage.gefangen(p) || p.isInWater() || p.getFoodData().getFoodLevel() <= 5) {
			return false;
		}
		Entity e = p.level().getEntities(p, p.getBoundingBox().inflate(18), x -> x instanceof Enemy && x.isAlive() && schiesst(x) && p.hasLineOfSight(x)).stream()
				.min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
		int seit = p.tickCount - schussSeit;
		if (seit < 0 || seit > 20 * 25) {
			if (e == null) {
				return false;
			}
			schussSeit = p.tickCount;
			seit = 0;
		}
		if (e == null || seit > 20 * 8) {
			return false; // außer Sicht, oder es hilft nicht: dann eben so essen
		}
		mc.options.keyUse.setDown(false);
		Vec3 weg = p.position().subtract(e.position());
		Vec3 r = sichereFlucht(p, new Vec3(weg.x, 0, weg.z));
		if (r == null) {
			return false;
		}
		Sicht.loslassen(mc);
		rennt = true;
		gehe(mc, p, p.position().add(r.scale(5)), p.horizontalCollision, true);
		rennt = false;
		return true;
	}

	/** Steht er an einer tiefen Kante, und unten ist ein Schütze, der ihn sieht? Dann die Stelle über dem Loch, sonst null. */
	private static BlockPos kanteUnterBeschuss(LocalPlayer p) {
		Entity s = p.tickCount % 2 == 0 ? schuetze(p) : null;
		if (s == null || s.getY() > p.getY() - 3.5) {
			return null;
		}
		for (int i = 0; i < 8; i++) {
			Vec3 d = Vec3.directionFromRotation(0, i * 45);
			if (abgrund(p, d, 5)) {
				return BlockPos.containing(p.position().add(d.scale(2.5)));
			}
		}
		return null;
	}

	private static int stoerUm = -1000, kampfUm = -1000, stoertNichtBis;

	/**
	 * Muss er dafür das Fenster zumachen? Hat er es wegen eines Monsters zugemacht und dann doch nicht gekämpft (es steht im Wasser, kommt nicht
	 * her), stört es nicht: sonst finge er immer wieder von vorn an und stünde nur da.
	 */
	private static boolean stoert(LocalPlayer p, Entity monster, double nah, double weit) {
		boolean beschossen = angegriffen(p); // auch von weiter weg: am offenen Ofen steht er sonst still, bis das Skelett ihn erledigt hat
		if (beschossen) {
			stoertNichtBis = 0;
			stoerUm = p.tickCount;
			return true;
		}
		if (monster == null || nah >= (schiesst(monster) ? Math.max(weit, 12) : weit)) {
			return false;
		}
		int jetzt = p.tickCount;
		if (stoertNichtBis > jetzt + 400 || stoerUm > jetzt || kampfUm > jetzt) {
			stoertNichtBis = 0; // neu geboren: die Zeit zählt wieder von vorn
			stoerUm = kampfUm = -1000;
		}
		if (p.hurtTime > 0 || nah < 2.5) {
			stoertNichtBis = 0;
			stoerUm = jetzt;
			return true;
		}
		if (jetzt < stoertNichtBis) {
			return false;
		}
		if (jetzt - stoerUm < 100 && kampfUm < stoerUm) {
			stoertNichtBis = jetzt + 400;
			return false;
		}
		stoerUm = jetzt;
		return true;
	}

	private static boolean schuetzeDa(LocalPlayer p) {
		return !p.level().getEntities(p, p.getBoundingBox().inflate(16), e -> e instanceof Enemy && e.isAlive() && schiesst(e) && p.hasLineOfSight(e)).isEmpty();
	}

	/** Geht es in diese Richtung gleich tief hinunter oder in Lava? */
	static boolean abgrund(LocalPlayer p, Vec3 d) {
		return abgrund(p, d, 4);
	}

	/** Wie oben, aber schon ab so vielen Blöcken Tiefe (0 = jede Stufe hinunter zählt). */
	static boolean abgrund(LocalPlayer p, Vec3 d, int tiefe) {
		ClientLevel level = (ClientLevel) p.level();
		for (double k : new double[] {0.7, 1.4}) {
			BlockPos b = BlockPos.containing(p.getX() + d.x * k, p.getY() + 0.1, p.getZ() + d.z * k);
			boolean boden = false;
			for (int i = 0; i <= Math.max(1, tiefe) && !boden; i++) {
				BlockState st = level.getBlockState(b.below(i));
				if (st.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
					return true;
				}
				boden = !st.getCollisionShape(level, b.below(i)).isEmpty();
			}
			if (!boden) {
				return true;
			}
		}
		return false;
	}

	/** Ist ein wütender Enderman so nah? (Auch wenn er sich gerade wegteleportiert hat: er ist gleich wieder da.) */
	private static boolean zornigerEnderman(LocalPlayer p, double weite) {
		return !p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.EnderMan.class, p.getBoundingBox().inflate(weite), e -> e.isAlive() && Endermen.boese(e)).isEmpty();
	}

	private static boolean turmSinnvoll(LocalPlayer p, Entity monster, double nah) {
		if (grosserWuerfel(monster) || monster instanceof net.minecraft.world.entity.monster.skeleton.WitherSkeleton) {
			return false; // der springt mit hoch
		}
		if (nah < (monster instanceof net.minecraft.world.entity.monster.EnderMan ? 3.5 : 2.2) || nah > 11 || Math.abs(monster.getY() - p.getY()) > 2.2 || !p.onGround() || p.isInWater() || zaehlen(p, Werkbank::bauBlock) < 4) {
			return false;
		}
		int nahkampf = 0;
		boolean stark = false;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(14), e -> e instanceof Enemy && e.isAlive())) {
			if (schiesst(e)) {
				if (p.hasLineOfSight(e)) {
					return false;
				}
			} else if (kaempfbar(e) && !(e instanceof Creeper)) {
				nahkampf++;
				stark |= e.distanceTo(p) < 11 && (e instanceof net.minecraft.world.entity.monster.hoglin.Hoglin || e instanceof net.minecraft.world.entity.monster.Zoglin
						|| e instanceof net.minecraft.world.entity.monster.skeleton.WitherSkeleton || e instanceof net.minecraft.world.entity.monster.EnderMan
						|| e instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute || e instanceof net.minecraft.world.entity.monster.Ravager);
			}
		}
		if (!stark && nahkampf < 3 && p.getHealth() > 9 || !stark && horde(p)) {
			return false;
		}
		if (nahkampf < 2 && monster instanceof net.minecraft.world.entity.monster.EnderMan && p.getOffhandItem().is(Items.SHIELD) && p.getHealth() > 7
				&& Werkbank.hat(p, st -> st.is(ItemTags.SWORDS) || st.is(ItemTags.AXES))) {
			return false; // beim Hochbauen ist er wehrlos und ein Enderman ist sofort da: einen einzelnen mit Schild und Schwert schlagen
		}
		BlockPos f = p.blockPosition();
		for (int i = 2; i <= 5; i++) {
			if (!frei((ClientLevel) p.level(), f.above(i))) {
				return false;
			}
		}
		return p.level().getBlockState(f.below()).isFaceSturdy(p.level(), f.below(), Direction.UP);
	}

	private static boolean goldAn(LocalPlayer p) {
		for (net.minecraft.world.entity.EquipmentSlot e : net.minecraft.world.entity.EquipmentSlot.values()) {
			if (e.isArmor() && BuiltInRegistries.ITEM.getKey(p.getItemBySlot(e).getItem()).getPath().startsWith("golden_")) {
				return true;
			}
		}
		return false;
	}

	private static double kopfAbstand(LocalPlayer p, Entity e) {
		return p.getEyePosition().distanceTo(e.position().add(0, e.getBbHeight(), 0));
	}

	static boolean schiesst(Entity e) {
		return e instanceof net.minecraft.world.entity.monster.Blaze || e instanceof net.minecraft.world.entity.monster.Ghast
				|| e instanceof net.minecraft.world.entity.monster.Witch
				|| e instanceof net.minecraft.world.entity.LivingEntity l && (l.isHolding(Items.BOW) || l.isHolding(Items.CROSSBOW) || l.isHolding(Items.TRIDENT));
	}

	/** Guter Platz für einen Kampf-Turm: flach rundherum, damit Monster nah herankommen, aber nirgends höher stehen. */
	static BlockPos turmStelle(ClientLevel level, BlockPos um, int weite) {
		return turmStelle(level, um, weite, b -> true);
	}

	static BlockPos turmStelle(ClientLevel level, BlockPos um, int weite, Predicate<BlockPos> passt) {
		BlockPos beste = null;
		double best = 1e9;
		for (BlockPos b : BlockPos.betweenClosed(um.offset(-weite, -3, -weite), um.offset(weite, 3, weite))) {
			double k = b.distSqr(um);
			if (k >= best || !level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)) {
				continue;
			}
			boolean gut = true;
			for (int i = 0; i <= 6 && gut; i++) {
				gut = frei(level, b.above(i));
			}
			for (int x = -2; x <= 2 && gut; x++) {
				for (int z = -2; z <= 2 && gut; z++) {
					BlockPos n = b.offset(x, 0, z);
					gut = frei(level, n);
					if (gut && Math.abs(x) < 2 && Math.abs(z) < 2) {
						gut = frei(level, n.above()) && frei(level, n.above(2)) && !frei(level, n.below()) && level.getFluidState(n.below()).isEmpty();
					}
				}
			}
			if (gut && passt.test(b)) {
				best = k;
				beste = b.immutable();
			}
		}
		return beste;
	}

	/** Geht es im Umkreis nirgends tief hinunter oder in Lava? Ein Treffer schleudert einen leicht ein paar Blöcke weit. */
	static boolean ohneAbgrund(ClientLevel level, BlockPos b, int weite) {
		for (int x = -weite; x <= weite; x++) {
			for (int z = -weite; z <= weite; z++) {
				if (x * x + z * z > weite * weite + 1) {
					continue;
				}
				boolean boden = false;
				for (int i = -2; i <= 5 && !boden; i++) {
					BlockPos n = b.offset(x, -i, z);
					if (level.getFluidState(n).is(net.minecraft.tags.FluidTags.LAVA)) {
						return false;
					}
					boden = i >= 0 && !frei(level, n) || i < 0 && !frei(level, n) && !frei(level, n.above());
				}
				if (!boden) {
					return false;
				}
			}
		}
		return true;
	}

	/** Baut einen Kampf-Turm, wenn hier Platz ist (für Schritte wie "Enderperlen"). */
	static boolean turmBauen(Minecraft mc, LocalPlayer p, int hoehe) {
		BlockPos f = p.blockPosition();
		if (turmPlatz != null || !p.onGround() || p.isInWater() || zaehlen(p, Werkbank::bauBlock) < 4) {
			return false;
		}
		for (int i = 2; i <= hoehe + 1; i++) {
			if (!frei((ClientLevel) p.level(), f.above(i))) {
				return false;
			}
		}
		turmStarten(mc, p, hoehe, null);
		return true;
	}

	private static Entity turmZiel;
	private static int turmZielSeit;
	/** So lange hat von oben kein Schlag mehr getroffen. */
	private static int turmGetroffen;

	/** Steht gleich neben dem Turm ein Block, auf den die Monster steigen und ihn dann einen Block tiefer erreichen könnten? */
	private static boolean stufeAmTurm(LocalPlayer p, BlockPos f, double hoechster) {
		ClientLevel l = (ClientLevel) p.level();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				for (int y = -4; y <= -2 && (dx != 0 || dz != 0); y++) {
					BlockPos b = f.offset(dx, y, dz);
					if (b.getY() + 1 <= hoechster + 1.3 && !frei(l, b) && frei(l, b.above()) && frei(l, b.above(2))) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Steht einer dicht am Turm so hoch, dass er ihn mit einem Sprung erreicht? */
	private static boolean aufStufe(LocalPlayer p, BlockPos f) {
		return !p.level().getEntities(p, p.getBoundingBox().inflate(1.5, 3, 1.5), e -> e instanceof Enemy && e.isAlive() && kaempfbar(e) && !schiesst(e) && e.onGround() && e.getY() > f.getY() - 2.7 && e.getY() < f.getY() - 0.5).isEmpty();
	}

	/** Oben auf dem Turm: stehen bleiben, von oben zuschlagen, zwischendurch essen. false = fertig, wieder herunter. */
	private static boolean turmKampf(Minecraft mc, LocalPlayer p) {
		// Geduckt darf er sich über die Kante lehnen: dann steht er rechnerisch schon über dem Nachbarblock, aber noch auf dem Turm
		double schief = Math.max(Math.abs(p.getX() - turmPlatz.getX() - 0.5), Math.abs(p.getZ() - turmPlatz.getZ() - 0.5));
		BlockPos f = schief < 0.8 && p.isShiftKeyDown() && p.getBlockY() >= turmPlatz.getY() ? new BlockPos(turmPlatz.getX(), p.getBlockY(), turmPlatz.getZ()) : p.blockPosition();
		if (f.getX() != turmPlatz.getX() || f.getZ() != turmPlatz.getZ() || f.getY() < turmPlatz.getY()) {
			turmPlatz = null; // heruntergefallen
			turmPause = 60;
			mc.options.keyShift.setDown(false);
			mc.options.keyUse.setDown(false);
			return false;
		}
		Entity ziel = null;
		int unten = 0;
		boolean gross = false;
		double hoechster = -1000; // so hoch steht das höchste Monster: mindestens drei Blöcke darüber bleibt er
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(9, 6, 9), e -> e instanceof Enemy && e.isAlive() && kaempfbar(e))) {
			unten++;
			gross |= e.getBbHeight() > 2;
			hoechster = Math.max(hoechster, e.getY());
			if (ziel == null || kopfAbstand(p, e) < kopfAbstand(p, ziel)) {
				ziel = e;
			}
		}
		// Bei einem bleiben: Unten laufen sie durcheinander, sonst springt der Blick bei jedem Schritt zu einem anderen
		Entity vorher = turmZiel;
		if (ziel != null && vorher != null && vorher != ziel && vorher.isAlive() && !vorher.isRemoved() && kopfAbstand(p, vorher) < kopfAbstand(p, ziel) + (kopfAbstand(p, vorher) < 3 ? 9 : 0.7)
				&& p.tickCount - turmZielSeit < 60 && p.tickCount >= turmZielSeit) {
			ziel = vorher;
		} else if (ziel != vorher) {
			turmZiel = ziel;
			turmZielSeit = p.tickCount;
		}
		if (gross && schief <= 0.3 && f.getY() - turmStartY == 2 && p.onGround() && frei((ClientLevel) p.level(), f.above(2)) && frei((ClientLevel) p.level(), f.above(3))
				&& Werkbank.hat(p, Werkbank::bauBlock)) {
			// Ein großes Monster kommt (Wither-Skelett, Enderman): einen Block höher
			int unterst = turmStartY;
			mc.options.keyShift.setDown(false);
			mc.options.keyUse.setDown(false);
			turmStarten(mc, p, 3, null);
			turmStartY = unterst;
			return true;
		}
		if (!gross && p.onGround() && f.getY() > turmStartY && f.getY() - turmStartY < 6 && aufStufe(p, f) && frei((ClientLevel) p.level(), f.above(2)) && frei((ClientLevel) p.level(), f.above(3))
				&& Werkbank.hat(p, Werkbank::bauBlock)) {
			// Einer ist auf einen Block neben dem Turm gestiegen und kommt gleich an ihn heran: einen Block höher
			if (schief > 0.3) { // erst wieder in die Mitte, sonst baut er neben dem Turm weiter
				tastenLos(mc);
				mc.options.keyShift.setDown(true);
				Mensch.halten(mc, p, Vec3.atBottomCenterOf(f));
				return true;
			}
			int unterst = turmStartY;
			int zeit = turmZeit;
			mc.options.keyShift.setDown(false);
			mc.options.keyUse.setDown(false);
			turmStarten(mc, p, f.getY() - unterst + 1, null);
			turmStartY = unterst;
			turmZeit = zeit;
			return true;
		}
		// Enderperlen: Endermen von hier oben ansehen, damit sie wütend herkommen
		Entity locken = ziel == null && art == Art.SCHRITT && schritt instanceof NetherSchritte.Perlen pl && p.getHealth() > 8 ? pl.locken(p) : null;
		boolean piglins = piglinWut(p, 20) > 0 && turmZeit < 20 * 120; // oben bleiben, bis sie sich beruhigt haben
		turmLeer = unten == 0 && locken == null && !piglins ? turmLeer + 1 : 0;
		boolean isstNoch = p.isUsingItem() && istEssen(p.getUseItem()) && (p.getTicksUsingItem() > 3 || p.getFoodData().getFoodLevel() < 15);
		boolean reichbar = ziel != null && Math.sqrt(ziel.getBoundingBox().distanceToSqr(p.getEyePosition())) <= p.entityInteractionRange() + 0.4;
		// Geduckt fehlen ihm auf vier Blöcken nur ein paar Zentimeter: Das gilt nicht als "gleich trifft er", sonst steht er ewig zu hoch
		boolean zuWeit = ziel != null && Math.sqrt(ziel.getBoundingBox().distanceToSqr(p.getEyePosition())) > p.entityInteractionRange() + 0.05;
		turmOhne = piglins || reichbar || locken != null || isstNoch || p.getHealth() < 14 ? 0 : turmOhne + 1;
		// In Reichweite, aber es kommt kein Treffer an (Block dazwischen)? Dann nützt der Turm nichts
		boolean wirkt = ziel instanceof net.minecraft.world.entity.LivingEntity w && w.hurtTime > 0;
		turmGetroffen = wirkt || turmZeit == 0 ? 0 : turmGetroffen + 1;
		turmNutzlos = wirkt || ziel == null || isstNoch || p.getHealth() < 14 ? 0 : turmNutzlos + 1;
		// Schnelles Durchspielen: gesund und nichts zu treffen – nicht eine halbe Minute über einem Zombie warten
		boolean eilig = Durchspielen.nurNoetig() && p.getHealth() >= 14 && !(ziel instanceof net.minecraft.world.entity.monster.EnderMan) && !(schritt instanceof NetherSchritte.Perlen) && !(schritt instanceof NetherSchritte.Lohen);
		boolean nutzlos = turmNutzlos > 20 * (ziel instanceof net.minecraft.world.entity.monster.EnderMan ? 30 : eilig ? 5 : 12);
		boolean hunger = p.getFoodData().needsFood() && (p.getHealth() < 14 || p.getFoodData().getFoodLevel() < 15) && Werkbank.hat(p, HolBot::istEssen);
		boolean wartetAufEndermen = art == Art.SCHRITT && schritt instanceof NetherSchritte.Perlen q && q.wartet(p);
		// Ohne Essen und mit leerem Magen heilt er auch oben nicht: Ist keiner mehr da, geht er weiter, statt eine Minute zu warten
		boolean heilbar = p.getFoodData().getFoodLevel() >= 18 || Werkbank.hat(p, HolBot::istEssen);
		// Angeschlagen steigt er nicht freiwillig hinunter zwischen sie, auch nicht nach einer Minute
		if (++turmZeit > (piglins || locken != null || ziel != null && schritt instanceof NetherSchritte.Perlen ? 20 * 240
				: reichbar && p.getHealth() < 14 && turmGetroffen < 20 * 10 ? 20 * 180
				: p.getHealth() < 10 && unten > 0 && !schuetzeDa(p) ? 20 * 240 : 20 * 60) || nutzlos || turmOhne > 20 * (ziel instanceof net.minecraft.world.entity.monster.EnderMan && !(schritt instanceof EndSchritte.Drache) ? 25 : eilig ? 2 : 9) || turmLeer > (wartetAufEndermen ? 20 * 35 : 30) && !hunger && !isstNoch && (p.getHealth() >= 12 || !heilbar)) {
			turmPlatz = null;
			turmNutzlos = 0;
			turmPause = nutzlos || turmZeit > 20 * 60 || turmOhne > 20 * 8 ? 20 * 12 : 40;
			turmOhne = 0;
			tastenLos(mc);
			mc.options.keyShift.setDown(false);
			mc.options.keyUse.setDown(false);
			unterbrochen = true;
			phase = Phase.SUCHEN;
			return false;
		}
		tastenLos(mc);
		mc.options.keyShift.setDown(true); // an der Kante nicht herunterrutschen
		mc.options.keyJump.setDown(false);
		if (hunger || isstNoch) {
			oben(p, "steht oben und isst", ChatFormatting.AQUA);
			if (nimm(p, HolBot::istEssen)) {
				Sicht.essen(mc, p);
			}
			return true;
		}
		mc.options.keyUse.setDown(false);
		if (ziel != null && !gross && p.onGround() && f.getY() - turmStartY >= 3 && ziel.distanceTo(p) < 5
				&& p.getHealth() >= 14 && unten <= 2 || ziel != null && !gross && zuWeit && p.onGround() && f.getY() > turmStartY && f.getY() - hoechster >= 3.9
				&& ziel.position().subtract(p.position()).horizontalDistance() < 3 && !schuetzeDa(p) && !stufeAmTurm(p, f, hoechster)) {
			// Für kleinere Monster steht er zu hoch, um sie gut zu treffen: einen Block tiefer. Angeschlagen oder über einer Gruppe
			// bleibt er oben: Springt ein Zombie, trifft er ihn auf zwei Blöcken Höhe und stößt ihn hinunter. Auf vier Blöcken kommt er aber
			// an niemanden heran und müsste irgendwann mitten unter sie steigen: Auf drei trifft er sie, und sie ihn nicht, solange kein Block neben dem Turm steht
			oben(p, "geht einen Block tiefer", ChatFormatting.AQUA);
			if (schief > 0.3) {
				Mensch.halten(mc, p, Vec3.atBottomCenterOf(f));
				return true;
			}
			turmPlatz = f.below();
			Sicht.abbauen(mc, p, f.below(), 30F);
			return true;
		}
		oben(p, ziel == null ? piglins ? "wartet oben, bis sich die Piglins beruhigen" : "wartet oben" : "kämpft von oben gegen " + ziel.getName().getString(), ChatFormatting.RED);
		if (locken != null) {
			oben(p, "schaut dem Enderman in die Augen", ChatFormatting.AQUA);
			Mensch.starren(p, locken.getEyePosition(), 16F);
		} else if (ziel instanceof net.minecraft.world.entity.monster.EnderMan && Math.sqrt(ziel.getBoundingBox().distanceToSqr(p.getEyePosition())) > p.entityInteractionRange()) {
			// Solange man sie ansieht, bleiben sie stehen: nach unten schauen, dann kommen sie
			Mensch.drehen(p, p.getYRot(), 72F, 14F);
		} else if (ziel != null) {
			BotKampf.vonOben(mc, p, ziel, f);
		} else {
			if (turmZeit % 45 == 0) {
				schauPunkt = Mensch.umschauPunkt(p);
			}
			if (schauPunkt != null) {
				Mensch.schauen(p, schauPunkt, 5F);
			}
		}
		return true;
	}

	/** {@code melden}: Satz für den Chat, null = still. */
	private static void turmStarten(Minecraft mc, LocalPlayer p, int hoehe, String satz) {
		turmHoehe = hoehe;
		turmZuletztY = p.getBlockY();
		turmHoeher = 0;
		phase = Phase.TURM;
		turmStartY = p.getBlockY();
		ticks = 0;
		Sicht.loslassen(mc);
		tastenLos(mc);
		if (satz != null) {
			melden(satz, false);
		}
	}

	private static int turmZuletztY, turmHoeher;

	/** Ist über ihm Platz, um so hoch zu bauen? */
	private static boolean platzNachOben(LocalPlayer p, int hoehe) {
		for (int i = 2; i <= hoehe + 1; i++) {
			if (!frei(p.level(), p.blockPosition().above(i))) {
				return false;
			}
		}
		return true;
	}

	/** Hochbauen: nach unten schauen, springen, im Sprung einen Block unter sich setzen. 3 Blöcke hoch. */
	private static void turm(Minecraft mc, LocalPlayer p) {
		ticks++;
		int slot = Werkbank.leisteMit(p, Werkbank::bauBlock);
		if (slot < 0 || ticks > 20 * 15) {
			if (slot < 0 && Werkbank.hat(p, Werkbank::bauBlock) && ticks < 20 * 15) {
				Werkbank.inLeiste(p, Werkbank::bauBlock);
				return;
			}
			tastenLos(mc);
			phase = Phase.ERHOLEN;
			ticks = 0;
			return;
		}
		if (ticks > 22 && p.onGround() && p.getBlockY() <= turmStartY && Lage.gefangen(p) && monsterNah(p)) {
			tastenLos(mc); // es steht einer im Weg: wieder zuhauen
			phase = Phase.SUCHEN;
			ticks = 0;
			unterbrochen = true;
			return;
		}
		if (p.onGround() && p.getBlockY() > turmZuletztY) {
			turmZuletztY = p.getBlockY();
			turmHoeher = ticks;
		}
		if (p.onGround() && p.getBlockY() < turmStartY + turmHoehe && (ticks > 50 && p.getBlockY() <= turmStartY || ticks - turmHoeher > 50)) {
			tastenLos(mc); // es klappt hier nicht (Decke, Kante): lieber etwas anderes tun, als ewig zu hüpfen
			phase = Phase.SUCHEN;
			ticks = 0;
			turmPause = 20 * 10;
			unterbrochen = true;
			return;
		}
		waehle(p, slot);
		mc.options.keyUp.setDown(false);
		mc.options.keySprint.setDown(false);
		Mensch.drehen(p, p.getYRot(), 88F, monsterNah(p) ? 55F : 30F);
		if (p.onGround() && p.getBlockY() == turmStartY) {
			// Auf der Kante stößt er mit dem Kopf an den Nachbarblock: erst in die Mitte stellen
			Vec3 mitte = Vec3.atBottomCenterOf(p.blockPosition());
			AABB hoch = p.getBoundingBox().move(0, 1.2, 0);
			if (ticks < 25 && p.position().subtract(mitte).horizontalDistance() > 0.15 && !p.level().noCollision(p, hoch)) {
				mc.options.keyJump.setDown(false);
				Mensch.halten(mc, p, mitte);
				return;
			}
			mc.options.keyDown.setDown(false);
			mc.options.keyLeft.setDown(false);
			mc.options.keyRight.setDown(false);
		}
		if (p.getBlockY() >= turmStartY + turmHoehe && p.onGround()) {
			tastenLos(mc);
			turmPlatz = p.blockPosition();
			turmLeer = 0;
			turmOhne = 0;
			turmNutzlos = 0;
			turmZeit = 0;
			phase = Phase.ERHOLEN;
			ticks = 0;
			return;
		}
		mc.options.keyJump.setDown(p.onGround() && p.getXRot() > 75F);
		BlockPos unter = p.blockPosition().below();
		if (!p.onGround() && p.getY() > unter.getY() + 1.05 && p.level().getBlockState(unter).canBeReplaced()) {
			BlockPos boden = unter.below();
			BlockHitResult h = Sicht.fadenkreuz(p);
			BlockHitResult klick = h != null && h.getBlockPos().relative(h.getDirection()).equals(unter) ? h
					: new BlockHitResult(new Vec3(boden.getX() + 0.5, boden.getY() + 1, boden.getZ() + 0.5), Direction.UP, boden, false);
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, klick);
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	/** Wie viele Zombie-Piglins in der Nähe sind wütend (Arme oben)? */
	private static int piglinWut(LocalPlayer p, double weit) {
		return p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.ZombifiedPiglin.class, p.getBoundingBox().inflate(weit, 6, weit),
				z -> z.isAlive() && z.isAggressive()).size();
	}

	/** Warten, bis wieder genug Leben da ist (gegessen wird oben im Tick). */
	private static void erholen(Minecraft mc, LocalPlayer p, Entity monster) {
		tastenLos(mc);
		ticks++;
		if (ticks % 60 == 0) {
			schauPunkt = Mensch.umschauPunkt(p);
		}
		if (schauPunkt != null) {
			Mensch.schauen(p, schauPunkt, 3F);
		}
		oben(p, "erholt sich (" + (int) p.getHealth() / 2 + " Herzen)", ChatFormatting.GOLD);
		if (p.getHealth() >= 16 || p.getFoodData().getFoodLevel() < 18 && !Werkbank.hat(p, HolBot::istEssen) && ticks > 60 // ohne Essen heilt nichts
				|| (ticks > 20 * 90 && (monster == null || monster.distanceTo(p) > 6))) {
			melden(p.getHealth() >= 14 ? "Wieder fit, ich mache weiter." : "Ohne Essen heile ich hier nicht. Ich mache vorsichtig weiter.", false);
			neuSuchen();
		}
	}

	// ------------------------------------------------------------------ Anzeige: was er gleich macht

	/** Zeigt den Plan: Weg (orange = sprinten), Ziel, Monster und oben einen Satz, was er gleich tut. */
	/** Beim Durchspielen zählt die Zeit: keine Denkpausen, schnelles Craften. */
	static boolean eilig() {
		return fortschritt;
	}

	/** Steuert der Bot gerade selbst (und nicht du)? */
	static boolean steuert() {
		return aktiv && uebernahme <= 0;
	}

	/** Ruhige Anzeige: Solange der Bot arbeitet, stört nichts, nur Basen werden gezeigt. */
	static boolean ruhe() {
		return aktiv && Einstellungen.BOT_RUHE.an();
	}

	static void zeichnen(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc) {
		LocalPlayer p = mc.player;
		if (!aktiv || p == null) {
			return;
		}
		if (Einstellungen.BOT_ZEIGEN.an()) {
			wegZeichnen(g, mc, p);
		}
		planZeichnen(g, p);
	}

	private static void wegZeichnen(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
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
		if (Reise.unterwegs()) {
			Vec3 vorher = p.position().add(0, 0.05, 0);
			List<BlockPos> rest = Reise.rest();
			for (int i = 0; i < Math.min(rest.size(), 60); i++) {
				Vec3 punkt = Vec3.atBottomCenterOf(rest.get(i)).add(0, 0.05, 0);
				linie(g, mc, vorher, punkt, 0xFF55FF55);
				vorher = punkt;
			}
		}
		if (jagt() && beute != null && beute.isAlive()) {
			HelferHud.markierung(g, mc, font, beute.position().add(0, beute.getBbHeight() / 2, 0), 0xFF55FFFF,
					"Jagen: " + beute.getName().getString(), 64);
		} else if (block != null && (phase == Phase.LAUFEN || phase == Phase.REISEN || phase == Phase.ABBAUEN || phase == Phase.KISTE)) {
			HelferHud.markierung(g, mc, font, Vec3.atCenterOf(block), 0xFF55FFFF,
					phase == Phase.ABBAUEN ? (art == Art.FARM ? "Ernte" : "Baue ab") : phase == Phase.KISTE ? "Verstaue hier"
							: "Ziel: " + sammelName, 64);
		}
		if (phase == Phase.PFLANZEN && pflanzOrt != null) {
			HelferHud.markierung(g, mc, font, Vec3.atCenterOf(pflanzOrt.above()), 0xFF55FF55, "Pflanze neu", 64);
		}
		Entity m = naechstesMonster(p, 14);
		int modus = Einstellungen.BOT_MONSTER.wert();
		double nah = m == null ? 99 : m.distanceTo(p);
		if (m != null) {
			String name = m.getName().getString();
			String was = phase == Phase.FLIEHEN ? "Weglaufen" : wartetAufDich ? "Du kämpfst"
					: m instanceof Creeper ? "Weglaufen, wenn näher"
					: modus == 3 && p.getHealth() > 10 ? (nah < 12 ? "Angreifen" : "Angreifen, wenn näher")
					: modus == 0 ? (nah < 8 ? "Weglaufen" : "Weglaufen, wenn näher") : "Beobachten";
			HelferHud.markierung(g, mc, font, m.position().add(0, m.getBbHeight() / 2, 0), 0xFFFF5555, was + ": " + name, 64);
		}
	}

	/** Eine kleine Zeile: was er gerade macht. */
	private static void planZeichnen(net.minecraft.client.gui.GuiGraphicsExtractor g, LocalPlayer p) {
		Entity m = naechstesMonster(p, 14);
		int modus = Einstellungen.BOT_MONSTER.wert();
		String plan;
		if (uebernommen || uebernahme > 0) {
			plan = "du steuerst, ich warte";
		} else if (Werkbank.laeuft()) {
			plan = "craftet wie ein Mensch (" + zielName + ")";
		} else if (phase == Phase.ESSEN) {
			plan = "isst";
		} else if (phase == Phase.TURM) {
			plan = "baut sich hoch (Notfall)";
		} else if (phase == Phase.ERHOLEN) {
			plan = "erholt sich, dann geht es weiter";
		} else if (wartetAufDich && m != null) {
			plan = "wartet, du kämpfst gegen " + m.getName().getString();
		} else if (phase == Phase.FLIEHEN && m != null) {
			plan = "läuft weg vor " + m.getName().getString();
		} else if (m != null && modus == 3 && kampfTicks > 0) {
			plan = "kämpft gegen " + m.getName().getString();
		} else if (pause > 0 && art != Art.SCHMELZEN) {
			plan = schauPunkt != null ? "schaut sich kurz um …" : "überlegt kurz …";
		} else {
			plan = switch (phase) {
				case LAUFEN -> erkunden ? "sucht " + sammelName + " (läuft woanders hin)" : "läuft zu " + (jagt() ? "einem Tier"
						: sammelName) + (block != null ? " (" + (int) Math.sqrt(block.distToCenterSqr(p.position())) + " m)" : "")
						+ (geradeAus() ? ", sprintet" : "");
				case ABBAUEN -> art == Art.FARM ? "erntet (" + abgebaut + " bisher)" : "baut " + sammelName + " ab"
						+ (art == Art.ERZ || art == Art.SAMMELN ? " (" + abgebaut + "/" + sammelZiel + ")" : "");
				case AUFSAMMELN -> "sammelt auf";
				case REISEN -> erkunden ? "sucht " + sammelName + " (läuft woanders hin)" : "holt sich " + sammelName + " (" + Reise.was() + ")";
				case JAGEN -> nebenJagd ? "jagt kurz für Essen" : (monsterJagd || spielerJagd ? "kämpft (" : "jagt (") + erlegt + "/" + jagdZiel + ")";
				case PFLANZEN -> "pflanzt neu";
				case KISTE -> "räumt in die Kiste (" + verstaut + " Stapel)";
				case GRABEN -> Graben.was + (art == Art.ERZ ? ", " + sammelName + " " + abgebaut + "/" + sammelZiel : "");
				default -> art == Art.SCHMELZEN ? Ofen.was() : art == Art.SCHRITT && schritt != null ? schritt.was() : art == Art.REISE ? Reise.was() + " (" + zielName + ")" : art == Art.HERSTELLEN ? "plant " + zielName : "sucht " + sammelName;
			};
		}
		String naechstes = art == Art.HERSTELLEN ? "Ziel: " + zielName : "";
		zuletztOben = plan;
		if (!Einstellungen.BOT_ANZEIGE.an() || BotSicht.sichtbar(Minecraft.getInstance())) {
			return; // steht schon im Bot-Fenster
		}
		if (!Einstellungen.BOT_ZEIGEN.an()) {
			Stil.mitte(g, plan, g.guiWidth() / 2F, 6, 7F, false, 0xB0FFFFFF);
			return;
		}
		Stil.meldung(g, "Hol-Bot: " + plan, naechstes.isEmpty() ? null : naechstes, g.guiWidth() / 2F, 44, 0xFFFFDD55);
	}

	private static void linie(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc, Vec3 a, Vec3 b, int farbe) {
		Leinwand.linie3(a, b, 2.4, 0x70000000, 0x70000000);
		Leinwand.linie3(a, b, 1.5, farbe, farbe);
	}

	private static void schild(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc, net.minecraft.client.gui.Font font,
			Vec3 wo, String text, int farbe) {
		double[] s = HelferHud.projizieren(g, mc, wo);
		if (s != null) {
			HelferHud.kleinText(g, font, text, s[0], s[1], farbe);
		}
	}

	static void tastenLos(Minecraft mc) {
		mc.options.keyUp.setDown(false);
		mc.options.keyJump.setDown(aktiv && mc.player != null && mc.player.isInWater()); // im Wasser oben bleiben
		mc.options.keySprint.setDown(false);
		mc.options.keyUse.setDown(false);
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		mc.options.keyDown.setDown(false);
	}

	// ------------------------------------------------------------------ Hand und Hotbar

	/** Hotbar-Platz wählen: meistens mit der Zahl-Taste, ab und zu mit dem Mausrad (dann Platz für Platz). */
	static boolean waehle(LocalPlayer p, int slot) {
		Inventory inv = p.getInventory();
		int jetzt = inv.getSelectedSlot();
		if (jetzt == slot) {
			scrollZiel = -1;
			return true;
		}
		if (kampfTicks > 0 && Boolean.getBoolean("holbot.debug")) {
			StringBuilder von = new StringBuilder();
			StackTraceElement[] st = new Throwable().getStackTrace();
			for (int i = 1; i < Math.min(st.length, 7); i++) {
				von.append(' ').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber());
			}
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("WAEHLT {} -> {} hurt={} ({}){}", jetzt, slot, p.hurtTime, inv.getItem(slot), von);
		}
		if (scrollZiel != slot) {
			scrollZiel = slot;
			scrollen = Math.abs(slot - jetzt) <= 2 && Mensch.chance(0.25);
		}
		if (scrollen) {
			inv.setSelectedSlot(jetzt + Integer.signum(slot - jetzt));
			return inv.getSelectedSlot() == slot;
		}
		inv.setSelectedSlot(slot);
		return true;
	}

	/** Item in die Hand: aus der Hotbar, sonst erst mit dem Inventar in die Hotbar holen (dann false). */
	static boolean nimm(LocalPlayer p, Predicate<ItemStack> was) {
		if (was.test(p.getInventory().getSelectedItem())) {
			return true;
		}
		int i = Werkbank.leisteMit(p, was);
		if (i >= 0) {
			return waehle(p, i);
		}
		if (Werkbank.hat(p, was)) {
			Werkbank.inLeiste(p, was);
		}
		return false;
	}

	/** Hat eine Eisenspitzhacke noch reichlich übrig? */
	private static boolean frischeEisenpicke(LocalPlayer p) {
		return Werkbank.hat(p, s -> s.is(Items.IRON_PICKAXE) && s.getMaxDamage() - s.getDamageValue() > (Durchspielen.nurNoetig() ? 45 : Ziel.an && !Ziel.brauche(Items.IRON_PICKAXE) ? 8 : 110));
	}

	static void besteWerkzeug(LocalPlayer p, BlockState zustand) {
		Inventory inv = p.getInventory();
		// Mit der aus Eisen geht es ein Drittel schneller. Erst wenn sie sich abnutzt, schont er sie (für die Diamanten):
		// für normalen Stein und Kohle reicht dann die aus Stein
		if (fortschritt && !frischeEisenpicke(p) && zustand.is(BlockTags.MINEABLE_WITH_PICKAXE) && stufe(p, "_pickaxe") == 3
				&& new ItemStack(Items.STONE_PICKAXE).isCorrectToolForDrops(zustand)) {
			if (inv.getSelectedItem().is(Items.STONE_PICKAXE)) {
				return;
			}
			for (int i = 0; i < 36; i++) {
				if (inv.getItem(i).is(Items.STONE_PICKAXE)) {
					if (i < Inventory.SELECTION_SIZE) {
						waehle(p, i);
					} else {
						Werkbank.inLeiste(p, s -> s.is(Items.STONE_PICKAXE));
					}
					return;
				}
			}
		}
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
			waehle(p, slot);
			return;
		}
		// Besseres Werkzeug liegt im großen Inventar: Inventar öffnen und in die Hotbar legen
		float hier = beste;
		for (int i = Inventory.SELECTION_SIZE; i < 36; i++) {
			if (inv.getItem(i).getDestroySpeed(zustand) > Math.max(1F, hier)) {
				Werkbank.inLeiste(p, s -> s.getDestroySpeed(zustand) > Math.max(1F, hier));
				return;
			}
		}
	}

	// ------------------------------------------------------------------ Abbauen und Aufsammeln

	private static BlockState zuletztAbgebaut;
	/** So viele hat er gerade hintereinander abgebaut, ohne einzusammeln. */
	private static int serie, serieWarten;
	/** Wann er zuletzt ein Stück vom gesuchten Erz abgebaut hat. */
	private static int letzterFund = -1;
	/** Hier hat er zuletzt alles abgebaut: überall dort liegt noch etwas. */
	private static AABB serieOrt;

	private static int erzVorher, nachgezaehlt;

	/** Was von diesem Erz hat er schon im Rucksack? (nur was genau ein Stück gibt) */
	private static int erzImRucksack(LocalPlayer p) {
		if (p == null || art != Art.ERZ || sammelBlock == null) {
			return -1;
		}
		Item was = erzStueck();
		return was == null ? -1 : zaehlen(p, s -> s.is(was));
	}

	private static Item erzStueck() {
		return sammelBlock.test(Blocks.IRON_ORE.defaultBlockState()) ? Items.RAW_IRON : sammelBlock.test(Blocks.DIAMOND_ORE.defaultBlockState()) ? Items.DIAMOND : null;
	}

	/** Abgebaut ist nicht eingesammelt: fehlt im Rucksack etwas, erst aufheben, was noch daliegt, sonst noch eins holen. Sonst fehlt am Ende genau das eine. */
	private static boolean liegenGeblieben(LocalPlayer p) {
		int da = erzImRucksack(p), fehlt = sammelZiel - (da - erzVorher);
		if (!fortschritt || da < 0 || erzVorher < 0 || fehlt <= 0 || fehlt > 4 || nachgezaehlt >= 3) {
			return false;
		}
		nachgezaehlt++;
		Item was = erzStueck();
		ItemEntity liegt = p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(12, 6, 12), e -> e.isAlive() && e.getItem().is(was))
				.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("NACHZAEHLEN fehlt {} liegt {}", fehlt, liegt == null ? null : liegt.blockPosition());
		}
		if (liegt != null) {
			serieOrt = new AABB(liegt.blockPosition());
			block = liegt.blockPosition();
			phase = Phase.AUFSAMMELN;
			serieWarten = 6;
			ticks = 0;
			return true;
		}
		abgebaut = sammelZiel - fehlt;
		neuSuchen();
		return true;
	}

	/** So viele darf er am Stück abbauen, ohne mehr zu holen, als er braucht. */
	private static int serieZiel(LocalPlayer p) {
		return art == Art.HERSTELLEN ? brauchtNoch : art == Art.SAMMELN || art == Art.ERZ ? serie + sammelZiel - abgebaut : 0;
	}

	/** Erz, das er selbst freigelegt hat: Es grenzt direkt an ein Loch, aus dem er eben Erz geholt hat. */
	private static final java.util.Set<BlockPos> AUFGEDECKT = new java.util.HashSet<>();

	/** Eine Ader hat meist mehrere Stück: Wer eins herausholt, schaut ins Loch und nimmt den Rest mit. Zählt nur, was direkt am Loch liegt. */
	private static void aderAufdecken(ClientLevel level, BlockPos loch) {
		if (AUFGEDECKT.size() > 200) {
			AUFGEDECKT.clear();
		}
		AUFGEDECKT.remove(loch);
		for (Direction d : Direction.values()) {
			BlockPos b = loch.relative(d);
			if (sammelBlock.test(level.getBlockState(b))) {
				AUFGEDECKT.add(b);
			}
		}
	}

	/** Noch so ein Block, den er von hier aus sieht und erreicht (oder null). */
	private static BlockPos inDerNaehe(ClientLevel level, LocalPlayer p) {
		for (BlockPos b : sichtbareZiele(level, p, 5, 4)) {
			if (inReichweite(p, b)) {
				return b;
			}
		}
		return null;
	}

	private static boolean abbauLuft;

	/** Schwimmend gräbt man fünfmal langsamer, dann reicht die Luft nie bis zum Ende: Ist Boden unter ihm, stellt er sich hin. */
	private static void imWasserStehen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (!p.isInWater()) {
			abbauLuft = false;
			return;
		}
		if (p.getAirSupply() < 80) {
			abbauLuft = true;
		} else if (p.getAirSupply() > 220) {
			abbauLuft = false;
		}
		if (abbauLuft) {
			return; // erst auftauchen
		}
		for (int i = 1; i <= 2; i++) {
			if (!frei(level, p.blockPosition().below(i)) && level.getFluidState(p.blockPosition().below(i)).isEmpty()) {
				mc.options.keyJump.setDown(false);
				return;
			}
		}
	}

	private static void abbauen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		imWasserStehen(mc, p, level);
		BlockState zustand = level.getBlockState(block);
		if (!sammelBlock.test(zustand)) {
			// Weg (abgebaut oder von jemand anderem): einsammeln
			Sicht.loslassen(mc);
			if (!(art == Art.ERZ && zuletztAbgebaut != null && nebenbeiErz(zuletztAbgebaut))) {
				letzterFund = p.tickCount;
				abgebaut++;
			}
			if (art == Art.ERZ) {
				aderAufdecken(level, block);
			}
			serie++;
			serieOrt = serieOrt == null ? new AABB(block) : serieOrt.minmax(new AABB(block));
			BlockPos naechster = art != Art.FARM && serie < serieZiel(p) ? inDerNaehe(level, p) : null;
			if (naechster != null) { // erst alles abbauen, was er von hier erreicht, danach alles auf einmal einsammeln
				block = naechster;
				hindernis = null;
				hindernisse = 0;
				ticks = 0;
				zielPunkt = null;
				return;
			}
			boolean mehrere = serie > 1;
			serie = 0;
			phase = Phase.AUFSAMMELN;
			serieWarten = mehrere ? 12 : 6;
			ticks = 0;
			zielPunkt = null;
			pflanzOrt = art == Art.FARM ? block.below() : null;
			ueberlegen(p, 2, 9);
			return;
		}
		zuletztAbgebaut = zustand;
		if (art == Art.FARM) {
			saat = saatFuer(zustand);
		}
		if (!werkzeugDa(p, zustand)) {
			spitzhackeFehlt(mc, p, zustand);
			return;
		}
		if (!inReichweite(p, block) || ticks > 20 * (p.isInWater() ? 50 : 25)) {
			Sicht.loslassen(mc);
			UNERREICHBAR.add(block);
			Lernen.unerreicht(block);
			blockLassen();
			return;
		}
		// Ist etwas im Weg (z. B. Laub vor dem Stamm), erst das wegmachen
		if (hindernis != null) {
			BlockState hs = level.getBlockState(hindernis);
			if (hs.isAir() || !hs.getFluidState().isEmpty()) {
				hindernis = null;
				Sicht.loslassen(mc);
			} else {
				int hr = Sicht.abbauen(mc, p, hindernis, 20F);
				if (hr == Sicht.NICHT_ZU_SEHEN) {
					hindernis = null;
				} else if (hr == Sicht.IM_WEG && Sicht.imWeg != null && ++hindernisse <= 6
						&& level.getBlockState(Sicht.imWeg).getDestroySpeed(level, Sicht.imWeg) >= 0 && !anLava(level, Sicht.imWeg)) {
					hindernis = Sicht.imWeg;
				}
				return;
			}
		}
		heranruecken(mc, p, level);
		int r = Sicht.abbauen(mc, p, block, 20F);
		if (r == Sicht.IM_WEG && Sicht.imWeg != null) {
			BlockState w = level.getBlockState(Sicht.imWeg);
			if (sammelBlock.test(w)) {
				block = Sicht.imWeg; // davor liegt noch einer davon: den zuerst
			} else if ((w.is(BlockTags.LEAVES) || w.is(BlockTags.MINEABLE_WITH_SHOVEL) || w.canBeReplaced())
					&& w.getDestroySpeed(level, Sicht.imWeg) >= 0 && !anLava(level, Sicht.imWeg) && ++hindernisse <= 6) {
				hindernis = Sicht.imWeg;
			} else if (art == Art.ERZ && w.getDestroySpeed(level, Sicht.imWeg) >= 0 && w.getDestroySpeed(level, Sicht.imWeg) < 10 && !w.hasBlockEntity()
					&& !anLava(level, Sicht.imWeg) && !Gemerkt.schutz(Sicht.imWeg) && ++hindernisse <= 5) {
				hindernis = Sicht.imWeg; // nur ein Stein davor: wegmachen, nicht wegen einem Block ein anderes Erz suchen
			} else {
				Sicht.loslassen(mc);
				UNERREICHBAR.add(block);
				Lernen.unerreicht(block);
				blockLassen();
			}
		} else if (r == Sicht.NICHT_ZU_SEHEN) {
			Sicht.loslassen(mc);
			UNERREICHBAR.add(block);
			Lernen.unerreicht(block);
			blockLassen();
		}
	}

	/** Holz hacken und dabei schon zu den Stämmen am Boden gehen: dann muss er hinterher nicht extra einsammeln. */
	private static void heranruecken(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (serie < 1 || serieOrt == null || !"Holz".equals(sammelName) || !p.onGround() || p.isInWater()) {
			return;
		}
		ItemEntity item = level.getEntitiesOfClass(ItemEntity.class, serieOrt.inflate(3), e -> e.isAlive() && e.onGround() && e.getItem().is(ItemTags.LOGS)
				&& Math.abs(e.getY() - p.getY()) < 0.6 && !Griff.laesst(e)).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		if (item == null) {
			return;
		}
		Vec3 hin = item.position().subtract(p.position()).multiply(1, 0, 1);
		if (hin.length() < 0.6) {
			return;
		}
		Vec3 schritt = hin.normalize().scale(Math.min(0.8, hin.length()));
		BlockPos dort = BlockPos.containing(p.position().add(schritt));
		if (!frei(level, dort) || !frei(level, dort.above()) || !level.getBlockState(dort.below()).isFaceSturdy(level, dort.below(), Direction.UP)) {
			return; // nur auf festem, ebenem Boden, nicht rückwärts in ein Loch
		}
		// Nur, wenn er den Stamm von dort noch sieht und erreicht: sonst fängt das Hacken von vorn an
		Vec3 auge = p.getEyePosition().add(schritt), mitte = Vec3.atCenterOf(block);
		BlockHitResult h = auge.distanceTo(mitte) > p.blockInteractionRange() - 0.6 ? null : Sicht.strahl(level, p, auge, mitte, block);
		if (h != null && h.getBlockPos().equals(block)) {
			Mensch.laufTasten(mc, p, (float) Math.toDegrees(Math.atan2(-hin.x, hin.z)));
		}
	}

	/** An diesen Block kommt er nicht. Hat er davor schon etwas abgebaut, das zuerst einsammeln. */
	private static void blockLassen() {
		if (serie == 0) {
			neuSuchen();
			return;
		}
		serie = 0;
		phase = Phase.AUFSAMMELN;
		ticks = 0;
		zielPunkt = null;
		hindernis = null;
		pflanzOrt = null;
	}

	private static void aufsammeln(Minecraft mc, LocalPlayer p, ClientLevel level) {
		boolean holz = !jagt() && (art == Art.SAMMELN || art == Art.HERSTELLEN) && "Holz".equals(sammelName);
		AABB wo = serieOrt == null || jagt() ? new AABB(block) : serieOrt.minmax(new AABB(block));
		ItemEntity item = level.getEntitiesOfClass(ItemEntity.class, wo.inflate(art == Art.RUECKWEG ? 8 : 4), e -> e.isAlive()
				&& !(holz && (Griff.laesst(e) || e.getItem().is(ItemTags.SAPLINGS) || e.getItem().is(Items.STICK))))
				.stream().min(Comparator.comparingDouble(e -> Griff.fern(p, e))).orElse(null);
		// Ein Stamm ist in drei Sekunden gehackt: so lange lohnt es sich nicht, hinter einem herzulaufen
		if (item == null || ticks > (jagt() ? 80 : art == Art.RUECKWEG ? 400 : art == Art.FARM ? 60 : holz ? 160 : 260)) {
			tastenLos(mc);
			if (jagt() && item == null && ticks < 25) {
				return; // Beim Jagen fallen die Sachen erst kurz nach dem Tod
			}
			if (item == null && ticks < serieWarten) {
				return; // das Letzte ist noch nicht heruntergefallen
			}
			serieOrt = null;
			BlockPos acker = pflanzOrt;
			neuSuchen();
			nebenJagd = false;
			if (acker != null) {
				pflanzOrt = acker;
				phase = Phase.PFLANZEN;
			} else if (art == Art.ERZ || grabenLaeuft) {
				phase = Phase.SUCHEN;
			}
			return;
		}
		if (jagt() || art == Art.FARM || art == Art.RUECKWEG) {
			gehe(mc, p, item.position(), p.horizontalCollision);
			return;
		}
		// Liegt es im Loch hinter dem abgebauten Block, kommt er nur hin, wenn er sich Platz macht: das plant der Wegfinder
		Griff.umweg = holz ? 12 + 8 * item.getItem().getCount() : 80;
		if (!Griff.aufheben(mc, p, s -> s.is(item.getItem().getItem()), 5)) {
			return;
		}
		ticks = 1000; // dieses hier lohnt sich nicht
	}

	// ------------------------------------------------------------------ Farm

	private static Item saatFuer(BlockState s) {
		if (s.is(Blocks.CARROTS)) {
			return Items.CARROT;
		}
		if (s.is(Blocks.POTATOES)) {
			return Items.POTATO;
		}
		if (s.is(Blocks.BEETROOTS)) {
			return Items.BEETROOT_SEEDS;
		}
		return Items.WHEAT_SEEDS;
	}

	/** Pflanzt auf dem leeren Acker neu: Samen nehmen, hinschauen, Rechtsklick. */
	private static void pflanzen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		BlockPos acker = pflanzOrt;
		if (acker == null || !level.getBlockState(acker).is(Blocks.FARMLAND) || !level.getBlockState(acker.above()).isAir()
				|| ticks > 80) {
			pflanzOrt = null;
			neuSuchen();
			return;
		}
		if (!inReichweite(p, acker)) {
			gehe(mc, p, Vec3.atBottomCenterOf(acker.above()), false);
			return;
		}
		Item s = saat == null ? Items.WHEAT_SEEDS : saat;
		if (!Werkbank.hat(p, st -> st.is(s))) {
			pflanzOrt = null; // keine Samen da
			neuSuchen();
			return;
		}
		if (!nimm(p, st -> st.is(s))) {
			return;
		}
		if (zielPunkt == null) {
			zielPunkt = new Vec3(acker.getX() + Mensch.zufall(0.25, 0.75), acker.getY() + 0.94, acker.getZ() + Mensch.zufall(0.25, 0.75));
		}
		if (!Mensch.schauen(p, zielPunkt, 18F)) {
			return;
		}
		mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(zielPunkt, Direction.UP, acker, false));
		p.swing(InteractionHand.MAIN_HAND);
		pflanzOrt = null;
		neuSuchen();
		ueberlegen(p, 3, 10);
	}

	// ------------------------------------------------------------------ Jagen

	private static boolean jagbar(Entity e) {
		if (Haus.an && Haus.nurSchafe && !(e instanceof net.minecraft.world.entity.animal.sheep.Sheep)
				|| Haus.an && Haus.nurKuehe && !(e instanceof net.minecraft.world.entity.animal.cow.AbstractCow)) {
			return false;
		}
		if (spielerJagd && !nebenJagd) {
			return e instanceof net.minecraft.world.entity.player.Player s && s != Minecraft.getInstance().player && s.isAlive()
					&& !s.isCreative() && !s.isSpectator() && !Ziele.verbuendet(Minecraft.getInstance().player, s)
					&& (spielerName == null || s.getName().getString().equalsIgnoreCase(spielerName));
		}
		if (monsterJagd && !nebenJagd) {
			return e instanceof Enemy && !(e instanceof Creeper) && kaempfbar(e) && e.isAlive() && !e.hasCustomName()
					&& !VERSCHONT.contains(e.getId());
		}
		net.minecraft.world.entity.EntityType<?> t = e.getType();
		boolean essbar = t == net.minecraft.world.entity.EntityTypes.COW || t == net.minecraft.world.entity.EntityTypes.PIG
				|| t == net.minecraft.world.entity.EntityTypes.SHEEP || t == net.minecraft.world.entity.EntityTypes.CHICKEN
				|| t == net.minecraft.world.entity.EntityTypes.RABBIT || t == net.minecraft.world.entity.EntityTypes.MOOSHROOM;
		if (!essbar || Gehege.drin(e) || !e.isAlive() || e.hasCustomName() || VERSCHONT.contains(e.getId())
				|| (e instanceof net.minecraft.world.entity.AgeableMob a && a.isBaby())) {
			return false;
		}
		if (Regeln.gilt(Regeln.KEINE_TIERE) || nurHuehner && !nebenJagd && t != net.minecraft.world.entity.EntityTypes.CHICKEN
				|| nurSchafe && !nebenJagd && t != net.minecraft.world.entity.EntityTypes.SHEEP) {
			return false;
		}
		// Früher blieben die letzten 2 jeder Art übrig. Das lohnt sich nur mit einer Tierfarm (die baut er noch nicht).
		return true;
	}

	/** Ein Tier, das er für Essen schlachten darf (egal, was er gerade macht). */
	static boolean schlachtbar(Entity e) {
		return e instanceof net.minecraft.world.entity.animal.Animal && !spielerJagd && !monsterJagd && jagbar(e);
	}

	private static Entity sichtbaresTier(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(SUCH_RADIUS), e -> jagbar(e) && p.hasLineOfSight(e)).stream()
				.min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
	}

	private static void beuteSuchen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		tastenLos(mc);
		boolean pvp = spielerJagd && !nebenJagd;
		List<Entity> tiere = new ArrayList<>(level.getEntities(p, p.getBoundingBox().inflate(nebenJagd ? 20 : pvp ? 96 : SUCH_RADIUS),
				e -> jagbar(e) && Gesehen.wesen(p, e)));
		if (tiere.isEmpty()) {
			if (nebenJagd) {
				nebenJagd = false; // nichts mehr zu sehen: mit dem Auftrag weitermachen
				return;
			}
			if (Essen.an) {
				fertig(mc, "Hier sehe ich keine Tiere mehr."); // Essen gibt es auch anders: neu planen
				return;
			}
			if (!spielerJagd && !monsterJagd && unterErde(p) && ausgrabenStarten(mc, p, level)) {
				erkundet = 0; // Tiere gibt es oben: erst nach oben, dann umschauen und herumlaufen
			} else if (erkundet < (Haus.an && erlegt > 0 && !monsterJagd && !spielerJagd ? 4 : maxErkunden())) {
				erkunden(mc, p, level); // beim Hausbau reicht auch weniger, wenn weit und breit kein Tier mehr ist
			} else if (!(Haus.an && erlegt > 0) && ausgrabenStarten(mc, p, level)) {
				erkundet = 0;
			} else if (spielerJagd) {
				fertig(mc, erlegt > 0 ? "Fertig: " + erlegt + "x gewonnen. Mehr Gegner sehe ich gerade nicht."
						: spielerName != null ? "Ich sehe " + spielerName + " nicht (oder er ist Verbündeter/kreativ)."
						: "Ich sehe keine Spieler, gegen die ich kämpfen darf.");
			} else if (monsterJagd) {
				fertig(mc, erlegt > 0 ? "Fertig: " + erlegt + " Monster getötet. Mehr Monster sehe ich hier nicht."
						: "Ich sehe hier keine Monster, die ich töten kann.");
			} else if (erlegt > 0) {
				fertig(mc, "Fertig: " + tiere(erlegt) + " gejagt. Mehr Tiere, die ich jagen darf, sehe ich hier nicht.");
			} else {
				stoppen(mc, "Gestoppt: Ich sehe keine Tiere, die ich jagen darf (Babys, Tiere mit Namen "
						+ "lasse ich in Ruhe).");
			}
			return;
		}
		erkundet = 0;
		// Ohne Bett sind Schafe mehr wert: Wolle zum Schlafen und Fleisch in einem
		boolean wolle = Durchspielen.an && Nachtlager.willWolle(p);
		tiere.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p) * (wolle && e.getType() == net.minecraft.world.entity.EntityTypes.SHEEP ? 0.2 : 1)));
		for (Entity t : tiere.subList(0, Math.min(4, tiere.size()))) {
			beute = t;
			if (!nebenJagd) {
				sammelName = t.getName().getString();
			}
			if (p.distanceTo(t) < 6 || (pvp && p.distanceTo(t) < 40 && p.hasLineOfSight(t))) {
				phase = Phase.JAGEN;
				ticks = 0;
				return;
			}
			List<BlockPos> w = wegFinden(level, stehPlatz(level, p), t.blockPosition());
			if (w != null) {
				wegStarten(p, w);
				block = t.blockPosition();
				ueberlegen(p, 3, 10);
				return;
			}
			VERSCHONT.add(t.getId());
		}
	}

	private static String tiere(int n) {
		return n == 1 ? "1 Tier" : n + " Tiere";
	}

	private static void jagen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (beute == null) {
			neuSuchen();
			return;
		}
		if (!beute.isAlive()) {
			tastenLos(mc);
			if (beute instanceof net.minecraft.world.entity.LivingEntity l && l.isDeadOrDying()) {
				if (!nebenJagd) {
					erlegt++;
					letzteBeute = p.tickCount;
				}
				block = beute.blockPosition();
				phase = Phase.AUFSAMMELN;
				ticks = 0;
				melden("Erlegt: " + beute.getName().getString() + (nebenJagd ? "" : " (" + erlegt + "/" + jagdZiel + ")"), false);
			} else {
				neuSuchen();
			}
			beute = null;
			return;
		}
		boolean pvp = spielerJagd && !nebenJagd;
		if (pvp && !beute.isRemoved() && p.distanceTo(beute) <= 40 && ticks <= 20 * 120) {
			// Hinter Ecken/Wänden: neuen Weg suchen, sonst direkt drauf
			if (!p.hasLineOfSight(beute) && p.distanceTo(beute) > 4 && ticks % 40 == 0) {
				neuSuchen();
				return;
			}
			oben(p, "kämpft gegen " + beute.getName().getString(), ChatFormatting.RED);
			BotKampf.tick(mc, p, beute);
			return;
		}
		if (p.distanceTo(beute) > 8 || ticks > 20 * 25) {
			if (ticks > 20 * 25) {
				VERSCHONT.add(beute.getId());
			}
			neuSuchen();
			return;
		}
		kaempfen(mc, p, beute);
	}

	// ------------------------------------------------------------------ Verstauen

	/** Behalten: Werkzeug, Waffen, Rüstung (alles, was kaputtgehen kann), Essen, Eimer, Fackeln, Totem, Perlen, Bau-Blöcke. */
	private static boolean einlagern(ItemStack s) {
		return !s.isEmpty() && !s.isDamageableItem() && !istEssen(s) && !s.is(Items.BUCKET) && !s.is(Items.WATER_BUCKET)
				&& !s.is(Items.LAVA_BUCKET) && !s.is(Items.TORCH) && !s.is(Items.TOTEM_OF_UNDYING) && !s.is(Items.ENDER_PEARL)
				&& !s.is(Items.CRAFTING_TABLE);
	}

	private static void kisteOeffnen(Minecraft mc, LocalPlayer p) {
		tastenLos(mc);
		if (!inReichweite(p, block)) {
			neuSuchen();
			return;
		}
		if (zielPunkt == null) {
			zielPunkt = Sicht.klickPunkt(p, block);
		}
		boolean drauf = Mensch.schauen(p, zielPunkt, 18F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (!geoeffnet && drauf && h != null && h.getBlockPos().equals(block)) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			geoeffnet = true;
			ticks = 0;
			klickPause = Mensch.ticks(6, 14); // erst kurz hineinschauen
		} else if ((geoeffnet && ticks > 40) || ticks > 20 * 8) {
			UNERREICHBAR.add(block);
			Lernen.unerreicht(block); // ging nicht auf (z. B. Block obendrauf)
			neuSuchen();
		}
	}

	/** Räumt Stück für Stück mit Shift-Klick ein, nicht alles auf einmal. */
	private static void kisteAusraeumen(Minecraft mc, LocalPlayer p,
			net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> fenster) {
		if (!(fenster.getMenu() instanceof net.minecraft.world.inventory.ChestMenu menu)) {
			return;
		}
		if (klickPause > 0) {
			klickPause--;
			return;
		}
		int kisteGroesse = menu.getRowCount() * 9;
		List<Integer> slots = new ArrayList<>();
		for (int i = kisteGroesse; i < menu.slots.size(); i++) {
			if (einlagern(menu.slots.get(i).getItem())) {
				slots.add(i);
			}
		}
		boolean voll = true;
		for (int i = 0; i < kisteGroesse; i++) {
			if (menu.slots.get(i).getItem().isEmpty()) {
				voll = false;
				break;
			}
		}
		if (slots.isEmpty() || voll || ticks > 20 * 30) {
			p.closeContainer();
			String text = verstaut > 0 ? verstaut + " Stapel in die Kiste gelegt." : "Ich hatte nichts zum Verstauen.";
			if (voll && !slots.isEmpty()) {
				text += " Die Kiste ist voll.";
			}
			art = Art.SAMMELN;
			stoppen(mc, null);
			melden("Fertig: " + text, true);
			return;
		}
		int slot = slots.get(Mensch.chance(0.7) ? 0 : Mensch.ticks(0, slots.size() - 1));
		mc.gameMode.handleContainerInput(menu.containerId, slot, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p);
		verstaut++;
		klickPause = Mensch.ticks(3, 9);
	}

	// ------------------------------------------------------------------ Hilfen

	/** Was er gerade essen darf (normal oder im Notfall). */
	private static Predicate<ItemStack> essbar = HolBot::istEssen;

	/** Notfall-Essen im Fortschritt-Modus: alles Essbare außer Kugelfisch und giftigen Kartoffeln. */
	private static boolean notEssen(ItemStack s) {
		return !s.isEmpty() && s.has(DataComponents.FOOD) && !s.is(Items.PUFFERFISH) && !s.is(Items.POISONOUS_POTATO);
	}

	/** Womit er sich gesund isst. Ist nichts Richtiges da und das Leben knapp, auch verrottetes Fleisch: es macht satt, und nur satt heilt er. */
	static Predicate<ItemStack> heilEssen(LocalPlayer p) {
		return !fortschritt || p.getHealth() > 14 || p.getFoodData().getFoodLevel() >= 18 || Werkbank.hat(p, HolBot::istEssen) ? HolBot::istEssen : s -> s.is(Items.ROTTEN_FLESH);
	}

	static boolean istEssen(ItemStack s) {
		return !s.isEmpty() && s.has(DataComponents.FOOD) && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE)
				&& !s.is(Items.POISONOUS_POTATO) && !s.is(Items.PUFFERFISH) && !s.is(Items.GOLDEN_APPLE)
				&& !s.is(Items.ENCHANTED_GOLDEN_APPLE); // Goldäpfel nur im Kampf (BotKampf)
	}

	private static int zaehlen(LocalPlayer p, Predicate<ItemStack> passt) {
		int n = 0;
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty() && passt.test(s)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static boolean inReichweite(LocalPlayer p, BlockPos pos) {
		return p.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= p.blockInteractionRange() - 0.5;
	}

	private static boolean istLaub(ClientLevel level, BlockPos pos) {
		return level.getBlockState(pos).is(BlockTags.LEAVES);
	}

	static boolean frei(net.minecraft.world.level.Level level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		if (laubOk && s.is(BlockTags.LEAVES)) {
			return true; // Laub kann der Bot wegmachen
		}
		return s.getCollisionShape(level, pos).isEmpty() && s.getFluidState().isEmpty() && !s.is(BlockTags.FIRE)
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
		laubOk = true;
		try {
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
					int ng = g + 1 + Math.abs(n.getY() - pos.getY()) + (istLaub(level, n) || istLaub(level, n.above()) ? 4 : 0);
					if (ng < kosten.getOrDefault(nl, Integer.MAX_VALUE)) {
						kosten.put(nl, ng);
						herkunft.put(nl, jetzt);
						offen.add(new long[] {nl, ng + schaetzung(n, ziel)});
					}
				}
			}
		} finally {
			laubOk = false;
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
			sammelName = "Holz";
			return s -> s.is(BlockTags.LOGS);
		}
		if (w.matches("(kohle|coal|coal_ore|kohleerz)")) {
			sammelName = "Kohle";
			return s -> s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE);
		}
		if (w.matches("(stein|stone|bruchstein|cobblestone|cobble)")) {
			sammelName = "Stein";
			return s -> s.is(Blocks.STONE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.DEEPSLATE) || s.is(Blocks.COBBLED_DEEPSLATE);
		}
		if (w.matches("(erde|dreck|dirt|gras|grasblock|grass_block)")) {
			sammelName = "Erde";
			return s -> s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK);
		}
		// Die Namen im Spiel gibt es nur in der eingestellten Sprache: die häufigen gehen immer auch auf Deutsch
		w = switch (w) {
			case "kies" -> "gravel";
			case "ton", "lehm" -> "clay";
			case "sandstein" -> "sandstone";
			case "schnee" -> "snow_block";
			case "kürbis" -> "pumpkin";
			case "melone" -> "melon";
			case "kaktus" -> "cactus";
			case "zuckerrohr" -> "sugar_cane";
			case "netherstein" -> "netherrack";
			case "moos" -> "moss_block";
			case "tiefenschiefer" -> "deepslate";
			case "granit" -> "granite";
			case "andesit" -> "andesite";
			default -> w;
		};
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
		if (b == null || b.defaultBlockState().isAir() || b instanceof net.minecraft.world.level.block.LiquidBlock || b.defaultDestroyTime() < 0) {
			return null;
		}
		Item item = b.asItem();
		sammelName = item != Items.AIR ? new ItemStack(item).getHoverName().getString() : w;
		Block block = b;
		return s -> s.is(block);
	}
}
