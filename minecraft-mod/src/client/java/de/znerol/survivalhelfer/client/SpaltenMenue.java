package de.znerol.survivalhelfer.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import de.znerol.survivalhelfer.SurvivalHelfer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Zweite Ansicht vom Menü: alles auf einmal, in nummerierten Spalten mit eigener Farbe. Jede Zeile hat einen Schalter, die Einstellungen
 * klappen direkt darunter auf. Köpfe: anklicken klappt die Spalte zu, ziehen verschiebt sie.
 */
final class SpaltenMenue extends SaskiaScreen {
	private static final int KOPF = 25, ZEILE = 16, LUECKE = 8, OBEN = 42, UNTEN = 26;
	private static final int GRUND = 0xEC111114, RAND = 0xFF232328, LINIE = 0xFF242429, FACH = 0xFF0B0B0E, AUS = 0xFF34343B, GRAU = 0xFF8B8B95, HELL = 0xFFC2C2CB;
	private static final Map<String, Double> ROLLEN = new HashMap<>();
	private static final Set<String> ZU = new HashSet<>();
	private static final Set<String> AUFGEKLAPPT = new HashSet<>();
	/** Verschobene Spalten (Abstand zur normalen Stelle), bis zum Spielende. */
	private static final Map<String, float[]> VERSCHOBEN = new HashMap<>();

	/** {@code nur}: diese Kacheln (egal aus welchem Bereich), sonst der Rest vom Bereich. */
	private record Thema(String id, String name, int farbe, String bereich, List<String> nur) {
	}

	private static final List<Thema> THEMEN = List.of(new Thema("KAMPF", null, 0xFFE8696C, "KAMPF", List.of()), new Thema("BEWEGEN", null, 0xFF5C9CF2, "BEWEGEN", List.of()),
			new Thema("UEBERLEBEN", null, 0xFF3FCBA4, "UEBERLEBEN", List.of()),
			new Thema("SAMMELN", "Sammeln", 0xFF9CCB4A, "", List.of("holbot", "bibliothekar", "bibliothekar_ziel", "truhen_leerer", "nachfuellen", "auto_tool", "auto_ernte", "auto_angeln",
					"ader_abbau", "abbau_3x3")),
			new Thema("SEHEN", null, 0xFFE3B341, "SEHEN", List.of()),
			new Thema("ANZEIGEN", "HUD", 0xFF36BACB, "", List.of("info", "hilfen_liste", "ziel_anzeige", "ruestung_anzeige", "tasten_anzeige", "status_leiste", "musik", "hud")),
			new Thema("AUSSEHEN", null, 0xFFD27CDB, "AUSSEHEN", List.of()));
	private static final int CLIENT_FARBE = 0xFF7F88F6;
	private static final String[] ANSICHTEN = {"Karten", "Spalten", "Reiter"};
	private static final String[][] MEHR = {{"FAVORITEN", "Favoriten"}, {"SKRIPTE", "Skripte"}, {"KI", "KI"}, {"WAYPOINTS", "Waypoints"}, {"MODS", "Mods"}};
	/** Steht in der Client-Karte, nicht noch einmal bei den Hacks. */
	private static final Set<String> IM_CLIENT = Set.of("menue_farbe", "hud");

	private record Kopf(String id, float x, float y, float b, float h) {
	}

	private record Flaeche(float x, float y, float b, float h, Runnable links, Runnable rechts) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	private record Spur(float x, float b, KachelOptionen.Regler regler) {
		void setzen(double mx) {
			double anteil = Math.max(0, Math.min(1, (mx - x) / b));
			regler.neu(regler.min() + (int) Math.round(anteil * (regler.max() - regler.min())));
		}
	}

	private final HelferMenu quelle = new HelferMenu();
	private final List<Kopf> koepfe = new ArrayList<>();
	private final List<Flaeche> flaechen = new ArrayList<>();
	private final Map<Flaeche, Spur> spuren = new HashMap<>();
	private final Map<String, List<KachelOptionen.Option>> optionen = new HashMap<>();
	private Feld suche;
	private Spur schieben;
	private String ziehen, tasteFuer, tipp = "";
	private double griffX, griffY;
	private boolean gezogen;
	private int mx, my;
	private long allesAus;
	/** Sichtbarer Teil der Spalte, die gerade gezeichnet wird. */
	private float vonY, bisY;

	SpaltenMenue() {
		super(Component.literal("Saskia Client"));
		Stil.vonVorn("spalten_auf");
	}

	/** Suchfeld nicht von selbst auswählen, sonst schließt die Menü-Taste das Menü nicht. */
	@Override
	protected void setInitialFocus() {
	}

	@Override
	protected void aufbau() {
		String alt = suche == null ? "" : suche.getValue();
		suche = new Feld(this.font, this.width / 2 - 110, 9, 220, 22, "Hacks suchen …");
		suche.setMaxLength(30);
		suche.setValue(alt);
		addRenderableWidget(suche);
	}

	private float breite() {
		return Math.min(150, (this.width - 16 - (THEMEN.size() - 1) * LUECKE) / (float) THEMEN.size());
	}

	private float startX(int i) {
		return (this.width - THEMEN.size() * breite() - (THEMEN.size() - 1) * LUECKE) / 2F + i * (breite() + LUECKE);
	}

	private List<KachelOptionen.Option> optionen(String id) {
		return optionen.computeIfAbsent(id, i -> KachelOptionen.fuer(i, this.minecraft));
	}

	// ---------------------------------------------------------------- Hintergrund: Punkte, unten heller

	private static DynamicTexture punkte;
	private static final Identifier PUNKTE = Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "stil/punkte");
	private static int punkteB, punkteH;

	private void punkte(GuiGraphicsExtractor g) {
		var f = this.minecraft.getWindow();
		int b = f.getWidth(), h = f.getHeight();
		if (b <= 0 || h <= 0) {
			return;
		}
		if (punkte == null || b != punkteB || h != punkteH) {
			punkteB = b;
			punkteH = h;
			NativeImage n = new NativeImage(b, h, true);
			int abstand = Math.max(7, Math.round(h / 90F)), dick = Math.max(1, abstand / 5);
			for (int y = abstand / 2; y < h - dick; y += abstand) {
				for (int x = abstand / 2; x < b - dick; x += abstand) {
					double dx = (x - b * 0.52) / (b * 0.5), dy = (y - h * 1.02) / (h * 0.62);
					double t = Math.max(0, 1 - Math.sqrt(dx * dx + dy * dy));
					int a = (int) (14 + 225 * Math.pow(t, 1.4));
					for (int i = 0; i < dick * dick; i++) {
						n.setPixel(x + i % dick, y + i / dick, a << 24 | 0xFFFFFF);
					}
				}
			}
			punkte = new DynamicTexture(() -> "stil punkte", n);
			this.minecraft.getTextureManager().register(PUNKTE, punkte); // die alte räumt das Spiel dabei selbst weg
		}
		Stil.verlauf(g, 0, 0, this.width, this.height, 0, 0x78000004, 0x78000004);
		Stil.bild(g, PUNKTE, 0, 0, this.width, this.height, Stil.mischen(HelferMenu.AKZENT, 0xFFFFFFFF, 0.55F));
	}

	// ---------------------------------------------------------------- Zeichnen

	@Override
	protected void zeichne(GuiGraphicsExtractor g, int mausX, int mausY, float delta) {
		mx = mausX;
		my = mausY;
		flaechen.clear();
		spuren.clear();
		koepfe.clear();
		tipp = "";
		punkte(g);
		kopf(g);
		super.zeichne(g, mausX, mausY, delta);
		Stil.lupe(g, suche.getX() + suche.getWidth() - 17, suche.getY() + 7, GRAU);

		float auf = Stil.weich("spalten_auf", true, 0.18F);
		String wort = suche.getValue().trim().toLowerCase(Locale.ROOT);
		List<HelferMenu.Kachel> alle = quelle.kachelnMitAnpassung();
		Set<String> verteilt = new HashSet<>();
		THEMEN.forEach(t -> verteilt.addAll(t.nur()));
		for (int i = 0; i < THEMEN.size(); i++) {
			Thema t = THEMEN.get(i);
			List<HelferMenu.Kachel> liste = new ArrayList<>();
			for (HelferMenu.Kachel k : alle) {
				boolean hier = t.nur().isEmpty() ? k.bereich().equals(t.bereich()) && !verteilt.contains(k.id()) : t.nur().contains(k.id());
				if (hier && !IM_CLIENT.contains(k.id()) && !MenueAnpassung.versteckt(k.id())
						&& (wort.isEmpty() || (k.name() + " " + k.text()).toLowerCase(Locale.ROOT).contains(wort))) {
					liste.add(k);
				}
			}
			float tiefer = (1 - auf) * (8 + i * 4);
			float ende = spalte(g, i + 1, t, liste, startX(i), OBEN + tiefer);
			if (t.id().equals("ANZEIGEN")) {
				client(g, startX(i), ende + LUECKE);
			}
		}
		if (tipp.isEmpty()) {
			Stil.mitte(g, "Klick: an/aus  ·  Rechtsklick: Einstellungen  ·  Kopf ziehen: verschieben  ·  Tab: Ansicht wechseln", this.width / 2F, this.height - 15, 7.5F, false, GRAU);
		} else {
			List<String> z = Stil.umbrechen(tipp, this.width * 0.6F, 8.5F);
			float b = 0;
			for (String s : z) {
				b = Math.max(b, Stil.breite(s, 8.5F, false));
			}
			b += 24;
			float h = z.size() * 11 + 9, y = this.height - 5 - h, x = (this.width - b) / 2F;
			Stil.rund(g, x, y, x + b, y + h, 8, 0xF5141418);
			Stil.rahmen(g, x, y, x + b, y + h, 8, 0xFF2C2C33);
			for (int i = 0; i < z.size(); i++) {
				Stil.mitte(g, z.get(i), this.width / 2F, y + 6 + i * 11, 8.5F, false, HELL);
			}
		}
	}

	private void kopf(GuiGraphicsExtractor g) {
		// Kugel mit Licht von oben
		Stil.rund(g, 11, 11, 29, 29, 9, Stil.deck(HelferMenu.AKZENT, 0.35F));
		Stil.verlauf(g, 13, 13, 27, 27, 7, HelferMenu.AKZENT, HelferMenu.AKZENT2);
		Stil.rund(g, 17, 17, 23, 23, 3, 0xFF0D0D12);
		Stil.text(g, "Saskia", 35, 14.5F, 12F, true, 0xFFF1F1F4);
		float x = 35 + Stil.breite("Saskia", 12F, true) + 4;
		Stil.text(g, "Client", x, 14.5F, 12F, false, GRAU);
		x += Stil.breite("Client", 12F, false) + 9;
		String s = Hacks.ALLE.size() + " Hacks  ·  " + Hacks.ALLE.stream().filter(Hacks.Hack::istAn).count() + " an";
		if (!Erlaubt.hier(this.minecraft)) {
			s = "auf diesem Server gesperrt";
		}
		float b = Stil.breite(s, 7.5F, true) + 14;
		if (x + b < suche.getX() - 6) {
			Stil.rund(g, x, 13, x + b, 27, 5, Stil.deck(HelferMenu.AKZENT, 0.16F));
			Stil.text(g, s, x + 7, 16.8F, 7.5F, true, Stil.mischen(HelferMenu.AKZENT, 0xFFFFFFFF, 0.4F));
		}
	}

	/** Großbuchstaben mit etwas Abstand. Gibt die rechte Kante zurück. */
	private static float gesperrt(GuiGraphicsExtractor g, String s, float x, float y, float groesse, int farbe) {
		for (int i = 0; i < s.length(); i++) {
			String c = s.substring(i, i + 1);
			Stil.text(g, c, x, y, groesse, true, farbe);
			x += Stil.breite(c, groesse, true) + 1.1F;
		}
		return x;
	}

	/** Kleiner Winkel: t 0 = nach rechts, 1 = nach unten. */
	private static void winkel(GuiGraphicsExtractor g, float x, float y, boolean unten, int farbe) {
		for (int i = -4; i <= 4; i++) {
			float a = i * 0.5F, b = 1 - Math.abs(a) * 0.95F;
			float px = x + (unten ? a : b), py = y + (unten ? b : a);
			Stil.rund(g, px - 0.55F, py - 0.55F, px + 0.55F, py + 0.55F, 0.5F, farbe);
		}
	}

	private boolean drin(float x, float y, float b, float h) {
		return mx >= x && mx < x + b && my >= Math.max(y, vonY) && my < Math.min(y + h, bisY);
	}

	private Flaeche klickbar(float x, float y, float b, float h, Runnable links, Runnable rechts) {
		float o = Math.max(y, vonY), u = Math.min(y + h, bisY);
		Flaeche f = new Flaeche(x, o, b, Math.max(0, u - o), links, rechts);
		flaechen.add(f);
		return f;
	}

	/** Kasten und Kopfzeile. */
	private void rahmen(GuiGraphicsExtractor g, int nr, String id, String name, String zahl, boolean etwasAn, int farbe, float x, float y, float b, float h) {
		Stil.schatten(g, x, y + 3, x + b, y + KOPF + h + 3, 12, 0x90000000);
		Stil.rund(g, x, y, x + b, y + KOPF + h, 9, GRUND);
		Stil.rahmen(g, x, y, x + b, y + KOPF + h, 9, RAND);
		float zb = zahl.isEmpty() ? 0 : Stil.breite(zahl, 7.5F, true) + 10, zx = x + b - 19 - zb;
		String titel = name.toUpperCase(Locale.ROOT);
		String nummer = String.format("%02d", nr);
		gesperrt(g, titel, gesperrt(g, nummer + "·", x + 10, y + 9, 7.8F, Stil.deck(farbe, 0.6F)) + 2, y + 9, 7.8F, farbe);
		if (zb > 0) {
			Stil.rund(g, zx, y + 6, zx + zb, y + 19, 5, etwasAn ? Stil.deck(farbe, 0.24F) : 0xFF1E1E23);
			Stil.text(g, zahl, zx + 5, y + 9.2F, 7.5F, true, etwasAn ? farbe : GRAU);
		}
		winkel(g, x + b - 11, y + 12.3F, !ZU.contains(id), GRAU);
		if (h > 0) {
			Stil.linie(g, x + 9, y + KOPF - 1, x + b - 9, LINIE);
		}
		koepfe.add(new Kopf(id, x, y, b, KOPF + h));
	}

	private static float hoehe(KachelOptionen.Option o) {
		return o instanceof KachelOptionen.Regler ? 24 : 15;
	}

	private float klappHoehe(HelferMenu.Kachel k) {
		float h = 10 + 15; // Taste oder "Mehr"
		for (KachelOptionen.Option o : optionen(k.id())) {
			h += hoehe(o);
		}
		return h + (k.taste() != null ? 15 : 0);
	}

	/** Wie weit ist die Zeile aufgeklappt (0 bis 1)? */
	private float offen(HelferMenu.Kachel k) {
		return Stil.weich("klapp:" + k.id(), AUFGEKLAPPT.contains(k.id()), 0.13F);
	}

	/** Gibt die Unterkante zurück. */
	private float spalte(GuiGraphicsExtractor g, int nr, Thema t, List<HelferMenu.Kachel> liste, float x, float y) {
		float[] weg = VERSCHOBEN.getOrDefault(t.id(), new float[2]);
		x += weg[0];
		y += weg[1];
		float b = breite(), inhalt = 7;
		int an = 0, schaltbar = 0;
		for (HelferMenu.Kachel k : liste) {
			inhalt += ZEILE + offen(k) * klappHoehe(k);
			schaltbar += k.an() != null ? 1 : 0;
			an += k.an() != null && k.an().getAsBoolean() ? 1 : 0;
		}
		float platz = Math.max(ZEILE * 3, this.height - UNTEN - y - KOPF);
		float h = ZU.contains(t.id()) && suche.getValue().isBlank() || liste.isEmpty() ? 0 : Math.min(inhalt, platz);
		rahmen(g, nr, t.id(), t.name() != null ? t.name() : HelferMenu.bereichName(t.id()), an + "/" + schaltbar, an > 0, t.farbe(), x, y, b, h);
		if (h <= 0) {
			return y - weg[1] + KOPF;
		}
		double rollen = Math.max(0, Math.min(ROLLEN.getOrDefault(t.id(), 0.0), inhalt - h));
		ROLLEN.put(t.id(), rollen);
		vonY = y + KOPF;
		bisY = y + KOPF + h - 1;
		g.enableScissor((int) x, (int) vonY, (int) Math.ceil(x + b), (int) Math.ceil(bisY));
		float zy = y + KOPF + 3 - (float) rollen;
		for (HelferMenu.Kachel k : liste) {
			float auf = offen(k), kh = auf * klappHoehe(k);
			if (zy + ZEILE + kh > vonY && zy < bisY) {
				zeile(g, k, x, zy, b);
				if (kh > 1) {
					klappe(g, k, x + 6, zy + ZEILE, b - 12, kh, auf);
				}
			}
			zy += ZEILE + kh;
		}
		g.disableScissor();
		if (inhalt > h + 1) {
			float bh = h * h / inhalt, by = y + KOPF + (float) (rollen / (inhalt - h)) * (h - bh);
			Stil.rund(g, x + b - 3, by, x + b - 1.4F, by + bh, 0.8F, 0x50FFFFFF);
		}
		return y - weg[1] + KOPF + h;
	}

	private void umklappen(HelferMenu.Kachel k) {
		if (!AUFGEKLAPPT.remove(k.id())) {
			AUFGEKLAPPT.add(k.id());
		}
		tasteFuer = null;
	}

	private static void schalter(GuiGraphicsExtractor g, float x, float y, float t) {
		if (t > 0) {
			Stil.rund(g, x - 1.5F, y - 1.5F, x + 20.5F, y + 12.5F, 7, Stil.deck(HelferMenu.AKZENT, 0.22F * t));
		}
		Stil.rund(g, x, y, x + 19, y + 11, 5.5F, Stil.mischen(AUS, HelferMenu.AKZENT, t));
		float kx = x + 1.5F + 8 * t;
		Stil.rund(g, kx, y + 1.5F, kx + 8, y + 9.5F, 4, Stil.mischen(0xFFA9A9B1, 0xFFFFFFFF, t));
	}

	private void zeile(GuiGraphicsExtractor g, HelferMenu.Kachel k, float x, float y, float b) {
		boolean an = k.an() != null && k.an().getAsBoolean(), drauf = ziehen == null && drin(x, y, b, ZEILE);
		float d = Stil.weich("sp:" + k.id(), drauf, 0.08F), a = Stil.weich("karte_an:" + k.id(), an, 0.14F);
		if (d > 0) {
			Stil.rund(g, x + 4, y, x + b - 4, y + ZEILE, 5, Stil.deck(0xFF212127, d));
		}
		float rechts = x + b - 9;
		if (k.an() != null) {
			schalter(g, rechts - 19, y + 2.5F, a);
			rechts -= 24;
		} else if (k.wert() != null) {
			String w = Stil.kurz(k.wert().get(), b * 0.42F, 7.5F, false);
			Stil.text(g, w, rechts - Stil.breite(w, 7.5F, false), y + 4.6F, 7.5F, false, Stil.mischen(GRAU, HelferMenu.AKZENT2, 0.55F));
			rechts -= Stil.breite(w, 7.5F, false) + 5;
		}
		if (k.taste() != null && !k.taste().isUnbound() && k.an() != null) {
			String s = Stil.kurz(k.taste().getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT), 34, 6.5F, true);
			float w = Stil.breite(s, 6.5F, true) + 7;
			Stil.rund(g, rechts - w, y + 2.5F, rechts, y + 13.5F, 3, 0xFF1A1A1F);
			Stil.rahmen(g, rechts - w, y + 2.5F, rechts, y + 13.5F, 3, 0xFF3A3A42);
			Stil.text(g, s, rechts - w + 3.5F, y + 5.3F, 6.5F, true, HELL);
			rechts -= w + 3;
		}
		String name = Stil.kurz(k.name(), rechts - x - 18, 8.6F, an);
		Stil.text(g, name, x + 10, y + 4.2F, 8.6F, an, Stil.mischen(Stil.mischen(0xFFAFAFB8, 0xFFE4E4E9, d), 0xFFFFFFFF, a));
		boolean auf = AUFGEKLAPPT.contains(k.id());
		if (!optionen(k.id()).isEmpty() || auf) {
			winkel(g, x + 14 + Stil.breite(name, 8.6F, an), y + 8, auf, auf ? HELL : 0xFF6A6A74);
		}
		if (drauf) {
			tipp = k.text();
		}
		klickbar(x + 2, y, b - 4, ZEILE, k.klick() == null ? () -> umklappen(k) : k.klick(), () -> umklappen(k));
	}

	/** Knopf mit Wert, rechtsbündig. */
	private void pille(GuiGraphicsExtractor g, String s, float rechts, float y, float hoechstens, int farbe, Runnable tun) {
		s = Stil.kurz(s, hoechstens, 7.2F, true);
		float w = Stil.breite(s, 7.2F, true) + 9;
		boolean drauf = tun != null && drin(rechts - w, y, w, 12);
		Stil.rund(g, rechts - w, y, rechts, y + 12, 4, drauf ? 0xFF33333B : 0xFF1F1F25);
		Stil.text(g, s, rechts - w + 4.5F, y + 2.9F, 7.2F, true, farbe);
		if (tun != null) {
			klickbar(rechts - w - 2, y - 1, w + 4, 14, tun, null);
		}
	}

	/** Die Einstellungen unter einer Zeile. */
	private void klappe(GuiGraphicsExtractor g, HelferMenu.Kachel k, float x, float y, float b, float h, float auf) {
		float altBis = bisY;
		Stil.rund(g, x, y + 1, x + b, y + h - 2, 6, Stil.deck(FACH, auf));
		if (auf < 0.98F) {
			return; // erst, wenn sie ganz offen ist, sonst steht der Text über den nächsten Zeilen
		}
		float zy = y + 5, x1 = x + 7, x2 = x + b - 7;
		for (KachelOptionen.Option o : optionen(k.id())) {
			float zh = hoehe(o);
			boolean drauf = drin(x, zy, b, zh);
			if (drauf) {
				tipp = o.text();
			}
			switch (o) {
				case KachelOptionen.Regler r -> {
					String w = r.anzeige().apply(r.wert());
					float wb = Stil.breite(w, 7.5F, true);
					Stil.text(g, Stil.kurz(o.name(), x2 - x1 - wb - 5, 7.8F, false), x1, zy + 2.5F, 7.8F, false, HELL);
					Stil.text(g, w, x2 - wb, zy + 2.5F, 7.5F, true, 0xFFEDEDF1);
					float my1 = zy + 17, kx = x1 + (float) (r.wert() - r.min()) / Math.max(1, r.max() - r.min()) * (x2 - x1);
					Stil.rund(g, x1, my1 - 1.2F, x2, my1 + 1.2F, 1.2F, 0xFF2B2B32);
					Stil.rund(g, x1, my1 - 1.2F, Math.max(x1 + 2, kx), my1 + 1.2F, 1.2F, HelferMenu.AKZENT);
					Stil.rund(g, kx - 4, my1 - 4, kx + 4, my1 + 4, 4, 0xFFFFFFFF);
					Spur s = new Spur(x1, x2 - x1, r);
					spuren.put(klickbar(x, zy + 11, b, 13, () -> {
					}, null), s);
				}
				case KachelOptionen.Schalter s -> {
					Stil.text(g, Stil.kurz(o.name(), x2 - x1 - 24, 7.8F, false), x1, zy + 3.6F, 7.8F, false, HELL);
					schalter(g, x2 - 19, zy + 2, Stil.weich("so:" + k.id() + o.name(), s.holen().getAsBoolean(), 0.13F));
					klickbar(x, zy, b, zh, () -> s.setzen().accept(!s.holen().getAsBoolean()), null);
				}
				case KachelOptionen.Knopf n -> {
					String w = n.wert().get();
					Stil.text(g, Stil.kurz(o.name(), (x2 - x1) * 0.42F, 7.8F, false), x1, zy + 3.6F, 7.8F, false, HELL);
					pille(g, w, x2, zy + 1.5F, (x2 - x1) * 0.56F, 0xFFEDEDF1, n.klick());
				}
			}
			zy += zh;
		}
		if (k.taste() != null) {
			boolean wartet = k.id().equals(tasteFuer);
			Stil.text(g, "Taste", x1, zy + 3.6F, 7.8F, false, HELL);
			pille(g, wartet ? "drück eine …" : k.taste().isUnbound() ? "keine" : k.taste().getTranslatedKeyMessage().getString(), x2, zy + 1.5F, 70, wartet ? HelferMenu.GOLD : 0xFFEDEDF1,
					() -> tasteFuer = wartet ? null : k.id());
			if (drin(x, zy, b, 15)) {
				tipp = "Anklicken, dann die neue Taste drücken. Entf = keine Taste, Esc = abbrechen.";
			}
			zy += 15;
		}
		Stil.text(g, "Favorit, verstecken …", x1, zy + 3.6F, 7.2F, false, drin(x, zy, b, 15) ? HELL : 0xFF6A6A74);
		klickbar(x, zy, b, 15, () -> quelle.einstellungen(k), null);
		bisY = altBis;
	}

	// ---------------------------------------------------------------- Client-Karte

	private void client(GuiGraphicsExtractor g, float x, float y) {
		float[] weg = VERSCHOBEN.getOrDefault("CLIENT", new float[2]);
		x += weg[0];
		y += weg[1];
		float b = breite(), h = ZU.contains("CLIENT") ? 0 : 131;
		rahmen(g, THEMEN.size() + 1, "CLIENT", "Client", "", false, CLIENT_FARBE, x, y, b, h);
		if (h == 0) {
			return;
		}
		vonY = y + KOPF;
		bisY = y + KOPF + h;
		float x1 = x + 10, x2 = x + b - 9, zy = y + KOPF + 4;
		KeyMapping taste = SurvivalHelferClient.menuTaste();
		Stil.text(g, "Menü-Taste", x1, zy + 4, 8.4F, false, HELL);
		pille(g, taste == null || taste.isUnbound() ? "keine" : taste.getTranslatedKeyMessage().getString(), x2, zy + 2, b * 0.45F, 0xFFEDEDF1, null);
		zy += 17;
		Stil.text(g, "Ansicht", x1, zy + 4, 8.4F, false, HELL);
		pille(g, ANSICHTEN[HelferMenu.ANSICHT.wert()] + " ›", x2, zy + 2, b * 0.5F, 0xFFEDEDF1, () -> HelferMenu.ansichtWechseln(this.minecraft));
		zy += 17;
		Stil.text(g, "HUD verschieben", x1, zy + 4, 8.4F, false, HELL);
		pille(g, "Öffnen", x2, zy + 2, b * 0.4F, 0xFFEDEDF1, () -> this.minecraft.setScreenAndShow(new HudEditor()));
		zy += 19;
		int n = HelferMenu.farbenZahl();
		float schritt = (x2 - x1 - 9) / (n - 1);
		for (int i = 0; i < n; i++) {
			int nr = i;
			float cx = x1 + i * schritt;
			if (HelferMenu.farbNummer() == i || drin(cx - 1, zy, 11, 13)) {
				Stil.rahmen(g, cx - 2, zy, cx + 11, zy + 13, 6.5F, HelferMenu.farbNummer() == i ? 0xFFFFFFFF : GRAU);
			}
			Stil.rund(g, cx, zy + 2, cx + 9, zy + 11, 4.5F, HelferMenu.farbe(i));
			klickbar(cx - 1, zy, 11, 13, () -> HelferMenu.farbeWaehlen(nr), null);
		}
		zy += 19;
		float px = x1;
		for (String[] m : MEHR) {
			float w = Stil.breite(m[1], 7.2F, true) + 9;
			if (px + w > x2 + 1) {
				px = x1;
				zy += 15;
			}
			px += w;
			pille(g, m[1], px, zy, w, HELL, () -> HelferMenu.oeffnen(this.minecraft, m[0]));
			px += 4;
		}
		zy += 19;
		boolean sicher = System.currentTimeMillis() < allesAus, drauf = drin(x1, zy, x2 - x1, 17);
		Stil.rund(g, x1, zy, x2, zy + 17, 6, drauf || sicher ? 0xFF4A2226 : 0xFF2A1719);
		Stil.rahmen(g, x1, zy, x2, zy + 17, 6, 0xFF7A3338);
		Stil.mitte(g, sicher ? "Wirklich? Nochmal klicken" : "Alles ausschalten", (x1 + x2) / 2, zy + 4.6F, 8F, true, 0xFFF08A8D);
		klickbar(x1, zy, x2 - x1, 17, () -> {
			if (!sicher) {
				allesAus = System.currentTimeMillis() + 2500;
				return;
			}
			allesAus = 0;
			for (Hacks.Hack hack : Hacks.ALLE) {
				if (hack.istAn()) {
					SurvivalHelferClient.setzen(this.minecraft, hack, false, false);
				}
			}
		}, null);
	}

	// ---------------------------------------------------------------- Eingaben

	@Override
	protected boolean klick(MouseButtonEvent e, boolean doppelt) {
		if (super.klick(e, doppelt)) {
			return true;
		}
		setFocused(null);
		boolean links = e.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT, rechts = e.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
		for (int i = flaechen.size() - 1; i >= 0; i--) {
			Flaeche f = flaechen.get(i);
			Runnable r = links ? f.links() : rechts ? f.rechts() : null;
			if (r != null && f.drin(e.x(), e.y())) {
				if (spuren.get(f) != null) {
					schieben = spuren.get(f);
					schieben.setzen(e.x());
					return true;
				}
				net.minecraft.client.gui.components.AbstractWidget.playButtonClickSound(this.minecraft.getSoundManager());
				r.run();
				return true;
			}
		}
		tasteFuer = null;
		for (int i = koepfe.size() - 1; i >= 0; i--) {
			Kopf s = koepfe.get(i);
			if (e.x() >= s.x() && e.x() < s.x() + s.b() && e.y() >= s.y() && e.y() < s.y() + KOPF) {
				ziehen = s.id();
				gezogen = false;
				griffX = e.x();
				griffY = e.y();
				return true;
			}
		}
		return false;
	}

	@Override
	protected boolean ziehe(MouseButtonEvent e, double dx, double dy) {
		if (schieben != null) {
			schieben.setzen(e.x());
			return true;
		}
		if (ziehen == null) {
			return super.ziehe(e, dx, dy);
		}
		if (!gezogen && Math.hypot(e.x() - griffX, e.y() - griffY) < 3) {
			return true;
		}
		gezogen = true;
		float[] v = VERSCHOBEN.computeIfAbsent(ziehen, k -> new float[2]);
		v[0] += (float) (e.x() - griffX);
		v[1] = Math.max(ziehen.equals("CLIENT") ? -400 : -OBEN, v[1] + (float) (e.y() - griffY));
		griffX = e.x();
		griffY = e.y();
		return true;
	}

	@Override
	protected boolean los(MouseButtonEvent e) {
		if (schieben != null) {
			schieben = null;
			return true;
		}
		if (ziehen != null) {
			if (!gezogen && !ZU.remove(ziehen)) {
				ZU.add(ziehen); // nur geklickt: ein- oder ausklappen
			}
			ziehen = null;
			return true;
		}
		return super.los(e);
	}

	@Override
	protected boolean rad(double x, double y, double sx, double sy) {
		for (int i = koepfe.size() - 1; i >= 0; i--) {
			Kopf s = koepfe.get(i);
			if (x >= s.x() && x < s.x() + s.b() && y >= s.y() && y < s.y() + s.h()) {
				ROLLEN.merge(s.id(), -sy * ZEILE * 2, Double::sum);
				return true;
			}
		}
		return super.rad(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (tasteFuer != null) {
			String id = tasteFuer;
			tasteFuer = null;
			KeyMapping t = quelle.kachelnMitAnpassung().stream().filter(k -> k.id().equals(id)).findFirst().map(HelferMenu.Kachel::taste).orElse(null);
			if (t != null && e.key() != GLFW.GLFW_KEY_ESCAPE) {
				t.setKey(e.key() == GLFW.GLFW_KEY_DELETE || e.key() == GLFW.GLFW_KEY_BACKSPACE ? InputConstants.UNKNOWN : InputConstants.getKey(e));
				KeyMapping.resetMapping();
				this.minecraft.options.save();
			}
			return true;
		}
		if (e.key() == GLFW.GLFW_KEY_TAB) {
			HelferMenu.ansichtWechseln(this.minecraft);
			return true;
		}
		KeyMapping menue = SurvivalHelferClient.menuTaste();
		if (menue != null && menue.matches(e) && !suche.isFocused()) {
			onClose();
			return true;
		}
		return super.keyPressed(e);
	}
}
