package de.znerol.survivalhelfer.client;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import de.znerol.survivalhelfer.CraftPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * "!baue eine sichere Stash mit 100 Millionen" (seit 1.83.0): eine versteckte Base tief unter der Erde. Er fragt auf dem Bildschirm, wie
 * viel er ausgeben darf, kauft das Material (oder macht es aus dem Stein, den er beim Graben bekommt), geht weit weg, gräbt sich ein,
 * macht den Eingang hinter sich zu und baut den Raum aus. Er vergleicht immer den Bauplan mit der Welt und kann jederzeit weitermachen.
 */
final class Stash {
	private Stash() {
	}

	static boolean an;
	/** Wartet er gerade auf die Antwort, wie viel er ausgeben darf? */
	private static boolean fragt;
	/** Hat er sich die Preise für die große schon angesehen? */
	private static boolean umgesehen;
	private static int einkaeufe, abstiege, bestellungen, runden;
	private static long nachgesehen;
	private static boolean vorabFertig;
	/** Das Material ist ganz aufgebraucht: heiler Fels bleibt stehen, Löcher macht er mit irgendeinem Stein zu. */
	private static boolean knapp;

	// ------------------------------------------------------------------ Merken (je Welt)

	static final class Merk {
		/** einfach, schoen, sicher. */
		String art = "einfach";
		/** Bodenblock in der Mitte. */
		int[] mitte;
		/** Wann er zuletzt den Auftrag bekam, hier zu bauen (für "baue weiter"). */
		long zuletzt;
		/** So viel darf er noch ausgeben, -1 = weiß er noch nicht. */
		double budget = -1;
		boolean eingeteilt;
		double ausgegeben;
		/** Weit weg vom Start, unten angekommen, Eingang zu, alles gebaut. */
		boolean weit, platz, unten, zu, fertig;
		/** Die große Halle aus dem Entwurf (seit 1.85.0) und das wievielte Stück davon gerade dran ist. */
		boolean gross, eingerichtet;
		int band;
		/** Welches Material für welchen Teil (bleibt, damit es nicht bunt wird). */
		Map<String, String> wahl = new HashMap<>();
		/** Große Stash: die Auswahl, bevor er wegen des Geldes sparen musste. Bekommt er mehr, gilt die wieder. */
		Map<String, String> wahlVorher;
		/** Hier war eine Höhle oder Wasser im Weg: so oft ist er schon ein Stück weitergezogen, und von wo. */
		int umzuege;
		int[] wegVon;
		/** Bei anderen Spielern bestellt und noch nicht abgeholt. */
		List<Bestellung.Offen> bestellt = new ArrayList<>();
	}

	private static Map<String, Merk> alle;

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-base.json");
	}

	static Merk merk(Minecraft mc) {
		if (alle == null) {
			alle = new HashMap<>();
			try {
				if (Files.exists(datei())) {
					Map<String, Merk> da = new Gson().fromJson(Files.readString(datei()), new TypeToken<Map<String, Merk>>() {
					}.getType());
					if (da != null) {
						alle.putAll(da);
					}
				}
			} catch (IOException | JsonParseException e) {
				alle.clear(); // kaputte Datei: neu anfangen
			}
		}
		String w = Besucht.welt(mc);
		return alle.computeIfAbsent(w == null ? "?" : w, k -> new Merk());
	}

	static void speichern() {
		try {
			Files.writeString(datei(), new Gson().toJson(alle));
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Base: konnte nicht speichern", e);
		}
	}

	private static volatile BlockPos fertigMitte;
	private static volatile int fertigRadius;
	private static Object fertigWelt;

	/** Gehört der Block zur fertigen Base? Dann baut er ihn später nicht versehentlich ab. */
	static boolean gehoert(BlockPos b) {
		BlockPos m = fertigMitte;
		return m != null && Math.max(Math.abs(b.getX() - m.getX()), Math.abs(b.getZ() - m.getZ())) <= fertigRadius
				&& b.getY() >= m.getY() - (fertigRadius > 9 ? 8 : 0) && b.getY() <= m.getY() + (fertigRadius > 9 ? 20 : 6);
	}

	static void pruefen(Minecraft mc) {
		if (fertigWelt == mc.level) {
			return;
		}
		fertigWelt = mc.level;
		fertigMitte = null;
		if (mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
			schuetzen(merk(mc));
		}
	}

	private static void schuetzen(Merk m) {
		fertigRadius = m.gross ? 22 : radius(m) + 1;
		fertigMitte = m.fertig && !an ? Haus.ort(m.mitte) : null;
	}

	// ------------------------------------------------------------------ Verstehen, was du sagst

	/** Antwort, oder null = damit ist nicht die Base gemeint. */
	static String befehl(Minecraft mc, String satz) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		String s = zahlWorte(Reden.glatt(Markt.klar(satz)).replaceAll("[!?\"„“]", " ").replaceAll("\\s+", " ").strip());
		if (s.matches("(zeig( mir)? |welche |was für |schau( dir)? )?(die |alle |deine )?(server ?)?(befehle|commands)( an| gibt es( hier)?)?|server|was kann (der|dieser) server( alles)?")) {
			return Erlaubt.hier(mc) ? Markt.uebersicht(mc) : Erlaubt.warumNicht(mc);
		}
		if (fragt) {
			if (s.matches("(gar )?(nichts|nix|kein(e)? geld|umsonst|nein)")) {
				return budget(mc, 0);
			}
			if (s.matches("alles|egal|so viel du willst|unbegrenzt")) {
				double g = Markt.geld(mc);
				return g < 0 ? "Ich sehe nicht, wie viel Geld du hast. Sag mir eine Zahl, z. B. !hol 10 Mio" : budget(mc, g);
			}
			if (s.matches("((du )?(hast|darfst|kannst|nimm|maximal|max|höchstens|bis zu|ungefähr|so|ja|für|mit|nur|okay) )*\\$?[\\d.,']+ ?([a-zäöü]+ ?){0,3}") && Markt.zahl(s) >= 0) {
				return budget(mc, Markt.zahl(s));
			}
		}
		if (s.matches("wo (ist|liegt|war) (denn )?(meine?|die|deine?) (base|basis|stash|versteck|bunker)( denn)?")) {
			BlockPos o = Haus.ort(merk(mc).mitte);
			return o == null ? "Ich habe hier noch keine Base gebaut." : "Die Base ist bei " + o.getX() + " / " + (o.getY() + 1) + " / " + o.getZ() + (merk(mc).fertig ? "." : " (noch nicht fertig).");
		}
		if (s.matches("((geh|gehe|lauf|laufe|komm|bring mich|bitte|jetzt) )*(zurück )?(zur|zu (meiner|deiner|der|unserer)) (base|basis|stash)( zurück| gehen)?")) {
			BlockPos o = Haus.ort(merk(mc).mitte);
			return Haus.merk(mc).mitte != null || o == null ? HolBot.starten(mc, "nach hause") : "Die Base unter der Erde ist bei " + o.getX() + " / " + (o.getY() + 1) + " / " + o.getZ() + ". Hin: !hol geh " + o.getX() + " " + (o.getY() + 1) + " " + o.getZ();
		}
		boolean weiter = s.matches("(bau|baue|bitte|die|base|mach|mache|am|an|der|jetzt|weiter ?)*\\b(weiterbauen|weiterbaun)|(jetzt |bitte )?(bau|baue|mach|mache)( bitte| jetzt)? weiter( bauen| damit)?");
		// Zuletzt oben auf dem Land gebaut (auch, wenn das Haus noch gar nicht steht): da geht es weiter, nicht an der alten Base unter der Erde
		boolean obenZuletzt = Haus.merk(mc).zuletzt > merk(mc).zuletzt;
		if (weiter && mc.player != null && !mc.player.isCreative() && (Haus.merk(mc).mitte != null || obenZuletzt) && Erlaubt.hier(mc)
				&& (obenZuletzt || !merk(mc).weit || merk(mc).fertig)) {
			String a = HolBot.starten(mc, "haus besser");
			return a.startsWith("Modus") ? "Ich baue an deiner Base oben auf dem Land weiter. Stoppen: !hol stop" : a;
		}
		weiter &= merk(mc).weit && !merk(mc).fertig;
		if (!weiter && s.matches("(wie|was|wo|wann|wer|welche\\w*|kann ich|darf ich|soll ich)\\b.*")) {
			return null; // eine Frage, kein Auftrag
		}
		int wo = richtung(s);
		boolean base = s.matches(".*\\b(base|basis|stash|versteck|bunker|geheimbase|geheimversteck)\\b.*") || wo < 0 && s.matches(".*\\b(haus|hütte)\\b.*");
		if (!weiter && !base && wo != 0 && (an || Haus.an || merk(mc).weit && !merk(mc).fertig) && s.matches(".*\\b(nicht|kein\\w*|gesagt|" + BAU + "|lieber|sondern|soll\\w*|will|möchte)\\b.*|(oben|unten|(auf dem|an) land)( bitte)?")
				&& !s.matches(".*\\b(geh\\w*|lauf\\w*|such\\w*|hole?n?|find\\w*|höhlen?)\\b.*") && Auftraege.erkennen(s) == null) {
			// "Ich hab gesagt auf dem Land, nicht unter der Erde": er meint die Base, an der gerade gebaut wird
			if (wo > 0 ? Haus.an : an) {
				return wo > 0 ? "Ja, ich baue die Base oben auf dem Land. Unter die Erde gehe ich nur kurz, um Stein und Eisen zu holen." : "Ja, ich baue die Base unter der Erde.";
			}
			s = "baue eine base " + s;
			base = true;
		}
		boolean auftrag = s.matches(".*\\b(" + BAU + "|mach|mache|errichte|bastel|bastle|soll\\w*|lieber|gesagt)\\b.*") || s.matches("(((eine|ne|neue|große|schöne|kleine|sichere) )+(base|basis|stash|versteck|bunker)\\b|(base|stash|versteck|bunker) ).*")
				|| s.matches(".*\\b(will|möchte|brauche?|hätte)\\b.*") && (wo != 0 || s.matches(".*\\b(eine|ne|neue)\\b.*"));
		boolean hin = s.matches(".*\\b(zur|zu (meiner|deiner|der)|geh|gehe|lauf|laufe)\\b.*") && !s.matches(".*\\b(" + BAU + ")\\b.*");
		if (!weiter && (!base || !auftrag || hin || s.matches(".*\\b(such|suche|suchen|finde|finden|plündern)\\b.*"))) {
			return null;
		}
		if (!Erlaubt.hier(mc)) {
			return Erlaubt.warumNicht(mc);
		}
		if (wo == 0 && s.matches(".*\\bkeine?n?( neuen?)? (base|basis|stash|versteck)\\b.*") && !s.contains("sondern")) {
			return (an || Haus.an ? HolBot.starten(mc, "stop") + " " : "") + "Okay, ich baue keine Base.";
		}
		boolean oben = wo > 0 || wo == 0 && Erlaubt.eigeneWelt(mc);
		if (mc.player.isCreative()) {
			return KreativBau.starten(mc, s, oben);
		}
		if (mc.player.isSpectator()) {
			return "Der Hol-Bot geht nur im Überleben-Modus.";
		}
		Merk m = merk(mc);
		if (oben && !weiter && !(m.weit && !m.fertig && wo == 0 && !obenZuletzt)) {
			if (Haus.merk(mc).mitte == null && !ohneDorf(s) && (s.matches(".*\\b(d[oö]rf\\w*|villages?)\\b.*") || dorfHier(mc))) {
				// Neben einem Dorf ist das Essen geregelt (Felder, Heu) und es gibt Händler
				for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
					if (e instanceof net.minecraft.world.entity.npc.villager.Villager && e.isAlive() && e.distanceTo(mc.player) < 80) {
						Notizen.dorf(mc, e.blockPosition()); // gleich merken: bis er das Werkzeug hat, ist er längst woanders
						break;
					}
				}
				String a = HolBot.starten(mc, "haus dorf");
				return a.startsWith("Modus") ? "Ich baue deine Base oben neben das Dorf, da gibt es immer etwas zu essen. Die Häuser der Dorfbewohner lasse ich ganz. Danach sag \"baue weiter\", dann mache ich sie "
						+ "größer und schöner. Stoppen: !hol stop" : a;
			}
			String a = HolBot.starten(mc, "haus besser");
			return a.startsWith("Modus") ? "Ich baue deine Base oben auf dem Land: ein Haus mit Kisten, Öfen und Feld, danach mache ich es Stück für Stück größer und schöner. "
					+ "Lieber versteckt? Sag: !baue eine Base unter der Erde. Stoppen: !hol stop" : a;
		}
		boolean neu = s.matches(".*\\b(neu|neue|noch eine|noch eins|noch ein)\\b.*");
		String art = (s.matches(".*\\b(schön\\w*|hübsch\\w*|cool\\w*|krass\\w*|groß\\w*)\\b.*") ? "schoen" : "") + (s.matches(".*\\b(sicher\\w*|bunker|obsidian)\\b.*") ? "sicher" : "");
		if (m.fertig && !neu) {
			return "Du hast hier schon eine Base bei " + m.mitte[0] + " / " + (m.mitte[1] + 1) + " / " + m.mitte[2] + ". Für eine zweite sag: !baue noch eine Base";
		}
		if (neu || !m.weit) {
			double alt = m.budget;
			m = new Merk();
			m.budget = neu ? -1 : alt;
			alle.put(schluessel(mc), m);
		}
		if (!art.isEmpty() && !m.unten) {
			m.art = art;
		}
		double stunden = stunden(s);
		String ohneZeit = s.replaceAll(ZEIT, " ").replaceAll(KEIN_GELD, " ");
		if (Markt.zahl(ohneZeit) >= 0) {
			m.budget = Markt.zahl(ohneZeit);
			if (m.unten && m.wahlVorher != null) {
				m.wahl = new HashMap<>(m.wahlVorher);
				m.wahlVorher = null;
			}
		}
		if (!m.unten && !(weiter && m.weit)) {
			// Wo es Shop oder Auktionshaus gibt, die große; sonst eine einfache, die er selbst machen kann
			boolean klein = s.matches(".*\\b(klein\\w*|einfach\\w*|schnell\\w*)\\b.*") || stunden > 0 && stunden < 2;
			m.gross = !klein && (Markt.da(mc) && s.matches(".*\\bstash\\b.*") || s.matches(".*\\b(groß\\w*|riesig\\w*|riesen\\w*|mega\\w*|teuer\\w*|teure\\w*)\\b.*") || stunden >= 2);
		}
		m.zuletzt = System.currentTimeMillis();
		speichern();
		Grossbau.neu();
		umgesehen = false;
		einkaeufe = 0;
		abstiege = 0;
		bestellungen = 0;
		runden = 0;
		vorabFertig = false;
		knapp = false;
		nachgesehen = 0;
		fragt = false;
		Einkauf.NICHT_DA.clear();
		HolBot.baseStarten();
		schuetzen(m);
		boolean laden = Markt.da(mc);
		if (m.unten) {
			return "Ich baue die Base weiter. Stoppen: !hol stop";
		}
		if (m.gross) {
			return "Ich baue die große Stash tief unter der Erde" + (laden && m.budget > 0 ? " und gebe höchstens " + Markt.kurz(m.budget) + " aus" : "")
					+ ". Das dauert mehrere Stunden, du kannst mich jederzeit mit !hol stop anhalten und mit !baue weiter fortsetzen. Eine kleine: !baue eine kleine Stash";
		}
		return "Ich baue eine " + switch (m.art) {
			case "schoen" -> "schöne";
			case "sicher" -> "sichere";
			case "schoensicher" -> "schöne, sichere";
			default -> "einfache";
		} + " versteckte Base tief unter der Erde" + (laden && m.budget > 0 ? " und gebe höchstens " + Markt.kurz(m.budget) + " aus" : "") + ". "
				+ (laden ? "Erst einkaufen" : "Einen Shop gibt es hier nicht, also mache ich das Material selbst") + ", dann weit weg gehen, eingraben und bauen. Stoppen: !hol stop";
	}

	/** Worte für einen Ort oben (Gruppe 1), einen Ort unten (2) und für "versteckt" (3: heißt unten, aber nur, wenn sonst nichts gesagt ist). */
	private static final java.util.regex.Pattern ORT = java.util.regex.Pattern.compile("\\b(?:"
			+ "((?:auf|aufm|über|überm|an)(?: (?:dem|der|den|die|das|einem|einer|einen|nem|ner))? (?:land|erde|boden|oberfläche|wiese|gras|berg|hügel|insel|festland)|überirdisch\\w*|oberirdisch\\w*|oberhalb|oben|draußen|im freien)"
			+ "|(unter[mn]?(?! (?:\\d|einer mill))(?: (?:dem|der|den|die|das|einem|einer))?(?: (?:land|erde|boden|erdboden|oberfläche))?|unterirdisch\\w*|tief\\w*|unten|in (?:der|die) erde|im (?:boden|untergrund|keller)|in (?:einer|der|die|eine|ner|ne) höhle|(?<=keine )höhle|(?<=nicht )graben)"
			+ "|(versteckt\\w*|geheim\\w*|bunker|versteck))\\b");
	private static final String BAU = "bau(?:en?|'|t|e?st|n)?|gebaut";
	private static final String NEIN = "nicht|kein|keine|keinen|keiner|keinem|nie|niemals|ohne|statt|anstatt|weder|hör auf";

	/**
	 * Oben auf dem Land (1) oder unter der Erde (-1)? 0 = dazu sagt der Satz nichts. "nicht" zählt für den Ort, der danach kommt: "nicht oben,
	 * sondern unter der Erde" heißt unten, "auf keinen Fall unter der Erde" heißt oben.
	 */
	static int richtung(String satz) {
		String s = satz.replaceAll("[.,;:]", " , ").replaceAll("\\s+", " ");
		var m = ORT.matcher(s);
		int bisher = 0, wahl = 0, stark = -1;
		String davor = "";
		int ende = 0;
		boolean altNein = false;
		while (m.find()) {
			int hin = m.group(1) != null ? 1 : -1;
			// Bis zum letzten Ort zurück, höchstens fünf Worte, und nur bis zum letzten "sondern"/"aber"
			String[] w = s.substring(ende, m.start()).replaceFirst("^.*\\b(?:sondern|aber|lieber|doch)\\b", "_").strip().split(" ");
			davor = String.join(" ", java.util.Arrays.copyOfRange(w, Math.max(0, w.length - 5), w.length));
			boolean nein = davor.matches(".*\\b(?:" + NEIN + ")\\b.*") || hin == bisher && altNein && !davor.contains("_") && w.length <= 3
					|| s.substring(m.end()).matches("(?: (?:will|möchte|mag|soll) \\w+)? nicht(?: sein| haben| bauen)?(?: ,.*| sondern.*| aber.*|)");
			int wert = nein ? 1 : m.group(3) != null ? 0 : davor.matches(".*\\b(?:" + BAU + "|will|möchte|soll\\w*|gesagt)\\b.*") || w[0].equals("_") ? 3 : 2;
			if (wert >= stark) {
				stark = wert;
				wahl = nein ? -hin : hin;
			}
			bisher = hin;
			altNein = nein;
			ende = m.end();
		}
		return wahl;
	}

	/** "nicht im Dorf", "weit weg vom Dorf". */
	static boolean ohneDorf(String s) {
		return s.matches(".*\\b(nicht|kein\\w*|ohne|weg)\\b( [a-zäöü]+){0,3} d[oö]rf.*");
	}

	/** Sieht er hier gerade ein Dorf (mindestens zwei Dorfbewohner) oder hat er sich in der Nähe eins gemerkt? */
	private static boolean dorfHier(Minecraft mc) {
		if (mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD && Notizen.naechster(mc, mc.player, 250, Notizen.DORF::equals, true) != null) {
			return true;
		}
		int n = 0;
		for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
			n += e instanceof net.minecraft.world.entity.npc.villager.Villager && e.isAlive() && e.distanceTo(mc.player) < 80 ? 1 : 0;
		}
		return n >= 2;
	}

	private static final List<String> ZAHLEN = List.of("null", "ein", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf");
	private static final String ZEIT = "\\b(\\d+(?:[.,]\\d+)?|(?:ein(?:e|er)? )?halbe|ein(?:e|er)?|" + String.join("|", ZAHLEN.subList(2, 13)) + ") ?(std|stunden?|h|minuten?|min)\\b";
	/** Zahlen, die kein Geld sind ("mit 4 Kisten", "50 Blöcke tief"). */
	private static final String KEIN_GELD = "\\b\\d+ ?(?:x ?\\d+|x\\b|(?:blöcken?|block|meter|doppelkisten|kisten?|truhen?|öfen|ofen|räumen?|raum|zimmern?|etagen?|stockwerken?|betten?|leuten?|spielern?|mal|tagen?|sekunden)\\b)";

	/** "du hast 5 Stunden Zeit" → 5, "30 Minuten" → 0.5, sonst -1. */
	private static double stunden(String s) {
		var t = java.util.regex.Pattern.compile(ZEIT).matcher(s);
		if (!t.find()) {
			return -1;
		}
		String z = t.group(1);
		double n = z.endsWith("halbe") ? 0.5 : z.startsWith("ein") ? 1 : ZAHLEN.contains(z) ? ZAHLEN.indexOf(z) : Double.parseDouble(z.replace(',', '.'));
		return t.group(2).startsWith("min") ? n / 60 : n;
	}

	/** "hundert Millionen" → "100 millionen", "eine Million" → "1 million": Geld in Worten. */
	private static String zahlWorte(String s) {
		var t = java.util.regex.Pattern.compile("\\b(?:(ein(?:e|er)?|" + String.join("|", ZAHLEN.subList(2, 13)) + "|zwanzig|fünfzig)|(ein|zwei|drei|fünf)?hundert) ?(?=(?:tausend|mio|mill|mrd|milliard))").matcher(s);
		return t.replaceAll(r -> {
			String e = r.group(1), h = r.group(2);
			return (e == null ? 100 * (h == null ? 1 : ZAHLEN.indexOf(h)) : e.equals("zwanzig") ? 20 : e.equals("fünfzig") ? 50 : e.startsWith("ein") ? 1 : ZAHLEN.indexOf(e)) + " ";
		});
	}

	private static String schluessel(Minecraft mc) {
		String w = Besucht.welt(mc);
		return w == null ? "?" : w;
	}

	private static String budget(Minecraft mc, double d) {
		Merk m = merk(mc);
		m.budget = d;
		fragt = false;
		speichern();
		mc.gui.hud.clearTitles();
		return d <= 0 ? "Okay, ich gebe nichts aus und mache alles selbst." : "Okay, ich gebe höchstens " + Markt.kurz(d) + " aus.";
	}

	/** Ist das der Schritt, bei dem /rtp ein Menü öffnen kann? */
	static boolean reist(HolBot.Schritt s) {
		return s instanceof Versteck || s instanceof Bestellung;
	}

	static void aus() {
		an = false;
		fragt = false;
		Griff.eilig = false;
	}

	// ------------------------------------------------------------------ Bauplan

	enum Teil {
		LUFT, DECKE, WAND, SAEULE, BODEN, BODEN2, LICHT, REGAL, PFEILER, KISTE, ENDER, WERKBANK, OFEN, ZAUBER, BETT, LATERNE, FACKEL, TEPPICH
	}

	/** Ein Block im Plan. {@code vx/vz}: von wo er hingestellt wird (Kisten zeigen dann zum Raum). */
	private record Zelle(int x, int h, int z, Teil teil, int phase, int vx, int vz) {
	}

	private static final Map<String, List<Zelle>> PLAENE = new HashMap<>();

	private static int radius(Merk m) {
		return m.art.contains("schoen") ? 3 : 2;
	}

	private static List<Zelle> plan(Merk m) {
		return PLAENE.computeIfAbsent(m.art, Stash::zeichnen);
	}

	private static List<Zelle> zeichnen(String art) {
		boolean schoen = art.contains("schoen");
		int r = schoen ? 3 : 2, hoch = schoen ? 4 : 3;
		List<Zelle> l = new ArrayList<>();
		for (int h = hoch; h >= 1; h--) {
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					l.add(new Zelle(x, h, z, Teil.LUFT, 0, 0, 0));
				}
			}
		}
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				boolean licht = schoen ? Math.abs(x) == 2 && Math.abs(z) == 2 : x == 0 && z == 0;
				l.add(new Zelle(x, hoch + 1, z, licht ? Teil.LICHT : Teil.DECKE, 1, 0, 0));
				l.add(new Zelle(x, 0, z, (x + z & 1) == 0 ? Teil.BODEN : Teil.BODEN2, 3, 0, 0));
			}
		}
		for (int s = 0; s < 4; s++) {
			for (int h = hoch; h >= 1; h--) {
				for (int i = -r; i <= r; i++) {
					int x = s == 0 ? i : s == 1 ? r + 1 : s == 2 ? -i : -r - 1, z = s == 0 ? -r - 1 : s == 1 ? i : s == 2 ? r + 1 : -i;
					boolean regal = schoen && s == 0 && Math.abs(i) <= 1 && h <= 3;
					l.add(new Zelle(x, h, z, regal ? Teil.REGAL : Math.abs(i) == r && !schoen ? Teil.SAEULE : Teil.WAND, 2, 0, 0));
				}
			}
		}
		if (schoen) {
			for (int h = 1; h <= hoch; h++) {
				for (int e = 0; e < 4; e++) {
					l.add(new Zelle(e < 2 ? -3 : 3, h, (e & 1) == 0 ? -3 : 3, Teil.PFEILER, 4, e < 2 ? -1 : 1, (e & 1) == 0 ? -1 : 1));
				}
			}
			for (int h = 1; h <= 2; h++) {
				for (int z : new int[] {-2, -1, 1, 2}) {
					l.add(new Zelle(-3, h, z, Teil.KISTE, 5, -1, z));
				}
			}
			l.add(new Zelle(-3, 1, 0, Teil.ENDER, 5, -1, 0));
			l.add(new Zelle(3, 1, -2, Teil.WERKBANK, 5, 1, -2));
			l.add(new Zelle(3, 1, -1, Teil.OFEN, 5, 1, -1));
			l.add(new Zelle(3, 1, 1, Teil.BETT, 5, 3, 0));
			l.add(new Zelle(0, 1, -2, Teil.ZAUBER, 5, 0, 0));
			l.add(new Zelle(0, 4, 0, Teil.LATERNE, 6, 1, 1));
			for (int x = -1; x <= 1; x++) {
				for (int z = 0; z <= 2; z++) {
					l.add(new Zelle(x, 1, z, Teil.TEPPICH, 7, x == 1 && z == 0 ? 0 : 1, x == 1 && z == 0 ? 2 : 0));
				}
			}
			for (int x : new int[] {-1, 1}) {
				l.add(new Zelle(x, 3, 3, Teil.FACKEL, 6, x, 1));
			}
		} else {
			for (int h = 1; h <= 2; h++) {
				for (int x : new int[] {-2, -1, 1, 2}) {
					l.add(new Zelle(x, h, -2, Teil.KISTE, 5, x, 0));
				}
				if (art.contains("sicher")) {
					for (int z : new int[] {1, 2}) {
						l.add(new Zelle(2, h, z, Teil.KISTE, 5, 0, z));
					}
				}
			}
			l.add(new Zelle(0, 1, -2, Teil.ENDER, 5, 0, 0));
			l.add(new Zelle(-2, 1, 1, Teil.WERKBANK, 5, 0, 1));
			l.add(new Zelle(-2, 1, 2, Teil.OFEN, 5, 0, 2));
			l.add(new Zelle(0, 3, 2, Teil.FACKEL, 6, 0, 0));
			l.add(new Zelle(-2, 3, 0, Teil.FACKEL, 6, 0, 0));
		}
		return l;
	}

	/** Womit ein Teil gebaut wird, das Schönste zuerst. Das Letzte macht er immer selbst aus dem Stein unten. */
	private static List<Item> stoffe(Merk m, Teil t) {
		boolean sicher = m.art.contains("sicher"), schoen = m.art.contains("schoen");
		return switch (t) {
			case WAND, DECKE -> sicher ? List.of(Items.OBSIDIAN, Items.DEEPSLATE_BRICKS, Items.COBBLED_DEEPSLATE)
					: schoen && t == Teil.DECKE ? List.of(Items.DARK_OAK_PLANKS, Items.SPRUCE_PLANKS, Items.OAK_PLANKS, Items.DEEPSLATE_BRICKS, Items.COBBLED_DEEPSLATE)
					: schoen ? List.of(Items.STONE_BRICKS, Items.DEEPSLATE_BRICKS, Items.COBBLED_DEEPSLATE) : List.of(Items.DEEPSLATE_BRICKS, Items.COBBLED_DEEPSLATE);
			case SAEULE -> sicher ? List.of(Items.CRYING_OBSIDIAN, Items.OBSIDIAN, Items.POLISHED_DEEPSLATE, Items.COBBLED_DEEPSLATE) : List.of(Items.POLISHED_DEEPSLATE, Items.COBBLED_DEEPSLATE);
			case PFEILER -> List.of(Items.DARK_OAK_LOG, Items.SPRUCE_LOG, Items.OAK_LOG, Items.POLISHED_DEEPSLATE, Items.COBBLED_DEEPSLATE);
			case BODEN -> sicher ? List.of(Items.OBSIDIAN, Items.POLISHED_DEEPSLATE, Items.COBBLED_DEEPSLATE) : List.of(Items.POLISHED_DEEPSLATE, Items.COBBLED_DEEPSLATE);
			case BODEN2 -> sicher ? List.of(Items.CRYING_OBSIDIAN, Items.DEEPSLATE_TILES, Items.COBBLED_DEEPSLATE) : List.of(Items.DEEPSLATE_TILES, Items.COBBLED_DEEPSLATE);
			case LICHT -> List.of(Items.SEA_LANTERN, Items.GLOWSTONE, Items.SHROOMLIGHT);
			case REGAL -> List.of(Items.BOOKSHELF);
			case KISTE -> List.of(Items.CHEST);
			case ENDER -> List.of(Items.ENDER_CHEST);
			case WERKBANK -> List.of(Items.CRAFTING_TABLE);
			case OFEN -> List.of(Items.FURNACE);
			case ZAUBER -> List.of(Items.ENCHANTING_TABLE);
			case LATERNE -> List.of(Items.LANTERN, Items.SOUL_LANTERN);
			case FACKEL -> List.of(Items.TORCH, Items.SOUL_TORCH);
			default -> List.of();
		};
	}

	private static boolean stoff(ItemStack s, Merk m, Teil t) {
		return switch (t) {
			case BETT -> s.is(ItemTags.BEDS);
			case TEPPICH -> s.is(ItemTags.WOOL_CARPETS);
			default -> stoffe(m, t).contains(s.getItem());
		};
	}

	private static boolean passt(BlockState b, Merk m, Teil t) {
		return switch (t) {
			case LUFT -> b.isAir() || b.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
			case BETT -> b.is(BlockTags.BEDS);
			case TEPPICH -> b.is(BlockTags.WOOL_CARPETS);
			case FACKEL -> b.is(net.minecraft.world.level.block.Blocks.TORCH) || b.is(net.minecraft.world.level.block.Blocks.WALL_TORCH) || b.is(net.minecraft.world.level.block.Blocks.SOUL_WALL_TORCH);
			case LICHT -> stoffe(m, t).contains(b.getBlock().asItem()) || stoffe(m, Teil.DECKE).contains(b.getBlock().asItem());
			case REGAL -> stoffe(m, t).contains(b.getBlock().asItem()) || stoffe(m, Teil.WAND).contains(b.getBlock().asItem());
			default -> stoffe(m, t).contains(b.getBlock().asItem());
		};
	}

	/** Schmuck, der nur hinkommt, wenn er ihn hat. */
	private static boolean kannFehlen(Teil t) {
		return t.ordinal() >= Teil.KISTE.ordinal() && t != Teil.FACKEL;
	}

	private static BlockPos welt(Merk m, Zelle z) {
		return new BlockPos(m.mitte[0] + z.x, m.mitte[1] + z.h, m.mitte[2] + z.z);
	}

	/** Was noch nicht so ist wie im Plan. */
	private static List<Zelle> offen(Merk m, LocalPlayer p) {
		List<Zelle> l = new ArrayList<>();
		Set<Long> moebel = new HashSet<>(), pfeiler = new HashSet<>();
		boolean licht = false;
		for (Zelle z : plan(m)) {
			if (z.teil == Teil.PFEILER) {
				pfeiler.add(BlockPos.asLong(z.x, z.h, z.z));
			}
			if (z.phase >= 4) {
				moebel.add(BlockPos.asLong(z.x, z.h, z.z));
				if (z.teil == Teil.BETT) {
					moebel.add(BlockPos.asLong(z.x, z.h, z.z + 1));
				}
			}
			licht |= z.teil == Teil.LICHT && stoffe(m, Teil.LICHT).contains(p.level().getBlockState(welt(m, z)).getBlock().asItem());
		}
		for (Zelle z : plan(m)) {
			BlockState b = p.level().getBlockState(welt(m, z));
			if (passt(b, m, z.teil)) {
				continue;
			}
			if (knapp && z.phase >= 1 && z.phase <= 3 && b.isCollisionShapeFullBlock(p.level(), welt(m, z))) {
				continue; // für mehr reicht es nicht, der Fels hält auch
			}
			if (z.teil == Teil.LUFT && moebel.contains(BlockPos.asLong(z.x, z.h, z.z)) && (b.hasBlockEntity() || moebelBlock(b, m)
					|| pfeiler.contains(BlockPos.asLong(z.x, z.h, z.z)) && passt(b, m, Teil.PFEILER))) {
				continue; // da steht schon ein Möbel
			}
			if (z.phase >= 1 && z.phase <= 3 && !Graben.offen(p.level(), welt(m, z)) && verdeckt(m, p, z, moebel)) {
				continue; // dahinter kommt er nicht mehr, und zu sehen ist es auch nicht
			}
			if (kannFehlen(z.teil) && Griff.zaehlen(p, s -> stoff(s, m, z.teil)) == 0 || z.teil == Teil.FACKEL && (licht || hat(p, Items.TORCH) + hat(p, Items.SOUL_TORCH) == 0)) {
				continue;
			}
			l.add(z);
		}
		return l;
	}

	/** Steht vor diesem Stück Wand, Decke oder Boden schon ein Möbel? */
	private static boolean verdeckt(Merk m, LocalPlayer p, Zelle z, Set<Long> moebel) {
		int r = radius(m), hoch = r == 3 ? 4 : 3;
		int x = Math.clamp(z.x, -r, r), y = Math.clamp(z.h, 1, hoch), k = Math.clamp(z.z, -r, r);
		if (!moebel.contains(BlockPos.asLong(x, y, k))) {
			return false;
		}
		BlockState b = p.level().getBlockState(new BlockPos(m.mitte[0] + x, m.mitte[1] + y, m.mitte[2] + k));
		return !b.is(BlockTags.WOOL_CARPETS) && (b.hasBlockEntity() || moebelBlock(b, m));
	}

	private static boolean moebelBlock(BlockState b, Merk m) {
		for (Teil t : new Teil[] {Teil.PFEILER, Teil.WERKBANK, Teil.LATERNE, Teil.BETT, Teil.TEPPICH, Teil.FACKEL}) {
			if (t == Teil.PFEILER ? stoffe(m, t).contains(b.getBlock().asItem()) && m.art.contains("schoen") && !b.is(net.minecraft.world.level.block.Blocks.COBBLED_DEEPSLATE) : passt(b, m, t)) {
				return true;
			}
		}
		return false;
	}

	private static Item item(String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
	}

	private static int hat(LocalPlayer p, Item i) {
		return Griff.zaehlen(p, s -> s.is(i));
	}

	/** Das Material für diesen Teil: einmal ausgesucht, dabei bleibt es, solange es reicht. */
	private static Item wahl(Merk m, LocalPlayer p, Teil t, int noetig) {
		String w = m.wahl.get(t.name());
		if (w != null) {
			return item(w);
		}
		List<Item> l = stoffe(m, t);
		for (Item i : l) {
			if (i == Items.COBBLED_DEEPSLATE && !HolBot.gesperrt(Minecraft.getInstance(), "Blöcke für die Base") && l.stream().anyMatch(SELBST::contains)) {
				break; // der hässliche nur, wenn er nichts Schöneres daraus machen kann
			}
			if (bestellt(m, i)) {
				return i; // kommt noch, solange nicht festlegen
			}
			if (hat(p, i) >= noetig) {
				m.wahl.put(t.name(), BuiltInRegistries.ITEM.getKey(i).toString());
				speichern();
				return i;
			}
		}
		// Sonst das Schönste, das er selbst machen kann
		return l.stream().filter(SELBST::contains).findFirst().orElse(null);
	}

	private static final Set<Item> SELBST = Set.of(Items.DEEPSLATE_BRICKS, Items.DEEPSLATE_TILES, Items.POLISHED_DEEPSLATE);

	/** Wie viel von jedem Teil noch fehlt. */
	private static Map<Teil, Integer> bedarf(Merk m, LocalPlayer p) {
		Map<Teil, Integer> n = new EnumMap<>(Teil.class);
		boolean da = m.mitte != null && m.unten && p.level().isLoaded(Haus.ort(m.mitte));
		for (Zelle z : plan(m)) {
			if (z.teil != Teil.LUFT && (!da || !passt(p.level().getBlockState(welt(m, z)), m, z.teil))) {
				n.merge(z.teil, 1, Integer::sum);
			}
		}
		return n;
	}

	/** Baut er gerade unten an der großen Stash? Dann läuft er nicht einfach in eine andere Gegend. */
	static boolean mittendrin(Minecraft mc) {
		if (!an || mc.level == null) {
			return false;
		}
		Merk m = merk(mc);
		return m.gross && m.unten && !m.fertig;
	}

	/** In der großen Halle kauft er Spitzhacken, und zum Schluss braucht er gar keine mehr. */
	static boolean ohneSteinpicken(Minecraft mc) {
		return mittendrin(mc) && (merk(mc).band >= 7 || merk(mc).budget > 0 && Markt.da(mc));
	}

	/** Behält er das für die Base (wirft es nicht weg)? */
	static boolean behalten(ItemStack s) {
		if (!an || Minecraft.getInstance().level == null) {
			return false;
		}
		Merk m = merk(Minecraft.getInstance());
		if (s.is(Items.COBBLED_DEEPSLATE) || m.gross && !m.fertig && Grossbau.material(s)) {
			return true;
		}
		for (Teil t : Teil.values()) {
			if (t != Teil.LUFT && stoff(s, m, t)) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ Planen

	static boolean planen(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return false;
		}
		Merk m = merk(mc);
		schuetzen(m);
		int essen = Griff.zaehlen(p, HolBot::istEssen), hunger = p.getFoodData().getFoodLevel();
		if (Markt.da(mc) && !m.unten) {
			if (m.budget < 0) {
				plan.add(new Object[] {"Fragen, was es kosten darf", (Runnable) () -> HolBot.schrittStarten("Fragen, was es kosten darf", new Fragen())});
				return true;
			}
			if (m.budget > 0 && !m.gross && einkaeufe > 0 && bestellungen < 4 && Markt.bestellen(mc) != null && !HolBot.gesperrt(mc, "Bestellen")) {
				Object[] b = zuBestellen(m, p);
				if (b != null) {
					Item i = (Item) b[0];
					int n = (Integer) b[1];
					double stueck = Math.floor(Math.min(Einkauf.richtwert(i), m.budget * 0.2 / n) * 100) / 100;
					plan.add(new Object[] {"Bestellen", (Runnable) () -> {
						bestellungen++;
						HolBot.schrittStarten("Bestellen", Bestellung.anlegen(i, n, stueck, d -> {
							m.budget -= d;
							m.ausgegeben += d;
							Bestellung.Offen o = new Bestellung.Offen();
							o.item = BuiltInRegistries.ITEM.getKey(i).toString();
							o.anzahl = n;
							o.um = System.currentTimeMillis();
							m.bestellt.add(o);
							speichern();
						}));
					}});
					return true;
				}
			}
			if (m.budget > 0 && einkaeufe < 2) {
				List<Einkauf.Wunsch> l = einkaufsliste(m, p);
				if (!l.isEmpty()) {
					plan.add(new Object[] {"Einkaufen", (Runnable) () -> {
						einkaeufe++;
						HolBot.schrittStarten("Einkaufen", new Einkauf(l, m.budget, d -> {
							m.budget -= d;
							m.ausgegeben += d;
							speichern();
						}));
					}});
					return true;
				}
			}
		}
		if (m.gross && !m.unten && !m.eingeteilt && m.budget > 0 && Markt.da(mc) && einkaeufe > 0) {
			List<Item> sehen = Markt.auktion(mc) == null ? List.of() : Grossbau.nachsehen((ClientLevel) p.level());
			if (!sehen.isEmpty() && !umgesehen) {
				plan.add(new Object[] {"Preise ansehen", (Runnable) () -> {
					umgesehen = true;
					HolBot.schrittStarten("Preise ansehen", Einkauf.umsehen(sehen));
				}});
				return true;
			}
			m.eingeteilt = true; // die Preise hat er beim ersten Einkauf gesehen
			String s = Grossbau.einteilen((ClientLevel) p.level(), m);
			speichern();
			if (s != null) {
				HolBot.melden(s, true);
			}
			if (!m.gross) {
				einkaeufe = 0; // für die kleine braucht er andere Sachen
			}
		}
		if (essen == 0 && (hunger <= 14 || p.getHealth() <= 12 && hunger < 18) || essen < 3 && !m.unten) {
			plan.add(new Object[] {"Essen", "jagen 4"});
		}
		if (m.gross && m.unten && !m.fertig && HolBot.stufe(p, "_pickaxe") < 2 && Grossbau.neuAusruesten(mc, p, m, plan)) {
			return true; // gestorben: mit Geld ist das schneller als Holz und Stein
		}
		if (HolBot.stufe(p, "_pickaxe") < 2 && !m.fertig) {
			return m.unten && !plan.isEmpty(); // erst eine richtige Spitzhacke
		}
		if (!m.unten) {
			vorher(mc, p, m, plan);
			if (!plan.isEmpty()) {
				return true;
			}
			if (m.weit && p.isInWater() && !HolBot.unterErde(p) && !HolBot.gesperrt(mc, "An Land gehen")) {
				plan.add(new Object[] {"An Land gehen", (Runnable) () -> HolBot.schrittStarten("An Land gehen", new EndSchritte.AnLand())});
			} else if (!m.platz || !HolBot.unterErde(p) && Versteck.seeOderEis((ClientLevel) p.level(), p.blockPosition())) { // beim Umziehen aufs Eis geraten
				plan.add(new Object[] {"Versteck suchen", (Runnable) () -> HolBot.schrittStarten("Versteck suchen", new Versteck())});
			} else if (m.gross && m.wegVon != null && wegGeht(m, p)) {
				BlockPos hin = Grossbau.wegVomSee(p, m);
				plan.add(new Object[] {"Zum trockenen Platz graben", (Runnable) () -> HolBot.geheZu(hin, 6, "Zum trockenen Platz graben")});
			} else {
				plan.add(new Object[] {"Eingraben", (Runnable) () -> {
					abstiege++;
					HolBot.schrittStarten("Eingraben", new Abstieg());
				}});
			}
			return true;
		}
		BlockPos o = Haus.ort(m.mitte);
		if (!p.blockPosition().closerThan(o, m.gross ? 34 : 24) || !p.level().isLoaded(o)) {
			if (m.gross && Grossbau.neuAusruesten(mc, p, m, plan)) {
				return true;
			}
			BlockPos hin = o.above(m.gross ? Grossbau.hoehe(m) : 1);
			plan.add(new Object[] {"Zurück zur Base", (Runnable) () -> HolBot.geheZu(hin, 1.5, "zur Base")});
			return true;
		}
		if (m.gross) {
			Grossbau.planen(mc, p, m, plan);
			return true;
		}
		bauen(mc, p, m, plan);
		return true;
	}

	/** Was er von oben mitnehmen muss, weil es das unten nicht gibt. */
	private static void vorher(Minecraft mc, LocalPlayer p, Merk m, List<Object[]> plan) {
		if (m.gross && Einkauf.NICHT_DA.contains(Items.CRAFTING_TABLE) && !Werkbank.hat(p, s -> s.is(Items.CRAFTING_TABLE)) && Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) == 0
				&& !HolBot.gesperrt(mc, "Holz für die Werkbank")) {
			plan.add(new Object[] {"Holz für die Werkbank", "holz 2"}); // unten gibt es kein Holz
			return;
		}
		if (m.gross && (m.budget > 0 && Markt.da(mc) || Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) >= 3)) {
			return; // das Material kauft er Stück für Stück, wenn er unten ist
		}
		int bretter = Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + Griff.zaehlen(p, s -> s.is(ItemTags.PLANKS));
		int kisten = Math.max(0, bedarf(m, p).getOrDefault(Teil.KISTE, 0) - hat(p, Items.CHEST));
		int holz = kisten * 8 + (Werkbank.hat(p, s -> s.is(Items.CRAFTING_TABLE)) ? 0 : 4) + 8;
		boolean licht = hat(p, Items.TORCH) >= 6;
		for (Item i : stoffe(m, Teil.LICHT)) {
			licht |= hat(p, i) >= 4;
		}
		if (!licht && kohle(p) == 0) {
			holz += 12; // brennt er unten zu Holzkohle, statt oben lange nach Kohle zu suchen
		}
		if (bretter < holz && !HolBot.gesperrt(mc, "Holz für die Base")) {
			plan.add(new Object[] {"Holz für die Base", "holz " + ((holz + 3) / 4)});
		}
		if (!licht && kohle(p) >= 2) {
			plan.add(new Object[] {"Fackeln für die Base", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.TORCH, 8)), "Fackeln")});
		}
	}

	private static int kohle(LocalPlayer p) {
		return hat(p, Items.COAL) + hat(p, Items.CHARCOAL);
	}

	private static final Teil[] BLOECKE = {Teil.WAND, Teil.DECKE, Teil.BODEN, Teil.BODEN2, Teil.SAEULE, Teil.PFEILER, Teil.LICHT};

	private static boolean bestellt(Merk m, Item i) {
		String id = BuiltInRegistries.ITEM.getKey(i).toString();
		return m.bestellt.stream().anyMatch(o -> o.item.equals(id));
	}

	/** Das Schönste gab es nirgends zu kaufen: das bestellt er bei den anderen Spielern. {Item, Anzahl} oder null. */
	private static Object[] zuBestellen(Merk m, LocalPlayer p) {
		Map<Teil, Integer> n = bedarf(m, p);
		Map<Item, Integer> summe = new HashMap<>();
		for (Teil t : BLOECKE) {
			int k = n.getOrDefault(t, 0);
			if (k > 0) {
				summe.merge(stoffe(m, t).get(0), k, Integer::sum);
			}
		}
		for (Map.Entry<Item, Integer> e : summe.entrySet()) {
			Item i = e.getKey();
			int fehlt = e.getValue() - hat(p, i);
			if (Einkauf.NICHT_DA.contains(i) && !bestellt(m, i) && fehlt > 0) {
				return new Object[] {i, fehlt};
			}
		}
		return null;
	}

	/** Unten angekommen: Ist bestelltes Material da? Er wartet höchstens zehn Minuten, dann nimmt er selbst gemachtes. true = kümmert sich darum. */
	private static boolean abholen(Minecraft mc, LocalPlayer p, Merk m, List<Object[]> plan) {
		Map<Teil, Integer> n = bedarf(m, p);
		m.bestellt.removeIf(o -> {
			Item i = item(o.item);
			int k = 0;
			for (Teil t : BLOECKE) {
				k += stoffe(m, t).get(0) == i ? n.getOrDefault(t, 0) : 0;
			}
			return hat(p, i) >= k || System.currentTimeMillis() - o.um > 1000L * 60 * 10;
		});
		if (m.bestellt.isEmpty() || Markt.bestellen(mc) == null) {
			return false;
		}
		if (System.currentTimeMillis() - nachgesehen > 40000) {
			nachgesehen = System.currentTimeMillis();
			vorabFertig = false;
			Bestellung.Offen o = m.bestellt.remove(0);
			m.bestellt.add(o); // nächstes Mal ist die andere dran
			plan.add(new Object[] {"Bestellung abholen", (Runnable) () -> HolBot.schrittStarten("Bestellung abholen", Bestellung.abholen(item(o.item), o.anzahl))});
		} else if (!vorabFertig && offen(m, p).stream().anyMatch(z -> gehtSchon(m, z)) && !HolBot.gesperrt(mc, "Base ausbauen")) {
			// Solange die Bestellung läuft, baut er schon alles, wofür er sie nicht braucht
			plan.add(new Object[] {"Base ausbauen", (Runnable) () -> HolBot.schrittStarten("Base ausbauen", new Bauen(false))});
		} else {
			plan.add(new Object[] {"Auf die Bestellung warten", (Runnable) () -> HolBot.schrittStarten("Auf die Bestellung warten", new Warten())});
		}
		return true;
	}

	/** Braucht dieser Teil nichts von dem, was noch bestellt ist? */
	private static boolean gehtSchon(Merk m, Zelle z) {
		return m.bestellt.isEmpty() || z.phase < 4 && (z.teil == Teil.LUFT || !bestellt(m, stoffe(m, z.teil).get(0)));
	}

	private static final class Warten implements HolBot.Schritt {
		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			HolBot.tastenLos(mc);
			return System.currentTimeMillis() - nachgesehen > 40000 ? "Ich sehe nach, ob etwas da ist." : null;
		}

		@Override
		public String was() {
			return "wartet auf seine Bestellung";
		}
	}

	private static List<Einkauf.Wunsch> einkaufsliste(Merk m, LocalPlayer p) {
		List<Einkauf.Wunsch> l = new ArrayList<>();
		if (HolBot.stufe(p, "_pickaxe") < 4) {
			wunsch(l, p, m, Items.DIAMOND_PICKAXE, 1, 0.15);
		}
		if (Griff.zaehlen(p, HolBot::istEssen) < 8) {
			Item e = Einkauf.NICHT_DA.contains(Items.COOKED_BEEF) ? Items.GOLDEN_CARROT : Items.COOKED_BEEF;
			wunsch(l, p, m, e, 16, 0.05);
		}
		if (m.gross) {
			wunsch(l, p, m, Items.CRAFTING_TABLE, 1, 0.02);
			Grossbau.ruestung(p, m, l);
			return l;
		}
		Map<Teil, Integer> n = bedarf(m, p);
		Map<Item, Integer> zusammen = new HashMap<>();
		Set<Item> folge = new java.util.LinkedHashSet<>();
		for (Teil t : new Teil[] {Teil.LICHT, Teil.WAND, Teil.DECKE, Teil.BODEN, Teil.BODEN2, Teil.SAEULE, Teil.PFEILER, Teil.KISTE, Teil.ENDER, Teil.REGAL, Teil.LATERNE, Teil.ZAUBER, Teil.OFEN}) {
			int k = n.getOrDefault(t, 0);
			if (k == 0) {
				continue;
			}
			// Das Beste, das es hier noch geben könnte; ist schon genug von irgendetwas da, reicht das
			List<Item> s = stoffe(m, t);
			if (bestellt(m, s.get(0))) {
				continue; // kommt noch
			}
			if (s.stream().anyMatch(i -> hat(p, i) >= k + zusammen.getOrDefault(i, 0))) {
				s.stream().filter(i -> hat(p, i) >= k + zusammen.getOrDefault(i, 0)).findFirst().ifPresent(i -> zusammen.merge(i, k, Integer::sum));
				continue;
			}
			for (Item i : s) {
				if (!Einkauf.NICHT_DA.contains(i) && i != Items.COBBLED_DEEPSLATE) {
					zusammen.merge(i, k, Integer::sum);
					folge.add(i);
					break;
				}
			}
		}
		for (Item i : folge) {
			wunsch(l, p, m, i, zusammen.get(i) + (zusammen.get(i) > 20 ? 4 : i.getDefaultInstance().is(ItemTags.LOGS) ? 2 : 0), 0.3);
		}
		if (n.containsKey(Teil.BETT) && !Werkbank.hat(p, s -> s.is(ItemTags.BEDS))) {
			wunsch(l, p, m, item("minecraft:white_bed"), 1, 0.05);
		}
		if (n.containsKey(Teil.TEPPICH) && Griff.zaehlen(p, s -> s.is(ItemTags.WOOL_CARPETS)) < 9) {
			wunsch(l, p, m, item("minecraft:red_carpet"), 9, 0.05);
		}
		return l;
	}

	private static void wunsch(List<Einkauf.Wunsch> l, LocalPlayer p, Merk m, Item i, int n, double anteil) {
		if (hat(p, i) < n && !Einkauf.NICHT_DA.contains(i)) {
			l.add(new Einkauf.Wunsch(i, n, m.budget * anteil));
		}
	}

	/** So viele Blöcke halten seine Spitzhacken zusammen noch aus. */
	private static int hackt(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			n += s.is(ItemTags.PICKAXES) ? s.getMaxDamage() - s.getDamageValue() : 0;
		}
		return n;
	}

	/** Unten: graben, Blöcke machen, auskleiden, einrichten. */
	private static void bauen(Minecraft mc, LocalPlayer p, Merk m, List<Object[]> plan) {
		List<Zelle> offen = offen(m, p);
		boolean graben = offen.stream().anyMatch(z -> z.phase == 0);
		long hacken = offen.stream().filter(z -> z.phase < 4).count();
		if (hacken > 8 && hackt(p) < hacken + 10 && !HolBot.gesperrt(mc, "Ersatz-Spitzhacken")
				&& Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + Griff.zaehlen(p, s -> s.is(ItemTags.PLANKS)) >= 4
				&& Griff.zaehlen(p, s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) >= 6) {
			plan.add(new Object[] {"Ersatz-Spitzhacken", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.STONE_PICKAXE, hat(p, Items.STONE_PICKAXE) + 2)), "Ersatz-Spitzhacken")});
			return;
		}
		if (graben && !HolBot.gesperrt(mc, "Raum graben")) {
			plan.add(new Object[] {"Raum graben", (Runnable) () -> HolBot.schrittStarten("Raum graben", new Bauen(true))});
			return;
		}
		if (abholen(mc, p, m, plan)) {
			return;
		}
		List<CraftPlan.Wunsch> w = new ArrayList<>();
		Map<Item, Integer> noetig = new HashMap<>();
		boolean dunkel = bedarf(m, p).containsKey(Teil.FACKEL) && hat(p, Items.TORCH) == 0 && plan(m).stream()
				.noneMatch(z -> z.teil == Teil.LICHT && (hat(p, stoffe(m, Teil.LICHT).get(0)) > 0 || stoffe(m, Teil.LICHT).contains(p.level().getBlockState(welt(m, z)).getBlock().asItem())));
		for (Map.Entry<Teil, Integer> e : bedarf(m, p).entrySet()) {
			Teil t = e.getKey();
			if (t == Teil.WERKBANK || t == Teil.OFEN || t == Teil.KISTE || t == Teil.FACKEL) {
				Item i = stoffe(m, t).get(0);
				int holz = Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + Griff.zaehlen(p, s -> s.is(ItemTags.PLANKS)) - (t != Teil.FACKEL && dunkel && kohle(p) == 0 ? 12 : 0);
				int geht = t == Teil.KISTE ? Math.min(e.getValue(), hat(p, i) + Math.max(0, holz) / 8) : t == Teil.FACKEL ? hat(p, Items.COAL) + hat(p, Items.CHARCOAL) > 0 && holz > 1 ? 4 : 0 : t == Teil.WERKBANK && holz < 4 ? 0 : 1;
				if (geht > hat(p, i)) {
					w.add(new CraftPlan.Wunsch(i, geht));
				}
			} else if (!kannFehlen(t) && t != Teil.LICHT && t != Teil.REGAL) {
				Item i = wahl(m, p, t, e.getValue());
				if (i != null) {
					noetig.merge(i, e.getValue(), Integer::sum);
				}
			}
		}
		// Vier rohe Blöcke werden vier geschliffene, daraus Ziegel, daraus Fliesen
		int roh = hat(p, Items.COBBLED_DEEPSLATE) - (w.stream().anyMatch(x -> x.item() == Items.FURNACE) ? 8 : 0);
		for (Item i : new Item[] {Items.POLISHED_DEEPSLATE, Items.DEEPSLATE_BRICKS, Items.DEEPSLATE_TILES}) {
			int fehlt = noetig.getOrDefault(i, 0) - hat(p, i);
			int machen = Math.min((fehlt + 3) / 4 * 4, Math.max(0, roh) / 4 * 4);
			if (fehlt > 0 && machen > 0 && (hat(p, i) < 8 || fehlt <= machen)) {
				w.add(new CraftPlan.Wunsch(i, hat(p, i) + machen));
				roh -= machen;
			}
		}
		if (!w.isEmpty() && !HolBot.gesperrt(mc, "Blöcke für die Base")) {
			plan.add(new Object[] {"Blöcke für die Base", (Runnable) () -> HolBot.herstellen(w, "Blöcke für die Base")});
			return;
		}
		if (!offen.isEmpty() && runden < 4 && !HolBot.gesperrt(mc, "Base ausbauen")) {
			plan.add(new Object[] {"Base ausbauen", (Runnable) () -> HolBot.schrittStarten("Base ausbauen", new Bauen(false))});
			return;
		}
		if (dunkel && kohle(p) == 0 && Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) >= 3 && !HolBot.gesperrt(mc, "Holzkohle brennen")) {
			plan.add(new Object[] {"Holzkohle brennen", (Runnable) () -> {
				Ofen.holzkohle = 2;
				HolBot.schmelzenMitOfen(p);
			}});
			return;
		}
		if (offen.stream().anyMatch(z -> z.teil == Teil.FACKEL) && !HolBot.gesperrt(mc, "Fackeln anbringen")) {
			plan.add(new Object[] {"Fackeln anbringen", (Runnable) () -> HolBot.schrittStarten("Fackeln anbringen", new Bauen(false))});
			return;
		}
		plan.add(new Object[] {"Fertig", (Runnable) () -> HolBot.schrittStarten("Fertig", new Fertig(offen.size(), offen.size()))});
	}

	// ------------------------------------------------------------------ Fragen

	/** Große Schrift auf dem Bildschirm, nichts im Chat. */
	private static final class Fragen implements HolBot.Schritt {
		private int ticks;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			HolBot.tastenLos(mc);
			if (m.budget >= 0) {
				return "Budget: " + Markt.kurz(m.budget) + ".";
			}
			if (ticks == 0 && Markt.geld(mc) < 0) {
				Markt.geldFragen(mc);
			}
			fragt = true;
			if (ticks++ % (20 * 20) == 25) {
				double g = Markt.geld(mc);
				mc.gui.hud.setTimes(8, 20 * 7, 15);
				mc.gui.hud.setSubtitle(Component.literal("Sag zum Beispiel: !hol 100 Mio"));
				mc.gui.hud.setTitle(Component.literal("Budget?"));
				p.sendOverlayMessage(Component.literal("Wie viel darf ich ausgeben?" + (g >= 0 ? " Du hast " + Markt.kurz(g) + "." : "")));
				p.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6F, 1F);
			}
			if (ticks > 20 * 60 * 3) {
				budget(mc, 0);
				return "Ohne Antwort gebe ich nichts aus und mache alles selbst.";
			}
			return null;
		}

		@Override
		public String was() {
			return "fragt, wie viel er ausgeben darf (!hol 100 Mio)";
		}
	}

	// ------------------------------------------------------------------ Weit weg

	private static final class Versteck implements HolBot.Schritt {
		private int ticks, wartet, legs, probiert;
		private Vec3 vorher;
		private float richtung = Float.NaN;
		private boolean gesendet, geklickt;
		private Vec3 start;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60 * 8) {
				return "!Ich finde keinen guten Platz für das Versteck.";
			}
			if (start == null) {
				start = p.position();
			}
			if (!m.weit) {
				String rtp = Markt.befehl(mc, "rtp", "wild", "randomtp");
				if (rtp != null && probiert < 2) {
					teleport(mc, p, m, rtp);
					return null;
				}
				if (p.position().subtract(start).horizontalDistance() > 300 || legs > 10) {
					m.weit = true;
					speichern();
				} else if (!Reise.unterwegs()) {
					if (Float.isNaN(richtung) || legs > 0 && legs % 3 == 0) {
						// Weg von der Mitte der Welt, dort ist am meisten los
						Vec3 weg = p.position().horizontalDistance() < 50 ? Vec3.directionFromRotation(0, (float) Mensch.zufall(0, 360)) : new Vec3(p.getX(), 0, p.getZ());
						richtung = (float) Math.toDegrees(Math.atan2(-weg.x, weg.z)) + (float) Mensch.zufall(-50, 50);
					}
					Vec3 z = p.position().add(Vec3.directionFromRotation(0, richtung).scale(70));
					legs++;
					Reise.zuXZ((int) z.x, (int) z.z, 10);
				} else if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					Reise.stopp();
				}
				return null;
			}
			// Ein trockener Platz: von hier geht es hinunter
			if (Reise.unterwegs()) {
				if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					Reise.stopp();
				}
				return null;
			}
			HolBot.tastenLos(mc);
			BlockPos hier = p.blockPosition();
			// Auf See oder auf einem Eisberg: da ist unten nur Wasser. Land in Sicht? Sonst noch einmal teleportieren, zur Not immer in eine Richtung weiter
			if (seeOderEis(level, hier) && trocken(level, hier) == null && ++seeMal < 40) {
				String rtp = Markt.befehl(mc, "rtp", "wild", "randomtp");
				if (rtp != null && nochmal < 4) {
					nochmal++;
					m.weit = false;
					gesendet = false;
					geklickt = false;
					vorher = null;
					wartet = 0;
					start = p.position();
					return null;
				}
				if (Float.isNaN(richtung)) {
					richtung = (float) Mensch.zufall(0, 360);
				}
				Vec3 z = p.position().add(Vec3.directionFromRotation(0, richtung).scale(60));
				Reise.zuXZ((int) z.x, (int) z.z, 10);
				return null;
			}
			if (p.isInWater()) {
				BlockPos t = probiert < 14 ? trocken(level, hier) : null;
				if (t == null) {
					return "Hier ist Wasser, erst an Land.";
				}
				probiert++;
				WAR.add(t);
				Reise.zuXZ(t.getX(), t.getZ(), 2);
				return null;
			}
			boolean nass = seeOderEis(level, hier);
			for (BlockPos b : BlockPos.betweenClosed(hier.offset(-3, -3, -3), hier.offset(3, 1, 3))) {
				nass |= !level.getFluidState(b).isEmpty();
			}
			if (nass && ++probiert < 14) {
				BlockPos t = trocken(level, hier);
				Vec3 z = t != null ? Vec3.atBottomCenterOf(t) : p.position().add(Vec3.directionFromRotation(0, (float) Mensch.zufall(0, 360)).scale(50));
				if (t != null) {
					WAR.add(t);
				}
				Reise.zuXZ((int) Math.floor(z.x), (int) Math.floor(z.z), t != null ? 2 : 4);
				return null;
			}
			m.platz = true;
			speichern();
			return "Platz gefunden. Hier grabe ich mich ein.";
		}

		private int seeMal, nochmal;

		/** Steht er im Meer, auf einer Eisscholle oder auf einem Eisberg? */
		private static boolean seeOderEis(ClientLevel level, BlockPos b) {
			if (level.getBiome(b).is(net.minecraft.tags.BiomeTags.IS_OCEAN)) {
				return true;
			}
			for (int i = 1; i <= 3; i++) {
				if (level.getBlockState(b.below(i)).is(net.minecraft.tags.BlockTags.ICE)) {
					return true;
				}
			}
			return false;
		}

		private static final Set<BlockPos> WAR = new java.util.HashSet<>();

		/** Das nächste Stück Land, um das herum kein Wasser zu sehen ist (oder null). */
		private static BlockPos trocken(ClientLevel level, BlockPos hier) {
			for (int r = 6; r <= 120; r += 6) {
				BlockPos beste = null;
				for (int x = -r; x <= r; x += 6) {
					for (int z = -r; z <= r; z += Math.abs(x) == r ? 6 : 2 * r) {
						BlockPos b = boden(level, hier.getX() + x, hier.getZ() + z);
						if (b == null || WAR.stream().anyMatch(w -> Math.abs(w.getX() - b.getX()) < 8 && Math.abs(w.getZ() - b.getZ()) < 8)) {
							continue;
						}
						boolean gut = true;
						for (int dx = -5; dx <= 5 && gut; dx++) {
							for (int dz = -5; dz <= 5 && gut; dz++) {
								BlockPos n = boden(level, b.getX() + dx, b.getZ() + dz);
								gut = n != null && Math.abs(n.getY() - b.getY()) < 6;
							}
						}
						if (gut && (beste == null || b.distSqr(hier) < beste.distSqr(hier))) {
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

		/** Die Oberfläche dort, null bei Wasser oder nicht geladen. */
		private static BlockPos boden(ClientLevel level, int x, int z) {
			if (!level.hasChunk(x >> 4, z >> 4)) {
				return null;
			}
			BlockPos b = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			return level.getFluidState(b.below()).isEmpty() && level.getFluidState(b).isEmpty() && !seeOderEis(level, b) ? b : null;
		}

		/** /rtp wie ein Spieler: Welt anklicken, wenn gefragt wird, und stillstehen, bis es losgeht. */
		private void teleport(Minecraft mc, LocalPlayer p, Merk m, String rtp) {
			Reise.stopp();
			HolBot.tastenLos(mc);
			if (vorher != null && p.position().distanceTo(vorher) > 60) {
				Markt.zu(mc, p);
				if ((p.onGround() || p.isInWater()) && ++wartet > 40) { // die Welt drumherum laden lassen
					m.weit = true;
					speichern();
				}
				return;
			}
			if (!gesendet) {
				// Ein altes Menü (z. B. von der Bestellung) kann noch nachkommen: erst zu und kurz abwarten
				if (Markt.offen(mc, p)) {
					Markt.zu(mc, p);
					wartet = 0;
				}
				if (++wartet < 15) {
					return;
				}
				gesendet = true;
				geklickt = false;
				vorher = p.position();
				wartet = 0;
				mc.getConnection().sendCommand(rtp);
				return;
			}
			if (Markt.offen(mc, p) && !geklickt && ++wartet > 12 && wartet < 20 * 12) {
				var l = Markt.plaetze(p);
				var s = l.stream().filter(x -> Markt.name(x.getItem()).matches(".*(overworld|oberwelt|world|random).*") || x.getItem().is(Items.GRASS_BLOCK)).findFirst()
						.orElse(null);
				if (s != null) {
					Markt.klick(mc, p, s.index);
					geklickt = true;
					wartet = 0;
				}
				return;
			}
			if (++wartet > 20 * 25) {
				Markt.zu(mc, p);
				gesendet = false;
				vorher = null;
				probiert++;
			}
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "sucht ein gutes Versteck";
		}
	}

	// ------------------------------------------------------------------ Hinunter

	/** Nach unten graben und den Eingang hinter sich zumachen. */
	/** So tief gräbt er sich ein. Bei der großen Halle steht er dann ganz oben unter der Kuppel. */
	private static int ziel(Merk m, ClientLevel level) {
		return Math.max(m.gross ? -20 : m.art.contains("sicher") ? -36 : -18, level.getMinY() + (m.gross ? 34 : 9));
	}

	static HolBot.Schritt fertig(int offen, int zuSehen) {
		return new Fertig(offen, zuSehen);
	}

	/** Ist er vom See noch nicht weit genug weg? Klappt der Weg dreimal nicht, sucht er sich oben einen neuen Platz. */
	private static boolean wegGeht(Merk m, LocalPlayer p) {
		int weit = Math.max(Math.abs(m.wegVon[0] - p.getBlockX()) - 45, Math.abs(m.wegVon[2] - p.getBlockZ()) - 55);
		if (weit >= -7) {
			m.wegVon = null;
			wegVersuche = 0;
			speichern();
			return false;
		}
		if (++wegVersuche > 3) {
			wegVersuche = 0;
			m.wegVon = null;
			m.platz = false;
			m.zu = false;
			speichern();
			return false;
		}
		return true;
	}

	private static int wegVersuche;

	private static final class Abstieg implements HolBot.Schritt {
		private int ticks, ohneWeg, siegel, tunnel;
		private int oben = Integer.MIN_VALUE;
		private final Map<Long, Integer> hoehe = new HashMap<>();
		private final List<BlockPos> loecher = new ArrayList<>();

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60 * 9) {
				return "!Das Eingraben dauert zu lange.";
			}
			if (HolBot.stufe(p, "_pickaxe") < 1 && (m.zu || siegel == 0) && ticks > 40 && p.onGround()) {
				abstiege = 0;
				return "Meine Spitzhacke ist kaputt, ich mache mir erst eine neue.";
			}
			int px = p.getBlockX(), pz = p.getBlockZ();
			if (oben == Integer.MIN_VALUE) {
				Graben.vorsichtig = false;
				Graben.starten(p, ziel(m, level));
				oben = HolBot.unterErde(p) ? -1000 : p.getBlockY(); // schon unter der Erde: einfach weiter
				for (int x = -10; x <= 10; x++) {
					for (int z = -10; z <= 10; z++) {
						hoehe.put(BlockPos.asLong(px + x, 0, pz + z), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px + x, pz + z) - 1);
					}
				}
			}
			if (!m.zu && (siegel > 0 || p.getY() < oben - 3.5) && oben != -1000 && p.onGround()) {
				if (siegel++ == 0) {
					HolBot.tastenLos(mc);
					Sicht.loslassen(mc);
					for (Map.Entry<Long, Integer> e : hoehe.entrySet()) {
						BlockPos b = new BlockPos(BlockPos.getX(e.getKey()), e.getValue(), BlockPos.getZ(e.getKey()));
						if (level.getBlockState(b).isAir() && b.getY() > p.getY()) {
							loecher.add(b);
						}
					}
				}
				loecher.removeIf(b -> !level.getBlockState(b).isAir());
				if (!loecher.isEmpty() && siegel < 20 * 40) {
					zumachen(mc, p, level);
					return null;
				}
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("BASE Eingang zu: noch offen {} nach {} Ticks", loecher, siegel);
				}
				m.zu = loecher.isEmpty();
				oben = -1000;
				speichern();
				Griff.eilig = false;
				Reise.stopp();
				Graben.neuPlanen();
				return null;
			}
			String r = Graben.tick(mc, p, false);
			if (r == null) {
				return null;
			}
			Sicht.loslassen(mc);
			HolBot.tastenLos(mc);
			if (r.equals("TIEFE") && m.gross) {
				// Hier oben fängt er an, die Halle liegt unter ihm
				BlockPos o = p.blockPosition().below(Grossbau.OBEN);
				m.mitte = new int[] {o.getX(), o.getY(), o.getZ()};
				m.unten = true;
				m.band = 0;
				speichern();
				return "Tief genug, ab hier baue ich nach unten.";
			}
			if (r.equals("TIEFE")) {
				// Der Raum liegt vor ihm, die Treppe hinter ihm bleibt draußen
				BlockPos von = Haus.ort(m.wegVon);
				if (von != null && Math.max(Math.abs(von.getX() - p.getBlockX()), Math.abs(von.getZ() - p.getBlockZ())) < 16 && tunnel < 20 * 90) {
					r = Graben.tick(mc, p, true); // geheimer Gang weg von der Höhle
					tunnel++;
					if (r != null) {
						tunnel += 200;
						Graben.starten(p, p.getBlockY());
					}
					return null;
				}
				m.wegVon = null;
				BlockPos mitte = p.blockPosition().below().relative(p.getDirection(), radius(m));
				m.mitte = new int[] {mitte.getX(), mitte.getY(), mitte.getZ()};
				m.unten = true;
				speichern();
				return "Unten angekommen.";
			}
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("BASE Graben: {}", r);
			}
			if (++ohneWeg > 5) {
				if (abstiege > 2) {
					m.platz = false; // hier kommt er nicht hinunter: anderer Platz
					m.zu = false;
					abstiege = 0;
					speichern();
				}
				return "!Hier komme ich nicht tief genug hinunter.";
			}
			Graben.starten(p, ziel(m, level));
			return null;
		}

		private void zumachen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			// Das am weitesten entfernte Loch zuerst, das nächste zuletzt
			BlockPos b = loecher.stream().max(Comparator.comparingDouble(x -> x.distSqr(p.blockPosition()))).orElseThrow();
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 4.2) {
				if (!Reise.unterwegs()) {
					Reise.zu(b.below(3), 1.6);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					Reise.stopp();
					loecher.remove(b);
				}
				return;
			}
			Reise.stopp();
			Griff.eilig = true;
			boolean erde = Werkbank.hat(p, s -> s.is(Items.DIRT) || s.is(Items.GRASS_BLOCK));
			int r = Griff.setzen(mc, p, b, s -> erde ? s.is(Items.DIRT) || s.is(Items.GRASS_BLOCK) : Werkbank.bauBlock(s));
			if (r == Griff.FEHLT || r == Griff.GEHT_NICHT) {
				loecher.remove(b);
			}
		}

		@Override
		public void unterbrochen() {
			Griff.eilig = false;
			Reise.stopp();
		}

		@Override
		public String was() {
			return siegel > 0 && oben != -1000 ? "macht den Eingang zu" : "gräbt sich zum Versteck hinunter (Höhe " + Minecraft.getInstance().player.getBlockY() + ")";
		}
	}

	// ------------------------------------------------------------------ Bauen

	private static final class Bauen implements HolBot.Schritt {
		private final boolean nurGraben;
		private int ticks, stapelTicks, ohne;
		private String was = "gräbt den Raum";
		private final Map<Zelle, Integer> fehler = new HashMap<>();
		private final List<Zelle> stapel = new ArrayList<>();
		private final Set<BlockPos> staende = new HashSet<>();
		/** Von diesen Stellen aus ging der Block nicht: dann stellt er sich woanders hin. */
		private final Map<Zelle, Set<BlockPos>> nichtVon = new HashMap<>();
		private BlockPos stand, hocker;
		private boolean nassGesehen;
		private long beginn = System.currentTimeMillis();
		private Zelle jetzt;

		Bauen(boolean nurGraben) {
			this.nurGraben = nurGraben;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60 * 12) {
				return ende(mc, "!Das Bauen dauert zu lange.");
			}
			List<Zelle> l = offen(m, p);
			l.removeIf(z -> fehler.getOrDefault(z, 0) > 3 || (nurGraben ? z.phase > 0 : !gehtSchon(m, z)));
			if (!nurGraben && stapel.isEmpty() && hocker == null && !m.bestellt.isEmpty() && (l.isEmpty() || System.currentTimeMillis() - nachgesehen > 60000)) {
				vorabFertig = l.isEmpty();
				return ende(mc, "Ich sehe nach der Bestellung.");
			}
			if (wasser(mc, p, level, m, l.stream().noneMatch(z -> z.phase >= 1 && z.phase <= 3))) {
				return null;
			}
			if (l.isEmpty()) {
				if (nurGraben && !Griff.aufheben(mc, p, s -> true, 5) && ohne++ < 20 * 12) {
					return null; // die Steine braucht er gleich
				}
				boolean gut = offen(m, p).stream().noneMatch(z -> z.phase == 0 || !nurGraben);
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("BASE {} fertig nach {} s, offen {}: {}", nurGraben ? "Graben" : "Ausbau", (System.currentTimeMillis() - beginn) / 1000, offen(m, p).size(),
							nurGraben ? "" : offen(m, p).stream().map(z -> z.teil + " " + z.x + "/" + z.h + "/" + z.z).toList());
				}
				if (!gut && !nurGraben && ++runden < 4) {
					return ende(mc, "Ein paar Stellen sind noch offen, die mache ich gleich noch einmal.");
				}
				return ende(mc, gut ? nurGraben ? "Der Raum ist gegraben." : "Der Raum ist ausgebaut." : "!Ein paar Stellen gingen nicht.");
			}
			if (hocker != null && l.stream().anyMatch(z -> z.phase > 0)) {
				l.removeIf(z -> z.phase == 0); // er steht auf seinem Turm, den braucht er noch
			}
			int phase = l.stream().mapToInt(z -> z.phase).min().orElse(0);
			l.removeIf(z -> z.phase != phase);
			if (phase < 4 && stapel.isEmpty() && HolBot.stufe(p, "_pickaxe") < 1 && !HolBot.gesperrt(mc, "Steinwerkzeug")) {
				return ende(mc, "Meine Spitzhacke ist kaputt, ich mache mir erst eine neue.");
			}
			if (phase == 0) {
				was = "gräbt den Raum";
				if (nurGraben && ticks % 20 == 0 && m.umzuege < 2 && offeneHuelle(level, m) > (m.art.contains("schoen") ? 22 : 14)) {
					m.umzuege++;
					m.unten = false;
					m.wegVon = m.mitte;
					m.mitte = null;
					speichern();
					return ende(mc, "Hier ist zu viel offen (Höhle oder Wasser), da findet man die Base leicht. Ich grabe mich ein Stück weiter.");
				}
				graben(mc, p, level, m, l);
				return null;
			}
			if (phase >= 4) {
				was = "richtet die Base ein";
				return moebel(mc, p, level, m, l);
			}
			was = phase == 1 ? "baut die Decke" : phase == 2 ? "baut die Wände" : "legt den Boden";
			return auskleiden(mc, p, level, m, l);
		}

		/** Wie viel von Wand, Decke und Boden schon offen ist: viel = hier ist eine Höhle. */
		private int offeneHuelle(ClientLevel level, Merk m) {
			int n = 0;
			for (Zelle z : plan(m)) {
				BlockPos b = welt(m, z);
				// Nur was schon freigelegt ist, sonst wüsste er es ja gar nicht
				if (z.phase >= 1 && z.phase <= 3 && Graben.offen(level, b)
						&& java.util.Arrays.stream(net.minecraft.core.Direction.values()).anyMatch(d -> innen(m, b.relative(d)) && HolBot.frei(level, b.relative(d)))) {
					n++;
				}
			}
			return n;
		}

		private String ende(Minecraft mc, String text) {
			Griff.eilig = false;
			Sicht.loslassen(mc);
			Reise.stopp();
			HolBot.tastenLos(mc);
			return text;
		}

		/** Läuft irgendwo Wasser oder Lava herein, zuerst zumachen. */
		private boolean wasser(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m, boolean zu) {
			for (Zelle z : plan(m)) {
				BlockPos b = welt(m, z);
				boolean huelle = z.phase >= 1 && z.phase <= 3;
				// Fließendes Wasser im Raum läuft von selbst ab, sobald die Hülle zu ist
				if (level.getFluidState(b).isEmpty() || !huelle && !(zu && level.getFluidState(b).isSource()) || z.phase > 3 || nichtVon.getOrDefault(z, Set.of()).contains(p.blockPosition())
						|| p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 4.3) {
					continue;
				}
				was = "macht dicht";
				nassGesehen = true;
				Item i = huelle && !nurGraben ? mit(m, p, z) : null;
				Sicht.loslassen(mc);
				Griff.eilig = true;
				int r = Griff.setzen(mc, p, b, i != null ? s -> s.is(i) : Werkbank::bauBlock);
				Griff.eilig = false;
				if (r == Griff.LAEUFT || r == Griff.GEKLICKT) {
					return true;
				}
				vonWoanders(p, z);
			}
			return false;
		}

		private void graben(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m, List<Zelle> l) {
			Vec3 auge = p.getEyePosition();
			if (jetzt == null || !l.contains(jetzt) || stapelTicks > 20 * 12) {
				if (stapelTicks > 20 * 12 && jetzt != null) {
					fehler.merge(jetzt, 1, Integer::sum);
				}
				stapelTicks = 0;
				// Was er sieht, von nah nach fern, oben zuerst; so läuft er kaum
				jetzt = l.stream().min(Comparator.comparingDouble(z -> auge.distanceTo(Vec3.atCenterOf(welt(m, z))) - z.h * 0.3
						+ (Sicht.sichtPunkt(level, p, welt(m, z)) == null ? 6 : 0) + (unterMir(p, welt(m, z)) ? 5 : 0))).orElseThrow();
			}
			stapelTicks++;
			BlockPos b = welt(m, jetzt);
			if (auge.distanceTo(Vec3.atCenterOf(b)) > 4.3) {
				if (!Reise.unterwegs()) {
					Reise.zu(new BlockPos(b.getX(), m.mitte[1] + 1, b.getZ()), 2.2);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					Reise.stopp();
					stapelTicks += 40;
				}
				return;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			if (Sicht.durch(mc, p, b, 30F, x -> innen(m, x)) == Sicht.NICHT_ZU_SEHEN) {
				if (!Reise.unterwegs()) {
					Reise.zu(new BlockPos(b.getX(), m.mitte[1] + 1, b.getZ()), 1.4);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					stapelTicks += 40;
				}
			}
		}

		private boolean innen(Merk m, BlockPos b) {
			int r = radius(m), h = b.getY() - m.mitte[1];
			return Math.abs(b.getX() - m.mitte[0]) <= r && Math.abs(b.getZ() - m.mitte[2]) <= r && h >= 1 && h <= (r == 3 ? 4 : 3);
		}

		private boolean unterMir(LocalPlayer p, BlockPos b) {
			return b.getY() < p.getY() && p.getBoundingBox().move(0, -0.6, 0).intersects(new net.minecraft.world.phys.AABB(b));
		}

		private Item mit(Merk m, LocalPlayer p, Zelle z) {
			boolean ersatz = (z.teil == Teil.LICHT || z.teil == Teil.REGAL) && Griff.zaehlen(p, s -> stoff(s, m, z.teil)) == 0;
			Teil t = !ersatz ? z.teil : z.teil == Teil.LICHT ? Teil.DECKE : Teil.WAND;
			Item w = wahl(m, p, t, 1);
			if (w != null && hat(p, w) > 0) {
				return w;
			}
			// Aufgebraucht: neu aussuchen, am liebsten etwas Schönes, das für den Rest reicht oder das er selbst machen kann
			m.wahl.remove(t.name());
			w = wahl(m, p, t, bedarf(m, p).getOrDefault(t, 1));
			if (w != null && hat(p, w) > 0) {
				return w;
			}
			if (w != null && hat(p, Items.COBBLED_DEEPSLATE) >= 4 && !HolBot.gesperrt(Minecraft.getInstance(), "Blöcke für die Base")) {
				return null;
			}
			// Geht das Ausgesuchte aus, das Nächste, das er hat
			Item rest = stoffe(m, t).stream().filter(i -> hat(p, i) > 0).findFirst().orElse(null);
			if (rest != null) {
				return rest;
			}
			knapp = true;
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (Werkbank.bauBlock(s) && !s.is(Items.DIRT) && !s.is(Items.NETHERRACK)) {
					return s.getItem();
				}
			}
			return null;
		}

		private boolean erreichbar(ClientLevel level, LocalPlayer p, Merk m, Zelle z) {
			BlockPos b = welt(m, z);
			if (nichtVon.getOrDefault(z, Set.of()).contains(p.blockPosition())) {
				return false;
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 4.25 || unterMir(p, b)) {
				return false;
			}
			return level.getBlockState(b).canBeReplaced() ? Griff.setzbar(level, p, p.getEyePosition(), b) : Sicht.sichtPunkt(level, p, b) != null;
		}

		/** Erst ein ganzes Stück Wand heraus, dann in einem Zug die neuen Blöcke hinein: spart das ständige Wechseln der Hand. */
		private String auskleiden(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m, List<Zelle> l) {
			stapel.removeIf(z -> !l.contains(z));
			if (stapel.isEmpty()) {
				Griff.eilig = false;
				List<Zelle> nah = new ArrayList<>(l.stream().filter(z -> erreichbar(level, p, m, z)).toList());
				if (nah.isEmpty() || stand != null && !Haus.hin(mc, p, stand, 0.35)) {
					hinstellen(mc, p, level, m, l, nah.isEmpty());
					return null;
				}
				staende.clear();
				// Das Licht zuerst, damit man etwas sieht
				Zelle erste = nah.stream().min(Comparator.comparingDouble(z -> winkel(p, m, z) - (z.teil == Teil.LICHT ? 5 : 0))).orElseThrow();
				Vec3 a = Vec3.atCenterOf(welt(m, erste));
				nah.sort(Comparator.comparingDouble(z -> a.distanceTo(Vec3.atCenterOf(welt(m, z)))));
				stapel.addAll(nah.subList(0, Math.min(nassGesehen ? 1 : 8, nah.size())));
				stapelTicks = 0;
			}
			if (++stapelTicks > 20 * 25) {
				stapel.forEach(z -> fehler.merge(z, 1, Integer::sum));
				stapel.clear();
				return null;
			}
			HolBot.tastenLos(mc);
			for (Zelle z : stapel) {
				BlockPos b = welt(m, z);
				BlockState s = level.getBlockState(b);
				if (!s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty()) {
					if (Sicht.durch(mc, p, b, 34F, x -> stapel.stream().anyMatch(y -> welt(m, y).equals(x))) == Sicht.NICHT_ZU_SEHEN) {
						vonWoanders(p, z);
						stapel.remove(z);
					}
					return null;
				}
			}
			Sicht.loslassen(mc);
			Zelle z = stapel.get(0);
			Item i = mit(m, p, z);
			if (i == null) {
				return ende(mc, "Mir sind die Blöcke ausgegangen, ich mache neue.");
			}
			Griff.eilig = true;
			int r = Griff.setzen(mc, p, welt(m, z), s -> s.is(i));
			Griff.eilig = false;
			if (r == Griff.GEHT_NICHT) {
				vonWoanders(p, z);
				stapel.remove(z);
			} else if (r == Griff.GEKLICKT && stapel.size() > 1) {
				stapel.remove(z); // gleich den nächsten; kam er nicht an, steht er danach wieder auf der Liste
			}
			return null;
		}

		private void vonWoanders(LocalPlayer p, Zelle z) {
			Set<BlockPos> s = nichtVon.computeIfAbsent(z, x -> new HashSet<>());
			s.add(p.blockPosition());
			if (s.size() > 8) {
				fehler.merge(z, 4, Integer::sum);
			}
		}

		private double winkel(LocalPlayer p, Merk m, Zelle z) {
			Vec3 d = Vec3.atCenterOf(welt(m, z)).subtract(p.getEyePosition()).normalize();
			return -d.dot(p.getViewVector(1F));
		}

		/** Dahin, von wo er am meisten auf einmal erreicht. */
		private void hinstellen(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m, List<Zelle> l, boolean neu) {
			if (stand != null && !neu) {
				return;
			}
			if (stand != null && !staende.contains(stand)) {
				if (!Haus.hin(mc, p, stand, 0.35) && ++ohne < 20 * (hocker == null ? 5 : 14)) {
					return;
				}
				staende.add(stand);
				stand = null;
				ohne = 0;
				return;
			}
			hocker = null;
			BlockPos bester = stelle(level, p, m, l, 1);
			if (bester == null && Griff.zaehlen(p, Werkbank::bauBlock) > 3) {
				// Vom Boden aus geht es nicht: auf einen kleinen Turm steigen, dann sieht er auf die Blöcke hinunter
				bester = stelle(level, p, m, l, radius(m) == 3 ? 3 : 2);
				hocker = bester;
			}
			if (bester == null || staende.size() > 7) {
				hocker = null;
				l.forEach(z -> fehler.merge(z, 1, Integer::sum)); // von nirgends aus zu machen
				staende.clear();
				stand = null;
				return;
			}
			stand = bester;
			ohne = 0;
		}

		private BlockPos stelle(ClientLevel level, LocalPlayer p, Merk m, List<Zelle> l, int hoch) {
			int r = radius(m) - 1, beste = -20;
			BlockPos bester = null;
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					BlockPos b = new BlockPos(m.mitte[0] + x, m.mitte[1] + hoch, m.mitte[2] + z);
					if (staende.contains(b) || !HolBot.frei(level, b) || !HolBot.frei(level, b.above()) || hoch > 1 && !HolBot.frei(level, b.atY(m.mitte[1] + 1))) {
						continue;
					}
					Vec3 auge = Vec3.atBottomCenterOf(b).add(0, 1.62, 0);
					int n = 0;
					for (Zelle c : l) {
						BlockPos w = welt(m, c);
						if (!nichtVon.getOrDefault(c, Set.of()).contains(b) && auge.distanceTo(Vec3.atCenterOf(w)) < 4.2 && !w.equals(b.below())
								&& (level.getBlockState(w).canBeReplaced() ? Griff.setzbar(level, p, auge, w) : frei(level, p, auge, w))) {
							n += 4;
						}
					}
					if (n == 0) {
						continue;
					}
					n -= (int) p.position().distanceTo(Vec3.atBottomCenterOf(b));
					if (n > beste) {
						beste = n;
						bester = b;
					}
				}
			}
			return bester;
		}

		/** Steht nichts zwischen dem Auge und dieser Stelle? */
		private boolean frei(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b) {
			var h = level.clip(new net.minecraft.world.level.ClipContext(auge, Vec3.atCenterOf(b), net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
			return h.getType() == net.minecraft.world.phys.HitResult.Type.MISS || h.getBlockPos().equals(b);
		}

		private String moebel(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m, List<Zelle> l) {
			if (jetzt == null || !l.contains(jetzt)) {
				jetzt = l.stream().min(Comparator.comparingDouble(z -> z.h * 3 + p.position().distanceTo(new Vec3(m.mitte[0] + z.vx, m.mitte[1] + 1, m.mitte[2] + z.vz)))).orElseThrow();
				stapelTicks = 0;
				Sicht.loslassen(mc);
			}
			BlockPos b = welt(m, jetzt);
			if (++stapelTicks > 20 * 14) {
				fehler.merge(jetzt, 1, Integer::sum);
				jetzt = null;
				return null;
			}
			if (!Haus.hin(mc, p, new BlockPos(m.mitte[0] + jetzt.vx, m.mitte[1] + 1, m.mitte[2] + jetzt.vz), 0.17)) {
				return null;
			}
			BlockState s = level.getBlockState(b);
			if (!s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty()) {
				if (Sicht.durch(mc, p, b, 30F, x -> false) == Sicht.NICHT_ZU_SEHEN) {
					stapelTicks += 20;
				}
				return null;
			}
			Sicht.loslassen(mc);
			Teil t = jetzt.teil;
			Item i = kannFehlen(t) || t == Teil.FACKEL ? null : mit(m, p, jetzt);
			Griff.eilig = true;
			int r = Griff.setzen(mc, p, b, i != null ? x -> x.is(i) : x -> stoff(x, m, t));
			Griff.eilig = false;
			if (r == Griff.GEHT_NICHT || r == Griff.FEHLT) {
				fehler.merge(jetzt, r == Griff.FEHLT ? 4 : 1, Integer::sum);
				jetzt = null;
			}
			return null;
		}

		@Override
		public void unterbrochen() {
			Griff.eilig = false;
			Reise.stopp();
			stapel.clear();
			jetzt = null;
			stand = null;
		}

		@Override
		public String was() {
			return was;
		}
	}

	private static final class Fertig implements HolBot.Schritt {
		private final int offen, zuSehen;

		Fertig(int offen, int zuSehen) {
			this.offen = offen;
			this.zuSehen = zuSehen;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			m.fertig = true;
			an = false;
			schuetzen(m);
			speichern();
			return "GESCHAFFT! Deine Base ist fertig: " + m.mitte[0] + " / " + (m.mitte[1] + 1) + " / " + m.mitte[2] + "."
					+ (m.zu ? " Der Eingang oben ist zu." : " Oben ist noch ein Loch vom Graben, mach es am besten zu.")
					+ (m.ausgegeben > 0 ? " Ausgegeben: " + Markt.kurz(m.ausgegeben) + "." : "") + (offen > 0 ? " " + offen + " Blöcke gingen nicht" + (zuSehen < offen ? ", davon sieht man " + zuSehen : "") + "." : "")
					+ (Markt.befehl(mc, "sethome") != null ? " Tipp: Setz hier dein Zuhause mit /sethome." : " Merk dir die Stelle: !hol wo ist meine Base");
		}

		@Override
		public String was() {
			return "ist fertig";
		}
	}
}
