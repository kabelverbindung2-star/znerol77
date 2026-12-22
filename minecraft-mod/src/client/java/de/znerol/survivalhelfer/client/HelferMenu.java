package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * Das Menü (Rechte Umschalttaste) im modernen Stil:
 * links die Bereiche, rechts Kacheln mit Symbolen, oben eine Suche.
 * Linksklick schaltet an/aus, Rechtsklick öffnet die Einstellungen der Kachel (mit Taste und Favorit).
 */
public class HelferMenu extends Screen {
	// Farben
	// Diese Farben kann man ändern (Menü-Anpassung), deshalb nicht final
	static int HINTERGRUND = 0xF2111318;
	static int SEITE = 0xF20B0C10;
	static final int RAND = 0xFF262B36;
	static final int KARTE = 0xFF1A1E27;
	static final int KARTE_DRAUF = 0xFF232938;
	static int KARTE_AN = 0xFF1B2B48;
	static int AKZENT = 0xFF3B82F6;
	static final int TEXT = 0xFFE6E9EF;
	static final int GRAU = 0xFF8A93A6;
	static final int DUNKEL = 0xFF5A6273;
	static final int GRUEN = 0xFF4ADE80;
	static final int ROT = 0xFFF87171;
	static final int TUERKIS = 0xFF67E8F9;
	static final int GOLD = 0xFFFACC15;

	private static final int SEITE_BREITE = 118;
	private static final int ZEILE = 20;
	private static final int KARTE_HOEHE = 50;
	private static final int LUECKE = 6;

	/** Die Bereiche links. */
	private enum Bereich {
		FAVORITEN("Favoriten", () -> Items.NETHER_STAR),
		SEHEN(Hacks.SEHEN, () -> Items.SPYGLASS),
		BEWEGEN(Hacks.BEWEGEN, () -> Items.FEATHER),
		UEBERLEBEN(Hacks.UEBERLEBEN, () -> Items.GOLDEN_APPLE),
		KAMPF(Hacks.KAMPF, () -> Items.NETHERITE_SWORD),
		AUSSEHEN("Aussehen", () -> Items.PAINTING),
		SKRIPTE("Skripte", () -> Items.WRITABLE_BOOK),
		KI("KI", () -> Items.AMETHYST_SHARD),
		WAYPOINTS("Waypoints", () -> Items.RECOVERY_COMPASS),
		MODS("Mods", () -> Items.CHEST);

		final String name;
		final Supplier<Item> symbol;

		Bereich(String name, Supplier<Item> symbol) {
			this.name = name;
			this.symbol = symbol;
		}
	}

	/**
	 * Eine Kachel. {@code an} ist null bei Einstellungen ohne An/Aus,
	 * {@code wert} ist null bei normalen Hilfen, {@code klick} null bei reinen Infos.
	 */
	record Kachel(String id, String name, String original, String bereich, Supplier<Item> symbol,
			BooleanSupplier an, Supplier<String> wert, String text, KeyMapping taste, Runnable klick) {
		Kachel(String id, String name, Bereich bereich, Supplier<Item> symbol,
				BooleanSupplier an, Supplier<String> wert, String text, KeyMapping taste, Runnable klick) {
			this(id, name, name, bereich.name(), symbol, an, wert, text, taste, klick);
		}

		Kachel mit(String neuerName, String neuerBereich, Supplier<Item> neuesSymbol) {
			return new Kachel(id, neuerName, original, neuerBereich, neuesSymbol, an, wert, text, taste, klick);
		}
	}

	/** Ein Bereich in der Seitenleiste (eingebaut oder selbst angelegt). */
	record Seite(String schluessel, String name, String standardName, Supplier<Item> symbol) {
	}

	/** Alle Bereiche in ihrer Reihenfolge, mit Anpassungen. */
	static List<Seite> alleSeiten(boolean mitVersteckten) {
		List<Seite> liste = new ArrayList<>();
		for (Bereich b : Bereich.values()) {
			String key = b.name();
			if (!mitVersteckten && MenueAnpassung.bereichVersteckt(key)) {
				continue;
			}
			Item standard = b.symbol.get();
			liste.add(new Seite(key, MenueAnpassung.bereichName(key, b.name), b.name,
					() -> MenueAnpassung.bereichSymbol(key, standard)));
		}
		for (MenueAnpassung.EigenerBereich e : MenueAnpassung.eigeneBereiche()) {
			if (!mitVersteckten && MenueAnpassung.bereichVersteckt(e.id())) {
				continue;
			}
			liste.add(new Seite(e.id(), e.name(), e.name(), e::symbol));
		}
		return liste;
	}

	private static Seite seite(String schluessel) {
		for (Seite s : alleSeiten(true)) {
			if (s.schluessel().equals(schluessel)) {
				return s;
			}
		}
		return null;
	}

	/** Farben aus der Menü-Anpassung übernehmen. */
	static void farbenAnwenden() {
		AKZENT = MenueAnpassung.akzent(0xFF3B82F6);
		KARTE_AN = AKZENT == 0xFF3B82F6 ? 0xFF1B2B48 : mischen(KARTE, AKZENT, 0.22F);
		Integer h = MenueAnpassung.hintergrund();
		if (h == null) {
			HINTERGRUND = 0xF2111318;
			SEITE = 0xF20B0C10;
		} else {
			HINTERGRUND = 0xF2000000 | (mischen(0xFF111318, h, 0.22F) & 0xFFFFFF);
			SEITE = 0xF2000000 | (mischen(0xFF0B0C10, h, 0.14F) & 0xFFFFFF);
		}
	}

	private static int mischen(int a, int b, float anteil) {
		int r = Math.round(((a >> 16) & 0xFF) * (1 - anteil) + ((b >> 16) & 0xFF) * anteil);
		int g = Math.round(((a >> 8) & 0xFF) * (1 - anteil) + ((b >> 8) & 0xFF) * anteil);
		int bl = Math.round((a & 0xFF) * (1 - anteil) + (b & 0xFF) * anteil);
		return 0xFF000000 | (r << 16) | (g << 8) | bl;
	}

	/** Eine Stelle, die man anklicken kann (wird bei jedem Bild neu gemerkt). */
	private record Flaeche(int x, int y, int b, int h, Runnable links, Runnable rechts) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	/** Schlüssel des offenen Bereichs (z. B. "SEHEN" oder "eigen_bauen"). */
	private static String offen = "SEHEN";
	private static String sucheMerken = "";
	private static String nameMerken = "";
	private static double scroll;

	private final List<Flaeche> flaechen = new ArrayList<>();
	private final Map<Item, ItemStack> stapel = new HashMap<>();

	private EditBox suche;
	private EditBox nameFeld;

	// Maße, in init() berechnet
	private int px;
	private int py;
	private int pb;
	private int ph;
	private int ix;
	private int iy;
	private int ib;
	private int ih;

	public HelferMenu() {
		super(Component.literal("Saskia Client"));
	}

	private static boolean offen(Bereich b) {
		return b.name().equals(offen);
	}

	/** Gibt es den offenen Bereich noch (nicht versteckt, nicht gelöscht)? Sonst Sehen. */
	private static void offenPruefen() {
		for (Seite s : alleSeiten(false)) {
			if (s.schluessel().equals(offen)) {
				return;
			}
		}
		List<Seite> seiten = alleSeiten(false);
		offen = seiten.stream().anyMatch(x -> x.schluessel().equals("SEHEN")) || seiten.isEmpty() ? "SEHEN"
				: seiten.get(0).schluessel();
	}

	@Override
	protected void init() {
		farbenAnwenden();
		offenPruefen();
		if (offen(Bereich.KI)) {
			Ki.pruefen();
		}
		pb = Math.min(this.width - 16, 460);
		ph = Math.min(this.height - 16, 300);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		ix = px + SEITE_BREITE + 12;
		ib = px + pb - 12 - ix;
		iy = py + 36;
		ih = py + ph - 18 - iy;

		int sucheBreite = Math.min(130, ib / 2);
		suche = new EditBox(this.font, px + pb - 12 - sucheBreite + 16, py + 13, sucheBreite - 20, 10, Component.literal("Suche"));
		suche.setBordered(false);
		suche.setMaxLength(30);
		suche.setTextColor(TEXT);
		suche.setHint(Component.literal("Suchen …").withStyle(ChatFormatting.DARK_GRAY));
		suche.setValue(sucheMerken);
		suche.setResponder(text -> {
			sucheMerken = text;
			scroll = 0;
		});
		addRenderableWidget(suche);

		nameFeld = null;
		if (offen(Bereich.WAYPOINTS)) {
			nameFeld = new EditBox(this.font, ix + 8, iy + 6, ib - 116, 10, Component.literal("Name"));
			nameFeld.setBordered(false);
			nameFeld.setMaxLength(24);
			nameFeld.setTextColor(TEXT);
			nameFeld.setHint(Component.literal("Name, z. B. Haus").withStyle(ChatFormatting.DARK_GRAY));
			nameFeld.setValue(nameMerken);
			nameFeld.setResponder(text -> nameMerken = text);
			addRenderableWidget(nameFeld);
		}
	}

	// ------------------------------------------------------------------ Kacheln

	private List<Kachel> alleKacheln() {
		List<Kachel> liste = new ArrayList<>();
		for (Hacks.Hack hack : Hacks.ALLE) {
			Bereich bereich = switch (hack.kategorie()) {
				case Hacks.BEWEGEN -> Bereich.BEWEGEN;
				case Hacks.UEBERLEBEN -> Bereich.UEBERLEBEN;
				case Hacks.KAMPF -> Bereich.KAMPF;
				default -> Bereich.SEHEN;
			};
			liste.add(new Kachel(hack.id(), hack.name(), bereich, hack.symbol(), hack.an(), null, hack.text(),
					SurvivalHelferClient.tasteVon(hack),
					() -> SurvivalHelferClient.setzen(this.minecraft, hack, !hack.istAn(), false)));
			if (hack.id().equals("mob_warnung")) {
				liste.add(new Kachel("mob_auswahl", "Mob-Auswahl", Bereich.SEHEN, () -> Items.ZOMBIE_SPAWN_EGG, null,
						() -> Einstellungen.mobAuswahl().size() + " Arten",
						"Welche Mobs Mob-ESP, Mob-Radar und Mob-Warnung zeigen. Klick zum Auswählen.", null,
						() -> this.minecraft.setScreenAndShow(new MobAuswahlScreen())));
				liste.add(new Kachel("warn_abstand", "Warn-Abstand", Bereich.SEHEN, () -> Items.TRIPWIRE_HOOK, null,
						() -> Einstellungen.warnAbstand() + " m", "Ab welcher Entfernung die Mob-Warnung kommt.", null,
						Einstellungen::naechsterWarnAbstand));
			}
			if (hack.id().equals("xray")) {
				liste.add(new Kachel("xray_bloecke", "X-Ray-Blöcke", Bereich.SEHEN, () -> Items.DIAMOND_ORE, null,
						Xray::beschreibung,
						"Welche Blöcke X-Ray zeigt. Ändern mit der KI, z. B. „!ki zeig nur Diamanten“. Klick: zurück auf alle Erze.",
						null, () -> Xray.auswahlSetzen(this.minecraft, null)));
			}
			if (hack.id().equals("fliegen")) {
				liste.add(new Kachel("flug_hoehe", "Flug-Höhe", Bereich.BEWEGEN, () -> Items.LADDER, null,
						Einstellungen::flugHoeheName, "Wie hoch du beim Fliegen über dem Boden höchstens kommst.", null,
						Einstellungen::naechsteFlugHoehe));
			}
			if (hack.id().equals("auto_essen")) {
				liste.add(new Kachel("bibliothekar", "Bibliothekar", Bereich.UEBERLEBEN, () -> Items.LECTERN,
						de.znerol.survivalhelfer.AutoBibliothekar::laeuft, null,
						"Schau auf ein Lesepult mit Dorfbewohner und klick: Das Pult wird immer neu hingestellt, bis er das Buch unten anbietet.",
						null, () -> Bibliothekar.umschalten(this.minecraft)));
				liste.add(new Kachel("holbot", "Hol-Bot", Bereich.UEBERLEBEN, () -> Items.STONE_PICKAXE, HolBot::aktiv, null,
						"Holt dir etwas: läuft hin, baut ab und craftet (z. B. !hol pickaxe, !hol holz 10). Flieht vor Monstern, "
								+ "greift nie an. Klick: Chat öffnen, oder stoppen, wenn er läuft.",
						null, () -> {
							if (HolBot.aktiv()) {
								HolBot.starten(this.minecraft, "stop");
							} else {
								MenueAnpassung.befehlAusfuehren(this.minecraft, "!hol ");
							}
						}));
				liste.add(new Kachel("bibliothekar_ziel", "Buch", Bereich.UEBERLEBEN, () -> Items.ENCHANTED_BOOK, null,
						Bibliothekar::zielName, "Welche Verzauberung der Auto-Bibliothekar sucht (höchste Stufe). Klick zum Wechseln.",
						null, Einstellungen::naechstesBibliothekarZiel));
			}
			if (hack.id().equals("info")) {
				liste.add(new Kachel("zeit", "Zeit", Bereich.SEHEN, () -> Items.CLOCK, null,
						() -> Einstellungen.ZEIT_NAMEN[Einstellungen.zeit()],
						"Immer Tag oder Nacht, nur für dich. Die echte Uhrzeit bleibt.", null, Einstellungen::naechsteZeit));
			}
		}
		liste.add(new Kachel("sichtfeld", "Sichtfeld", Bereich.AUSSEHEN, () -> Items.GLASS_PANE, null,
				Einstellungen::fovName, "Wie weit du zur Seite siehst.", null, Einstellungen::naechsterFov));
		liste.add(new Kachel("fadenkreuz", "Fadenkreuz", Bereich.AUSSEHEN, () -> Items.TARGET, null,
				() -> Einstellungen.FADENKREUZ_NAMEN[Einstellungen.fadenkreuz()], "Form vom Fadenkreuz.", null,
				Einstellungen::naechstesFadenkreuz));
		liste.add(new Kachel("farbe", "Farbe", Bereich.AUSSEHEN, HelferMenu::farbSymbol, null,
				Einstellungen::farbName, "Farbe vom Fadenkreuz.", null, Einstellungen::naechsteFarbe));
		liste.add(new Kachel("hilfen_liste", "Hilfen-Liste", Bereich.AUSSEHEN, () -> Items.PAPER,
				Einstellungen::hilfenListe, null, "Liste der aktiven Hilfen am Bildschirmrand.", null,
				Einstellungen::hilfenListeUmschalten));
		liste.add(new Kachel("zoom", "Zoom", Bereich.AUSSEHEN, () -> Items.SPYGLASS, null,
				() -> "Taste halten", "Heranzoomen, solange die Taste gedrückt ist.",
				SurvivalHelferClient.zoomTaste(), null));
		liste.add(new Kachel("freelook", "Freelook", Bereich.AUSSEHEN, () -> Items.ENDER_EYE, null,
				() -> "Taste halten", "Taste halten: Kamera dreht sich frei um dich herum, deine Figur schaut und läuft "
						+ "weiter geradeaus. Standard: linke Alt-Taste (Rechtsklick zum Ändern).",
				SurvivalHelferClient.freelookTaste(), null));
		liste.add(new Kachel("speer", "Speer-Taste", Bereich.BEWEGEN, () -> Items.IRON_SPEAR, null,
				() -> "Taste drücken", "Nimmt deinen Speer (am liebsten mit Ausfall) in die Hand. Zustechen machst du selbst, "
						+ "danach wechselt er zurück. Zweimal drücken: sofort zurück.",
				SurvivalHelferClient.speerTaste(), null));
		for (Skripte.Skript skript : Skripte.alle()) {
			liste.add(new Kachel("skript:" + skript.name, skript.name, Bereich.SKRIPTE,
					() -> skript.fehler != null ? Items.BARRIER : Items.WRITABLE_BOOK,
					skript::an, skript.fehler != null ? () -> "FEHLER" : null,
					(skript.beschreibung.isEmpty() ? "Skript " + skript.name + ".lua" : skript.beschreibung)
							+ (skript.fehler != null ? "  Fehler: " + skript.fehler : ""),
					null, () -> Skripte.umschalten(skript)));
		}
		liste.add(new Kachel("skripte_ordner", "Ordner öffnen", Bereich.SKRIPTE, () -> Items.BOOKSHELF, null,
				() -> "Bearbeiten", "Öffnet den Ordner mit den Skripten. Dort liegt auch die ANLEITUNG.md.", null,
				() -> Util.getPlatform().openPath(Skripte.ordner())));
		liste.add(new Kachel("skripte_neu", "Neu laden", Bereich.SKRIPTE, () -> Items.REPEATER, null,
				() -> "Klicken", "Lädt alle Skripte neu. Passiert sonst auch von selbst nach dem Speichern.", null,
				() -> Skripte.neuLaden(true)));
		liste.add(new Kachel("ki_status", "Ollama", Bereich.KI, () -> Items.AMETHYST_SHARD, Ki::verbunden,
				() -> Ki.denkt() ? "Denkt …" : Ki.status(),
				"Lokale KI auf deinem PC (ollama.com). Klick prüft die Verbindung. Adresse: " + Einstellungen.kiAdresse(), null,
				Ki::pruefen));
		liste.add(new Kachel("ki_modell", "Modell", Bereich.KI, () -> Items.ECHO_SHARD, null,
				() -> Ki.modell().isEmpty() ? "keins" : Ki.modell().replace(":latest", ""),
				"Welches KI-Modell antwortet. Klick wechselt zum nächsten installierten Modell.", null,
				Ki::naechstesModell));
		liste.add(new Kachel("ki_neu", "Neu anfangen", Bereich.KI, () -> Items.BOOK, null,
				() -> "Klicken", "Die KI vergisst das bisherige Gespräch (wie \"!ki neu\").", null,
				() -> {
					Ki.verlaufLoeschen();
					onClose();
				}));
		liste.add(new Kachel("ki_hilfe", "So geht's", Bereich.KI, () -> Items.ENCHANTED_BOOK, null,
				() -> "!ki Frage",
				"Im Chat: \"!ki Frage\". Die KI kann Fragen beantworten, Hilfen an/aus schalten und Waypoints setzen "
						+ "(z. B. \"!ki mach X-Ray an\"). Sie läuft auf deinem PC, nichts geht ins Internet.", null, null));
		liste.add(new Kachel("tasten_steuerung", "Tasten in Steuerung", Bereich.AUSSEHEN, () -> Items.TRIPWIRE_HOOK,
				Einstellungen.TASTEN_ZEIGEN::an, () -> Einstellungen.TASTEN_ZEIGEN.an() ? "sichtbar" : "versteckt",
				"Zeigt die Tasten des Saskia Clients unter Optionen → Steuerung → Tastenbelegung. Normal versteckt: "
						+ "ändern geht hier im Menü mit Rechtsklick auf eine Karte.", null,
				() -> {
					Einstellungen.TASTEN_ZEIGEN.setzen(Einstellungen.TASTEN_ZEIGEN.an() ? 0 : 1);
					rebuildWidgets();
				}));
		liste.add(new Kachel("mod_server", "Mod-Server", Bereich.AUSSEHEN, () -> Items.COMMAND_BLOCK, null,
				() -> {
					net.minecraft.client.multiplayer.ServerData d = this.minecraft.getCurrentServer();
					return d == null ? "Liste" : Einstellungen.serverErlaubt(d.ip) ? "hier frei" : "hier gesperrt";
				},
				"Auf welchen Servern die Mod läuft. Bist du auf einem gesperrten Server, kannst du ihn hier freigeben "
						+ "(nur, wenn Mods dort erlaubt sind). Ohne Freigabe geht nichts – das schützt dich vor Versehen.", null,
				() -> {
					net.minecraft.client.multiplayer.ServerData d = this.minecraft.getCurrentServer();
					if (d != null && !Einstellungen.serverErlaubt(d.ip)) {
						String ip = d.ip;
						HelferMenu menu = this;
						this.minecraft.setScreenAndShow(new net.minecraft.client.gui.screens.ConfirmScreen(ja -> {
							if (ja) {
								Einstellungen.serverErlauben(ip);
							}
							this.minecraft.setScreenAndShow(menu);
						}, Component.literal("Diesen Server freigeben?"),
								Component.literal("Nur wenn auf " + Einstellungen.serverAdresse(ip) + " Mods und Hacks erlaubt sind, "
										+ "z. B. auf deinem eigenen Server. Sonst ist es gegen die Regeln und du kannst gebannt werden.")));
					} else {
						this.minecraft.setScreenAndShow(new ServerFreigabe(this));
					}
				}));
		liste.add(new Kachel("hud", "HUD bearbeiten", Bereich.AUSSEHEN, () -> Items.ITEM_FRAME, null,
				() -> "Verschieben", "Koordinaten und Hilfen-Liste mit der Maus verschieben.", null,
				() -> this.minecraft.setScreenAndShow(new HudEditor())));
		liste.add(new Kachel("ki_rueckgaengig", "Rückgängig", Bereich.KI, () -> Items.ARROW, null,
				() -> MenueAnpassung.schritte() == 0 ? "nichts" : MenueAnpassung.schritte() + " Schritte",
				"Macht die letzte Änderung der KI rückgängig (Menü, Einstellungen, ihre Skripte, Waypoints, an/aus). "
						+ "Wie \"!ki rückgängig\". Gemerkt wird bis zum Beenden des Spiels.", null,
				() -> {
					String text = MenueAnpassung.zurueck(this.minecraft);
					if (this.minecraft.player != null) {
						this.minecraft.player.sendSystemMessage(Component.literal("[Helfer] " + text).withStyle(ChatFormatting.GRAY));
					}
					rebuildWidgets();
				}));
		liste.add(new Kachel("menue_zuruecksetzen", "Standard-Menü", Bereich.KI, () -> Items.BRUSH, null,
				() -> MenueAnpassung.angepasst() ? "Klicken" : "ist normal",
				"Alle Änderungen am Menü weg: versteckte Karten, Namen, eigene Karten und Bereiche, Farben. "
						+ "Einstellungen der Hilfen bleiben. Geht auch wieder rückgängig.", null,
				() -> {
					if (MenueAnpassung.angepasst()) {
						MenueAnpassung.sichern("Menü zurücksetzen");
						MenueAnpassung.zuruecksetzen();
						rebuildWidgets();
					}
				}));
		liste.add(new Kachel("mods_empfohlen", "Empfohlene", Bereich.MODS, () -> Items.ENDER_CHEST, null,
				ModLaden::empfohlenStatus,
				"Lädt alle empfohlenen Mods, die noch fehlen (alle außer Licht, 3D-Skins, Continuity und Shader). "
						+ "Danach Minecraft neu starten.", null,
				() -> ModLaden.alleEmpfohlenen(this.minecraft)));
		for (ModLaden.Eintrag m : ModLaden.alle()) {
			Item symbol = MenueAnpassung.item(m.symbol(), Items.CHEST);
			liste.add(new Kachel("mod:" + m.id(), m.name(), Bereich.MODS, () -> symbol, null,
					() -> ModLaden.status(m),
					m.text() + " Kommt von modrinth.com. Klick: laden, danach Minecraft neu starten.", null,
					() -> ModLaden.klick(this.minecraft, m)));
		}
		for (MenueAnpassung.EigeneKarte e : MenueAnpassung.eigeneKarten()) {
			String befehl = e.befehl();
			boolean einfuegen = befehl.endsWith(" ") || befehl.endsWith("…") || befehl.endsWith("...");
			liste.add(new Kachel(e.id(), e.name(), e.name(), e.bereich(), e::symbol, null,
					() -> einfuegen ? "Eintippen" : "Klicken",
					(e.text().isEmpty() ? "Eigene Karte." : e.text()) + "  Befehl: " + befehl.strip(), null,
					() -> MenueAnpassung.befehlAusfuehren(this.minecraft, befehl)));
		}
		return liste;
	}

	/** Karten mit Anpassungen (Name, Bereich, Bild, Reihenfolge). Versteckte sind noch dabei. */
	private static List<Kachel> anpassen(List<Kachel> roh) {
		java.util.Set<String> bereiche = new java.util.HashSet<>();
		for (Seite s : alleSeiten(true)) {
			bereiche.add(s.schluessel());
		}
		List<Kachel> ergebnis = new ArrayList<>();
		Map<String, Integer> platz = new HashMap<>();
		for (int i = 0; i < roh.size(); i++) {
			Kachel k = roh.get(i);
			MenueAnpassung.Karte a = MenueAnpassung.karte(k.id());
			int p = i;
			if (a != null) {
				String bereich = a.bereich != null && bereiche.contains(a.bereich) ? a.bereich : k.bereich();
				Supplier<Item> altesSymbol = k.symbol();
				Supplier<Item> symbol = a.symbol != null ? () -> MenueAnpassung.item(a.symbol, altesSymbol.get()) : altesSymbol;
				k = k.mit(a.name != null ? a.name : k.name(), bereich, symbol);
				if (a.platz != null) {
					p = a.platz;
				}
			}
			if (!bereiche.contains(k.bereich())) {
				k = k.mit(k.name(), "SKRIPTE", k.symbol());
			}
			platz.put(k.id(), p);
			ergebnis.add(k);
		}
		ergebnis.sort(java.util.Comparator.comparingInt(k -> platz.get(k.id())));
		return ergebnis;
	}

	/** Alle Karten (mit Anpassungen), auch ohne offenes Menü: für die KI. */
	static List<Kachel> alleKartenFuerKi() {
		return anpassen(new HelferMenu().alleKacheln());
	}

	static String originalName(Kachel k) {
		return k.original();
	}

	private boolean hatEinstellungen(Kachel k) {
		return !KachelOptionen.fuer(k.id(), this.minecraft).isEmpty();
	}

	/** Rechtsklick: das Einstellungs-Fenster dieser Kachel. */
	private void einstellungen(Kachel k) {
		List<KachelOptionen.Option> optionen = new ArrayList<>(KachelOptionen.fuer(k.id(), this.minecraft));
		String id = k.id();
		if (id.startsWith("eigen:")) {
			optionen.add(new KachelOptionen.Knopf("Löschen", "Löscht diese eigene Karte (geht mit Rückgängig wieder).",
					() -> "Löschen", () -> {
						MenueAnpassung.sichern("Karte " + k.name() + " gelöscht");
						MenueAnpassung.eigeneLoeschen(id);
						this.minecraft.setScreenAndShow(new HelferMenu());
					}));
		} else {
			optionen.add(new KachelOptionen.Schalter("Im Menü zeigen",
					"Aus = versteckt. Die Suche findet die Karte trotzdem, so holst du sie zurück.",
					() -> !MenueAnpassung.versteckt(id), zeigen -> {
						MenueAnpassung.sichern("Karte " + k.name() + (zeigen ? " gezeigt" : " versteckt"));
						MenueAnpassung.verstecken(id, !zeigen);
					}));
		}
		this.minecraft.setScreenAndShow(new KachelFenster(k, optionen));
	}

	private static Item farbSymbol() {
		return switch (Einstellungen.farbName()) {
			case "Grün" -> Items.DYE.lime();
			case "Rot" -> Items.DYE.red();
			case "Blau" -> Items.DYE.lightBlue();
			case "Gelb" -> Items.DYE.yellow();
			case "Pink" -> Items.DYE.pink();
			default -> Items.DYE.white();
		};
	}

	private List<Kachel> sichtbareKacheln() {
		String text = sucheMerken.trim().toLowerCase(Locale.ROOT);
		List<Kachel> ergebnis = new ArrayList<>();
		for (Kachel k : anpassen(alleKacheln())) {
			if (!text.isEmpty()) {
				if (k.name().toLowerCase(Locale.ROOT).contains(text) || k.text().toLowerCase(Locale.ROOT).contains(text)) {
					ergebnis.add(k);
				}
			} else if (offen(Bereich.FAVORITEN) ? Einstellungen.angepinnt(k.id())
					: k.bereich().equals(offen) && !MenueAnpassung.versteckt(k.id())) {
				ergebnis.add(k);
			}
		}
		return ergebnis;
	}

	// ------------------------------------------------------------------ Zeichnen

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		flaechen.clear();
		boolean sucht = !sucheMerken.isBlank();

		// Fenster
		rund(g, px - 1, py - 1, px + pb + 1, py + ph + 1, RAND);
		rund(g, px, py, px + pb, py + ph, HINTERGRUND);
		g.fill(px, py + 2, px + SEITE_BREITE, py + ph - 2, SEITE);
		g.fill(px + 2, py, px + SEITE_BREITE, py + 2, SEITE);
		g.fill(px + 2, py + ph - 2, px + SEITE_BREITE, py + ph, SEITE);
		g.fill(px + SEITE_BREITE, py, px + SEITE_BREITE + 1, py + ph, RAND);

		seitenleiste(g, mouseX, mouseY, sucht);

		// Kopfzeile: Titel und Suche
		offenPruefen();
		Seite aktuell = seite(offen);
		String titel = sucht ? "Suche" : aktuell != null ? aktuell.name() : offen;
		g.text(this.font, Component.literal(titel).withStyle(ChatFormatting.BOLD), ix, py + 13, TEXT);
		int sx = suche.getX() - 16;
		rund(g, sx, py + 8, px + pb - 12, py + 26, suche.isFocused() ? 0xFF2A3244 : KARTE);
		flaechen.add(new Flaeche(sx, py + 8, px + pb - 12 - sx, 18, () -> fokus(suche), null));
		g.text(this.font, "⌕", sx + 5, py + 13, GRAU);
		g.fill(ix, py + 31, px + pb - 12, py + 32, RAND);

		if (nameFeld != null) {
			nameFeld.setVisible(!sucht);
		}
		if (offen(Bereich.WAYPOINTS) && !sucht) {
			waypoints(g, mouseX, mouseY);
			hinweis(g, "Klick auf eine Zeile: anzeigen an/aus   ✕: löschen");
		} else {
			kacheln(g, mouseX, mouseY, sucht);
			hinweis(g, offen(Bereich.SKRIPTE) && !sucht
					? "Ordner: config/survivalhelfer/skripte"
					: offen(Bereich.KI) && !sucht
							? "Im Chat: !ki Frage   !ki neu   !ki rückgängig"
							: offen(Bereich.MODS) && !sucht
									? "Klick: laden, dann neu starten   Aus: im Launcher"
							: "Linksklick: an/aus   Rechtsklick: Einstellungen");
		}

		// Die Eingabefelder kommen über alles andere
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	private void seitenleiste(GuiGraphicsExtractor g, int mx, int my, boolean sucht) {
		int x = px + 8;
		int b = SEITE_BREITE - 16;
		g.text(this.font, Component.literal("Saskia Client").withStyle(ChatFormatting.BOLD), x + 2, py + 10, TEXT);
		g.text(this.font, "Version 1.44.0 · 26.2", x + 2, py + 21, DUNKEL);

		int y = py + 36;
		y = zeile(g, x, y, b, () -> Items.ITEM_FRAME, "HUD bearbeiten", false, mx, my,
				() -> this.minecraft.setScreenAndShow(new HudEditor()));
		y += 4;
		g.text(this.font, "BEREICHE", x + 2, y + 2, DUNKEL);
		y += 13;
		List<Seite> seiten = alleSeiten(false);
		int hoehe = Math.max(14, Math.min(ZEILE, (py + ph - 4 - y) / Math.max(1, seiten.size())));
		for (Seite seite : seiten) {
			y = zeile(g, x, y, b, hoehe, seite.symbol(), seite.name(), !sucht && seite.schluessel().equals(offen), mx, my, () -> {
				offen = seite.schluessel();
				if (offen(Bereich.KI)) {
					Ki.pruefen();
				}
				scroll = 0;
				sucheMerken = "";
				rebuildWidgets();
			});
		}

		// Unten: Spieler und Position
		LocalPlayer player = this.minecraft.player;
		if (player != null && y + 32 < py + ph) {
			BlockPos pos = player.blockPosition();
			g.fill(x, py + ph - 30, x + b, py + ph - 29, RAND);
			g.text(this.font, this.font.plainSubstrByWidth(player.getName().getString(), b - 4), x + 2, py + ph - 24, TEXT);
			g.text(this.font, this.font.plainSubstrByWidth("XYZ " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), b - 4),
					x + 2, py + ph - 13, DUNKEL);
		}
	}

	private int zeile(GuiGraphicsExtractor g, int x, int y, int b, Supplier<Item> symbol, String name, boolean aktiv,
			int mx, int my, Runnable klick) {
		return zeile(g, x, y, b, ZEILE, symbol, name, aktiv, mx, my, klick);
	}

	/** Eine Zeile der Seitenleiste. {@code hoehe} wird kleiner, wenn sonst nicht alle Bereiche passen. */
	private int zeile(GuiGraphicsExtractor g, int x, int y, int b, int hoehe, Supplier<Item> symbol, String name,
			boolean aktiv, int mx, int my, Runnable klick) {
		int h = hoehe - 2;
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + h;
		if (aktiv) {
			rund(g, x, y, x + b, y + h, AKZENT);
		} else if (drauf) {
			rund(g, x, y, x + b, y + h, 0xFF1C212B);
		}
		g.pose().pushMatrix();
		g.pose().translate(x + 4, y + (h - 14) / 2F);
		g.pose().scale(0.875F, 0.875F);
		g.item(stapel(symbol.get()), 0, 0);
		g.pose().popMatrix();
		g.text(this.font, this.font.plainSubstrByWidth(name, b - 24), x + 22, y + (h - 8) / 2 + 1,
				aktiv ? 0xFFFFFFFF : (drauf ? TEXT : GRAU));
		flaechen.add(new Flaeche(x, y, b, h, klick, null));
		return y + hoehe;
	}

	private void kacheln(GuiGraphicsExtractor g, int mx, int my, boolean sucht) {
		List<Kachel> liste = sichtbareKacheln();
		if (liste.isEmpty()) {
			String text = sucht ? "Nichts gefunden." : "Noch keine Favoriten. Rechtsklick auf eine Kachel, dann „Favorit“.";
			g.textWithWordWrap(this.font, Component.literal(text), ix + 4, iy + 8, ib - 8, GRAU);
			return;
		}

		int spalten = Math.max(1, (ib + LUECKE) / (82 + LUECKE));
		int breite = (ib - (spalten - 1) * LUECKE) / spalten;
		int zeilen = (liste.size() + spalten - 1) / spalten;
		int gesamt = zeilen * (KARTE_HOEHE + LUECKE) - LUECKE;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - ih)));
		int oben = iy - (int) scroll;

		boolean mausImInhalt = mx >= ix && mx < ix + ib && my >= iy && my < iy + ih;
		Kachel tipp = null;

		g.enableScissor(ix, iy, ix + ib, iy + ih);
		for (int i = 0; i < liste.size(); i++) {
			Kachel k = liste.get(i);
			int x = ix + (i % spalten) * (breite + LUECKE);
			int y = oben + (i / spalten) * (KARTE_HOEHE + LUECKE);
			if (y + KARTE_HOEHE < iy || y > iy + ih) {
				continue;
			}
			boolean an = k.an() != null && k.an().getAsBoolean();
			boolean drauf = mausImInhalt && mx >= x && mx < x + breite && my >= y && my < y + KARTE_HOEHE;
			if (drauf) {
				tipp = k;
			}
			rund(g, x, y, x + breite, y + KARTE_HOEHE, drauf ? KARTE_DRAUF : (an ? KARTE_AN : KARTE));
			g.item(stapel(k.symbol().get()), x + breite / 2 - 8, y + 6);
			g.centeredText(this.font, this.font.plainSubstrByWidth(k.name(), breite - 6), x + breite / 2, y + 26, TEXT);

			String unten;
			int farbe;
			if (k.wert() != null) {
				unten = k.wert().get();
				farbe = "FEHLER".equals(unten) ? ROT : TUERKIS;
			} else {
				unten = an ? "AN" : "AUS";
				farbe = an ? GRUEN : DUNKEL;
			}
			g.centeredText(this.font, this.font.plainSubstrByWidth(unten, breite - 6), x + breite / 2, y + 37, farbe);

			if (k.an() != null) {
				g.fill(x + 8, y + KARTE_HOEHE - 2, x + breite - 8, y + KARTE_HOEHE - 1, an ? AKZENT : RAND);
			}
			if (Einstellungen.angepinnt(k.id())) {
				g.text(this.font, "★", x + breite - 10, y + 3, GOLD);
			}
			if (hatEinstellungen(k)) {
				// Drei kleine Punkte: Rechtsklick hat hier mehr Einstellungen
				for (int p = 0; p < 3; p++) {
					g.fill(x + 5 + p * 3, y + 5, x + 6 + p * 3, y + 6, drauf ? TEXT : DUNKEL);
				}
			}

			int sichtOben = Math.max(y, iy);
			int sichtH = Math.min(y + KARTE_HOEHE, iy + ih) - sichtOben;
			if (sichtH > 0) {
				flaechen.add(new Flaeche(x, sichtOben, breite, sichtH, k.klick(), () -> einstellungen(k)));
			}
		}
		g.disableScissor();
		scrollbalken(g, gesamt);

		if (tipp != null) {
			List<FormattedCharSequence> zeilenTipp = new ArrayList<>();
			zeilenTipp.add(Component.literal(tipp.name()).withStyle(ChatFormatting.WHITE).getVisualOrderText());
			zeilenTipp.addAll(this.font.split(Component.literal(tipp.text()).withStyle(ChatFormatting.GRAY), 170));
			if (tipp.taste() != null && !tipp.taste().isUnbound()) {
				zeilenTipp.add(Component.literal("Taste: ").withStyle(ChatFormatting.DARK_GRAY)
						.append(tipp.taste().getTranslatedKeyMessage().copy().withStyle(ChatFormatting.YELLOW))
						.getVisualOrderText());
			}
			g.setTooltipForNextFrame(zeilenTipp, mx, my);
		}
	}

	private void waypoints(GuiGraphicsExtractor g, int mx, int my) {
		// Eingabe + Speichern-Knopf
		rund(g, ix, iy, ix + ib - 102, iy + 20, nameFeld != null && nameFeld.isFocused() ? 0xFF2A3244 : KARTE);
		flaechen.add(new Flaeche(ix, iy, ib - 102, 20, () -> fokus(nameFeld), null));
		int kx = ix + ib - 96;
		boolean drauf = mx >= kx && mx < ix + ib && my >= iy && my < iy + 20;
		rund(g, kx, iy, ix + ib, iy + 20, drauf ? 0xFF5B9BFF : AKZENT);
		g.centeredText(this.font, "Hier speichern", kx + 48, iy + 6, 0xFFFFFFFF);
		flaechen.add(new Flaeche(kx, iy, 96, 20, this::wegpunktSpeichern, null));

		List<Waypoints.Punkt> punkte = List.copyOf(Waypoints.alle());
		int oben0 = iy + 28;
		int hoehe = iy + ih - oben0;
		if (punkte.isEmpty()) {
			g.textWithWordWrap(this.font, Component.literal("Noch keine Waypoints. Gib oben einen Namen ein und klick auf \"Hier speichern\"."),
					ix + 4, oben0 + 4, ib - 8, GRAU);
			return;
		}

		int zeileH = 24;
		int gesamt = punkte.size() * zeileH - 4;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - hoehe)));
		int oben = oben0 - (int) scroll;
		LocalPlayer player = this.minecraft.player;
		String dimension = this.minecraft.level != null ? this.minecraft.level.dimension().identifier().toString() : "";

		g.enableScissor(ix, oben0, ix + ib, oben0 + hoehe);
		for (int i = 0; i < punkte.size(); i++) {
			Waypoints.Punkt p = punkte.get(i);
			int y = oben + i * zeileH;
			if (y + 20 < oben0 || y > oben0 + hoehe) {
				continue;
			}
			boolean imBild = my >= oben0 && my < oben0 + hoehe;
			boolean zeileDrauf = imBild && mx >= ix && mx < ix + ib - 24 && my >= y && my < y + 20;
			boolean loeschenDrauf = imBild && mx >= ix + ib - 20 && mx < ix + ib && my >= y && my < y + 20;
			rund(g, ix, y, ix + ib - 24, y + 20, zeileDrauf ? KARTE_DRAUF : KARTE);
			g.fill(ix + 6, y + 6, ix + 14, y + 14, p.aktiv ? TUERKIS : DUNKEL);
			String name = this.font.plainSubstrByWidth(p.name, ib / 3);
			g.text(this.font, name, ix + 20, y + 6, p.aktiv ? TEXT : GRAU);
			String rest = p.x + ", " + p.y + ", " + p.z;
			if (player != null && dimension.equals(p.dimension)) {
				double dx = p.x + 0.5 - player.getX();
				double dz = p.z + 0.5 - player.getZ();
				rest += "  ·  " + Math.round(Math.sqrt(dx * dx + dz * dz)) + " m";
			}
			int restX = ix + 26 + this.font.width(name);
			g.text(this.font, this.font.plainSubstrByWidth(rest, Math.max(0, ix + ib - 30 - restX)), restX, y + 6, DUNKEL);
			rund(g, ix + ib - 20, y, ix + ib, y + 20, loeschenDrauf ? 0xFF4A1F24 : KARTE);
			g.centeredText(this.font, "✕", ix + ib - 10, y + 6, ROT);

			int sichtOben = Math.max(y, oben0);
			int sichtH = Math.min(y + 20, oben0 + hoehe) - sichtOben;
			if (sichtH > 0) {
				flaechen.add(new Flaeche(ix, sichtOben, ib - 24, sichtH, () -> Waypoints.umschalten(p), null));
				flaechen.add(new Flaeche(ix + ib - 20, sichtOben, 20, sichtH, () -> Waypoints.entfernen(p), null));
			}
		}
		g.disableScissor();
		scrollbalken(g, gesamt + 28);
	}

	private void fokus(EditBox feld) {
		if (feld != null && feld.isVisible()) {
			setFocused(feld);
		}
	}

	private void wegpunktSpeichern() {
		LocalPlayer player = this.minecraft.player;
		if (player == null || this.minecraft.level == null) {
			return;
		}
		String name = nameMerken.trim();
		if (name.isEmpty()) {
			name = "Punkt " + (Waypoints.alle().size() + 1);
		}
		BlockPos pos = player.blockPosition();
		Waypoints.hinzufuegen(name, pos.getX(), pos.getY(), pos.getZ(),
				this.minecraft.level.dimension().identifier().toString());
		nameMerken = "";
		if (nameFeld != null) {
			nameFeld.setValue("");
		}
	}

	private void scrollbalken(GuiGraphicsExtractor g, int gesamt) {
		if (gesamt <= ih) {
			return;
		}
		int x = px + pb - 6;
		int laenge = Math.max(16, ih * ih / gesamt);
		int y = iy + (int) ((ih - laenge) * (scroll / (gesamt - ih)));
		g.fill(x, iy, x + 2, iy + ih, RAND);
		g.fill(x, y, x + 2, y + laenge, DUNKEL);
	}

	private void hinweis(GuiGraphicsExtractor g, String text) {
		g.text(this.font, this.font.plainSubstrByWidth(text, ib), ix, py + ph - 13, DUNKEL);
	}

	private ItemStack stapel(Item item) {
		return stapel.computeIfAbsent(item, ItemStack::new);
	}

	/** Rechteck mit abgerundeten Ecken (2 Pixel). Die Teile überlappen sich nicht, damit Durchsichtiges gleich bleibt. */
	static void rund(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int farbe) {
		if (x2 - x1 < 4 || y2 - y1 < 4) {
			g.fill(x1, y1, x2, y2, farbe);
			return;
		}
		g.fill(x1 + 2, y1, x2 - 2, y1 + 1, farbe);
		g.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, farbe);
		g.fill(x1, y1 + 2, x2, y2 - 2, farbe);
		g.fill(x1 + 1, y2 - 2, x2 - 1, y2 - 1, farbe);
		g.fill(x1 + 2, y2 - 1, x2 - 2, y2, farbe);
	}

	// ------------------------------------------------------------------ Eingaben

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doppelt) {
		if (super.mouseClicked(event, doppelt)) {
			return true;
		}
		// Klick daneben: Eingabefelder verlieren den Fokus
		setFocused(null);
		int knopf = event.button();
		if (knopf != GLFW.GLFW_MOUSE_BUTTON_LEFT && knopf != GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			return false;
		}
		for (int i = flaechen.size() - 1; i >= 0; i--) {
			Flaeche f = flaechen.get(i);
			if (f.drin(event.x(), event.y())) {
				Runnable aktion = knopf == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? f.rechts() : f.links();
				if (aktion != null) {
					this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
					aktion.run();
				}
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (x >= ix && x < ix + ib && y >= iy && y < iy + ih) {
			scroll = Math.max(0, scroll - sy * 20);
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (nameFeld != null && nameFeld.isFocused() && event.key() == GLFW.GLFW_KEY_ENTER) {
			wegpunktSpeichern();
			return true;
		}
		boolean tippt = (suche != null && suche.isFocused()) || (nameFeld != null && nameFeld.isFocused());
		KeyMapping menu = SurvivalHelferClient.menuTaste();
		if (!tippt && menu != null && menu.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
