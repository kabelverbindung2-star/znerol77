package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import com.mojang.blaze3d.platform.NativeImage;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * Ein Mensch als Pixelbild, dessen Aussehen und Kleidung man in Worten ändern kann: „eine Frau mit blonden Haaren und blauem
 * Kleid“, danach „mach die Haare rot“ oder „gib ihr eine Brille“. person.png enthält jedes Teil einzeln in Grau (oben Mann,
 * unten Frau), hier wird es eingefärbt und übereinandergelegt.
 */
final class Person {
	private static final int B = 32, H = 68, GRAU = 170;
	// Spalten in person.png, zugleich die Reihenfolge von hinten nach vorn
	private static final int HAAR_HINTEN = 0, HAUT = 1, SCHUHE = 2, HOSE = 3, HOSE_KURZ = 4, ROCK = 5, PULLI = 6, TSHIRT = 7, KLEID = 8, GESICHT = 9,
			AUGEN = 10, BRAUEN = 11, BART = 12, HAAR_KURZ = 13, HAAR_LANG = 14, BRILLE = 15, HUT = 16, KRONE = 17;

	private static final Map<String, Integer> FARBEN = new LinkedHashMap<>();
	private static final Map<String, String> DINGE = new LinkedHashMap<>();

	static {
		String farben = "hellblau 82BEF0,dunkelblau 283C78,blau 3C6EC8,hellgrün 8CDC78,dunkelgrün 28643C,grün 3C9650,dunkelrot 82202A,rot C83232,"
				+ "schwarz 262224,weiß F0F0F0,weiss F0F0F0,hellgrau C3C8CD,dunkelgrau 505459,grau 91969B,gelb F0D23C,orange EB8C32,lila 9650D2,violett 7D3CB9,"
				+ "rosa F596BE,pink F05AAA,hellbraun AA7846,dunkelbraun 4B3020,braun 784B2D,blond E2BA60,blonde E2BA60,türkis 3CC8BE,beige DCC8A0,gold E6B432,"
				+ "golden E6B432,silber C8CDD7,silbern C8CDD7";
		for (String f : farben.split(",")) {
			FARBEN.put(f.split(" ")[0], Integer.parseInt(f.split(" ")[1], 16));
		}
		String dinge = "haar haar,haare haar,haaren haar,frisur haar,haut haut,hautfarbe haut,auge augen,augen augen,pulli pulli,pullover pulli,hemd pulli,jacke pulli,"
				+ "hoodie pulli,oberteil pulli,shirt tshirt,tshirt tshirt,top tshirt,kleid kleid,hose hose,hosen hose,jeans hose,shorts shorts,rock rock,schuh schuhe,"
				+ "schuhe schuhe,schuhen schuhe,stiefel schuhe,stiefeln schuhe,sneaker schuhe,brille brille,bart bart,hut hut,mütze hut,cap hut,kappe hut,krone krone,"
				+ "glatze glatze";
		for (String d : dinge.split(",")) {
			DINGE.put(d.split(" ")[0], d.split(" ")[1]);
		}
	}

	private static Person letzte;
	private static long gemaltUm;

	private boolean mann;
	private int haut, haar, augen, oben, unten, schuhe, hut = 0xC83232, bart = -1;
	private boolean lang, glatze, mitBart, mitBrille, mitHut, mitKrone;
	/** Spalte des Oberteils (Kleid deckt auch unten ab) und der Hose oder des Rocks. */
	private int teilOben, teilUnten = HOSE;

	private Person() {
	}

	private static String[] worte(String frage) {
		return frage.toLowerCase(Locale.ROOT).replace("t-shirt", "tshirt").replaceAll("\\bt shirt", "tshirt").split("[^\\p{L}]+");
	}

	/** Neue Person nach der Beschreibung, oder null, wenn in der Bitte kein Mensch vorkommt. */
	static Pixel.Motiv neu(Minecraft mc, String frage) {
		Boolean mann = null;
		boolean mensch = false;
		for (String w : worte(frage)) {
			switch (w) {
				case "mann", "männer", "junge", "jungen", "typ", "typen", "opa", "könig" -> mann = mann == null || mann;
				case "frau", "frauen", "mädchen", "oma", "königin", "prinzessin", "woman" -> mann = mann != null && mann;
				case "mensch", "menschen", "person", "personen", "human" -> mensch = true;
				default -> {
				}
			}
		}
		if (mann == null && !mensch) {
			return null;
		}
		ThreadLocalRandom z = ThreadLocalRandom.current();
		Person p = new Person();
		p.mann = mann != null ? mann : z.nextBoolean();
		// Was nicht dabeisteht, ist jedes Mal ein bisschen anders
		p.haut = eins(z, 0xE4B28E, 0xF0C4A4, 0xC68C5F, 0x784C30);
		p.haar = p.haut == 0x784C30 ? 0x262224 : eins(z, 0x4A3020, 0x7A4220, 0xE2BA60, 0x262224);
		p.augen = eins(z, 0x462D1E, 0x34604C, 0x4682C8);
		p.lang = !p.mann;
		p.teilOben = p.mann ? eins(z, PULLI, TSHIRT) : eins(z, KLEID, PULLI, TSHIRT);
		p.oben = eins(z, 0x3E6CAA, 0xC4344E, 0x3C9650, 0xF0F0F0, 0xE6B432, 0x7D3CB9);
		p.unten = eins(z, 0x303C60, 0x262224, 0x505459);
		p.schuhe = eins(z, 0xEBEBEE, 0x342830);
		String f = " " + String.join(" ", worte(frage)) + " ";
		p.mitKrone = f.matches(".* (könig|königin|prinzessin) .*");
		if (f.matches(".* (opa|oma) .*")) {
			p.haar = 0xC3C8CD;
			p.mitBrille = true;
		}
		p.aendern(frage);
		return p.fertig(mc);
	}

	/** „mach die Haare rot“ nach einem Bild von einem Menschen: ändert den letzten. null = war nicht gemeint. */
	static Pixel.Motiv nochmal(Minecraft mc, String frage) {
		if (letzte == null || System.currentTimeMillis() - gemaltUm > 600_000) {
			return null;
		}
		if (!aenderungGemeint(frage)) {
			return null;
		}
		return letzte.aendern(frage) ? letzte.fertig(mc) : null;
	}

	/** Klingt der Satz nach einer Änderung an einem Menschen auf dem Bild? */
	static boolean aenderungGemeint(String frage) {
		String f = " " + String.join(" ", worte(frage)) + " ";
		// „mach mir eine Hose“ und „gib mir Stiefel“ wollen den Gegenstand, nicht das Bild
		if (f.matches(".* (mir|craft|crafte|crafting|bot|hol|hole|such|suche|kaputt|verzaubere|reparier|repariere) .*") || frage.contains("?") && !f.startsWith(" kannst ")
				|| !f.matches(".* (mach|mache|machen|mal|male|gib|geben|änder|ändere|ändern|zieh|ziehe|setz|setze|soll|sollen|jetzt|lieber|ohne|mit|färb|färbe) .*")) {
			return false;
		}
		for (String w : worte(frage)) {
			if (DINGE.containsKey(w)) {
				return true;
			}
		}
		return false;
	}

	private static int eins(ThreadLocalRandom z, int... werte) {
		return werte[z.nextInt(werte.length)];
	}

	/** Farbe eines Wortes, auch gebeugt („blondem“, „rote“, „lilanen“). -1 = keine Farbe. */
	private static int farbe(String w) {
		for (Map.Entry<String, Integer> e : FARBEN.entrySet()) {
			if (w.startsWith(e.getKey()) && w.substring(e.getKey().length()).matches("|e|er|en|em|es|ne|nen|nem|nes|ner|farben|farbene|farbenen|farbenes")) {
				return e.getValue();
			}
		}
		return -1;
	}

	/** Farben stehen meist vor dem Ding („mit rotem Hut“), sonst dahinter („die Haare rot“). */
	private boolean aendern(String frage) {
		String[] w = worte(frage);
		boolean etwas = false, ohne = false;
		int farbe = -1;
		String art = "", offen = null;
		for (int i = 0; i < w.length; i++) {
			int c = farbe(w[i]);
			String ding = DINGE.get(w[i]);
			boolean gleichDing = i + 1 < w.length && (DINGE.containsKey(w[i + 1]) || farbe(w[i + 1]) >= 0 || !art(w[i + 1]).isEmpty());
			if (w[i].equals("ohne") || w[i].equals("kein") || w[i].equals("keine") || w[i].equals("keinen")) {
				ohne = true;
			} else if (ding != null) {
				setzen(ding, farbe, art, ohne);
				etwas = true;
				offen = ding;
				farbe = -1;
				art = "";
				ohne = false;
			} else if (c >= 0 || !art(w[i]).isEmpty()) {
				if (offen != null && !gleichDing) {
					setzen(offen, c, c >= 0 ? "" : art(w[i]), false);
				} else if (c >= 0) {
					farbe = c;
				} else {
					art = art(w[i]);
				}
			}
		}
		return etwas;
	}

	private static String art(String w) {
		return w.matches("(?:kurz|lang|kürzer|länger|hell|heller|dunkel|dunkl|dunkler)(?:e|er|en|em|es)?") ? w.startsWith("k") ? "kurz" : w.startsWith("l") ? "lang"
				: w.startsWith("h") ? "hell" : "dunkel" : "";
	}

	private void setzen(String ding, int farbe, String art, boolean ohne) {
		int ton = farbe >= 0 ? farbe : -1;
		switch (ding) {
			case "haar" -> {
				glatze = ohne;
				lang = art.equals("lang") || !art.equals("kurz") && lang;
				haar = ton >= 0 ? ton : art.equals("hell") ? 0xE2BA60 : art.equals("dunkel") ? 0x33241C : haar;
			}
			case "glatze" -> glatze = !ohne;
			// „schwarze“ und „braune“ Haut heißt bei Menschen nicht die reine Farbe
			case "haut" -> haut = ton == 0x262224 ? 0x5C3A26 : ton == 0x784B2D ? 0x8C5A3A : ton == 0xF0F0F0 ? 0xF5D2B8 : ton >= 0 ? ton
					: art.equals("dunkel") ? 0x784C30 : art.equals("hell") ? 0xF5D2B8 : haut;
			case "augen" -> augen = ton >= 0 ? ton : augen;
			case "pulli", "tshirt", "kleid" -> {
				teilOben = ohne ? ding.equals("kleid") ? TSHIRT : teilOben
						: ding.equals("kleid") ? KLEID : ding.equals("tshirt") || art.equals("kurz") ? TSHIRT : PULLI;
				oben = ton >= 0 ? ton : heller(oben, art);
			}
			case "hose", "shorts", "rock" -> {
				if (!ohne) {
					teilUnten = ding.equals("rock") ? ROCK : ding.equals("shorts") || art.equals("kurz") ? HOSE_KURZ
							: art.equals("lang") || teilUnten == ROCK ? HOSE : teilUnten;
					teilOben = teilOben == KLEID ? TSHIRT : teilOben;
				}
				unten = ton >= 0 ? ton : heller(unten, art);
			}
			case "schuhe" -> schuhe = ton >= 0 ? ton : heller(schuhe, art);
			case "brille" -> mitBrille = !ohne;
			case "bart" -> {
				mitBart = !ohne;
				bart = ton >= 0 ? ton : bart;
			}
			case "hut" -> {
				mitHut = !ohne;
				mitKrone &= ohne;
				hut = ton >= 0 ? ton : heller(hut, art);
			}
			case "krone" -> {
				mitKrone = !ohne;
				mitHut &= ohne;
			}
			default -> {
			}
		}
	}

	private static int heller(int c, String art) {
		if (!art.equals("hell") && !art.equals("dunkel")) {
			return c;
		}
		int aus = 0;
		for (int s = 0; s <= 16; s += 8) {
			int v = c >> s & 255;
			aus |= (art.equals("hell") ? v + (255 - v) / 2 : v * 3 / 5) << s;
		}
		return aus;
	}

	private Pixel.Motiv fertig(Minecraft mc) {
		Optional<Resource> r = mc.getResourceManager()
				.getResource(Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "textures/bild/person.png"));
		if (r.isEmpty()) {
			return null;
		}
		float[][][] bild = new float[H][B][4]; // Rot, Grün, Blau, Deckung
		try (InputStream in = r.get().open(); NativeImage b = NativeImage.read(in)) {
			if (lang && !glatze) {
				teil(b, bild, HAAR_HINTEN, haar);
			}
			teil(b, bild, HAUT, haut);
			teil(b, bild, SCHUHE, schuhe);
			if (teilOben != KLEID) {
				teil(b, bild, teilUnten, unten);
			}
			teil(b, bild, teilOben, oben);
			teil(b, bild, GESICHT, -1);
			teil(b, bild, AUGEN, augen);
			teil(b, bild, BRAUEN, haar);
			if (mitBart) {
				teil(b, bild, BART, bart >= 0 ? bart : haar);
			}
			if (!glatze) {
				teil(b, bild, lang ? HAAR_LANG : HAAR_KURZ, haar);
			}
			if (mitBrille) {
				teil(b, bild, BRILLE, -1);
			}
			if (mitHut || mitKrone) {
				teil(b, bild, mitKrone ? KRONE : HUT, mitKrone ? -1 : hut);
			}
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Personenbild nicht lesbar", e);
			return null;
		}
		int[][] f = new int[H][B];
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < B; x++) {
				float[] p = bild[y][x];
				f[y][x] = p[3] < 0.43f ? -1 : Math.round(p[0] / p[3]) << 16 | Math.round(p[1] / p[3]) << 8 | Math.round(p[2] / p[3]);
			}
		}
		letzte = this;
		gemaltUm = System.currentTimeMillis();
		return new Pixel.Motiv(mann ? "ein Mann" : "eine Frau", f);
	}

	private void teil(NativeImage b, float[][][] bild, int spalte, int farbe) {
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < B; x++) {
				int c = b.getPixel(spalte * B + x, y + (mann ? 0 : H));
				float a = (c >>> 24) / 255f;
				if (a == 0) {
					continue;
				}
				float[] p = bild[y][x];
				for (int k = 0; k < 3; k++) {
					int s = 16 - 8 * k;
					float v = c >> s & 255;
					if (farbe >= 0) {
						v = Math.min(255, v * (farbe >> s & 255) / GRAU);
					}
					p[k] = v * a + p[k] * (1 - a); // mit der Deckung malgenommen
				}
				p[3] = a + p[3] * (1 - a);
			}
		}
	}
}
