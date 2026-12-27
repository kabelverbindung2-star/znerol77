package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.fabricmc.loader.api.FabricLoader;

/** Einstellungen, die das Menü ändert. Werden in config/survivalhelfer.json gespeichert. */
public final class Einstellungen {
	public static final String[] ZEIT_NAMEN = {"Normal", "Immer Tag", "Immer Nacht"};
	public static final int[] FOV_WERTE = {0, 90, 100, 110, 120, 130, 140, 150};
	public static final String[] FADENKREUZ_NAMEN = {"Normal", "Kreuz", "Punkt", "Kreuz mit Lücke", "Kreis"};
	public static final String[] FARB_NAMEN = {"Weiß", "Grün", "Rot", "Blau", "Gelb", "Pink"};
	public static final int[] WARN_ABSTAENDE = {4, 6, 8, 12, 16};
	/** Flug-Höhe über dem Boden (0 = unbegrenzt). Die Kachel im Menü schaltet durch diese Werte. */
	public static final int[] FLUG_HOEHEN = {0, 2, 5, 10, 20, 50};
	public static final int[] FARBEN = {0xFFFFFFFF, 0xFF55FF55, 0xFFFF5555, 0xFF55AAFF, 0xFFFFFF55, 0xFFFF77DD};

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Daten daten = new Daten();

	/** Was gespeichert wird. */
	private static final class Daten {
		int zeit;
		int fov;
		int fadenkreuz;
		int farbe;
		/** Liste der aktiven Hilfen am Bildschirmrand zeigen. */
		boolean hilfenListe = true;
		/** Angepinnte Hilfen (Favoriten im Menü). */
		List<String> angepinnt = new ArrayList<>();
		/** Welche Hacks an waren (kommen nach Verlassen/Neustart wieder an, auf erlaubten Servern). */
		List<String> aktiveHacks = new ArrayList<>();
		/** Wo die Anzeigen stehen: 0 = links/oben, 1 = rechts/unten. */
		float infoX = 0F;
		float infoY = 0F;
		float listeX = 1F;
		float listeY = 0F;
		/** Ausgewählte Mob-Arten (null = alle Monster). */
		List<String> mobAuswahl;
		int warnAbstand = 1;
		float radarX = 0F;
		float radarY = 0.5F;
		/** Skripte, die ausgeschaltet sind. */
		List<String> skripteAus = new ArrayList<>();
		/** Lokale KI (Ollama): Adresse und Modell (leer = erstes installiertes). */
		String kiAdresse = "http://127.0.0.1:11434";
		String kiModell = "";
		/** Welche Blöcke X-Ray zeigt (null = alle Erze, antiker Schrott und Spawner). */
		List<String> xrayBloecke;
		List<String> blockEsp = new ArrayList<>();
		/** Wie hoch Fliegen über dem Boden höchstens geht (0 = unbegrenzt). */
		int flugHoehe;
		/** Welche Verzauberung der Auto-Bibliothekar sucht (Minecraft-Name). */
		String bibliothekarZiel = "mending";
		/** Weitere Zahlen-Einstellungen aus den Rechtsklick-Fenstern (Name → Wert). */
		Map<String, Integer> werte = new HashMap<>();
		/** Wie das Menü umgebaut ist (versteckte Karten, eigene Namen, eigene Karten, Farben …). */
		MenueAnpassung.Daten menue = new MenueAnpassung.Daten();
		/** Server (Adresse), auf denen die Mod laufen darf. Einzelspieler geht immer. */
		List<String> erlaubteServer = new ArrayList<>();
	}

	/** Adresse vereinheitlichen: klein, ohne Leerzeichen, ohne Standard-Port. */
	public static String serverAdresse(String ip) {
		String a = ip == null ? "" : ip.strip().toLowerCase(java.util.Locale.ROOT);
		if (a.endsWith(":25565")) {
			a = a.substring(0, a.length() - 6);
		}
		if (a.endsWith(".")) {
			a = a.substring(0, a.length() - 1);
		}
		return a;
	}

	/** Die erlaubten Server (nie null). */
	public static List<String> erlaubteServer() {
		if (daten.erlaubteServer == null) {
			daten.erlaubteServer = new ArrayList<>();
		}
		return daten.erlaubteServer;
	}

	public static boolean serverErlaubt(String ip) {
		String a = serverAdresse(ip);
		return !a.isEmpty() && erlaubteServer().contains(a);
	}

	public static void serverErlauben(String ip) {
		String a = serverAdresse(ip);
		if (!a.isEmpty() && !erlaubteServer().contains(a)) {
			erlaubteServer().add(a);
			speichern();
		}
	}

	public static void serverEntfernen(String ip) {
		if (erlaubteServer().remove(serverAdresse(ip))) {
			speichern();
		}
	}

	/** Die Menü-Anpassungen (nie null). */
	public static MenueAnpassung.Daten menue() {
		if (daten.menue == null) {
			daten.menue = new MenueAnpassung.Daten();
		}
		daten.menue.reparieren();
		return daten.menue;
	}

	/** Alle Einstellungen als Text (für Rückgängig). */
	public static String alsJson() {
		return GSON.toJson(daten);
	}

	/** Einstellungen aus einem Text wiederherstellen und speichern (für Rückgängig). */
	public static void ausJson(String json) {
		if (anwenden(json)) {
			speichern();
		}
	}

	/** Einmal-Merker (z. B. "schon erledigt"), liegt mit in den Zahl-Werten. */
	public static boolean gemerkt(String name) {
		return daten.werte.containsKey("merker:" + name);
	}

	public static void merken(String name) {
		daten.werte.put("merker:" + name, 1);
		speichern();
	}

	// ---- Einstellungen aus den Rechtsklick-Fenstern. Jede hat einen Namen, einen Bereich und einen Standardwert.

	/** Eine Zahl-Einstellung. Bei Ja/Nein ist min 0 und max 1. */
	public record Zahl(String name, int min, int max, int standard) {
		public int wert() {
			Integer w = daten.werte.get(name);
			return w == null ? standard : Math.max(min, Math.min(max, w));
		}

		public boolean an() {
			return wert() != 0;
		}

		public void setzen(int wert) {
			daten.werte.put(name, Math.max(min, Math.min(max, wert)));
			speichern();
		}
	}

	/** Truhen-ESP: Reichweite in Chunks (16 Blöcke). */
	public static final Zahl TRUHEN_WEITE = new Zahl("truhen_weite", 1, 8, 4);
	/** Mob-Radar: Reichweite in Blöcken und wie viele Mobs in der Liste stehen. */
	public static final Zahl RADAR_WEITE = new Zahl("radar_weite", 8, 64, 32);
	public static final Zahl RADAR_ZEILEN = new Zahl("radar_zeilen", 1, 12, 6);
	/** Mob-Warnung: mit Ton? */
	public static final Zahl WARN_TON = new Zahl("warn_ton", 0, 1, 1);
	/** Freecam-Tempo (1 bis 10, 3 = normal). */
	public static final Zahl FREECAM_TEMPO = new Zahl("freecam_tempo", 1, 20, 4);
	/** Flug-Tempo (1 = wie im Kreativmodus). */
	public static final Zahl FLUG_TEMPO = new Zahl("flug_tempo", 1, 5, 1);
	/** Flächen-Abbau: 1 = 3x3, 2 = 5x5. */
	public static final Zahl ABBAU_GROESSE = new Zahl("abbau_groesse", 1, 2, 1);
	/** Auto-Essen isst, wenn höchstens so viele Hungerkeulen voll sind. */
	public static final Zahl ESSEN_AB = new Zahl("essen_ab", 1, 9, 7);
	/** Auto-Essen darf auch Goldäpfel und Goldkarotten essen. */
	public static final Zahl ESSEN_GOLD = new Zahl("essen_gold", 0, 1, 0);
	/** Leben-Warnung: ab wie vielen Herzen und mit Ton? */
	public static final Zahl LEBEN_AB = new Zahl("leben_ab", 1, 10, 3);
	public static final Zahl LEBEN_TON = new Zahl("leben_ton", 0, 1, 1);
	/** Auto-MLG: ab welcher Fallhöhe (Blöcke) und ob das Wasser wieder aufgehoben wird. */
	public static final Zahl MLG_AB = new Zahl("mlg_ab", 4, 40, 6);
	public static final Zahl MLG_AUFHEBEN = new Zahl("mlg_aufheben", 0, 1, 1);
	/** Speer-Taste: nach dem Stich wieder zum vorigen Item wechseln. */
	/** Bibliothekar: 1 = echt (Lesepult wirklich abbauen und hinstellen), 0 = schnell (Server zaubert es weg). */
	public static final Zahl BIB_ECHT = new Zahl("bib_echt", 0, 1, 1);
	/** Hol-Bot bei Monstern: 0 = weglaufen, 1 = anhalten (du kämpfst), 2 = weitermachen, 3 = verteidigen (nur Monster). */
	public static final Zahl BOT_MONSTER = new Zahl("bot_monster", 0, 3, 3);
	/** Hol-Bot: so viele Essen-Items will er dabeihaben; hat er weniger, jagt er nebenbei ein Tier. */
	public static final Zahl BOT_ESSEN = new Zahl("bot_essen", 0, 32, 10);
	/** Hol-Bot: aus Fehlern lernen ({@link Lernen}). */
	/** Fehlerbericht zeigen, wenn du die Welt verlässt. */
	public static final Zahl BOT_BERICHT = new Zahl("bot_bericht", 0, 1, 1);
	public static final Zahl BOT_LERNT = new Zahl("bot_lernt", 0, 1, 1);
	/** Hol-Bot: wie viel er schummeln darf ({@link Stufen}). */
	public static final Zahl BOT_STUFE = new Zahl("bot_stufe", 0, 2, 0);
	/** Hol-Bot: Plan anzeigen (Weg, Ziel, was er gleich macht). */
	public static final Zahl BOT_ZEIGEN = new Zahl("bot_weg_zeigen", 0, 1, 0);
	/** Hol-Bot: Text oben und Zwischenmeldungen, was er gerade macht (aus = es sieht aus, als spielst du selbst). */
	public static final Zahl BOT_ANZEIGE = new Zahl("bot_anzeige", 0, 1, 0);
	/** Sauberer Bildschirm: vom Client ist nichts zu sehen. */
	public static final Zahl SAUBER = new Zahl("sauber", 0, 1, 0);
	/** Hol-Bot: im Kampf wie die Kill-Aura jeden Gegner in Reichweite hauen, sobald der Schlag geladen ist. */
	public static final Zahl BOT_AURA = new Zahl("bot_aura", 0, 1, 1);
	/** Läuft der Hol-Bot, sieht man nur Basen (keine Wege, Pfeile, Bauwerke, Mob- und Item-Anzeigen). */
	public static final Zahl BOT_RUHE = new Zahl("bot_ruhe", 0, 1, 1);
	/** Tasten des Clients unter Optionen → Steuerung zeigen (Standard: versteckt, ändern geht im Menü mit Rechtsklick). */
	/** Kill-Aura: Reichweite in Zehntel-Blöcken (30 = 3,0 Blöcke). */
	public static final Zahl AURA_WEITE = new Zahl("aura_weite", 25, 60, 36);
	/** Kill-Aura: 1 = bei einem Ziel bleiben, bis es tot oder weg ist; 0 = immer das nächste. */
	public static final Zahl AURA_EIN_ZIEL = new Zahl("aura_ein_ziel", 0, 1, 1);
	/** Kill-Aura: wie menschlich (0 = aus/sofort, 1 = leicht, 2 = normal, 3 = stark). */
	public static final Zahl AURA_MENSCH = new Zahl("aura_mensch", 0, 3, 2);
	public static final String[] AURA_MENSCH_NAMEN = {"Aus (sofort)", "Leicht", "Normal", "Stark"};
	/** Freecam: warnen, wenn du angegriffen wirst. */
	public static final Zahl FREECAM_WARNUNG = new Zahl("freecam_warnung", 0, 1, 1);
	/** Freecam + Hol-Bot: kleines Fenster mit der Sicht vom Bot (0 = aus, 1–3 = klein, mittel, groß). */
	public static final Zahl BOT_SICHT = new Zahl("bot_fenster", 0, 3, 0);
	/** Wie oft in der Sekunde das kleine Bild neu gezeichnet wird. */
	public static final Zahl BOT_SICHT_FPS = new Zahl("bot_sicht_fps", 5, 30, 15);
	/** Freecam: Farbe der Warnung (0 = blau, 1 = rot). */
	public static final Zahl FREECAM_FARBE = new Zahl("freecam_farbe", 0, 1, 0);
	/** Base-ESP: ab wie vielen Punkten ein Chunk als Base zählt. */
	public static final Zahl BASE_PUNKTE = new Zahl("base_punkte", 3, 40, 4);
	/** Base-ESP: neue Basen im Chat melden. */
	/** Weg zur Base zeigen ab so vielen Punkten (0 = aus). */
	public static final Zahl BASE_WEG_AB = new Zahl("base_weg_ab", 0, 60, 25);
	/** Wie sehr Graben vermieden wird (1 = egal, 10 = nur wenn es gar nicht anders geht). */
	public static final Zahl BASE_WEG_GRABEN = new Zahl("base_weg_graben", 1, 10, 5);
	/** Grab-Spuren: so weit suchen (Chunks) und ab welcher Länge. */
	public static final Zahl SPUREN_WEITE = new Zahl("spuren_weite", 2, 12, 6);
	public static final Zahl SPUREN_MIN = new Zahl("spuren_min", 6, 20, 8);
	/** Base-ESP: erkannte Bauwerke (Trial Chamber, Dorf …) grau beschriften. */
	public static final Zahl BASE_STRUKTUREN = new Zahl("base_strukturen", 0, 1, 1);
	/** Base-ESP: Fundstellen in diesem Radius (Blöcke) zählen als eine Base. */
	public static final Zahl BASE_RADIUS = new Zahl("base_radius", 0, 64, 25);
	/** Base-ESP: Warnung, wenn du an einer Base vorbeiziehst, ohne hinzuschauen (0 aus, 1 Leuchten, 2 Leuchten + Ton). */
	public static final Zahl BASE_VERPASST = new Zahl("base_verpasst", 0, 2, 2);
	public static final String[] BASE_VERPASST_NAMEN = {"aus", "Leuchten", "Leuchten + Ton"};
	/** Pie-Chart: alle so viele Sekunden neu zählen, so viele Chunks um dich, wo im Bild. */
	public static final Zahl KUCHEN_SEKUNDEN = new Zahl("kuchen_sekunden", 2, 30, 10);
	public static final Zahl KUCHEN_WEITE = new Zahl("kuchen_weite", 1, 6, 2);
	public static final Zahl KUCHEN_ECKE = new Zahl("kuchen_ecke", 0, 3, 1);
	public static final String[] KUCHEN_ECKEN = {"rechts oben", "rechts unten", "links oben", "links unten"};
	/** Weg nur zeigen, wenn man dafür wenig abbauen muss. */
	public static final Zahl WEG_LEICHT = new Zahl("weg_leicht", 0, 1, 0);
	/** Kein Weg und kein Pfeil zu Basen und Bauwerken, in denen du schon warst. */
	public static final Zahl WEG_BESUCHT = new Zahl("weg_besucht", 0, 1, 1);
	public static final Zahl WEG_LEICHT_BLOECKE = new Zahl("weg_leicht_bloecke", 1, 20, 5);
	/** Wie viel gleichzeitig auf dem Bildschirm steht, wenn mehrere Hilfen an sind. */
	public static final Zahl UEBERSICHT = new Zahl("uebersicht", 0, 2, 0);
	public static final String[] UEBERSICHT_NAMEN = {"einfach", "mehr", "alles"};
	public static final int[] UEBERSICHT_SCHILDER = {4, 12, 1000};
	public static final int[] UEBERSICHT_PFEILE = {2, 5, 1000};
	public static final Zahl BASE_MELDEN = new Zahl("base_melden", 0, 1, 1);
	/** Mace-Helfer: 1 ganz leicht … 5 stark. */
	public static final Zahl MACE_STAERKE = new Zahl("mace_helfer_staerke", 1, 5, 2);
	/** Mace-Helfer: 0 zielen + hauen, 1 nur zielen, 2 nur hauen (du zielst selbst). */
	public static final Zahl MACE_MODUS = new Zahl("mace_modus", 0, 2, 0);
	/** Mace-Helfer: über der Leiste zeigen, was er macht. */
	public static final Zahl MACE_STATUS = new Zahl("mace_status", 0, 1, 1);
	/** Mace-Helfer: im Gleitflug kurz vor dem Ziel Brustpanzer aus der Leiste anziehen (Elytra-Mace). */
	public static final Zahl MACE_ELYTRA = new Zahl("mace_elytra", 0, 1, 1);
	/** Mace-Helfer: nach dem Schlag die Elytra wieder anziehen. */
	public static final Zahl MACE_ELYTRA_ZURUECK = new Zahl("mace_elytra_zurueck", 0, 1, 1);
	public static final String[] MACE_MODUS_NAMEN = {"Zielen + Hauen", "Nur zielen", "Nur hauen"};
	/** Aim-Assist: 1 ganz leicht … 5 stark. */
	public static final Zahl AIM_STAERKE = new Zahl("aim_staerke", 1, 5, 3);
	/** Kill-Aura: so lange (Zehntelsekunden) muss die Angriffstaste gehalten sein, bevor sie loslegt. 0 = haut immer. */
	public static final Zahl AURA_HALTEN = new Zahl("aura_halten", 0, 20, 5);
	public static final Zahl TASTEN_ZEIGEN = new Zahl("tasten_zeigen", 0, 1, 0);
	public static final Zahl ITEM_NAMEN = new Zahl("item_namen", 0, 1, 1);
	public static final Zahl ITEM_STRAHL = new Zahl("item_strahl", 0, 1, 1);
	public static final Zahl ITEM_WEITE = new Zahl("item_weite", 8, 64, 32);
	public static final Zahl SPEER_ZURUECK = new Zahl("speer_zurueck", 0, 1, 1);

	private Einstellungen() {
	}

	public static int zeit() {
		return daten.zeit;
	}

	public static int fov() {
		return FOV_WERTE[daten.fov];
	}

	public static String fovName() {
		int fov = fov();
		return fov == 0 ? "Normal" : String.valueOf(fov);
	}

	public static int fadenkreuz() {
		return daten.fadenkreuz;
	}

	public static int farbe() {
		return FARBEN[daten.farbe];
	}

	public static String farbName() {
		return FARB_NAMEN[daten.farbe];
	}

	public static void naechsteZeit() {
		daten.zeit = (daten.zeit + 1) % ZEIT_NAMEN.length;
		speichern();
	}

	public static void naechsterFov() {
		daten.fov = (daten.fov + 1) % FOV_WERTE.length;
		speichern();
	}

	public static void naechstesFadenkreuz() {
		daten.fadenkreuz = (daten.fadenkreuz + 1) % FADENKREUZ_NAMEN.length;
		speichern();
	}

	public static void naechsteFarbe() {
		daten.farbe = (daten.farbe + 1) % FARBEN.length;
		speichern();
	}

	// ---- Werte direkt setzen (für die KI)

	public static void zeit(int index) {
		daten.zeit = Math.floorMod(index, ZEIT_NAMEN.length);
		speichern();
	}

	/** Sichtfeld auf den nächstgelegenen erlaubten Wert setzen (0 = Normal). */
	public static void fov(int wert) {
		daten.fov = naechsterIndex(FOV_WERTE, wert);
		speichern();
	}

	public static void fadenkreuz(int index) {
		daten.fadenkreuz = Math.floorMod(index, FADENKREUZ_NAMEN.length);
		speichern();
	}

	public static void farbe(int index) {
		daten.farbe = Math.floorMod(index, FARBEN.length);
		speichern();
	}

	/** Warn-Abstand auf den nächstgelegenen erlaubten Wert setzen. */
	public static void warnAbstand(int meter) {
		daten.warnAbstand = naechsterIndex(WARN_ABSTAENDE, meter);
		speichern();
	}

	private static int naechsterIndex(int[] werte, int wert) {
		int beste = 0;
		for (int i = 1; i < werte.length; i++) {
			if (Math.abs(werte[i] - wert) < Math.abs(werte[beste] - wert)) {
				beste = i;
			}
		}
		return beste;
	}

	public static int flugHoehe() {
		return daten.flugHoehe;
	}

	public static String flugHoeheName() {
		return daten.flugHoehe <= 0 ? "Unbegrenzt" : daten.flugHoehe + (daten.flugHoehe == 1 ? " Block" : " Blöcke");
	}

	public static void flugHoehe(int bloecke) {
		daten.flugHoehe = Math.max(0, Math.min(256, bloecke));
		speichern();
	}

	public static void naechsteFlugHoehe() {
		int i = 0;
		while (i < FLUG_HOEHEN.length && FLUG_HOEHEN[i] <= daten.flugHoehe) {
			i++;
		}
		flugHoehe(i < FLUG_HOEHEN.length ? FLUG_HOEHEN[i] : 0);
	}

	/** Block-ESP: die selbst gewählten Blöcke (ohne "minecraft:"). */
	public static List<String> blockEspBloecke() {
		return daten.blockEsp == null ? List.of() : daten.blockEsp;
	}

	public static void blockEspBloeckeSetzen(Collection<String> ids) {
		List<String> liste = new ArrayList<>(new HashSet<>(ids));
		liste.sort(null);
		daten.blockEsp = liste;
		speichern();
	}

	/** Block-ESP: so weit suchen (Chunks). */
	public static final Zahl BLOCK_ESP_WEITE = new Zahl("block_esp_weite", 1, 12, 6);

	/** Die eigene X-Ray-Auswahl (ohne "minecraft:") oder null für die Standard-Auswahl. */
	public static List<String> xrayBloecke() {
		return daten.xrayBloecke;
	}

	public static void xrayBloecke(Collection<String> ids) {
		if (ids == null) {
			daten.xrayBloecke = null;
		} else {
			List<String> liste = new ArrayList<>(new HashSet<>(ids));
			liste.sort(null);
			daten.xrayBloecke = liste;
		}
		speichern();
	}

	/** Verzauberungen, durch die die Menü-Kachel schaltet. */
	public static final String[] BIBLIOTHEKAR_ZIELE = {"mending", "efficiency", "unbreaking", "fortune", "silk_touch",
			"sharpness", "looting", "protection", "feather_falling", "infinity", "power", "respiration", "depth_strider"};

	public static String bibliothekarZiel() {
		return daten.bibliothekarZiel == null || daten.bibliothekarZiel.isBlank() ? "mending" : daten.bibliothekarZiel;
	}

	public static void naechstesBibliothekarZiel() {
		int i = java.util.Arrays.asList(BIBLIOTHEKAR_ZIELE).indexOf(bibliothekarZiel());
		daten.bibliothekarZiel = BIBLIOTHEKAR_ZIELE[(i + 1) % BIBLIOTHEKAR_ZIELE.length];
		speichern();
	}

	public static boolean hilfenListe() {
		return daten.hilfenListe;
	}

	public static void hilfenListeUmschalten() {
		daten.hilfenListe = !daten.hilfenListe;
		speichern();
	}

	public static boolean angepinnt(String id) {
		return daten.angepinnt.contains(id);
	}

	public static void anpinnenUmschalten(String id) {
		if (!daten.angepinnt.remove(id)) {
			daten.angepinnt.add(id);
		}
		speichern();
	}

	private static Set<String> mobCache;

	/** Die ausgewählten Mob-Arten (ohne "minecraft:"). */
	public static Set<String> mobAuswahl() {
		if (mobCache == null) {
			mobCache = new HashSet<>(daten.mobAuswahl != null ? daten.mobAuswahl : MobArten.monsterIds());
		}
		return mobCache;
	}

	public static void mobAuswahlSetzen(Collection<String> ids) {
		List<String> liste = new ArrayList<>(ids);
		liste.sort(null);
		daten.mobAuswahl = liste;
		mobCache = null;
		speichern();
	}

	public static int warnAbstand() {
		return WARN_ABSTAENDE[Math.floorMod(daten.warnAbstand, WARN_ABSTAENDE.length)];
	}

	public static void naechsterWarnAbstand() {
		daten.warnAbstand = Math.floorMod(daten.warnAbstand + 1, WARN_ABSTAENDE.length);
		speichern();
	}

	public static float[] radarPos() {
		return new float[] {daten.radarX, daten.radarY};
	}

	public static void radarPos(float x, float y) {
		daten.radarX = klemmen(x);
		daten.radarY = klemmen(y);
	}

	public static String kiAdresse() {
		return daten.kiAdresse == null || daten.kiAdresse.isBlank() ? "http://127.0.0.1:11434" : daten.kiAdresse.strip();
	}

	public static String kiModell() {
		return daten.kiModell == null ? "" : daten.kiModell;
	}

	public static void kiModell(String modell) {
		daten.kiModell = modell;
		speichern();
	}

	public static boolean skriptAus(String name) {
		return daten.skripteAus.contains(name);
	}

	public static void skriptUmschalten(String name) {
		if (!daten.skripteAus.remove(name)) {
			daten.skripteAus.add(name);
		}
		speichern();
	}

	public static float[] infoPos() {
		return new float[] {daten.infoX, daten.infoY};
	}

	public static float[] listePos() {
		return new float[] {daten.listeX, daten.listeY};
	}

	/** Setzt die Position einer Anzeige (Werte von 0 bis 1). Speichert noch nicht. */
	public static void infoPos(float x, float y) {
		daten.infoX = klemmen(x);
		daten.infoY = klemmen(y);
	}

	public static void listePos(float x, float y) {
		daten.listeX = klemmen(x);
		daten.listeY = klemmen(y);
	}

	public static void hudZuruecksetzen() {
		infoPos(0F, 0F);
		listePos(1F, 0F);
		radarPos(0F, 0.5F);
		HudMehr.zuruecksetzen();
	}

	private static float klemmen(float wert) {
		return Float.isNaN(wert) ? 0F : Math.max(0F, Math.min(1F, wert));
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer.json");
	}

	public static void laden() {
		Path datei = datei();
		if (!Files.exists(datei)) {
			return;
		}
		try {
			anwenden(Files.readString(datei));
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Einstellungen nicht laden", e);
		}
	}

	private static boolean anwenden(String json) {
		try {
			Daten geladen = GSON.fromJson(json, Daten.class);
			if (geladen != null) {
				geladen.zeit = Math.floorMod(geladen.zeit, ZEIT_NAMEN.length);
				geladen.fov = Math.floorMod(geladen.fov, FOV_WERTE.length);
				geladen.fadenkreuz = Math.floorMod(geladen.fadenkreuz, FADENKREUZ_NAMEN.length);
				geladen.farbe = Math.floorMod(geladen.farbe, FARBEN.length);
				geladen.warnAbstand = Math.floorMod(geladen.warnAbstand, WARN_ABSTAENDE.length);
				geladen.flugHoehe = Math.max(0, Math.min(256, geladen.flugHoehe));
				geladen.radarX = klemmen(geladen.radarX);
				geladen.radarY = klemmen(geladen.radarY);
				if (geladen.skripteAus == null) {
					geladen.skripteAus = new ArrayList<>();
				}
				if (geladen.werte == null) {
					geladen.werte = new HashMap<>();
				}
				if (geladen.angepinnt == null) {
					geladen.angepinnt = new ArrayList<>();
				}
				geladen.infoX = klemmen(geladen.infoX);
				geladen.infoY = klemmen(geladen.infoY);
				geladen.listeX = klemmen(geladen.listeX);
				geladen.listeY = klemmen(geladen.listeY);
				if (geladen.menue == null) {
					geladen.menue = new MenueAnpassung.Daten();
				}
				geladen.menue.reparieren();
				daten = geladen;
				mobCache = null;
				return true;
			}
		} catch (RuntimeException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Einstellungen nicht laden", e);
		}
		return false;
	}

	/** Alles als Text, für {@link Configs}. */
	static String alsText() {
		return GSON.toJson(daten);
	}

	/** Wie viele Hacks in dieser Config an sind, -1 = kaputt. */
	static int hacksIn(String json) {
		try {
			Daten d = GSON.fromJson(json, Daten.class);
			return d == null || d.aktiveHacks == null ? -1 : d.aktiveHacks.size();
		} catch (RuntimeException e) {
			return -1;
		}
	}

	/** Config übernehmen, aber Server-Freigaben, Menü-Aussehen und KI behalten. Gibt die Hacks zurück, die an sein sollen; null = kaputt. */
	static List<String> configLaden(String json) {
		Daten alt = daten;
		if (hacksIn(json) < 0 || !anwenden(json)) {
			return null;
		}
		daten.erlaubteServer = alt.erlaubteServer;
		daten.menue = alt.menue;
		daten.kiAdresse = alt.kiAdresse;
		daten.kiModell = alt.kiModell;
		daten.skripteAus = alt.skripteAus;
		Integer ansicht = alt.werte.get("menue_stil");
		if (ansicht == null) {
			daten.werte.remove("menue_stil");
		} else {
			daten.werte.put("menue_stil", ansicht);
		}
		speichern();
		return aktiveHacks();
	}

	public static List<String> aktiveHacks() {
		if (daten.aktiveHacks == null) {
			daten.aktiveHacks = new ArrayList<>();
		}
		return daten.aktiveHacks;
	}

	/** Merkt sich die aktiven Hacks (speichert nur, wenn sich etwas geändert hat). */
	public static void aktiveHacksSetzen(List<String> ids) {
		if (!ids.equals(aktiveHacks())) {
			daten.aktiveHacks = new ArrayList<>(ids);
			speichern();
		}
	}

	public static void speichern() {
		try {
			Files.createDirectories(datei().getParent());
			Files.writeString(datei(), GSON.toJson(daten));
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Einstellungen nicht speichern", e);
		}
	}
}
