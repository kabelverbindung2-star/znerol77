package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Das Menü umbauen (vor allem durch die KI): Karten verstecken, umbenennen, verschieben,
 * eigene Karten mit Befehlen, eigene Bereiche und Farben. Dazu "Rückgängig":
 * Vor jeder Änderung durch die KI wird der Stand gemerkt.
 * Versteckte Karten sind nie weg, die Suche findet sie immer.
 */
public final class MenueAnpassung {
	/** Bereiche, die man nicht verstecken kann (dort sind Rückgängig und Zurücksetzen). */
	private static final String KI_BEREICH = "KI";
	private static final int MAX_EIGENE_KARTEN = 40;
	private static final int MAX_EIGENE_BEREICHE = 4;

	// ---------------------------------------------------------------- Gespeicherte Daten

	public static final class Daten {
		Map<String, Karte> karten = new HashMap<>();
		List<EigeneKarte> eigene = new ArrayList<>();
		List<EigenerBereich> bereiche = new ArrayList<>();
		Map<String, String> bereichNamen = new HashMap<>();
		Map<String, String> bereichSymbole = new HashMap<>();
		List<String> versteckteBereiche = new ArrayList<>();
		/** Farben als "#RRGGBB" (null = Standard). */
		String akzent;
		String hintergrund;

		void reparieren() {
			if (karten == null) karten = new HashMap<>();
			if (eigene == null) eigene = new ArrayList<>();
			if (bereiche == null) bereiche = new ArrayList<>();
			if (bereichNamen == null) bereichNamen = new HashMap<>();
			if (bereichSymbole == null) bereichSymbole = new HashMap<>();
			if (versteckteBereiche == null) versteckteBereiche = new ArrayList<>();
			karten.values().removeIf(k -> k == null);
			eigene.removeIf(k -> k == null || k.id == null || k.befehl == null);
			bereiche.removeIf(b -> b == null || b.id == null);
		}
	}

	/** Änderungen an einer vorhandenen Karte. */
	public static final class Karte {
		boolean versteckt;
		String name;
		String bereich;
		String symbol;
		Integer platz;

		boolean leer() {
			return !versteckt && name == null && bereich == null && symbol == null && platz == null;
		}
	}

	/** Eine Karte, die einen Befehl ausführt (z. B. "!craft torch 16"). */
	public static final class EigeneKarte {
		String id;
		String name;
		String bereich;
		String symbol;
		String befehl;
		String text;

		public String id() {
			return "eigen:" + id;
		}

		public String name() {
			return name;
		}

		public String bereich() {
			return bereich;
		}

		public String befehl() {
			return befehl;
		}

		public String text() {
			return text == null ? "" : text;
		}

		public Item symbol() {
			return item(symbol, Items.COMMAND_BLOCK);
		}
	}

	public static final class EigenerBereich {
		String id;
		String name;
		String symbol;

		public String id() {
			return id;
		}

		public String name() {
			return name;
		}

		public Item symbol() {
			return item(symbol, Items.CHEST);
		}
	}

	private MenueAnpassung() {
	}

	private static Daten d() {
		return Einstellungen.menue();
	}

	// ---------------------------------------------------------------- Lesen (für das Menü)

	public static Karte karte(String id) {
		return d().karten.get(id);
	}

	public static boolean versteckt(String id) {
		Karte k = karte(id);
		return k != null && k.versteckt;
	}

	public static List<EigeneKarte> eigeneKarten() {
		return List.copyOf(d().eigene);
	}

	public static List<EigenerBereich> eigeneBereiche() {
		return List.copyOf(d().bereiche);
	}

	public static String bereichName(String schluessel, String standard) {
		String n = d().bereichNamen.get(schluessel);
		return n != null ? n : standard;
	}

	public static Item bereichSymbol(String schluessel, Item standard) {
		return item(d().bereichSymbole.get(schluessel), standard);
	}

	public static boolean bereichVersteckt(String schluessel) {
		return d().versteckteBereiche.contains(schluessel);
	}

	public static boolean angepasst() {
		Daten x = d();
		return !x.karten.isEmpty() || !x.eigene.isEmpty() || !x.bereiche.isEmpty() || !x.bereichNamen.isEmpty()
				|| !x.bereichSymbole.isEmpty() || !x.versteckteBereiche.isEmpty() || x.akzent != null || x.hintergrund != null;
	}

	/** Akzentfarbe (ARGB) oder der Standard. */
	public static int akzent(int standard) {
		Integer f = farbeLesen(d().akzent);
		return f != null ? f : standard;
	}

	/** Hintergrund-Tönung (ARGB, ohne Durchsicht) oder null. */
	public static Integer hintergrund() {
		return farbeLesen(d().hintergrund);
	}

	/** Item aus einem Minecraft-Namen ("diamond_pickaxe") oder dem Standard. */
	static Item item(String name, Item standard) {
		if (name == null || name.isBlank()) {
			return standard;
		}
		Identifier id = Identifier.tryParse(name.contains(":") ? name : "minecraft:" + name);
		if (id == null) {
			return standard;
		}
		return BuiltInRegistries.ITEM.getOptional(id).filter(i -> i != Items.AIR).orElse(standard);
	}

	// ---------------------------------------------------------------- Ändern (für die KI und das Fenster)

	/** Versteckt eine Karte oder zeigt sie wieder (aus dem Rechtsklick-Fenster). */
	public static void verstecken(String id, boolean versteckt) {
		if (id.startsWith("eigen:")) {
			return;
		}
		Karte k = d().karten.computeIfAbsent(id, x -> new Karte());
		k.versteckt = versteckt;
		aufraeumen(id);
		Einstellungen.speichern();
	}

	private static void aufraeumen(String id) {
		Karte k = d().karten.get(id);
		if (k != null && k.leer()) {
			d().karten.remove(id);
		}
	}

	/** Eine eigene Karte löschen (aus dem Rechtsklick-Fenster). */
	public static void eigeneLoeschen(String id) {
		String roh = id.startsWith("eigen:") ? id.substring(6) : id;
		d().eigene.removeIf(e -> e.id.equals(roh));
		Einstellungen.speichern();
	}

	/** Eine Karte ändern. Gibt zurück, was passiert ist. */
	public static String karteAendern(String karte, String aktion, String wert) {
		HelferMenu.Kachel k = karteFinden(karte);
		if (k == null) {
			return "Karte „" + karte + "“ nicht gefunden. Karten: " + kartenNamen();
		}
		String id = k.id();
		boolean eigen = id.startsWith("eigen:");
		EigeneKarte e = eigen ? eigeneVon(id) : null;
		Karte a = eigen ? null : d().karten.computeIfAbsent(id, x -> new Karte());
		String ergebnis;
		switch (aktion) {
			case "verstecken" -> {
				if (eigen) {
					return "Eigene Karten kann man nicht verstecken, nur löschen (aktion loeschen).";
				}
				a.versteckt = true;
				ergebnis = k.name() + " ist versteckt (die Suche findet sie noch).";
			}
			case "zeigen" -> {
				if (eigen) {
					return k.name() + " ist schon zu sehen.";
				}
				a.versteckt = false;
				ergebnis = k.name() + " ist wieder zu sehen.";
			}
			case "umbenennen" -> {
				String name = kurz(wert, 24);
				if (name.isEmpty()) {
					return "Neuer Name fehlt (wert).";
				}
				if (eigen) {
					e.name = name;
				} else {
					a.name = name;
				}
				ergebnis = k.name() + " heißt jetzt „" + name + "“.";
			}
			case "verschieben" -> {
				String bereich = bereichFinden(wert);
				if (bereich == null) {
					return "Bereich „" + wert + "“ nicht gefunden. Bereiche: " + bereichNamen()
							+ ". Neuen Bereich erst mit menue_bereich (aktion neu) anlegen.";
				}
				if (bereich.equals("FAVORITEN") || bereich.equals("WAYPOINTS")) {
					return "In diesen Bereich kann man keine Karten verschieben. Favorit: aktion favorit.";
				}
				if (eigen) {
					e.bereich = bereich;
				} else {
					a.bereich = bereich;
					a.versteckt = false;
				}
				ergebnis = k.name() + " ist jetzt im Bereich " + bereichAnzeige(bereich) + ".";
			}
			case "symbol" -> {
				Item item = itemFinden(wert);
				if (item == null) {
					return "Item „" + wert + "“ nicht gefunden. Englische Minecraft-Namen benutzen, z. B. diamond_pickaxe.";
				}
				String name = BuiltInRegistries.ITEM.getKey(item).getPath();
				if (eigen) {
					e.symbol = name;
				} else {
					a.symbol = name;
				}
				ergebnis = k.name() + " hat jetzt das Bild " + name + ".";
			}
			case "nach_vorne", "nach_hinten" -> {
				if (eigen) {
					// Eigene Karten stehen hinten; nach vorne = an den Anfang der Liste der eigenen Karten
					d().eigene.remove(e);
					if (aktion.equals("nach_vorne")) {
						d().eigene.add(0, e);
					} else {
						d().eigene.add(e);
					}
				} else {
					a.platz = aktion.equals("nach_vorne") ? platzGrenze(true) - 1 : platzGrenze(false) + 1;
				}
				ergebnis = k.name() + " steht jetzt " + (aktion.equals("nach_vorne") ? "vorne." : "hinten.");
			}
			case "loeschen" -> {
				if (!eigen) {
					return "Eingebaute Karten kann man nicht löschen, nur verstecken (aktion verstecken).";
				}
				d().eigene.remove(e);
				ergebnis = "Karte " + k.name() + " gelöscht.";
			}
			case "favorit" -> {
				Einstellungen.anpinnenUmschalten(id);
				ergebnis = k.name() + (Einstellungen.angepinnt(id) ? " ist jetzt Favorit." : " ist kein Favorit mehr.");
			}
			case "zuruecksetzen" -> {
				if (eigen) {
					return "Eigene Karten haben keinen Standard. Löschen mit aktion loeschen.";
				}
				d().karten.remove(id);
				ergebnis = k.name() + " ist wieder wie am Anfang.";
			}
			default -> {
				return "Unbekannte Aktion: " + aktion;
			}
		}
		if (!eigen) {
			aufraeumen(id);
		}
		Einstellungen.speichern();
		return ergebnis;
	}

	/**
	 * Karten werden nach "Platz" sortiert: ohne eigenen Platz ist es die normale Reihenfolge (0, 1, 2 …).
	 * Vorne = kleiner als alle, hinten = größer als alle.
	 */
	private static int platzGrenze(boolean vorne) {
		int wert = vorne ? 0 : 10000;
		for (Karte k : d().karten.values()) {
			if (k.platz != null) {
				wert = vorne ? Math.min(wert, k.platz) : Math.max(wert, k.platz);
			}
		}
		return wert;
	}

	/** Neue Karte mit Befehl. */
	public static String karteNeu(String name, String bereich, String befehl, String symbol, String text) {
		name = kurz(name, 24);
		befehl = befehl == null ? "" : befehl.replace('\n', ' ');
		if (befehl.length() > 120) {
			befehl = befehl.substring(0, 120);
		}
		if (name.isEmpty()) {
			return "Name fehlt.";
		}
		if (!befehl.startsWith("!") && !befehl.startsWith("/")) {
			return "Der Befehl muss mit ! (Befehle des Helfers, z. B. !craft torch 16) oder / (Minecraft-Befehl) anfangen.";
		}
		if (befehl.strip().equalsIgnoreCase("!ki") || befehl.toLowerCase(Locale.ROOT).startsWith("!ki ")) {
			return "Karten dürfen nicht die KI selbst fragen.";
		}
		if (d().eigene.size() >= MAX_EIGENE_KARTEN) {
			return "Es gibt schon " + MAX_EIGENE_KARTEN + " eigene Karten. Erst welche löschen.";
		}
		String b = bereich == null || bereich.isBlank() ? "SKRIPTE" : bereichFinden(bereich);
		if (b == null) {
			return "Bereich „" + bereich + "“ nicht gefunden. Bereiche: " + bereichNamen();
		}
		if (b.equals("FAVORITEN") || b.equals("WAYPOINTS")) {
			b = "SKRIPTE";
		}
		EigeneKarte e = new EigeneKarte();
		e.id = neueId(name);
		e.name = name;
		e.bereich = b;
		Item item = itemFinden(symbol);
		e.symbol = item != null ? BuiltInRegistries.ITEM.getKey(item).getPath() : null;
		e.befehl = befehl;
		e.text = kurz(text, 120);
		d().eigene.add(e);
		Einstellungen.speichern();
		boolean einfuegen = befehl.endsWith(" ") || befehl.endsWith("…") || befehl.endsWith("...");
		return "Karte „" + name + "“ im Bereich " + bereichAnzeige(b) + " angelegt. Klick darauf "
				+ (einfuegen ? "öffnet den Chat mit „" + befehl.strip() + "“ zum Ergänzen." : "führt „" + befehl + "“ aus.");
	}

	private static String neueId(String name) {
		String basis = Skripte.dateiName(name);
		String id = basis;
		int n = 2;
		while (eigeneVon("eigen:" + id) != null) {
			id = basis + "_" + n++;
		}
		return id;
	}

	private static EigeneKarte eigeneVon(String id) {
		String roh = id.startsWith("eigen:") ? id.substring(6) : id;
		for (EigeneKarte e : d().eigene) {
			if (e.id.equals(roh)) {
				return e;
			}
		}
		return null;
	}

	/** Bereich ändern oder neu anlegen. */
	public static String bereichAendern(String bereich, String aktion, String wert) {
		if (aktion.equals("neu")) {
			String name = kurz(bereich, 16);
			if (name.isEmpty()) {
				return "Name fehlt.";
			}
			if (bereichFinden(name) != null) {
				return "Diesen Bereich gibt es schon.";
			}
			if (d().bereiche.size() >= MAX_EIGENE_BEREICHE) {
				return "Es gibt schon " + MAX_EIGENE_BEREICHE + " eigene Bereiche.";
			}
			EigenerBereich b = new EigenerBereich();
			b.id = "eigen_" + Skripte.dateiName(name);
			b.name = name;
			Item item = itemFinden(wert);
			b.symbol = item != null ? BuiltInRegistries.ITEM.getKey(item).getPath() : null;
			d().bereiche.add(b);
			Einstellungen.speichern();
			return "Bereich „" + name + "“ angelegt. Er ist leer, bis du Karten hinein verschiebst oder neue anlegst.";
		}
		String b = bereichFinden(bereich);
		if (b == null) {
			return "Bereich „" + bereich + "“ nicht gefunden. Bereiche: " + bereichNamen();
		}
		EigenerBereich eigen = eigenerBereich(b);
		String alt = bereichAnzeige(b);
		String ergebnis;
		switch (aktion) {
			case "umbenennen" -> {
				String name = kurz(wert, 16);
				if (name.isEmpty()) {
					return "Neuer Name fehlt (wert).";
				}
				if (eigen != null) {
					eigen.name = name;
				} else {
					d().bereichNamen.put(b, name);
				}
				ergebnis = "Bereich " + alt + " heißt jetzt „" + name + "“.";
			}
			case "symbol" -> {
				Item item = itemFinden(wert);
				if (item == null) {
					return "Item „" + wert + "“ nicht gefunden.";
				}
				String name = BuiltInRegistries.ITEM.getKey(item).getPath();
				if (eigen != null) {
					eigen.symbol = name;
				} else {
					d().bereichSymbole.put(b, name);
				}
				ergebnis = "Bereich " + alt + " hat jetzt das Bild " + name + ".";
			}
			case "verstecken" -> {
				if (b.equals(KI_BEREICH)) {
					return "Den Bereich KI kann man nicht verstecken (dort ist Rückgängig).";
				}
				if (!d().versteckteBereiche.contains(b)) {
					d().versteckteBereiche.add(b);
				}
				ergebnis = "Bereich " + alt + " ist versteckt (die Suche findet seine Karten noch).";
			}
			case "zeigen" -> {
				d().versteckteBereiche.remove(b);
				ergebnis = "Bereich " + alt + " ist wieder zu sehen.";
			}
			case "loeschen" -> {
				if (eigen == null) {
					return "Eingebaute Bereiche kann man nicht löschen, nur verstecken.";
				}
				d().bereiche.remove(eigen);
				// Karten darin kommen zurück an ihren alten Platz, eigene Karten nach Skripte
				d().karten.values().forEach(k -> {
					if (b.equals(k.bereich)) {
						k.bereich = null;
					}
				});
				d().eigene.forEach(e -> {
					if (b.equals(e.bereich)) {
						e.bereich = "SKRIPTE";
					}
				});
				d().karten.values().removeIf(Karte::leer);
				ergebnis = "Bereich " + alt + " gelöscht. Seine Karten sind wieder an ihrem alten Platz.";
			}
			default -> {
				return "Unbekannte Aktion: " + aktion;
			}
		}
		Einstellungen.speichern();
		return ergebnis;
	}

	private static EigenerBereich eigenerBereich(String id) {
		for (EigenerBereich b : d().bereiche) {
			if (b.id.equals(id)) {
				return b;
			}
		}
		return null;
	}

	/** Farbe ändern: teil akzent oder hintergrund, farbe als Name, #RRGGBB oder "standard". */
	public static String farbe(String teil, String farbe) {
		String f = farbe == null ? "" : farbe.strip().toLowerCase(Locale.ROOT);
		String wert = null;
		if (!(f.isEmpty() || f.equals("standard") || f.equals("normal"))) {
			Integer rgb = FARBNAMEN.get(f);
			if (rgb == null && f.matches("#?[0-9a-f]{6}")) {
				rgb = Integer.parseInt(f.replace("#", ""), 16);
			}
			if (rgb == null) {
				return "Farbe „" + farbe + "“ kenne ich nicht. Möglich: " + String.join(", ", FARBNAMEN.keySet())
						+ " oder #RRGGBB.";
			}
			wert = String.format("#%06X", rgb);
		}
		if (teil.equals("hintergrund")) {
			d().hintergrund = wert;
		} else {
			d().akzent = wert;
		}
		Einstellungen.speichern();
		return (teil.equals("hintergrund") ? "Hintergrund" : "Akzentfarbe") + ": " + (wert == null ? "Standard" : farbe) + ".";
	}

	private static final Map<String, Integer> FARBNAMEN = new LinkedHashMap<>();

	static {
		FARBNAMEN.put("blau", 0x3B82F6);
		FARBNAMEN.put("rot", 0xEF4444);
		FARBNAMEN.put("grün", 0x22C55E);
		FARBNAMEN.put("gelb", 0xEAB308);
		FARBNAMEN.put("orange", 0xF97316);
		FARBNAMEN.put("lila", 0xA855F7);
		FARBNAMEN.put("pink", 0xEC4899);
		FARBNAMEN.put("türkis", 0x14B8A6);
		FARBNAMEN.put("weiß", 0xE5E7EB);
		FARBNAMEN.put("grau", 0x6B7280);
		FARBNAMEN.put("schwarz", 0x0A0A0A);
		FARBNAMEN.put("braun", 0x92400E);
		FARBNAMEN.put("gruen", 0x22C55E);
		FARBNAMEN.put("tuerkis", 0x14B8A6);
		FARBNAMEN.put("weiss", 0xE5E7EB);
		FARBNAMEN.put("blue", 0x3B82F6);
		FARBNAMEN.put("red", 0xEF4444);
		FARBNAMEN.put("green", 0x22C55E);
		FARBNAMEN.put("purple", 0xA855F7);
	}

	private static Integer farbeLesen(String f) {
		if (f == null || !f.matches("#[0-9A-Fa-f]{6}")) {
			return null;
		}
		return 0xFF000000 | Integer.parseInt(f.substring(1), 16);
	}

	/** Alles am Menü wieder wie am Anfang (Rückgängig geht trotzdem). */
	public static String zuruecksetzen() {
		Daten neu = new Daten();
		Daten alt = d();
		alt.karten = neu.karten;
		alt.eigene = neu.eigene;
		alt.bereiche = neu.bereiche;
		alt.bereichNamen = neu.bereichNamen;
		alt.bereichSymbole = neu.bereichSymbole;
		alt.versteckteBereiche = neu.versteckteBereiche;
		alt.akzent = null;
		alt.hintergrund = null;
		Einstellungen.speichern();
		return "Das Menü ist wieder wie am Anfang.";
	}

	// ---------------------------------------------------------------- Suchen

	private static String norm(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).replace("ß", "ss").replace("ä", "ae").replace("ö", "oe")
				.replace("ü", "ue").replaceAll("[^a-z0-9]", "");
	}

	/** Karte nach ID, Namen oder Teil des Namens. */
	static HelferMenu.Kachel karteFinden(String suche) {
		String n = norm(suche);
		if (n.isEmpty()) {
			return null;
		}
		List<HelferMenu.Kachel> alle = HelferMenu.alleKartenFuerKi();
		for (HelferMenu.Kachel k : alle) {
			if (norm(k.id()).equals(n) || norm(k.name()).equals(n) || norm(HelferMenu.originalName(k)).equals(n)) {
				return k;
			}
		}
		for (HelferMenu.Kachel k : alle) {
			String name = norm(k.name());
			if (name.contains(n) || norm(HelferMenu.originalName(k)).contains(n) || (name.length() >= 4 && n.contains(name))) {
				return k;
			}
		}
		return null;
	}

	/** Schlüssel eines Bereichs nach Name oder Schlüssel. */
	static String bereichFinden(String suche) {
		String n = norm(suche);
		if (n.isEmpty()) {
			return null;
		}
		for (HelferMenu.Seite s : HelferMenu.alleSeiten(true)) {
			if (norm(s.schluessel()).equals(n) || norm(s.name()).equals(n) || norm(s.standardName()).equals(n)) {
				return s.schluessel();
			}
		}
		for (HelferMenu.Seite s : HelferMenu.alleSeiten(true)) {
			if (norm(s.name()).contains(n) || norm(s.standardName()).contains(n)) {
				return s.schluessel();
			}
		}
		return null;
	}

	static String bereichAnzeige(String schluessel) {
		for (HelferMenu.Seite s : HelferMenu.alleSeiten(true)) {
			if (s.schluessel().equals(schluessel)) {
				return s.name();
			}
		}
		return schluessel;
	}

	private static Item itemFinden(String wert) {
		if (wert == null || wert.isBlank()) {
			return null;
		}
		String w = wert.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
		Item item = item(w, null);
		if (item != null) {
			return item;
		}
		// Deutsche Namen (so, wie das Spiel sie anzeigt)
		String n = norm(wert);
		for (Item i : BuiltInRegistries.ITEM) {
			if (norm(new ItemStack(i).getHoverName().getString()).equals(n)) {
				return i;
			}
		}
		return null;
	}

	private static String kurz(String s, int max) {
		if (s == null) {
			return "";
		}
		s = s.strip().replace('\n', ' ');
		return s.length() > max ? s.substring(0, max) : s;
	}

	static String kartenNamen() {
		List<String> namen = new ArrayList<>();
		for (HelferMenu.Kachel k : HelferMenu.alleKartenFuerKi()) {
			namen.add(k.name());
		}
		return String.join(", ", namen);
	}

	static String bereichNamen() {
		List<String> namen = new ArrayList<>();
		for (HelferMenu.Seite s : HelferMenu.alleSeiten(true)) {
			namen.add(s.name());
		}
		return String.join(", ", namen);
	}

	/** Kurze Übersicht für die KI: Bereiche mit ihren Karten. */
	static String uebersicht() {
		StringBuilder s = new StringBuilder();
		List<HelferMenu.Kachel> alle = HelferMenu.alleKartenFuerKi();
		for (HelferMenu.Seite seite : HelferMenu.alleSeiten(true)) {
			if (seite.schluessel().equals("FAVORITEN") || seite.schluessel().equals("WAYPOINTS")) {
				continue;
			}
			s.append(seite.name());
			if (bereichVersteckt(seite.schluessel())) {
				s.append(" (versteckt)");
			}
			s.append(": ");
			List<String> namen = new ArrayList<>();
			for (HelferMenu.Kachel k : alle) {
				if (k.bereich().equals(seite.schluessel())) {
					namen.add(k.name() + (versteckt(k.id()) ? " (versteckt)" : ""));
				}
			}
			s.append(namen.isEmpty() ? "leer" : String.join(", ", namen)).append("; ");
		}
		return s.toString();
	}

	// ---------------------------------------------------------------- Befehle der eigenen Karten

	/** Führt den Befehl einer eigenen Karte aus. Endet er mit Leerzeichen oder "…", öffnet sich der Chat zum Ergänzen. */
	public static void befehlAusfuehren(Minecraft mc, String befehl) {
		if (mc.player == null || mc.getSingleplayerServer() == null) {
			return;
		}
		if (befehl.endsWith(" ") || befehl.endsWith("…") || befehl.endsWith("...")) {
			String text = befehl.replaceAll("(…|\\.\\.\\.)$", "").stripTrailing() + " ";
			mc.setScreenAndShow(new ChatScreen(text, false));
			return;
		}
		mc.gui.setScreen(null);
		if (befehl.startsWith("/")) {
			mc.player.connection.sendCommand(befehl.substring(1));
		} else if (!SurvivalHelferClient.eigenerBefehl(befehl)) {
			mc.player.sendSystemMessage(Component.literal("[Helfer] Unbekannter Befehl: " + befehl).withStyle(ChatFormatting.RED));
		}
	}

	// ---------------------------------------------------------------- Rückgängig

	/** Ein gemerkter Stand. Skripte: nur die von der KI (Name → Inhalt). */
	private record Stand(String was, String einstellungen, Map<String, String> kiSkripte,
			List<Waypoints.Punkt> waypoints, Map<String, Boolean> hacks) {
	}

	private static final int MAX_SCHRITTE = 20;
	private static final Deque<Stand> VERLAUF = new ArrayDeque<>();

	/** Merkt den jetzigen Stand (im Spiel-Thread aufrufen). */
	public static void sichern(String was) {
		Map<String, Boolean> hacks = new HashMap<>();
		for (Hacks.Hack h : Hacks.ALLE) {
			hacks.put(h.id(), h.istAn());
		}
		VERLAUF.push(new Stand(was, Einstellungen.alsJson(), kiSkripte(), List.copyOf(Waypoints.alle()), hacks));
		while (VERLAUF.size() > MAX_SCHRITTE) {
			VERLAUF.removeLast();
		}
	}

	public static int schritte() {
		return VERLAUF.size();
	}

	/** Macht die letzte Änderung der KI rückgängig. Gibt zurück, was passiert ist. */
	public static String zurueck(Minecraft mc) {
		// Stände, bei denen sich nichts geändert hat (z. B. die KI fand eine Karte nicht), überspringen
		Stand s = VERLAUF.poll();
		while (s != null && gleichWieJetzt(s)) {
			s = VERLAUF.poll();
		}
		if (s == null) {
			return "Es gibt nichts zum Rückgängigmachen.";
		}
		Einstellungen.ausJson(s.einstellungen());
		skripteZuruecksetzen(s.kiSkripte());
		for (Waypoints.Punkt p : List.copyOf(Waypoints.alle())) {
			if (!s.waypoints().contains(p)) {
				Waypoints.entfernen(p);
			}
		}
		for (Hacks.Hack h : Hacks.ALLE) {
			Boolean vorher = s.hacks().get(h.id());
			if (vorher != null && vorher != h.istAn() && mc.getSingleplayerServer() != null) {
				SurvivalHelferClient.setzen(mc, h, vorher, false);
			}
		}
		Xray.neuZeichnen(mc);
		return "Rückgängig: „" + s.was() + "“. Gecraftete Items und gehandelte Bücher bleiben aber.";
	}

	private static boolean gleichWieJetzt(Stand s) {
		for (Hacks.Hack h : Hacks.ALLE) {
			if (!Boolean.valueOf(h.istAn()).equals(s.hacks().get(h.id()))) {
				return false;
			}
		}
		return s.einstellungen().equals(Einstellungen.alsJson()) && s.waypoints().equals(Waypoints.alle())
				&& s.kiSkripte().equals(kiSkripte());
	}

	private static Map<String, String> kiSkripte() {
		Map<String, String> m = new HashMap<>();
		try (Stream<Path> dateien = Files.list(Skripte.ordner())) {
			for (Path p : dateien.filter(p -> p.toString().endsWith(".lua")).toList()) {
				if (Skripte.vonKi(p)) {
					m.put(p.getFileName().toString(), Files.readString(p, StandardCharsets.UTF_8));
				}
			}
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Skripte nicht merken", e);
		}
		return m;
	}

	/** Nur Skripte der KI werden angefasst, deine eigenen nie. */
	private static void skripteZuruecksetzen(Map<String, String> vorher) {
		Map<String, String> jetzt = kiSkripte();
		if (jetzt.equals(vorher)) {
			return;
		}
		try {
			for (String name : jetzt.keySet()) {
				if (!vorher.containsKey(name)) {
					Files.deleteIfExists(Skripte.ordner().resolve(name));
				}
			}
			for (Map.Entry<String, String> e : vorher.entrySet()) {
				Path ziel = Skripte.ordner().resolve(e.getKey());
				// Hat der Spieler die Datei inzwischen zu seiner eigenen gemacht, nicht überschreiben
				if (Files.exists(ziel) && !Skripte.vonKi(ziel)) {
					continue;
				}
				Files.writeString(ziel, e.getValue(), StandardCharsets.UTF_8);
			}
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Skripte nicht zurücksetzen", e);
		}
		Skripte.neuLaden(false);
	}
}
