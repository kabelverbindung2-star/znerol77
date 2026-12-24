package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Dritte Ansicht vom Menü: ein ruhiges Fenster mit Reitern oben und Karten in zwei Spalten. Jede Karte ist ein Thema, jede Zeile ein Hack mit
 * kurzer Erklärung und Schalter. Unter "Einstellungen" stehen Farbe, Ansicht und die gespeicherten Configs.
 */
final class ReiterMenue extends SaskiaScreen {
	private static final int KOPF = 40, ZEILE = 30, TITEL = 30, LUECKE = 10;
	private static final int GRUND = 0xFA121411, KARTE = 0xFF1B1D1A, HELLER = 0xFF282B27, FELD = 0xFF2D302C, TEXT = 0xFFE9EBE6, GRAU = 0xFF83877F, MATT = 0xFF5E625B;
	private static final String[][] REITER = {{"KAMPF", "Kampf"}, {"BEWEGEN", "Bewegen"}, {"UEBERLEBEN", "Überleben"}, {"SEHEN", "Sehen"}, {"AUSSEHEN", "Aussehen"},
			{"EINSTELLUNGEN", "Einstellungen"}};
	/** Überschrift und was darunter gehört. Was nirgends steht, kommt unter "Mehr". */
	private static final Map<String, String[][]> THEMEN = Map.of(
			"KAMPF", new String[][] {{"Angriff", "kill_aura", "trigger_bot", "auto_clicker", "aim_assist", "kritisch", "reichweite"},
					{"Kombos", "w_tap", "jump_reset", "schild_brecher", "mace_helfer", "mace_swap"}, {"Schutz", "auto_totem", "kein_rueckstoss", "schnell_perle"},
					{"Explosionen", "kristall_aura", "anker_helfer"}, {"Gegner sehen", "spieler_esp", "treffer_partikel"}},
			"BEWEGEN", new String[][] {{"Laufen", "auto_sprint", "auto_laufen", "speed", "sprung_ohne_pause", "no_slow", "inv_laufen", "auto_schleichen"},
					{"Fliegen", "fliegen", "flug_hoehe", "elytra_fly", "elytra_wechsel", "boot_fly"}, {"Gelände", "jesus", "spider", "schnell_klettern", "parkour"},
					{"Bauen und Fallen", "scaffold", "safe_walk", "kein_fallschaden"}},
			"UEBERLEBEN", new String[][] {{"Bots", "holbot", "bibliothekar", "bibliothekar_ziel"}, {"Inventar", "auto_ruestung", "nachfuellen", "truhen_leerer", "auto_tool", "fast_use"},
					{"Sammeln", "auto_ernte", "auto_angeln", "ader_abbau", "flaechen_abbau", "flaeche"}, {"Am Leben bleiben", "auto_essen", "auto_mlg", "leben_warnung", "todespunkt", "haltbarkeit"},
					{"Server", "auto_reconnect", "wetter_melder"}},
			"SEHEN", new String[][] {{"Blöcke", "xray", "xray_bloecke", "truhen_esp", "block_esp", "loch_esp", "ziel_esp"},
					{"Mobs", "mob_esp", "mob_auswahl", "mob_radar", "mob_warnung", "warn_abstand"}, {"Basen finden", "base_esp", "grab_spuren", "spawn_anzeige", "kuchen", "esp_pfeile"},
					{"Welt", "hell", "zeit", "info", "freecam"}, {"Spieler und Items", "nametags", "tracers", "item_esp", "flugbahn"}},
			"AUSSEHEN", new String[][] {{"Anzeigen", "ziel_anzeige", "ruestung_anzeige", "tasten_anzeige", "status_leiste", "hilfen_liste", "hud"},
					{"Weniger im Bild", "kein_nebel", "low_fire", "keine_explosion", "kein_totem", "kein_wackeln", "kleine_offhand", "sauber"},
					{"Kamera", "sichtfeld", "zoom", "freelook"}, {"Fadenkreuz", "fadenkreuz", "farbe"}});
	/** Stehen im Reiter "Einstellungen", nicht noch einmal unter "Aussehen". */
	private static final List<String> NUR_EINSTELLUNGEN = List.of("menue_farbe", "uebersicht", "tasten_steuerung", "mod_server", "menue_zuruecksetzen");
	private static final String[] ANSICHTEN = {"Karten", "Spalten", "Reiter"};
	private static final String[][] MEHR = {{"FAVORITEN", "Favoriten"}, {"SKRIPTE", "Skripte"}, {"KI", "KI"}, {"WAYPOINTS", "Waypoints"}, {"MODS", "Mods"}};

	private static int offen;
	private static final Map<Integer, Double> ROLLEN = new HashMap<>();

	private record Flaeche(float x, float y, float b, float h, Runnable links, Runnable rechts) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	/** Eine Karte: Höhe und wie sie gezeichnet wird. */
	private record Karte(float hoehe, Malen malen) {
	}

	private interface Malen {
		void malen(GuiGraphicsExtractor g, float x, float y, float b);
	}

	private final HelferMenu quelle = new HelferMenu();
	private final List<Flaeche> flaechen = new ArrayList<>();
	private Feld suche;
	private int px, py, pb, ph, mx, my;
	private float inhalt;
	private HelferMenu.Kachel tipp;
	private String tippVorher = "";
	private long tippSeit;
	/** Config, die gerade umbenannt wird, und der neue Name. */
	private String umbenennen;
	private String neuerName = "";
	/** Config, bei der schon einmal auf Löschen geklickt wurde. */
	private String wirklich;
	private String meldung = "";
	private long meldungBis;

	ReiterMenue() {
		super(Component.literal("Saskia Client"));
		Stil.vonVorn("reiter_auf");
		Stil.vonVorn("reiter_seite");
	}

	/** Suchfeld nicht von selbst auswählen, sonst schließt die Menü-Taste das Menü nicht. */
	@Override
	protected void setInitialFocus() {
	}

	@Override
	protected void aufbau() {
		pb = Math.min(880, this.width - 24);
		ph = Math.min(520, this.height - 24);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		String alt = suche == null ? "" : suche.getValue();
		suche = new Feld(this.font, px + pb - 262, py + 9, 112, 22, "Suchen …");
		suche.setMaxLength(30);
		suche.setValue(alt);
		addRenderableWidget(suche);
	}

	private boolean drin(float x, float y, float b, float h) {
		return mx >= x && mx < x + b && my >= y && my < y + h;
	}

	/** Klickfläche im rollbaren Teil: zählt nur, wo man sie auch sieht. */
	private void klickbar(float x, float y, float b, float h, Runnable links, Runnable rechts) {
		float o = Math.max(y, py + KOPF), u = Math.min(y + h, py + ph - 8);
		if (u > o) {
			flaechen.add(new Flaeche(x, o, b, u - o, links, rechts));
		}
	}

	private boolean imBild() {
		return my >= py + KOPF && my < py + ph - 8;
	}

	// ---------------------------------------------------------------- Zeichnen

	@Override
	protected void zeichne(GuiGraphicsExtractor g, int mausX, int mausY, float delta) {
		mx = mausX;
		my = mausY;
		flaechen.clear();
		tipp = null;
		float tiefer = (1 - Stil.weich("reiter_auf", true, 0.16F)) * 10;
		Stil.schatten(g, px, py + 6 + tiefer, px + pb, py + ph + 6 + tiefer, 26, 0xC0000000);
		Stil.rund(g, px, py + tiefer, px + pb, py + ph + tiefer, 12, GRUND);
		kopf(g);
		super.zeichne(g, mausX, mausY, delta);
		Stil.lupe(g, suche.getX() + suche.getWidth() - 17, suche.getY() + 7, GRAU);

		String wort = suche.getValue().trim().toLowerCase(Locale.ROOT);
		List<Karte> karten = !wort.isEmpty() ? gefunden(wort) : REITER[offen][0].equals("EINSTELLUNGEN") ? einstellungen() : themen(REITER[offen][0]);
		float sicht = ph - KOPF - 8, b = (pb - 20 - LUECKE) / 2F;
		double rollen = Math.max(0, Math.min(ROLLEN.getOrDefault(offen, 0.0), Math.max(0, inhalt - sicht)));
		ROLLEN.put(offen, rollen);
		float rein = (1 - Stil.weich("reiter_seite", true, 0.14F)) * 8;
		float[] unten = {py + KOPF + 2 - (float) rollen + rein, py + KOPF + 2 - (float) rollen + rein};
		float oben = unten[0];
		g.enableScissor(px, py + KOPF, px + pb, py + ph - 8);
		for (Karte k : karten) {
			int s = unten[1] < unten[0] - 1 ? 1 : 0; // immer in die kürzere Spalte
			float x = px + 10 + s * (b + LUECKE), y = unten[s];
			if (y + k.hoehe() > py + KOPF && y < py + ph) {
				Stil.rund(g, x, y, x + b, y + k.hoehe(), 9, KARTE);
				k.malen().malen(g, x, y, b);
			}
			unten[s] = y + k.hoehe() + LUECKE;
		}
		g.disableScissor();
		inhalt = Math.max(unten[0], unten[1]) - oben;
		if (karten.isEmpty()) {
			Stil.mitte(g, "Nichts gefunden", px + pb / 2F, py + ph / 2F, 10F, false, GRAU);
		}
		if (inhalt > sicht + 1) {
			float h = sicht * sicht / inhalt, y = py + KOPF + (float) (rollen / (inhalt - sicht)) * (sicht - h);
			Stil.rund(g, px + pb - 5, y, px + pb - 3, y + h, 1, 0x50FFFFFF);
		}
		String hinweis = System.currentTimeMillis() < meldungBis ? meldung : "Linksklick: an/aus  ·  Rechtsklick: Einstellungen  ·  Tab: Ansicht wechseln";
		Stil.mitte(g, hinweis, this.width / 2F, Math.min(this.height - 10, py + ph + 6), 7.5F, false, HelferMenu.GRAU);
		tippZeigen(g);
	}

	private void kopf(GuiGraphicsExtractor g) {
		Stil.text(g, "Saskia", px + 16, py + 14, 13F, true, TEXT);
		float x = px + 16 + Stil.breite("Saskia", 13F, true) + 6;
		float w = Stil.breite("Client", 7.5F, true) + 9;
		Stil.rund(g, x, py + 14, x + w, py + 26, 4, Stil.deck(HelferMenu.AKZENT, 0.28F));
		Stil.text(g, "Client", x + 4.5F, py + 16.4F, 7.5F, true, HelferMenu.AKZENT2);
		x += w + 12;
		for (int i = 0; i < REITER.length; i++) {
			float b = Stil.breite(REITER[i][1], 9.5F, true) + 18;
			int nr = i;
			boolean da = i == offen && suche.getValue().isBlank();
			float an = Stil.weich("reiter:" + i, da, 0.12F), drauf = Stil.weich("reiter_drauf:" + i, drin(x, py + 9, b, 22), 0.08F);
			if (an + drauf > 0) {
				Stil.rund(g, x, py + 9, x + b, py + 31, 7, Stil.deck(HELLER, Math.max(an, drauf * 0.55F)));
			}
			Stil.mitte(g, REITER[i][1], x + b / 2, py + 15.5F, 9.5F, true, Stil.mischen(GRAU, TEXT, Math.max(an, drauf * 0.7F)));
			flaechen.add(new Flaeche(x, py + 9, b, 22, () -> {
				offen = nr;
				suche.setValue("");
				Stil.vonVorn("reiter_seite");
			}, null));
			x += b + 2;
		}
		// Rechts: läuft die Mod hier, und welche Version
		boolean frei = Erlaubt.hier(this.minecraft);
		String v = frei ? "Minecraft " + net.minecraft.SharedConstants.getCurrentVersion().name() : "hier gesperrt";
		float vb = 104, vx = px + pb - 32 - vb;
		int farbe = frei ? HelferMenu.AKZENT : 0xFFEF5B5B;
		Stil.rund(g, vx, py + 9, vx + vb, py + 31, 8, KARTE);
		Stil.rahmen(g, vx, py + 9, vx + vb, py + 31, 8, Stil.deck(farbe, 0.45F));
		Stil.rund(g, vx + 9, py + 17.5F, vx + 14, py + 22.5F, 2.5F, farbe);
		Stil.text(g, v, vx + 20, py + 16, 8.5F, true, TEXT);
		boolean zu = drin(px + pb - 28, py + 9, 22, 22);
		Stil.kreuz(g, px + pb - 17, py + 20, zu ? TEXT : GRAU);
		flaechen.add(new Flaeche(px + pb - 28, py + 9, 22, 22, this::onClose, null));
	}

	// ---------------------------------------------------------------- Karten

	private List<HelferMenu.Kachel> kacheln() {
		return quelle.kachelnMitAnpassung();
	}

	private List<Karte> themen(String bereich) {
		Map<String, HelferMenu.Kachel> da = new LinkedHashMap<>();
		for (HelferMenu.Kachel k : kacheln()) {
			if (k.bereich().equals(bereich) && !MenueAnpassung.versteckt(k.id()) && !NUR_EINSTELLUNGEN.contains(k.id())) {
				da.put(k.id(), k);
			}
		}
		List<Karte> l = new ArrayList<>();
		for (String[] t : THEMEN.get(bereich)) {
			List<HelferMenu.Kachel> z = new ArrayList<>();
			for (int i = 1; i < t.length; i++) {
				HelferMenu.Kachel k = da.remove(t[i]);
				if (k != null) {
					z.add(k);
				}
			}
			if (!z.isEmpty()) {
				l.add(liste(t[0], z));
			}
		}
		if (!da.isEmpty()) {
			l.add(liste("Mehr", List.copyOf(da.values())));
		}
		return l;
	}

	private List<Karte> gefunden(String wort) {
		List<HelferMenu.Kachel> z = kacheln().stream().filter(k -> (k.name() + " " + k.text()).toLowerCase(Locale.ROOT).contains(wort))
				.sorted(java.util.Comparator.comparing(k -> !k.name().toLowerCase(Locale.ROOT).contains(wort))).toList();
		if (z.isEmpty()) {
			return List.of();
		}
		int halb = (z.size() + 1) / 2;
		List<Karte> l = new ArrayList<>(List.of(liste("Gefunden", z.subList(0, halb))));
		if (halb < z.size()) {
			l.add(liste("Auch gefunden", z.subList(halb, z.size())));
		}
		return l;
	}

	private Karte liste(String titel, List<HelferMenu.Kachel> zeilen) {
		return new Karte(TITEL + zeilen.size() * ZEILE + 6, (g, x, y, b) -> {
			long an = zeilen.stream().filter(k -> k.an() != null && k.an().getAsBoolean()).count();
			titel(g, titel, an == 0 ? "" : an + " an", x, y, b);
			float zy = y + TITEL;
			for (HelferMenu.Kachel k : zeilen) {
				if (zy + ZEILE > py + KOPF && zy < py + ph) {
					zeile(g, k, x, zy, b);
				}
				zy += ZEILE;
			}
		});
	}

	private static void titel(GuiGraphicsExtractor g, String s, String rechts, float x, float y, float b) {
		Stil.text(g, s, x + 14, y + 11, 11F, true, TEXT);
		Stil.text(g, rechts, x + b - 14 - Stil.breite(rechts, 8F, false), y + 13, 8F, false, GRAU);
	}

	private void zeile(GuiGraphicsExtractor g, HelferMenu.Kachel k, float x, float y, float b) {
		boolean drauf = imBild() && drin(x + 6, y, b - 12, ZEILE);
		boolean an = k.an() != null && k.an().getAsBoolean();
		float d = Stil.weich("rz:" + k.id(), drauf, 0.08F);
		if (d > 0) {
			Stil.rund(g, x + 6, y + 1, x + b - 6, y + ZEILE - 1, 6, Stil.deck(HELLER, 0.7F * d));
		}
		float rechts = x + b - 14;
		if (k.an() != null) {
			schalter(g, rechts - 24, y + 8.5F, Stil.weich("karte_an:" + k.id(), an, 0.14F));
			rechts -= 32;
		} else if (k.wert() != null) {
			rechts = marke(g, Stil.kurz(k.wert().get(), 110, 8F, true), rechts, y + 7, k.klick() == null ? GRAU : HelferMenu.AKZENT2) - 7;
		}
		if (k.taste() != null && !k.taste().isUnbound()) {
			rechts = marke(g, Stil.kurz(k.taste().getTranslatedKeyMessage().getString(), 60, 8F, true), rechts, y + 7, 0xFFC4C7C0) - 7;
		}
		if (d > 0) { // drei Punkte: öffnen die Einstellungen (wie Rechtsklick)
			boolean auf = drin(rechts - 14, y + 5, 14, 20);
			for (int i = 0; i < 3; i++) {
				Stil.rund(g, rechts - 12 + i * 4, y + 14, rechts - 10 + i * 4, y + 16, 1, Stil.deck(auf ? TEXT : GRAU, d));
			}
			klickbar(rechts - 16, y + 3, 18, 24, () -> quelle.einstellungen(k), () -> quelle.einstellungen(k));
			if (drauf && !auf) {
				tipp = k;
			}
		}
		float platz = rechts - 20 - (x + 14);
		Stil.text(g, Stil.kurz(k.name(), platz, 9.5F, true), x + 14, y + 5.5F, 9.5F, true, an ? 0xFFFFFFFF : Stil.mischen(0xFFCDD0C9, TEXT, d));
		Stil.text(g, Stil.kurz(k.text(), platz, 7.5F, false), x + 14, y + 17.5F, 7.5F, false, GRAU);
		klickbar(x + 6, y, b - 12, ZEILE, k.klick(), () -> quelle.einstellungen(k));
	}

	/** Kleines Feld mit Text, rechtsbündig. Gibt die linke Kante zurück. */
	private static float marke(GuiGraphicsExtractor g, String s, float rechts, float y, int farbe) {
		float b = Stil.breite(s, 8F, true) + 12;
		Stil.rund(g, rechts - b, y, rechts, y + 16, 5, FELD);
		Stil.text(g, s, rechts - b + 6, y + 4, 8F, true, farbe);
		return rechts - b;
	}

	private static void schalter(GuiGraphicsExtractor g, float x, float y, float t) {
		Stil.rund(g, x, y, x + 24, y + 13, 6.5F, Stil.mischen(FELD, HelferMenu.AKZENT, t));
		float kx = x + 2 + 11 * t;
		Stil.rund(g, kx, y + 2, kx + 9, y + 11, 4.5F, Stil.mischen(0xFFC9CCC5, 0xFF10120F, t));
	}

	private float knopf(GuiGraphicsExtractor g, String s, float x, float y, boolean aktiv, Runnable tun) {
		float b = Stil.breite(s, 8.5F, true) + 18;
		boolean drauf = imBild() && drin(x, y, b, 20);
		Stil.rund(g, x, y, x + b, y + 20, 6, aktiv ? Stil.deck(HelferMenu.AKZENT, 0.32F) : drauf ? 0xFF383C36 : FELD);
		if (aktiv) {
			Stil.rahmen(g, x, y, x + b, y + 20, 6, Stil.deck(HelferMenu.AKZENT, 0.8F));
		}
		Stil.text(g, s, x + 9, y + 5.8F, 8.5F, true, aktiv || drauf ? TEXT : 0xFFC4C7C0);
		klickbar(x, y, b, 20, tun, null);
		return x + b + 6;
	}

	/** Textknopf ohne Kasten, rechtsbündig. Gibt die linke Kante zurück. */
	private float wort(GuiGraphicsExtractor g, String s, float rechts, float y, int farbe, Runnable tun) {
		float b = Stil.breite(s, 8F, true);
		boolean drauf = imBild() && drin(rechts - b - 4, y - 5, b + 8, 18);
		Stil.text(g, s, rechts - b, y, 8F, true, drauf ? TEXT : farbe);
		klickbar(rechts - b - 4, y - 5, b + 8, 18, tun, null);
		return rechts - b - 14;
	}

	// ---------------------------------------------------------------- Reiter "Einstellungen"

	private List<Karte> einstellungen() {
		List<HelferMenu.Kachel> client = new ArrayList<>();
		HelferMenu.Kachel hud = null;
		for (HelferMenu.Kachel k : kacheln()) {
			if (NUR_EINSTELLUNGEN.contains(k.id()) && !k.id().equals("menue_farbe") || k.id().equals("sauber")) {
				client.add(k);
			} else if (k.id().equals("hud")) {
				hud = k;
			}
		}
		List<Karte> l = new ArrayList<>();
		l.add(new Karte(TITEL + 62, (g, x, y, b) -> {
			titel(g, "Aussehen", "", x, y, b);
			Stil.text(g, "Farbe", x + 14, y + TITEL + 7, 9.5F, true, 0xFFCDD0C9);
			int n = HelferMenu.farbenZahl();
			float cx = x + b - 14 - n * 19 + 5;
			for (int i = 0; i < n; i++) {
				int nr = i;
				boolean da = HelferMenu.farbNummer() == i, drauf = imBild() && drin(cx - 2, y + TITEL + 2, 18, 18);
				if (da || drauf) {
					Stil.rahmen(g, cx - 2.5F, y + TITEL + 2.5F, cx + 16.5F, y + TITEL + 21.5F, 9.5F, da ? 0xFFFFFFFF : GRAU);
				}
				Stil.rund(g, cx, y + TITEL + 5, cx + 14, y + TITEL + 19, 7, HelferMenu.farbe(i));
				klickbar(cx - 2, y + TITEL + 2, 19, 20, () -> HelferMenu.farbeWaehlen(nr), null);
				cx += 19;
			}
			Stil.text(g, "Ansicht", x + 14, y + TITEL + 37, 9.5F, true, 0xFFCDD0C9);
			float breit = 0;
			for (String a : ANSICHTEN) {
				breit += Stil.breite(a, 8.5F, true) + 24;
			}
			float kx = x + b - 14 - breit + 6;
			for (int i = ANSICHTEN.length - 1; i >= 0; i--) {
				int nr = i;
				kx = knopf(g, ANSICHTEN[i], kx, y + TITEL + 32, i == 2, () -> HelferMenu.ansicht(this.minecraft, nr));
			}
		}));
		HelferMenu.Kachel h = hud;
		l.add(new Karte(TITEL + 62, (g, x, y, b) -> {
			titel(g, "Im Spiel", "", x, y, b);
			var taste = SurvivalHelferClient.menuTaste();
			Stil.text(g, "Menü öffnen", x + 14, y + TITEL + 7, 9.5F, true, 0xFFCDD0C9);
			marke(g, taste == null || taste.isUnbound() ? "keine" : taste.getTranslatedKeyMessage().getString(), x + b - 14, y + TITEL + 4, 0xFFC4C7C0);
			Stil.text(g, "Anzeigen verschieben", x + 14, y + TITEL + 37, 9.5F, true, 0xFFCDD0C9);
			if (h != null) {
				knopf(g, "HUD bearbeiten", x + b - 14 - Stil.breite("HUD bearbeiten", 8.5F, true) - 18, y + TITEL + 32, false, h.klick());
			}
		}));
		l.add(liste("Client", client));
		List<String> alle = Configs.alle();
		l.add(new Karte(TITEL + Math.max(1, alle.size()) * ZEILE + 6, (g, x, y, b) -> configs(g, alle, x, y, b)));
		l.add(new Karte(TITEL + 34, (g, x, y, b) -> {
			titel(g, "Weitere Bereiche", "", x, y, b);
			float kx = x + 14;
			for (String[] m : MEHR) {
				kx = knopf(g, m[1], kx, y + TITEL + 4, false, () -> HelferMenu.oeffnen(this.minecraft, m[0]));
			}
		}));
		return l;
	}

	private void configs(GuiGraphicsExtractor g, List<String> alle, float x, float y, float b) {
		titel(g, "Configs", "", x, y, b);
		float r = wort(g, "Ordner öffnen", x + b - 14, y + 13, GRAU, Configs::ordnerOeffnen);
		wort(g, "Neue Config", r, y + 13, GRAU, () -> melden(Configs.neu()));
		if (alle.isEmpty()) {
			Stil.text(g, "Speichert, was an ist und wie alles eingestellt ist.", x + 14, y + TITEL + 9, 8F, false, GRAU);
			return;
		}
		float zy = y + TITEL;
		for (String name : alle) {
			boolean da = name.equals(Configs.aktiv()), drauf = imBild() && drin(x + 6, zy, b - 12, ZEILE);
			if (da || drauf) {
				Stil.rund(g, x + 6, zy + 1, x + b - 6, zy + ZEILE - 1, 6, da ? HELLER : Stil.deck(HELLER, 0.6F));
			}
			if (da) {
				Stil.rund(g, x + 14, zy + 12.5F, x + 19, zy + 17.5F, 2.5F, HelferMenu.AKZENT);
			} else {
				Stil.rahmen(g, x + 14, zy + 12.5F, x + 19, zy + 17.5F, 2.5F, MATT);
			}
			boolean schreibt = name.equals(umbenennen);
			String text = schreibt ? neuerName + (System.currentTimeMillis() / 500 % 2 == 0 ? "|" : "") : name;
			Stil.text(g, Stil.kurz(text, b * 0.45F, 9.5F, true), x + 27, zy + 5.5F, 9.5F, true, TEXT);
			Stil.text(g, schreibt ? "Eintippen, dann Enter" : (da ? "zuletzt geladen, " : "") + Configs.info(name), x + 27, zy + 17.5F, 7.5F, false, GRAU);
			float rr = wort(g, name.equals(wirklich) ? "Wirklich löschen?" : "Löschen", x + b - 14, zy + 11, name.equals(wirklich) ? 0xFFEF5B5B : GRAU, () -> {
				if (name.equals(wirklich)) {
					wirklich = null;
					melden(Configs.loeschen(name));
				} else {
					wirklich = name;
				}
			});
			rr = wort(g, "Name", rr, zy + 11, GRAU, () -> {
				umbenennen = name;
				neuerName = name;
			});
			wort(g, "Speichern", rr, zy + 11, GRAU, () -> melden(Configs.speichern(name)));
			klickbar(x + 6, zy, b - 12, ZEILE, () -> melden(Configs.laden(this.minecraft, name)), null);
			zy += ZEILE;
		}
	}

	private void melden(String text) {
		meldung = text;
		meldungBis = System.currentTimeMillis() + 4000;
	}

	private void tippZeigen(GuiGraphicsExtractor g) {
		String jetzt = tipp == null ? "" : tipp.id();
		if (!jetzt.equals(tippVorher)) {
			tippVorher = jetzt;
			tippSeit = System.currentTimeMillis();
			Stil.vonVorn("tipp");
		}
		if (tipp == null || System.currentTimeMillis() - tippSeit < 600 || Stil.breite(tipp.text(), 7.5F, false) < pb / 2F - 130) {
			return; // der ganze Text steht schon in der Zeile
		}
		HelferMenu.tippKasten(g, mx, my, this.width, this.height, tipp.name(), Stil.umbrechen(tipp.text(), 220, 8.5F), null, Stil.weich("tipp", true, 0.12F));
	}

	// ---------------------------------------------------------------- Maus und Tasten

	@Override
	protected boolean klick(MouseButtonEvent e, boolean doppelt) {
		if (super.klick(e, doppelt)) {
			return true;
		}
		setFocused(null);
		String vorher = wirklich;
		umbenennen = null;
		for (Flaeche f : flaechen) { // kleine Knöpfe stehen vor der Zeile, in der sie liegen
			if (f.drin(e.x(), e.y())) {
				Runnable tun = e.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT ? f.links() : e.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? f.rechts() : null;
				if (tun != null) {
					net.minecraft.client.gui.components.AbstractWidget.playButtonClickSound(this.minecraft.getSoundManager());
					tun.run();
				}
				if (vorher != null && vorher.equals(wirklich)) {
					wirklich = null;
				}
				return true;
			}
		}
		wirklich = null;
		return false;
	}

	@Override
	protected boolean rad(double x, double y, double sx, double sy) {
		ROLLEN.merge(offen, -sy * ZEILE * 1.5, Double::sum);
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		if (umbenennen != null) {
			if (e.isAllowedChatCharacter() && neuerName.length() < 24) {
				neuerName += e.codepointAsString();
			}
			return true;
		}
		return super.charTyped(e);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (umbenennen != null) {
			if (e.key() == GLFW.GLFW_KEY_BACKSPACE && !neuerName.isEmpty()) {
				neuerName = neuerName.substring(0, neuerName.offsetByCodePoints(neuerName.length(), -1));
			} else if (e.key() == GLFW.GLFW_KEY_ENTER || e.key() == GLFW.GLFW_KEY_KP_ENTER) {
				melden(Configs.umbenennen(umbenennen, neuerName));
				umbenennen = null;
			} else if (e.key() == GLFW.GLFW_KEY_ESCAPE) {
				umbenennen = null;
			}
			return true;
		}
		if (e.key() == GLFW.GLFW_KEY_TAB) {
			HelferMenu.ansichtWechseln(this.minecraft);
			return true;
		}
		var menue = SurvivalHelferClient.menuTaste();
		if (menue != null && menue.matches(e) && !suche.isFocused()) {
			onClose();
			return true;
		}
		return super.keyPressed(e);
	}
}
