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
	static final int HINTERGRUND = 0xF2111318;
	static final int SEITE = 0xF20B0C10;
	static final int RAND = 0xFF262B36;
	static final int KARTE = 0xFF1A1E27;
	static final int KARTE_DRAUF = 0xFF232938;
	static final int KARTE_AN = 0xFF1B2B48;
	static final int AKZENT = 0xFF3B82F6;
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
		AUSSEHEN("Aussehen", () -> Items.PAINTING),
		SKRIPTE("Skripte", () -> Items.WRITABLE_BOOK),
		KI("KI", () -> Items.AMETHYST_SHARD),
		WAYPOINTS("Waypoints", () -> Items.RECOVERY_COMPASS);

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
	record Kachel(String id, String name, Bereich bereich, Supplier<Item> symbol,
			BooleanSupplier an, Supplier<String> wert, String text, KeyMapping taste, Runnable klick) {
	}

	/** Eine Stelle, die man anklicken kann (wird bei jedem Bild neu gemerkt). */
	private record Flaeche(int x, int y, int b, int h, Runnable links, Runnable rechts) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	private static Bereich offen = Bereich.SEHEN;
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
		super(Component.literal("Survival-Helfer"));
	}

	@Override
	protected void init() {
		if (offen == Bereich.KI) {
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
		if (offen == Bereich.WAYPOINTS) {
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
		liste.add(new Kachel("hud", "HUD bearbeiten", Bereich.AUSSEHEN, () -> Items.ITEM_FRAME, null,
				() -> "Verschieben", "Koordinaten und Hilfen-Liste mit der Maus verschieben.", null,
				() -> this.minecraft.setScreenAndShow(new HudEditor())));
		return liste;
	}

	private boolean hatEinstellungen(Kachel k) {
		return !KachelOptionen.fuer(k.id(), this.minecraft).isEmpty();
	}

	/** Rechtsklick: das Einstellungs-Fenster dieser Kachel. */
	private void einstellungen(Kachel k) {
		this.minecraft.setScreenAndShow(new KachelFenster(k, KachelOptionen.fuer(k.id(), this.minecraft)));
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
		for (Kachel k : alleKacheln()) {
			if (!text.isEmpty()) {
				if (k.name().toLowerCase(Locale.ROOT).contains(text) || k.text().toLowerCase(Locale.ROOT).contains(text)) {
					ergebnis.add(k);
				}
			} else if (offen == Bereich.FAVORITEN ? Einstellungen.angepinnt(k.id()) : k.bereich() == offen) {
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
		String titel = sucht ? "Suche" : offen.name;
		g.text(this.font, Component.literal(titel).withStyle(ChatFormatting.BOLD), ix, py + 13, TEXT);
		int sx = suche.getX() - 16;
		rund(g, sx, py + 8, px + pb - 12, py + 26, suche.isFocused() ? 0xFF2A3244 : KARTE);
		flaechen.add(new Flaeche(sx, py + 8, px + pb - 12 - sx, 18, () -> fokus(suche), null));
		g.text(this.font, "⌕", sx + 5, py + 13, GRAU);
		g.fill(ix, py + 31, px + pb - 12, py + 32, RAND);

		if (nameFeld != null) {
			nameFeld.setVisible(!sucht);
		}
		if (offen == Bereich.WAYPOINTS && !sucht) {
			waypoints(g, mouseX, mouseY);
			hinweis(g, "Klick auf eine Zeile: anzeigen an/aus   ✕: löschen");
		} else {
			kacheln(g, mouseX, mouseY, sucht);
			hinweis(g, offen == Bereich.SKRIPTE && !sucht
					? "Ordner: config/survivalhelfer/skripte"
					: offen == Bereich.KI && !sucht
							? "Im Chat: !ki Frage   !ki neu   !ki modell"
							: "Linksklick: an/aus   Rechtsklick: Einstellungen");
		}

		// Die Eingabefelder kommen über alles andere
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	private void seitenleiste(GuiGraphicsExtractor g, int mx, int my, boolean sucht) {
		int x = px + 8;
		int b = SEITE_BREITE - 16;
		g.text(this.font, Component.literal("Survival-Helfer").withStyle(ChatFormatting.BOLD), x + 2, py + 10, TEXT);
		g.text(this.font, "Version 1.9 · 26.2", x + 2, py + 21, DUNKEL);

		int y = py + 36;
		y = zeile(g, x, y, b, () -> Items.ITEM_FRAME, "HUD bearbeiten", false, mx, my,
				() -> this.minecraft.setScreenAndShow(new HudEditor()));
		y += 4;
		g.text(this.font, "BEREICHE", x + 2, y + 2, DUNKEL);
		y += 13;
		int hoehe = Math.max(14, Math.min(ZEILE, (py + ph - 4 - y) / Bereich.values().length));
		for (Bereich bereich : Bereich.values()) {
			y = zeile(g, x, y, b, hoehe, bereich.symbol, bereich.name, !sucht && bereich == offen, mx, my, () -> {
				offen = bereich;
				if (bereich == Bereich.KI) {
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
		g.text(this.font, name, x + 22, y + (h - 8) / 2 + 1, aktiv ? 0xFFFFFFFF : (drauf ? TEXT : GRAU));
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
