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
public class HelferMenu extends SaskiaScreen {
	// Farben
	// Diese Farben kann man ändern (Menü-Anpassung), deshalb nicht final
	static int HINTERGRUND = 0xF2111318;
	static int SEITE = 0xF20B0C10;
	static final int RAND = 0xFF23232C;
	static final int KARTE = 0xFF16161D;
	static final int KARTE_DRAUF = 0xFF1E1E27;
	static final int RAND_HELL = 0xFF32323E;
	static final int GRAU_HELL = 0xFFC4C4CE;
	/** Wie im Launcher: Violett nach Türkis. */
	static final int AKZENT_NORMAL = 0xFF8B5CF6;
	/** Zweite Farbe für Verläufe, passt immer zum Akzent. */
	static int AKZENT2 = 0xFF22D3EE;
	static int KARTE_AN = 0xFF2A2145;
	static int AKZENT = AKZENT_NORMAL;
	static final int TEXT = 0xFFF4F4F5;
	static final int GRAU = 0xFF9A9AA6;
	static final int DUNKEL = 0xFF6B6B76;
	static final int GRUEN = 0xFF4ADE80;
	static final int ROT = 0xFFF87171;
	static final int TUERKIS = 0xFF67E8F9;
	static final int GOLD = 0xFFFACC15;

	private static final int SEITE_BREITE = 160;
	private static final int ZEILE = 25;
	private static final int KARTE_HOEHE = 48;
	private static final int LUECKE = 8;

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
		// Ohne eigene Farbe: Minze zu den Reitern, sonst Violett
		AKZENT = MenueAnpassung.akzent(ANSICHT.wert() == 2 ? 0xFF000000 | FARBEN.get(MINZE).a() : AKZENT_NORMAL);
		AKZENT2 = Stil.mischen(AKZENT, 0xFFFFFFFF, 0.3F);
		for (Farbe f : FARBEN) {
			if ((0xFF000000 | f.a()) == AKZENT) {
				AKZENT2 = 0xFF000000 | f.b();
			}
		}
		KARTE_AN = mischen(KARTE, AKZENT, 0.22F);
		Integer h = MenueAnpassung.hintergrund();
		HINTERGRUND = h == null ? ANSICHT.wert() == 2 ? 0xF8141613 : 0xF80E0E13 : 0xF8000000 | mischen(0xFF0E0E13, h, 0.22F) & 0xFFFFFF;
		SEITE = h == null ? 0xFF0A0A0E : mischen(0xFF0A0A0E, h, 0.14F);
	}

	/** Die Farben zum Durchklicken (Karte „Menü-Farbe“), je zwei für den Verlauf. */
	private record Farbe(String name, int a, int b) {
	}

	private static final List<Farbe> FARBEN = List.of(new Farbe("Violett", 0x8B5CF6, 0x22D3EE), new Farbe("Blau", 0x3B82F6, 0x38BDF8),
			new Farbe("Grün", 0x16A34A, 0xA3E635), new Farbe("Gold", 0xD97706, 0xFACC15), new Farbe("Rosa", 0xDB2777, 0xFB7185),
			new Farbe("Rot", 0xDC2626, 0xFB923C), new Farbe("Glut", 0xFF5A1F, 0xFF2E63), new Farbe("Smaragd", 0x0F9D76, 0x34D399),
			new Farbe("Flieder", 0x7C6BB0, 0xC4B5FD), new Farbe("Weiß", 0x8A8A99, 0xF4F4F5), new Farbe("Minze", 0x2DE0BD, 0x7CF5DC));
	private static final int MINZE = 10;

	static int farbenZahl() {
		return FARBEN.size();
	}

	static int farbe(int nr) {
		return 0xFF000000 | FARBEN.get(nr).a();
	}

	static void farbeWaehlen(int nr) {
		MenueAnpassung.sichern("Menü-Farbe geändert");
		MenueAnpassung.farbe("akzent", String.format("#%06X", FARBEN.get(nr).a()));
		farbenAnwenden();
	}

	static int farbNummer() {
		for (int i = 0; i < FARBEN.size(); i++) {
			if ((0xFF000000 | FARBEN.get(i).a()) == AKZENT) {
				return i;
			}
		}
		return -1;
	}

	private static void naechsteMenueFarbe() {
		farbeWaehlen((farbNummer() + 1) % FARBEN.size());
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
	private static double scrollWeich;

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
		Stil.vonVorn("menue_auf");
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
	protected void aufbau() {
		offenPruefen();
		if (offen(Bereich.KI)) {
			Ki.pruefen();
		}
		pb = Math.min(this.width - 16, 700);
		ph = Math.min(this.height - 16, 440);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		ix = px + SEITE_BREITE + 16;
		ib = px + pb - 16 - ix;
		iy = py + 54;
		ih = py + ph - 24 - iy;

		int sucheBreite = Math.min(170, ib / 2);
		suche = new Feld(this.font, px + pb - 16 - sucheBreite, py + 15, sucheBreite, 24, "Suchen …");
		suche.setMaxLength(30);
		suche.setValue(sucheMerken);
		suche.setResponder(text -> {
			sucheMerken = text;
			scroll = 0;
			scrollWeich = 0;
		});
		addRenderableWidget(suche);

		nameFeld = null;
		if (offen(Bereich.WAYPOINTS)) {
			nameFeld = new Feld(this.font, ix, iy, ib - 112, 24, "Name, z. B. Haus");
			nameFeld.setMaxLength(24);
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
				case Hacks.AUSSEHEN -> Bereich.AUSSEHEN;
				default -> Bereich.SEHEN;
			};
			if (hack.id().equals("elytra_wechsel") || hack.id().equals("schnell_perle")) { // kein An/Aus, nur ein Druck
				KeyMapping einmal = SurvivalHelferClient.tasteVon(hack);
				liste.add(new Kachel(hack.id(), hack.name(), bereich, hack.symbol(), null,
						() -> einmal.isUnbound() ? "keine Taste" : "Taste " + einmal.getTranslatedKeyMessage().getString(), hack.text(), einmal,
						() -> einstellungen(alleKacheln().stream().filter(x -> x.id().equals(hack.id())).findFirst().orElseThrow())));
				continue;
			}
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
		liste.add(new Kachel("menue_farbe", "Menü-Farbe", Bereich.AUSSEHEN, () -> Items.DYE.magenta(), null,
				() -> farbNummer() < 0 ? "eigene" : FARBEN.get(farbNummer()).name(),
				"Farbe vom Menü und von den Anzeigen. Klick: nächste Farbe.", null, HelferMenu::naechsteMenueFarbe));
		liste.add(new Kachel("uebersicht", "Übersicht", Bereich.AUSSEHEN, () -> Items.FILLED_MAP, null,
				() -> Einstellungen.UEBERSICHT_NAMEN[Einstellungen.UEBERSICHT.wert()],
				"Wie voll der Bildschirm ist. Einfach: Namen und kräftige Farben nur da, wo du hinschaust. Mehr/alles: überall.", null,
				() -> Einstellungen.UEBERSICHT.setzen((Einstellungen.UEBERSICHT.wert() + 1) % 3)));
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

	/** 0 = Karten, 1 = Spalten (alle Bereiche nebeneinander), 2 = Reiter oben. */
	static final Einstellungen.Zahl ANSICHT = new Einstellungen.Zahl("menue_stil", 0, 2, 1);

	/** Der ruhige Stil (Reiter-Ansicht): gilt auch für die Anzeigen im Spiel. */
	static boolean ruhig() {
		return ANSICHT.wert() != 0;
	}

	/** Das Menü in der eingestellten Ansicht. */
	static net.minecraft.client.gui.screens.Screen neu() {
		return switch (ANSICHT.wert()) {
			case 0 -> new HelferMenu();
			case 1 -> new SpaltenMenue();
			default -> new ReiterMenue();
		};
	}

	static void ansichtWechseln(net.minecraft.client.Minecraft mc) {
		ansicht(mc, (ANSICHT.wert() + 2) % 3); // Reiter, Spalten, Karten, Reiter …
	}

	static void ansicht(net.minecraft.client.Minecraft mc, int nr) {
		ANSICHT.setzen(nr);
		mc.setScreenAndShow(neu());
	}

	/** Karten-Ansicht mit diesem Bereich öffnen (Skripte, KI, Waypoints, Mods gibt es nur dort). */
	static void oeffnen(net.minecraft.client.Minecraft mc, String bereich) {
		offen = bereich;
		scroll = 0;
		scrollWeich = 0;
		sucheMerken = "";
		mc.setScreenAndShow(new HelferMenu());
	}

	List<Kachel> kachelnMitAnpassung() {
		return anpassen(alleKacheln());
	}

	static String bereichName(String schluessel) {
		Seite s = seite(schluessel);
		return s == null ? schluessel : s.name();
	}

	private boolean hatEinstellungen(Kachel k) {
		return !KachelOptionen.fuer(k.id(), this.minecraft).isEmpty();
	}

	/** Rechtsklick: das Einstellungs-Fenster dieser Kachel. */
	void einstellungen(Kachel k) {
		List<KachelOptionen.Option> optionen = new ArrayList<>(KachelOptionen.fuer(k.id(), this.minecraft));
		String id = k.id();
		if (id.startsWith("eigen:")) {
			optionen.add(new KachelOptionen.Knopf("Löschen", "Löscht diese eigene Karte (geht mit Rückgängig wieder).",
					() -> "Löschen", () -> {
						MenueAnpassung.sichern("Karte " + k.name() + " gelöscht");
						MenueAnpassung.eigeneLoeschen(id);
						this.minecraft.setScreenAndShow(HelferMenu.neu());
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
	protected void zeichne(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		flaechen.clear();
		boolean sucht = !sucheMerken.isBlank();
		var pose = g.pose();
		float auf = Stil.weich("menue_auf", true, 0.16F); // beim Öffnen kurz von unten hereingleiten
		pose.pushMatrix();
		pose.translate(0, (1 - auf) * 14);

		// Fenster
		SaskiaScreen.fenster(g, px, py, pb, ph);
		Stil.rund(g, px, py, px + SEITE_BREITE + 12, py + ph, 12, SEITE);
		Stil.rund(g, px + SEITE_BREITE, py, px + SEITE_BREITE + 12, py + ph, 0, HINTERGRUND | 0xFF000000);
		Stil.rund(g, px + SEITE_BREITE, py, px + SEITE_BREITE + 0.7F, py + ph, 0, RAND);
		Stil.rahmen(g, px, py, px + pb, py + ph, 12, RAND_HELL);

		offenPruefen();
		seitenleiste(g, mouseX, mouseY, sucht);

		// Kopfzeile: Titel, wie viel an ist, Suche
		Seite aktuell = seite(offen);
		String titel = sucht ? "Suche" : aktuell != null ? aktuell.name() : offen;
		List<Kachel> liste = sichtbareKacheln();
		int schaltbar = 0;
		int an = 0;
		for (Kachel k : liste) {
			if (k.an() != null) {
				schaltbar++;
				an += k.an().getAsBoolean() ? 1 : 0;
			}
		}
		String unter = sucht ? liste.size() + " gefunden" : offen(Bereich.WAYPOINTS) ? Waypoints.alle().size() + " gespeichert"
				: schaltbar > 0 ? an + " von " + schaltbar + " an" : liste.size() + (liste.size() == 1 ? " Karte" : " Karten");
		Stil.text(g, titel, ix, py + 17, Stil.TITEL, true, TEXT);
		Stil.text(g, unter, ix, py + 34, Stil.KLEIN, false, GRAU);

		if (nameFeld != null) {
			nameFeld.setVisible(!sucht);
		}
		if (offen(Bereich.WAYPOINTS) && !sucht) {
			waypoints(g, mouseX, mouseY);
			hinweis(g, "Klick auf eine Zeile: anzeigen an/aus");
		} else {
			kacheln(g, mouseX, mouseY, sucht, liste);
			hinweis(g, offen(Bereich.SKRIPTE) && !sucht
					? "Ordner: config/survivalhelfer/skripte"
					: offen(Bereich.KI) && !sucht
							? "Im Chat: !ki Frage  ·  !ki neu  ·  !ki rückgängig"
							: offen(Bereich.MODS) && !sucht
									? "Klick: laden, dann neu starten  ·  Aus: im Launcher"
							: "Linksklick: an/aus  ·  Rechtsklick: Einstellungen  ·  Tab: Ansicht wechseln");
		}

		// Die Eingabefelder kommen über alles andere
		super.zeichne(g, mouseX, mouseY, delta);
		Stil.lupe(g, suche.getX() + suche.getWidth() - 17, py + 24, GRAU);
		pose.popMatrix();
		tippZeichnen(g, mouseX, mouseY);
	}

	private void seitenleiste(GuiGraphicsExtractor g, int mx, int my, boolean sucht) {
		int x = px + 10;
		int b = SEITE_BREITE - 20;
		// Zeichen: runder Verlauf mit S
		Stil.schatten(g, x + 2, py + 16, x + 24, py + 38, 8, Stil.deck(AKZENT, 0.45F));
		Stil.verlauf(g, x + 2, py + 15, x + 26, py + 39, 7, AKZENT, AKZENT2);
		Stil.mitte(g, "S", x + 14, py + 22, 13.5F, true, 0xFFFFFFFF);
		Stil.text(g, "Saskia Client", x + 33, py + 18, 11F, true, TEXT);
		Stil.text(g, "Version 1.80.0 · 26.2", x + 33, py + 31, 7.5F, false, GRAU);

		int y = py + 54;
		List<Seite> seiten = alleSeiten(false);
		boolean platzFuerSpieler = this.minecraft.player != null;
		int unten = py + ph - (platzFuerSpieler ? 44 : 8) - 26;
		int hoehe = Math.max(15, Math.min(ZEILE, (unten - 23 - y) / Math.max(1, seiten.size())));
		Map<String, Integer> aktive = new HashMap<>();
		for (Kachel k : anpassen(alleKacheln())) {
			if (k.an() != null && k.an().getAsBoolean() && !k.bereich().equals(Bereich.KI.name())) {
				aktive.merge(k.bereich(), 1, Integer::sum);
			}
		}
		for (Seite seite : seiten) {
			y = zeile(g, x, y, b, hoehe, seite.symbol(), seite.name(), !sucht && seite.schluessel().equals(offen),
					aktive.getOrDefault(seite.schluessel(), 0), mx, my, () -> {
				offen = seite.schluessel();
				if (offen(Bereich.KI)) {
					Ki.pruefen();
				}
				scroll = 0;
				scrollWeich = 0;
				sucheMerken = "";
				rebuildWidgets();
			});
		}
		zeile(g, x, unten - 21, b, 22, () -> Items.BOOKSHELF, "Ansicht wechseln", false, 0, mx, my, () -> ansichtWechseln(this.minecraft));
		zeile(g, x, unten + 2, b, 22, () -> Items.ITEM_FRAME, "HUD bearbeiten", false, 0, mx, my,
				() -> this.minecraft.setScreenAndShow(new HudEditor()));

		// Unten: Spieler und Position
		LocalPlayer player = this.minecraft.player;
		if (player != null) {
			BlockPos pos = player.blockPosition();
			Stil.linie(g, x, py + ph - 41, x + b, RAND);
			net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g, player.getSkin(), x + 4, py + ph - 31, 20);
			Stil.text(g, Stil.kurz(player.getName().getString(), b - 36, Stil.NORMAL, true), x + 31, py + ph - 30, Stil.NORMAL, true, TEXT);
			Stil.text(g, Stil.kurz(pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), b - 36, 7.5F, false), x + 31, py + ph - 17,
					7.5F, false, GRAU);
		}
	}

	/** Eine Zeile der Seitenleiste. {@code hoehe} wird kleiner, wenn sonst nicht alle Bereiche passen. */
	private int zeile(GuiGraphicsExtractor g, int x, int y, int b, int hoehe, Supplier<Item> symbol, String name,
			boolean aktiv, int zahl, int mx, int my, Runnable klick) {
		int h = hoehe - 2;
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + h;
		float a = Stil.weich("seite_an:" + name, aktiv, 0.15F);
		float d = Stil.weich("seite_drauf:" + name, drauf, 0.1F);
		if (d > 0 && a < 1) {
			Stil.rund(g, x, y, x + b, y + h, 7, Stil.deck(0xFF1E1E27, d));
		}
		if (a > 0) {
			Stil.verlauf(g, x, y, x + b, y + h, 7, Stil.deck(AKZENT, 0.34F * a), Stil.deck(AKZENT2, 0.10F * a));
			Stil.verlauf(g, x, y + h * 0.25F, x + 2.5F, y + h * 0.75F, 1.2F, Stil.deck(AKZENT, a), Stil.deck(AKZENT, a));
		}
		symbol(g, symbol.get(), x + 9, y + (h - 14) / 2F, 14);
		Stil.text(g, Stil.kurz(name, b - 34 - (zahl > 0 ? 18 : 0)), x + 30, y + (h - 7) / 2F, Stil.NORMAL, false,
				Stil.mischen(Stil.mischen(GRAU, TEXT, d), 0xFFFFFFFF, a));
		if (zahl > 0) {
			String z = String.valueOf(zahl);
			float w = Math.max(13, Stil.breite(z, 7.5F, true) + 8);
			float zy = y + (h - 12) / 2F;
			Stil.rund(g, x + b - 6 - w, zy, x + b - 6, zy + 12, 6, Stil.deck(AKZENT, 0.28F));
			Stil.mitte(g, z, x + b - 6 - w / 2, zy + 3.3F, 7.5F, true, Stil.mischen(AKZENT, 0xFFFFFFFF, 0.65F));
		}
		flaechen.add(new Flaeche(x, y, b, h, klick, null));
		return y + hoehe;
	}

	/** Item-Bild in fast beliebiger Größe; gerundet auf ganze Bild-Pixel, damit es scharf bleibt. */
	private void symbol(GuiGraphicsExtractor g, Item item, float x, float y, float groesse) {
		float echt = groesse * Stil.menue / 16;
		float s = Math.max(1, Math.round(echt)) * 16 / Stil.menue;
		if (s > groesse * 1.3F || s < groesse * 0.75F) {
			s = groesse;
		}
		g.pose().pushMatrix();
		g.pose().translate(x + (groesse - s) / 2, y + (groesse - s) / 2);
		g.pose().scale(s / 16, s / 16);
		g.item(stapel(item), 0, 0);
		g.pose().popMatrix();
	}

	private Kachel tipp;
	private String tippVorher = "";
	private long tippSeit;

	private void kacheln(GuiGraphicsExtractor g, int mx, int my, boolean sucht, List<Kachel> liste) {
		tipp = null;
		if (liste.isEmpty()) {
			Stil.mitte(g, sucht ? "Nichts gefunden" : "Noch keine Favoriten", ix + ib / 2F, iy + ih / 2F - 14, 12F, true, TEXT);
			Stil.mitte(g, sucht ? "Versuch ein anderes Wort." : "Rechtsklick auf eine Karte, dann „Favorit“.", ix + ib / 2F, iy + ih / 2F + 4, GRAU);
			return;
		}

		int spalten = Math.max(1, (ib + LUECKE) / (150 + LUECKE));
		int breite = (ib - (spalten - 1) * LUECKE) / spalten;
		int zeilen = (liste.size() + spalten - 1) / spalten;
		int gesamt = zeilen * (KARTE_HOEHE + LUECKE) - LUECKE;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - ih)));
		scrollWeich += (scroll - scrollWeich) * 0.35;
		if (Math.abs(scroll - scrollWeich) < 0.5) {
			scrollWeich = scroll;
		}
		int oben = iy - (int) Math.round(scrollWeich);

		boolean mausImInhalt = mx >= ix && mx < ix + ib && my >= iy && my < iy + ih;

		g.enableScissor(ix - 3, iy - 1, ix + ib + 5, iy + ih);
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
			karte(g, k, x, y, breite, an, drauf);

			int sichtOben = Math.max(y, iy);
			int sichtH = Math.min(y + KARTE_HOEHE, iy + ih) - sichtOben;
			if (sichtH > 0) {
				flaechen.add(new Flaeche(x, sichtOben, breite, sichtH, k.klick(), () -> einstellungen(k)));
			}
		}
		g.disableScissor();
		scrollbalken(g, gesamt, iy, ih);
	}

	private void karte(GuiGraphicsExtractor g, Kachel k, int x, int y, int breite, boolean an, boolean drauf) {
		float d = Stil.weich("karte_drauf:" + k.id(), drauf, 0.12F);
		float a = Stil.weich("karte_an:" + k.id(), an, 0.18F);
		int x2 = x + breite, y2 = y + KARTE_HOEHE;
		Stil.rund(g, x, y, x2, y2, 9, Stil.mischen(KARTE, KARTE_DRAUF, d));
		if (a > 0) {
			Stil.verlauf(g, x, y, x2, y2, 9, Stil.deck(AKZENT, 0.24F * a), Stil.deck(AKZENT2, 0.05F * a));
		}
		Stil.rahmen(g, x, y, x2, y2, 9, Stil.mischen(Stil.mischen(RAND, RAND_HELL, d), Stil.deck(AKZENT, 0.75F), a));

		// Bild auf dunklem Feld
		Stil.rund(g, x + 9, y + 10, x + 37, y + 38, 7, Stil.mischen(0xFF0D0D12, Stil.mischen(0xFF0D0D12, AKZENT, 0.25F), a));
		symbol(g, k.symbol().get(), x + 14, y + 15, 18);

		boolean schalter = k.an() != null && k.wert() == null;
		int tx = x + 45;
		float platz = breite - 45 - (schalter ? 40 : 10);
		boolean stern = Einstellungen.angepinnt(k.id());
		String name = Stil.kurz(k.name(), platz - (stern ? 11 : 0), Stil.NORMAL, true);
		Stil.text(g, name, tx, y + 14, Stil.NORMAL, true, TEXT);
		if (stern) {
			Stil.text(g, "★", tx + Stil.breite(name, Stil.NORMAL, true) + 3, y + 14.5F, 8.5F, false, GOLD);
		}
		if (k.wert() != null) {
			String wert = k.wert().get();
			Stil.text(g, Stil.kurz(wert, platz, Stil.KLEIN, false), tx, y + 28, Stil.KLEIN, false,
					"FEHLER".equals(wert) ? ROT : Stil.mischen(AKZENT2, 0xFFFFFFFF, 0.25F));
		} else {
			boolean taste = k.taste() != null && !k.taste().isUnbound();
			String unten = taste ? "Taste " + k.taste().getTranslatedKeyMessage().getString() : k.text();
			Stil.text(g, Stil.kurz(unten, platz, Stil.KLEIN, false), tx, y + 28, Stil.KLEIN, false, GRAU);
		}
		if (schalter) {
			Stil.schalter(g, x2 - 34, y + 17.5F, a, drauf);
		}
		if (d > 0 && hatEinstellungen(k)) {
			// Drei kleine Punkte: Rechtsklick hat hier mehr Einstellungen
			for (int p = 0; p < 3; p++) {
				Stil.rund(g, x2 - 15 + p * 3.5F, y + 6, x2 - 13 + p * 3.5F, y + 8, 1, Stil.deck(TEXT, d));
			}
		}
	}

	/** Erklärung neben der Maus. Kommt erst nach einem kurzen Moment, damit sie beim Suchen nicht stört. */
	private void tippZeichnen(GuiGraphicsExtractor g, int mx, int my) {
		String jetzt = tipp == null ? "" : tipp.id();
		if (!jetzt.equals(tippVorher)) {
			tippVorher = jetzt;
			tippSeit = System.currentTimeMillis();
			Stil.vonVorn("tipp");
		}
		if (tipp == null || System.currentTimeMillis() - tippSeit < 350) {
			return;
		}
		List<String> zeilen = Stil.umbrechen(tipp.text(), 210, 8.5F);
		String taste = tipp.taste() != null && !tipp.taste().isUnbound() ? tipp.taste().getTranslatedKeyMessage().getString() : null;
		tippKasten(g, mx, my, this.width, this.height, tipp.name(), zeilen, taste, Stil.weich("tipp", true, 0.12F));
	}

	/** Kasten mit Text neben der Maus, bleibt immer im Bild. {@code titel} und {@code taste} dürfen null sein. */
	static void tippKasten(GuiGraphicsExtractor g, int mx, int my, int bildB, int bildH, String titel, List<String> zeilen,
			String taste, float t) {
		float b = titel == null ? 0 : Stil.breite(titel, Stil.NORMAL, true);
		for (String z : zeilen) {
			b = Math.max(b, Stil.breite(z, 8.5F, false));
		}
		b += 20;
		float h = 16 + (titel == null ? 0 : 13) + zeilen.size() * 11 - 3 + (taste == null ? 0 : 17);
		float x = mx + 14 + b > bildB - 4 ? mx - 10 - b : mx + 14;
		x = Math.max(4, x);
		float y = Math.max(4, Math.min(my + 10, bildH - h - 4));
		g.nextStratum();
		Stil.schatten(g, x, y + 3, x + b, y + h + 3, 12, Stil.deck(0xB0000000, t));
		Stil.rund(g, x, y, x + b, y + h, 8, Stil.deck(0xFF1B1B23, t));
		Stil.rahmen(g, x, y, x + b, y + h, 8, Stil.deck(RAND_HELL, t));
		y += 8;
		if (titel != null) {
			Stil.text(g, titel, x + 10, y + 1, Stil.NORMAL, true, Stil.deck(TEXT, t));
			y += 14;
		}
		for (String z : zeilen) {
			Stil.text(g, z, x + 10, y, 8.5F, false, Stil.deck(titel == null ? TEXT : GRAU_HELL, t));
			y += 11;
		}
		if (taste != null) {
			y += 1;
			float w = Stil.breite(taste, 8F, true) + 10;
			Stil.rund(g, x + 10, y, x + 10 + w, y + 13, 4, Stil.deck(0xFF2E2E3A, t));
			Stil.text(g, taste, x + 15, y + 3.6F, 8F, true, Stil.deck(TEXT, t));
			Stil.text(g, "Taste", x + 15 + w, y + 3.6F, 8F, false, Stil.deck(GRAU, t));
		}
	}

	private void waypoints(GuiGraphicsExtractor g, int mx, int my) {
		tipp = null;
		// Speichern-Knopf neben dem Eingabefeld
		int kx = ix + ib - 104;
		boolean drauf = mx >= kx && mx < ix + ib && my >= iy && my < iy + 24;
		hauptKnopf(g, kx, iy, 104, 24, "Hier speichern", drauf);
		flaechen.add(new Flaeche(kx, iy, 104, 24, this::wegpunktSpeichern, null));

		List<Waypoints.Punkt> punkte = List.copyOf(Waypoints.alle());
		int oben0 = iy + 34;
		int hoehe = iy + ih - oben0;
		if (punkte.isEmpty()) {
			Stil.mitte(g, "Noch keine Waypoints", ix + ib / 2F, oben0 + hoehe / 2F - 14, 12F, true, TEXT);
			Stil.mitte(g, "Gib oben einen Namen ein und klick auf „Hier speichern“.", ix + ib / 2F, oben0 + hoehe / 2F + 4, GRAU);
			return;
		}

		int zeileH = 38;
		int gesamt = punkte.size() * zeileH - LUECKE;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - hoehe)));
		scrollWeich += (scroll - scrollWeich) * 0.35;
		int oben = oben0 - (int) Math.round(scrollWeich);
		LocalPlayer player = this.minecraft.player;
		String dimension = this.minecraft.level != null ? this.minecraft.level.dimension().identifier().toString() : "";

		int h = zeileH - LUECKE;
		g.enableScissor(ix - 3, oben0 - 1, ix + ib + 5, oben0 + hoehe);
		for (int i = 0; i < punkte.size(); i++) {
			Waypoints.Punkt p = punkte.get(i);
			int y = oben + i * zeileH;
			if (y + h < oben0 || y > oben0 + hoehe) {
				continue;
			}
			boolean imBild = my >= oben0 && my < oben0 + hoehe && my >= y && my < y + h;
			boolean loeschenDrauf = imBild && mx >= ix + ib - 28 && mx < ix + ib;
			boolean zeileDrauf = imBild && mx >= ix && mx < ix + ib - 28;
			float d = Stil.weich("wp_drauf:" + i, zeileDrauf, 0.1F);
			float a = Stil.weich("wp_an:" + p.name + p.x + p.z, p.aktiv, 0.18F);
			Stil.rund(g, ix, y, ix + ib, y + h, 9, Stil.mischen(KARTE, KARTE_DRAUF, d));
			Stil.rahmen(g, ix, y, ix + ib, y + h, 9, Stil.mischen(RAND, RAND_HELL, d));
			Stil.schalter(g, ix + 10, y + (h - 13) / 2F, a, zeileDrauf);
			Stil.text(g, Stil.kurz(p.name, ib - 190, Stil.NORMAL, true), ix + 44, y + 8, Stil.NORMAL, true, Stil.mischen(GRAU, TEXT, a));
			Stil.text(g, p.x + ", " + p.y + ", " + p.z, ix + 44, y + 20.5F, Stil.KLEIN, false, GRAU);
			if (player != null && dimension.equals(p.dimension)) {
				double dx = p.x + 0.5 - player.getX();
				double dz = p.z + 0.5 - player.getZ();
				String m = Math.round(Math.sqrt(dx * dx + dz * dz)) + " m";
				Stil.text(g, m, ix + ib - 36 - Stil.breite(m, Stil.NORMAL, true), y + (h - 7) / 2F, Stil.NORMAL, true,
						Stil.mischen(AKZENT2, 0xFFFFFFFF, 0.25F));
			}
			if (loeschenDrauf) {
				Stil.rund(g, ix + ib - 27, y + (h - 20) / 2F, ix + ib - 7, y + (h + 20) / 2F, 6, 0xFF4A1F24);
			}
			Stil.kreuz(g, ix + ib - 17, y + h / 2F, loeschenDrauf ? ROT : DUNKEL);

			int sichtOben = Math.max(y, oben0);
			int sichtH = Math.min(y + h, oben0 + hoehe) - sichtOben;
			if (sichtH > 0) {
				flaechen.add(new Flaeche(ix, sichtOben, ib - 28, sichtH, () -> Waypoints.umschalten(p), null));
				flaechen.add(new Flaeche(ix + ib - 28, sichtOben, 28, sichtH, () -> Waypoints.entfernen(p), null));
			}
		}
		g.disableScissor();
		scrollbalken(g, gesamt, oben0, hoehe);
	}

	/** Knopf mit Farbverlauf für die wichtigste Aktion. */
	static void hauptKnopf(GuiGraphicsExtractor g, int x, int y, int b, int h, String text, boolean drauf) {
		float d = Stil.weich("knopf:" + text, drauf, 0.12F);
		Stil.schatten(g, x, y + 2, x + b, y + h + 2, 8, Stil.deck(AKZENT, 0.25F + 0.3F * d));
		Stil.verlauf(g, x, y, x + b, y + h, 7, Stil.mischen(AKZENT, 0xFFFFFFFF, 0.15F * d), Stil.mischen(AKZENT2, 0xFFFFFFFF, 0.15F * d));
		Stil.mitte(g, text, x + b / 2F, y + (h - 7) / 2F, Stil.NORMAL, true, 0xFFFFFFFF);
	}

	/** Einfacher Knopf. */
	static void nebenKnopf(GuiGraphicsExtractor g, int x, int y, int b, int h, String text, boolean drauf, int farbe) {
		Stil.rund(g, x, y, x + b, y + h, 6, drauf ? 0xFF2E2E3A : 0xFF22222B);
		Stil.rahmen(g, x, y, x + b, y + h, 6, drauf ? 0xFF4A4A59 : RAND_HELL);
		Stil.mitte(g, text, x + b / 2F, y + (h - 7) / 2F, farbe);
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

	private void scrollbalken(GuiGraphicsExtractor g, int gesamt, int y0, int h) {
		scrollbalken(g, px + pb - 9, y0, h, gesamt, scrollWeich);
	}

	static void scrollbalken(GuiGraphicsExtractor g, int x, int y0, int h, int gesamt, double stand) {
		if (gesamt <= h) {
			return;
		}
		int laenge = Math.max(24, h * h / gesamt);
		float y = y0 + (float) ((h - laenge) * (stand / (gesamt - h)));
		Stil.rund(g, x, y, x + 3, y + laenge, 1.5F, 0xFF3A3A46);
	}

	private void hinweis(GuiGraphicsExtractor g, String text) {
		Stil.text(g, Stil.kurz(text, ib, Stil.KLEIN, false), ix, py + ph - 15, Stil.KLEIN, false, DUNKEL);
	}

	private ItemStack stapel(Item item) {
		return stapel.computeIfAbsent(item, ItemStack::new);
	}

	static void rund(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int farbe) {
		Stil.rund(g, x1, y1, x2, y2, 7, farbe);
	}

	// ------------------------------------------------------------------ Eingaben

	@Override
	protected boolean klick(MouseButtonEvent event, boolean doppelt) {
		if (super.klick(event, doppelt)) {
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
	protected boolean rad(double x, double y, double sx, double sy) {
		if (x >= ix && x < ix + ib && y >= iy && y < iy + ih) {
			scroll = Math.max(0, scroll - sy * 40);
			return true;
		}
		return super.rad(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (nameFeld != null && nameFeld.isFocused() && event.key() == GLFW.GLFW_KEY_ENTER) {
			wegpunktSpeichern();
			return true;
		}
		if (event.key() == GLFW.GLFW_KEY_TAB) {
			ansichtWechseln(this.minecraft);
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
}
