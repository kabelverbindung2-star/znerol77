package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import com.mojang.blaze3d.platform.NativeImage;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * Farbige Pixelbilder im Chat ("!ki mal mir einen Baum", seit 1.54.0): eigene Bilder und die Texturen aus dem Spiel, also
 * jedes Item, viele Blöcke und alle Mobs mit Spawn-Ei. Sprachmodelle malen schlecht, darum sucht die KI nur das passende aus.
 */
final class Pixel {
	/** Farben 0xRRGGBB, -1 = durchsichtig. Immer eine gerade Zahl Reihen. */
	record Motiv(String name, int[][] farben) {
	}

	private static final Map<String, Motiv> EIGENE = new LinkedHashMap<>();
	/** Deutsche Wörter → Minecraft-Name, damit es auch geht, wenn das Spiel auf Englisch steht. */
	private static final Map<String, String> WORTE = new HashMap<>();
	private static final String[] ZUFALL = {"creeper", "axolotl", "fox", "panda", "bee", "parrot", "diamond_sword", "cake", "ender_dragon",
			"totem_of_undying", "tropical_fish", "frog", "diamond_pickaxe", "golden_apple", "cat", "pig", "warden", "slime"};
	private static String zuletzt = "";
	private static final Style SCHRIFT = Style.EMPTY.withShadowColor(0)
			.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "pixel")));

	private Pixel() {
	}

	private static int farbe(char c) {
		return switch (c) {
			case 'k' -> 0x1E1E23;
			case 'w' -> 0xF5F5F5;
			case 'g' -> 0x969BA5;
			case 'd' -> 0x555A64;
			case 'r' -> 0xDC3232;
			case 'R' -> 0x961E23;
			case 'o' -> 0xF08C28;
			case 'y' -> 0xFAD23C;
			case 'l' -> 0x5FBE46;
			case 'G' -> 0x2D7D32;
			case 'b' -> 0x4682EB;
			case 'B' -> 0x284BA0;
			case 'c' -> 0x82CDFA;
			case 'v' -> 0x9650D2;
			case 'p' -> 0xF582B4;
			case 'n' -> 0x7D502D;
			case 'N' -> 0x55341E;
			case 's' -> 0xF0C396;
			default -> -1;
		};
	}

	private static void eigen(String woerter, String name, String... zeilen) {
		int[][] f = new int[16][16];
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				f[y][x] = farbe(zeilen[y].charAt(x));
			}
		}
		Motiv m = new Motiv(name, f);
		for (String w : woerter.split(",")) {
			EIGENE.put(w, m);
		}
	}

	static {
		eigen("baum,tree", "ein Baum",
				".......GG.......",
				".....llllGG.....",
				"....llllllGG....",
				"...GlrllllGGG...",
				"...lllllllrGG...",
				"...llllllllGG...",
				"...GllllllGGG...",
				"...GGllllGGrG...",
				"....GrGGGGGG....",
				".....GGGGGG.....",
				".......GG.......",
				".......nN.......",
				".......nN.......",
				".......nN.......",
				".......nN.......",
				".....llllll.....");
		eigen("weihnachtsbaum,tannenbaum,christbaum,tanne", "ein Weihnachtsbaum",
				".......yy.......",
				"......yyyy......",
				".......ll.......",
				"......GGGG......",
				"......lrll......",
				".....GGllGG.....",
				"......GGGy......",
				"....lbllllll....",
				"...GGGGllGrGG...",
				".....GGGGGG.....",
				"....ylllplll....",
				"..GGGGGGGGGbGG..",
				".llrlllylllllll.",
				".......nn.......",
				".......nn.......",
				".......nn.......");
		eigen("auto,wagen,car,ferrari", "ein Auto",
				"................",
				"................",
				"................",
				"................",
				"....rrrrrrrr....",
				"...rrcccrcccr...",
				"...rrcccrcccr...",
				"...rrcccrcccr...",
				".orrrrrrrrrrrry.",
				".rrrrrrrrrrrrry.",
				".rrrkrrrrrrkrrr.",
				".RRkkkRRRRkkkRR.",
				"..kkgkk..kkgkk..",
				"...kkk....kkk...",
				"....k......k....",
				"................");
		eigen("haus,house,hütte,villa", "ein Haus",
				"................",
				"......rrrr.dd...",
				".....RRRRRRdd...",
				"....rrrrrrrdd...",
				"...RRRRRRRRRR...",
				"..rrrrrrrrrrrr..",
				".RRRRRRRRRRRRRR.",
				"..ssssssssssss..",
				"..ssssssssssss..",
				"..scccsssssccs..",
				"..scccsnnnsccs..",
				"..scccsnnnsccs..",
				"..sssssnnyssss..",
				"..sssssnnnssss..",
				"..sssssnnnssss..",
				"llllllllllllllll");
		eigen("herz,heart,liebe", "ein Herz",
				"................",
				"................",
				"...rrr....rrr...",
				"..rrrrr..rrrrr..",
				".rrwwrrrrrrrrrr.",
				".rwwrrrrrrrrrrr.",
				".rwrrrrrrrrrrrr.",
				".rrrrrrrrrrrrRr.",
				"..rrrrrrrrrrRR..",
				"...rrrrrrrrRR...",
				"....rrrrrrRR....",
				".....rrrrRR.....",
				"......rrRR......",
				".......RR.......",
				"................",
				"................");
		eigen("sonne,sun", "eine Sonne",
				".......oo.......",
				".......oo.......",
				"..o..........o..",
				"...o........o...",
				"......yyyy......",
				".....yyyoyy.....",
				"....yyyyyoyy....",
				"oo..yyyyyyoy..oo",
				"oo..yoyyyooy..oo",
				"....yyoyooyy....",
				".....yyooyy.....",
				"......yyyy......",
				"...o........o...",
				"..o..........o..",
				".......oo.......",
				".......oo.......");
		eigen("mond,moon,nacht", "der Mond",
				"................",
				"................",
				"....yyy.....w...",
				"...yyyy.........",
				"..yyyy..........",
				"..yyyy....w.....",
				".yyyyy..........",
				".yyyyy..........",
				".yyyyy..........",
				".yyyyyy.......w.",
				"..yyyyy.........",
				"..yyyyyyy.......",
				"...yyyyyyyyy....",
				"....yyyyyyy.....",
				"................",
				"................");
		eigen("stern,star", "ein Stern",
				"................",
				".......yy.......",
				".......yy.......",
				"......yyyy......",
				"......yyyy......",
				".yyyyyyyyyyyyyy.",
				"..yyyyyyyyyyyo..",
				"...yyyyyyyyoo...",
				"....yyyyyyoo....",
				"....yyyyyyyo....",
				"...yyyyyyyyyo...",
				"...yyyyooyyyo...",
				"..yyyoo..ooyyo..",
				"..yoo......ooo..",
				"................",
				"................");
		eigen("smiley,gesicht,emoji,lachen,lächeln", "ein Smiley",
				"................",
				".....oooooo.....",
				"...ooyyyyyyoo...",
				"..oyyyyyyyyyyo..",
				"..oykkyyyykkyo..",
				".oyykkyyyykkyyo.",
				".oyykkyyyykkyyo.",
				".oyyyyyyyyyyyyo.",
				".oyyyyyyyyyyyyo.",
				".oykyyyyyyyykyo.",
				".oyykyyyyyykyyo.",
				"..oyykyyyykyyo..",
				"..oyyykkkkyyyo..",
				"...ooyyyyyyoo...",
				".....oooooo.....",
				"................");
		eigen("regenbogen,rainbow", "ein Regenbogen",
				"................",
				"................",
				"................",
				".......rr.......",
				"....rrroorrr....",
				"...roooyyooor...",
				"..rooyyllyyoor..",
				".royyllbbllyyor.",
				"rroylbbvvbblyorr",
				"roylbbv..vbblyor",
				"rowlbv....vblwor",
				"wwwwwv....vwwwww",
				"wwwww......wwwww",
				".www........www.",
				"................",
				"................");
		eigen("rakete,rocket,raumschiff", "eine Rakete",
				".......rr.......",
				"......rrrr......",
				"......rrrr......",
				"......wwwg......",
				"......wwwg......",
				"......wccg......",
				"......wccg......",
				"......wwwg......",
				"......wwwg......",
				"....rrwwwgRR....",
				"....rrwwwgRR....",
				"...rrrwwwgRRR...",
				"...rrrwwwgRRR...",
				"......oooo......",
				".......yy.......",
				".......o........");
		eigen("schiff,segelschiff,ship,piratenschiff", "ein Segelschiff",
				".......rr.......",
				".......nr.......",
				".......nw.......",
				".......nww......",
				"......gnwww.....",
				".....ggnwwww....",
				"....gggnwwwww...",
				"...ggggnwwwwww..",
				"..gggggnwwwwww..",
				".ggggggnwwwwww..",
				".......n........",
				".NNNNNNNNNNNNNN.",
				"..nnnnnnnnnnnn..",
				"...nnnnnnnnnn...",
				"bbbcbbbbcbbbcbbb",
				"bbbbbbbbbbbbbbbb");
		eigen("blume,flower", "eine Blume",
				".......p........",
				"......ppp.......",
				"....ppppppp.....",
				"...ppppppppp....",
				"..ppppyyypppp...",
				"...pppyyyppp....",
				"....ppyyypp.....",
				"...ppppppppp....",
				"....ppp.ppp.....",
				".....p.G.p......",
				".......G........",
				".......G.lll....",
				".......Glll.....",
				"....lllG........",
				".......G........",
				".......G........");
		eigen("berg,gebirge,mountain", "ein Berg",
				"................",
				"................",
				".......ww.......",
				".......ww.......",
				"......wwww......",
				".....gwwgwg.....",
				".....gggdgg.....",
				"....ggggdggg....",
				"...gggggdddgg...",
				"...gggggdddgg...",
				"..ggggggdddggg..",
				".gggggggddddddg.",
				".gggggggddddddg.",
				"ggggggggddddddgg",
				"llllllllllllllll",
				"llllllllllllllll");
		eigen("flugzeug,flieger,plane,jet", "ein Flugzeug",
				"................",
				"................",
				"................",
				"rr..............",
				"rrr.............",
				"rrr.............",
				"rrrr............",
				"rrwwcwcwcwwccw..",
				".wwwwwwwwwwwwww.",
				".ggggbbbbggggw..",
				".....bbb........",
				"....bbb.........",
				"....bb..........",
				"...bb...........",
				"................",
				"................");
	}

	static {
		WORTE.put("steve", "steve");
		WORTE.put("spieler", "steve");
		WORTE.put("minecraft figur", "steve");
		WORTE.put("alex", "alex");
		WORTE.put("schwert", "diamond_sword");
		WORTE.put("spitzhacke", "diamond_pickaxe");
		WORTE.put("axt", "diamond_axe");
		WORTE.put("schaufel", "diamond_shovel");
		WORTE.put("bogen", "bow");
		WORTE.put("armbrust", "crossbow");
		WORTE.put("pfeil", "arrow");
		WORTE.put("helm", "diamond_helmet");
		WORTE.put("apfel", "apple");
		WORTE.put("goldapfel", "golden_apple");
		WORTE.put("kuchen", "cake");
		WORTE.put("torte", "cake");
		WORTE.put("keks", "cookie");
		WORTE.put("brot", "bread");
		WORTE.put("fleisch", "cooked_beef");
		WORTE.put("steak", "cooked_beef");
		WORTE.put("karotte", "carrot");
		WORTE.put("möhre", "carrot");
		WORTE.put("melone", "melon_slice");
		WORTE.put("wassermelone", "melon_slice");
		WORTE.put("kürbis", "jack_o_lantern");
		WORTE.put("pilz", "red_mushroom");
		WORTE.put("rose", "poppy");
		WORTE.put("mohn", "poppy");
		WORTE.put("tulpe", "red_tulip");
		WORTE.put("sonnenblume", "sunflower_front");
		WORTE.put("kaktus", "cactus");
		WORTE.put("diamant", "diamond");
		WORTE.put("smaragd", "emerald");
		WORTE.put("gold", "gold_ingot");
		WORTE.put("eisen", "iron_ingot");
		WORTE.put("netherit", "netherite_ingot");
		WORTE.put("buch", "book");
		WORTE.put("karte", "filled_map");
		WORTE.put("kompass", "compass");
		WORTE.put("uhr", "clock");
		WORTE.put("schlüssel", "trial_key");
		WORTE.put("boot", "oak_boat");
		WORTE.put("lore", "minecart");
		WORTE.put("eimer", "water_bucket");
		WORTE.put("lava", "lava_bucket");
		WORTE.put("wasser", "water_bucket");
		WORTE.put("fackel", "torch");
		WORTE.put("laterne", "lantern");
		WORTE.put("tür", "oak_door");
		WORTE.put("feuerwerk", "firework_rocket");
		WORTE.put("enderperle", "ender_pearl");
		WORTE.put("enderauge", "ender_eye");
		WORTE.put("trank", "potion");
		WORTE.put("ei", "egg");
		WORTE.put("schneeball", "snowball");
		WORTE.put("knochen", "bone");
		WORTE.put("totem", "totem_of_undying");
		WORTE.put("elytra", "elytra");
		WORTE.put("flügel", "elytra");
		WORTE.put("fisch", "tropical_fish");
		WORTE.put("tnt", "tnt");
		WORTE.put("bombe", "tnt");
		WORTE.put("werkbank", "crafting_table");
		WORTE.put("ofen", "furnace");
		WORTE.put("kiste", "barrel");
		WORTE.put("fass", "barrel");
		WORTE.put("stein", "stone");
		WORTE.put("gras", "short_grass");
		WORTE.put("trident", "trident");
		WORTE.put("dreizack", "trident");
		WORTE.put("keule", "mace");
		WORTE.put("angel", "fishing_rod");
		WORTE.put("eis", "ice");
		WORTE.put("schwein", "pig");
		WORTE.put("kuh", "cow");
		WORTE.put("schaf", "sheep");
		WORTE.put("huhn", "chicken");
		WORTE.put("hahn", "chicken");
		WORTE.put("henne", "chicken");
		WORTE.put("vogel", "parrot");
		WORTE.put("papagei", "parrot");
		WORTE.put("katze", "cat");
		WORTE.put("hund", "wolf");
		WORTE.put("wolf", "wolf");
		WORTE.put("fuchs", "fox");
		WORTE.put("pferd", "horse");
		WORTE.put("esel", "donkey");
		WORTE.put("hase", "rabbit");
		WORTE.put("kaninchen", "rabbit");
		WORTE.put("frosch", "frog");
		WORTE.put("biene", "bee");
		WORTE.put("spinne", "spider");
		WORTE.put("skelett", "skeleton");
		WORTE.put("zombie", "zombie");
		WORTE.put("creeper", "creeper");
		WORTE.put("drache", "ender_dragon");
		WORTE.put("drachen", "ender_dragon");
		WORTE.put("enderdrache", "ender_dragon");
		WORTE.put("enderman", "enderman");
		WORTE.put("hexe", "witch");
		WORTE.put("dorfbewohner", "villager");
		WORTE.put("villager", "villager");
		WORTE.put("lohe", "blaze");
		WORTE.put("blaze", "blaze");
		WORTE.put("geist", "ghast");
		WORTE.put("ghast", "ghast");
		WORTE.put("schleim", "slime");
		WORTE.put("schildkröte", "turtle");
		WORTE.put("panda", "panda");
		WORTE.put("bär", "polar_bear");
		WORTE.put("eisbär", "polar_bear");
		WORTE.put("delfin", "dolphin");
		WORTE.put("tintenfisch", "squid");
		WORTE.put("krake", "squid");
		WORTE.put("fledermaus", "bat");
		WORTE.put("kamel", "camel");
		WORTE.put("ziege", "goat");
		WORTE.put("golem", "iron_golem");
		WORTE.put("eisengolem", "iron_golem");
		WORTE.put("schneemann", "snow_golem");
		WORTE.put("schneegolem", "snow_golem");
		WORTE.put("warden", "warden");
		WORTE.put("wither", "wither");
	}

	private static final java.util.regex.Pattern WUNSCH = java.util.regex.Pattern.compile(
			"\\b(?:mal|male|malen|malst|zeichne|zeichnen|zeichnest|draw|bild|bilder|bildes|pixelbild)\\b");
	/** Wörter, die nichts über das Motiv sagen. */
	private static final java.util.Set<String> FUELL = java.util.Set.of("mal", "male", "malen", "malst", "zeichne", "zeichnen", "zeichnest",
			"draw", "bild", "bilder", "bildes", "pixelbild", "mach", "mache", "machst", "mir", "ein", "eine", "einen", "einem", "einer", "von", "vom", "der", "die",
			"das", "den", "dem", "bitte", "ganz", "ganze", "ganzen", "ganzer", "ganzes", "groß", "große", "großen", "großer", "großes", "gross", "grosses", "riesig", "riesiges", "lang", "langes", "sehr", "echt", "echte", "echten", "echter", "real", "life", "gut", "oben", "bis", "nach", "unten", "kannst", "du", "ich", "will", "möchte", "hätte", "gerne", "noch", "nochmal", "anderes", "was", "irgendwas", "etwas",
			"schönes", "cooles", "neues", "zufälliges", "zeig", "zeige", "gib", "und", "mit", "a", "the", "of", "picture", "jetzt", "uns", "im", "chat", "so");

	/** Will der Spieler ein Bild haben? („mal kurz die Zeit ändern“ zählt nicht.) */
	static boolean gewuenscht(String frage) {
		String f = frage.toLowerCase(Locale.ROOT).strip();
		return (!f.contains("?") || f.startsWith("kannst")) && WUNSCH.matcher(f).find()
				&& (f.matches("(?s)^(?:bitte |kannst du |du sollst )*(?:mir )?(?:mal|male|zeichne|draw|mach|mache|zeig|zeige|gib)\\b.*")
						|| f.matches("(?s).*\\b(?:bild|bilder|pixelbild|malen|zeichnen)\\b.*"))
				&& !f.matches("(?s)^(?:mach|mache|zeig|zeige|gib)\\b(?!.*\\b(?:bild|bilder|pixelbild)\\b).*");
	}

	/** Das passende Bild zu einer Bitte, zufällig, wenn nichts dabeisteht. null = kenne ich nicht. */
	static Motiv fuer(Minecraft mc, String frage) {
		Motiv person = Person.neu(mc, frage);
		if (person != null) {
			return person;
		}
		List<String> worte = new ArrayList<>();
		for (String w : frage.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
			if (!w.isEmpty() && !FUELL.contains(w)) {
				worte.add(w);
			}
		}
		if (worte.isEmpty()) {
			return zufall(mc);
		}
		String satz = " " + String.join(" ", worte) + " ";
		Motiv beste = null;
		int laenge = 0;
		for (Map.Entry<String, Motiv> e : EIGENE.entrySet()) {
			if (e.getKey().length() > laenge && kommtVor(satz, e.getKey())) {
				beste = e.getValue();
				laenge = e.getKey().length();
			}
		}
		String werkzeug = Ki.werkzeugName(frage);
		if (werkzeug != null) {
			return genau(mc, werkzeug);
		}
		// Namen aus dem Spiel in der eingestellten Sprache und auf Englisch
		String id = null;
		for (var t : BuiltInRegistries.ENTITY_TYPE) {
			String pfad = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
			for (String n : new String[] {t.getDescription().getString().toLowerCase(Locale.ROOT), pfad.replace('_', ' ')}) {
				if (n.length() > laenge && kommtVor(satz, n) && textur(mc, pfad) != null) {
					id = pfad;
					laenge = n.length();
				}
			}
		}
		for (var i : BuiltInRegistries.ITEM) {
			String pfad = BuiltInRegistries.ITEM.getKey(i).getPath();
			for (String n : new String[] {i.getDefaultInstance().getHoverName().getString().toLowerCase(Locale.ROOT), pfad.replace('_', ' ')}) {
				if (n.length() > laenge && n.length() > 2 && kommtVor(satz, n) && textur(mc, pfad) != null) {
					id = pfad;
					laenge = n.length();
				}
			}
		}
		for (Map.Entry<String, String> e : WORTE.entrySet()) {
			if (e.getKey().length() > laenge && kommtVor(satz, e.getKey())) {
				id = e.getValue();
				laenge = e.getKey().length();
			}
		}
		if (id == null) {
			return beste;
		}
		if (FIGUREN.containsKey(id) && (id.equals("steve") || id.equals("alex") || GANZ.matcher(frage.toLowerCase(Locale.ROOT)).find())) {
			int[][] g = ganz(mc, FIGUREN.get(id));
			if (g != null) {
				return new Motiv(name(id), g);
			}
		}
		int[][] f = textur(mc, id);
		return f == null ? beste : new Motiv(name(id), f);
	}

	/** Als eigenes Wort, auch in der Mehrzahl oder gebeugt („Schweine“, „Creepers“). */
	private static boolean kommtVor(String satz, String wort) {
		int i = satz.indexOf(" " + wort);
		while (i >= 0) {
			int ende = satz.indexOf(' ', i + wort.length() + 1);
			int mehr = ende - (i + wort.length() + 1);
			if (mehr == 0 || mehr <= 2 && wort.length() > 3 && satz.substring(ende - mehr, ende).matches("e|n|s|en|er|es")) {
				return true;
			}
			i = satz.indexOf(" " + wort, i + 1);
		}
		return false;
	}

	/** Für die KI: das Bild zu einem englischen Minecraft-Namen oder einem der eigenen Wörter. */
	static Motiv genau(Minecraft mc, String was) {
		String w = was.toLowerCase(Locale.ROOT).strip().replace("minecraft:", "");
		Motiv e = EIGENE.get(w);
		if (e != null) {
			return e;
		}
		String id = w.replaceAll("[ -]", "_");
		if (!id.matches("[a-z0-9_]+")) {
			return fuer(mc, was);
		}
		if (id.matches("steve|alex")) {
			return fuer(mc, id);
		}
		int[][] f = textur(mc, id);
		return f != null ? new Motiv(name(id), f) : fuer(mc, was);
	}

	private static Motiv zufall(Minecraft mc) {
		List<Motiv> eigene = EIGENE.values().stream().distinct().toList();
		for (int v = 0; v < 20; v++) {
			int n = ThreadLocalRandom.current().nextInt(eigene.size() + ZUFALL.length);
			Motiv m = n < eigene.size() ? eigene.get(n) : genau(mc, ZUFALL[n - eigene.size()]);
			if (m != null && !m.name().equals(zuletzt)) {
				return m;
			}
		}
		return eigene.get(0);
	}

	private static String name(String id) {
		if (id.equals("steve") || id.equals("alex")) {
			return id.equals("steve") ? "Steve" : "Alex";
		}
		Identifier i = Identifier.fromNamespaceAndPath("minecraft", id);
		if (BuiltInRegistries.ENTITY_TYPE.containsKey(i)) {
			return BuiltInRegistries.ENTITY_TYPE.getValue(i).getDescription().getString();
		}
		if (BuiltInRegistries.ITEM.containsKey(i)) {
			return BuiltInRegistries.ITEM.getValue(i).getDefaultInstance().getHoverName().getString();
		}
		return id.replace('_', ' ');
	}

	/** Wo in der Mob-Textur das Gesicht liegt (x, y, Breite, Höhe) und davor Nase oder Schnauze (dazu, wohin sie kommt). */
	private record Kopf(String datei, int x, int y, int b, int h, int nx, int ny, int nb, int nh, int zx, int zy) {
	}

	private static final Map<String, Kopf> KOEPFE = Map.ofEntries(
			Map.entry("pig", new Kopf("pig/pig_temperate", 8, 8, 8, 8, 17, 17, 4, 3, 2, 4)),
			Map.entry("cow", new Kopf("cow/cow_temperate", 6, 6, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("creeper", new Kopf("creeper/creeper", 8, 8, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("zombie", new Kopf("zombie/zombie", 8, 8, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("skeleton", new Kopf("skeleton/skeleton", 8, 8, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("wither_skeleton", new Kopf("skeleton/wither_skeleton", 8, 8, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("enderman", new Kopf("enderman/enderman", 8, 8, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("spider", new Kopf("spider/spider", 40, 12, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("blaze", new Kopf("blaze/blaze", 8, 8, 8, 8, 0, 0, 0, 0, 0, 0)),
			Map.entry("villager", new Kopf("villager/villager", 8, 8, 8, 10, 26, 2, 2, 4, 3, 7)),
			Map.entry("witch", new Kopf("witch/witch", 8, 8, 8, 10, 26, 2, 2, 4, 3, 7)),
			Map.entry("piglin", new Kopf("piglin/piglin", 8, 8, 10, 8, 32, 2, 4, 4, 3, 4)),
			Map.entry("iron_golem", new Kopf("iron_golem/iron_golem", 8, 8, 8, 10, 26, 2, 2, 4, 3, 7)),
			Map.entry("sheep", new Kopf("sheep/sheep", 8, 8, 6, 6, 0, 0, 0, 0, 0, 0)));

	/** Ganze Figur von oben bis unten, aus der Skin-Datei zusammengesetzt. Teile: Quelle x, y, Breite, Höhe, Ziel x, y, gespiegelt. */
	private record Figur(String dateien, int[][] teile) {
	}

	private static final Map<String, Figur> FIGUREN = new HashMap<>();

	static {
		FIGUREN.put("steve", new Figur("player/wide/steve", new int[][] {{8, 8, 8, 8, 4, 0, 0}, {20, 20, 8, 12, 4, 8, 0}, {44, 20, 4, 12, 0, 8, 0}, {4, 20, 4, 12, 4, 20, 0}, {36, 52, 4, 12, 12, 8, 0}, {20, 52, 4, 12, 8, 20, 0}, {40, 8, 8, 8, 4, 0, 0}, {20, 36, 8, 12, 4, 8, 0}, {44, 36, 4, 12, 0, 8, 0}, {52, 52, 4, 12, 12, 8, 0}, {4, 36, 4, 12, 4, 20, 0}, {4, 52, 4, 12, 8, 20, 0}}));
		FIGUREN.put("alex", new Figur("player/slim/alex", new int[][] {{8, 8, 8, 8, 4, 0, 0}, {20, 20, 8, 12, 4, 8, 0}, {44, 20, 3, 12, 1, 8, 0}, {4, 20, 4, 12, 4, 20, 0}, {36, 52, 3, 12, 12, 8, 0}, {20, 52, 4, 12, 8, 20, 0}, {40, 8, 8, 8, 4, 0, 0}, {20, 36, 8, 12, 4, 8, 0}, {44, 36, 3, 12, 1, 8, 0}, {52, 52, 3, 12, 12, 8, 0}, {4, 36, 4, 12, 4, 20, 0}, {4, 52, 4, 12, 8, 20, 0}}));
		FIGUREN.put("zombie", new Figur("zombie/zombie", new int[][] {{8, 8, 8, 8, 4, 0, 0}, {20, 20, 8, 12, 4, 8, 0}, {44, 20, 4, 12, 0, 8, 0}, {4, 20, 4, 12, 4, 20, 0}, {44, 20, 4, 12, 12, 8, 1}, {4, 20, 4, 12, 8, 20, 1}}));
		FIGUREN.put("piglin", new Figur("piglin/piglin", new int[][] {{8, 8, 10, 8, 3, 0, 0}, {32, 2, 4, 4, 6, 4, 0}, {20, 20, 8, 12, 4, 8, 0}, {44, 20, 4, 12, 0, 8, 0}, {4, 20, 4, 12, 4, 20, 0}, {36, 52, 4, 12, 12, 8, 0}, {20, 52, 4, 12, 8, 20, 0}}));
		FIGUREN.put("skeleton", new Figur("skeleton/skeleton", new int[][] {{8, 8, 8, 8, 2, 0, 0}, {42, 18, 2, 12, 0, 8, 0}, {42, 18, 2, 12, 10, 8, 1}, {2, 18, 2, 12, 3, 20, 0}, {2, 18, 2, 12, 7, 20, 1}, {20, 20, 8, 12, 2, 8, 0}}));
		FIGUREN.put("wither_skeleton", new Figur("skeleton/wither_skeleton", new int[][] {{8, 8, 8, 8, 2, 0, 0}, {42, 18, 2, 12, 0, 8, 0}, {42, 18, 2, 12, 10, 8, 1}, {2, 18, 2, 12, 3, 20, 0}, {2, 18, 2, 12, 7, 20, 1}, {20, 20, 8, 12, 2, 8, 0}}));
		FIGUREN.put("creeper", new Figur("creeper/creeper", new int[][] {{20, 20, 8, 12, 0, 8, 0}, {4, 20, 4, 6, 0, 20, 0}, {4, 20, 4, 6, 4, 20, 1}, {8, 8, 8, 8, 0, 0, 0}}));
		FIGUREN.put("enderman", new Figur("enderman/enderman", new int[][] {{36, 20, 8, 12, 2, 8, 0}, {58, 2, 2, 30, 0, 8, 0}, {58, 2, 2, 30, 10, 8, 1}, {58, 2, 2, 30, 3, 20, 0}, {58, 2, 2, 30, 7, 20, 1}, {8, 24, 8, 8, 2, 0, 0}, {8, 8, 8, 8, 2, 0, 0}}));
		FIGUREN.put("villager", new Figur("villager/villager,villager/type/plains", new int[][] {{4, 26, 4, 12, 4, 22, 0}, {4, 26, 4, 12, 8, 22, 1}, {22, 26, 8, 12, 4, 10, 0}, {6, 44, 8, 18, 4, 10, 0}, {48, 26, 4, 8, 0, 11, 0}, {48, 26, 4, 8, 12, 11, 1}, {44, 42, 8, 4, 4, 15, 0}, {8, 8, 8, 10, 4, 0, 0}, {26, 2, 2, 4, 7, 7, 0}}));
		FIGUREN.put("iron_golem", new Figur("iron_golem/iron_golem", new int[][] {{42, 5, 6, 16, 6, 27, 0}, {65, 5, 6, 16, 14, 27, 0}, {6, 76, 9, 5, 8, 22, 0}, {11, 51, 18, 12, 4, 10, 0}, {66, 27, 4, 30, 0, 10, 0}, {66, 64, 4, 30, 22, 10, 0}, {8, 8, 8, 10, 9, 2, 0}, {26, 2, 2, 4, 12, 9, 0}}));
	}

	private static int[][] ganz(Minecraft mc, Figur figur) {
		int breite = 0, hoehe = 0;
		for (int[] t : figur.teile()) {
			breite = Math.max(breite, t[4] + t[2]);
			hoehe = Math.max(hoehe, t[5] + t[3]);
		}
		int[][] f = new int[hoehe + hoehe % 2][breite];
		for (int[] reihe : f) {
			java.util.Arrays.fill(reihe, -1);
		}
		for (String datei : figur.dateien().split(",")) {
			Optional<Resource> r = mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath("minecraft", "textures/entity/" + datei + ".png"));
			if (r.isEmpty()) {
				return null;
			}
			try (InputStream in = r.get().open(); NativeImage b = NativeImage.read(in)) {
				for (int[] t : figur.teile()) {
					for (int y = 0; y < t[3]; y++) {
						for (int x = 0; x < t[2]; x++) {
							int c = b.getPixel(t[0] + (t[6] == 1 ? t[2] - 1 - x : x), t[1] + y);
							if ((c >>> 24) >= 100) {
								f[t[5] + y][t[4] + x] = c & 0xFFFFFF;
							}
						}
					}
				}
			} catch (IOException | IllegalArgumentException e) {
				SurvivalHelfer.LOGGER.warn("Figur {} nicht lesbar", datei, e);
				return null;
			}
		}
		return f;
	}

	/** Will er die ganze Figur statt nur das Gesicht? */
	private static final java.util.regex.Pattern GANZ = java.util.regex.Pattern.compile(
			"\\b(?:ganz|ganze|ganzen|ganzer|ganzes|groß|große|großen|großer|großes|gross|grosse|grossen|grosses|riesig|riesigen|riesiges|lang|langes|langen|hoch|hohes|körper|figur|unten|füße)\\b");

	private static int[][] gesicht(Minecraft mc, Kopf k) {
		Optional<Resource> r = mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath("minecraft", "textures/entity/" + k.datei() + ".png"));
		if (r.isEmpty()) {
			return null;
		}
		try (InputStream in = r.get().open(); NativeImage b = NativeImage.read(in)) {
			int gross = k.b() < 8 ? 3 : 2;
			int[][] f = new int[k.h() * gross][k.b() * gross];
			for (int y = 0; y < f.length; y++) {
				for (int x = 0; x < f[0].length; x++) {
					int px = x / gross, py = y / gross;
					int c = b.getPixel(k.x() + px, k.y() + py);
					if (px >= k.zx() && px < k.zx() + k.nb() && py >= k.zy() && py < k.zy() + k.nh()) {
						int nase = b.getPixel(k.nx() + px - k.zx(), k.ny() + py - k.zy());
						c = (nase >>> 24) < 100 ? c : nase;
					}
					f[y][x] = (c >>> 24) < 100 ? -1 : c & 0xFFFFFF;
				}
			}
			return f;
		} catch (IOException | IllegalArgumentException e) {
			SurvivalHelfer.LOGGER.warn("Gesicht {} nicht lesbar", k.datei(), e);
			return null;
		}
	}

	private static int[][] textur(Minecraft mc, String id) {
		Kopf kopf = KOEPFE.get(id);
		if (kopf != null) {
			int[][] g = gesicht(mc, kopf);
			if (g != null) {
				return g;
			}
		}
		for (String ort : new String[] {"item/" + id + "_spawn_egg", "item/" + id, "item/" + id + "_00", "item/" + id + "_standby", "block/" + id, "block/" + id + "_front",
				"block/" + id + "_side"}) {
			Optional<Resource> r = mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath("minecraft", "textures/" + ort + ".png"));
			if (r.isEmpty()) {
				continue;
			}
			try (InputStream in = r.get().open(); NativeImage b = NativeImage.read(in)) {
				int seite = Math.min(b.getWidth(), b.getHeight()); // bei bewegten Texturen nur das erste Bild
				boolean gruen = id.endsWith("_leaves") && !id.startsWith("cherry") && !id.startsWith("pale") && !id.contains("azalea")
						|| id.matches("short_grass|tall_grass|fern|large_fern|vine|lily_pad|sugar_cane");
				int[][] f = new int[16][16];
				for (int y = 0; y < 16; y++) {
					for (int x = 0; x < 16; x++) {
						int c = b.getPixel(x * seite / 16, y * seite / 16);
						int rot = c >> 16 & 255, gr = c >> 8 & 255, bl = c & 255;
						f[y][x] = (c >>> 24) < 100 ? -1 : gruen ? rot * 95 / 255 << 16 | gr * 180 / 255 << 8 | bl * 60 / 255 : rot << 16 | gr << 8 | bl;
					}
				}
				return f;
			} catch (IOException e) {
				SurvivalHelfer.LOGGER.warn("Bild {} nicht lesbar", ort, e);
			}
		}
		return null;
	}

	/** Ins Chatfenster malen: zwei Pixelreihen je Zeile. */
	static void zeigen(Minecraft mc, Motiv m) {
		if (mc.player == null) {
			return;
		}
		zuletzt = m.name();
		boolean fein = m.farben().length > 60; // die Menschen: vier Reihen je Zeile statt zwei
		for (int y = 0; fein && y < m.farben().length; y += 4) {
			mc.player.sendSystemMessage(feineZeile(m.farben(), y));
		}
		for (int y = 0; !fein && y < m.farben().length; y += 2) {
			MutableComponent zeile = Component.empty();
			for (int x = 0; x < m.farben()[y].length; x++) {
				int oben = m.farben()[y][x], unten = m.farben()[y + 1][x];
				// Abwechselnd 5 und 4 breit (und hoch), so liegt alles auf ganzen Bildpunkten und es entsteht kein Gitter
				boolean breit = x % 2 == 0;
				String o = breit ? "\uE000" : "\uE001", u = breit ? "\uE002" : "\uE003";
				if (oben < 0 && unten < 0) {
					zeile.append(teil(breit ? "\uE013" : "\uE014", 0xFFFFFF));
				} else if (oben < 0 || unten < 0) {
					zeile.append(teil((oben < 0 ? u : o) + "\uE012", Math.max(oben, unten)));
				} else {
					zeile.append(teil(o + (breit ? "\uE010" : "\uE011"), oben)).append(teil(u + "\uE012", unten));
				}
			}
			mc.player.sendSystemMessage(zeile);
		}
		if (m.farben().length > 18) {
			mc.player.sendSystemMessage(Component.literal("Zum Ganz-Sehen den Chat öffnen.").withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		Bild.anbieten(mc, fein ? feinePunkte(m.farben()) : punkte(m.farben()));
	}

	/**
	 * Für den öffentlichen Chat: der verschickt nur einfachen Text ohne Farben. Braille-Zeichen sind in Minecraft alle gleich breit,
	 * jeder Pixel wird zu 2×2 Punkten: hell voll, dunkel fast leer (Zwischentöne sehen nur nach Rauschen aus). Das kann jeder ohne Mod sehen.
	 */
	private static List<String> punkte(int[][] f) {
		double grenze = grenze(f);
		boolean voll = java.util.Arrays.stream(f).flatMapToInt(java.util.Arrays::stream).noneMatch(c -> c < 0);
		int[][] bits = {{0x01, 0x08}, {0x02, 0x10}, {0x04, 0x20}, {0x40, 0x80}};
		List<String> zeilen = new ArrayList<>();
		for (int y = 0; y < f.length; y += 2) {
			StringBuilder s = new StringBuilder();
			for (int x = 0; x < f[y].length; x++) {
				int z = 0;
				for (int h = 0; h < 2; h++) {
					int c = f[y + h][x];
					if (c < 0) {
						continue;
					}
					int n = hell(c) >= grenze ? 4 : voll ? 0 : 1; // dunkle Stellen nur andeuten, sonst fehlt der Umriss
					z |= (n > 0 ? bits[h * 2][0] : 0) | (n > 1 ? bits[h * 2 + 1][1] : 0) | (n > 2 ? bits[h * 2][1] : 0) | (n > 3 ? bits[h * 2 + 1][0] : 0);
				}
				s.append((char) (0x2800 + z));
			}
			zeilen.add(s.toString());
		}
		return zeilen;
	}

	private static Component feineZeile(int[][] f, int y) {
		MutableComponent zeile = Component.empty();
		for (int x = 0; x < f[y].length; x++) {
			boolean breit = x % 4 == 3; // 2, 2, 2, 3 Bildpunkte, damit es zur Zeilenhöhe 9 passt
			int letzte = -1;
			for (int z = 0; z < 4; z++) {
				letzte = f[y + z][x] >= 0 ? z : letzte;
			}
			if (letzte < 0) {
				zeile.append(teil(breit ? "\uE018" : "\uE017", 0xFFFFFF));
			}
			for (int z = 0; z <= letzte; z++) {
				if (f[y + z][x] >= 0) {
					String weiter = z == letzte ? "\uE012" : breit ? "\uE016" : "\uE015";
					zeile.append(teil((char) (0xE020 + z + (breit ? 4 : 0)) + weiter, f[y + z][x]));
				}
			}
		}
		return zeile;
	}

	/** Wie {@link #punkte}, aber ein Punkt je Pixel, sonst wären es zu viele Zeilen. Dunkles wird zum Schachbrett. */
	private static List<String> feinePunkte(int[][] f) {
		int[] bits = {0x01, 0x08, 0x02, 0x10, 0x04, 0x20, 0x40, 0x80};
		boolean voll = java.util.Arrays.stream(f).flatMapToInt(java.util.Arrays::stream).noneMatch(c -> c < 0);
		double grenze = grenze(f);
		List<String> zeilen = new ArrayList<>();
		for (int y = 0; y < f.length; y += 4) {
			StringBuilder s = new StringBuilder();
			for (int x = 0; x + 1 < f[y].length; x += 2) {
				int z = 0;
				for (int i = 0; i < 8; i++) {
					int c = f[y + i / 2][x + i % 2];
					z |= c >= 0 && (hell(c) >= grenze || !voll && (i / 2 + i) % 2 == 0) ? bits[i] : 0;
				}
				s.append((char) (0x2800 + z));
			}
			zeilen.add(s.toString());
		}
		return zeilen;
	}

	/** Die Helligkeit, die Hell und Dunkel in diesem Bild am besten trennt (Otsu). */
	private static double grenze(int[][] f) {
		int[] zahl = new int[256];
		long summe = 0;
		int alle = 0;
		for (int[] reihe : f) {
			for (int c : reihe) {
				if (c >= 0) {
					zahl[(int) hell(c)]++;
					summe += (int) hell(c);
					alle++;
				}
			}
		}
		double beste = 0, grenze = 0;
		long unten = 0;
		int n = 0;
		for (int h = 0; h < 255; h++) {
			n += zahl[h];
			unten += (long) h * zahl[h];
			if (n == 0 || n == alle) {
				continue;
			}
			double abstand = (double) unten / n - (double) (summe - unten) / (alle - n);
			double wert = (double) n * (alle - n) * abstand * abstand;
			if (wert > beste) {
				beste = wert;
				grenze = h + 1;
			}
		}
		// Bilder mit freiem Hintergrund leben vom Umriss: da ist nur wirklich Dunkles dunkel (sonst bleibt vom Herz nur der Glanz)
		return alle < f.length * f[0].length ? Math.min(grenze, 90) : grenze;
	}

	private static double hell(int c) {
		return 0.3 * (c >> 16 & 255) + 0.59 * (c >> 8 & 255) + 0.11 * (c & 255);
	}

	private static Component teil(String text, int farbe) {
		return Component.literal(text).withStyle(SCHRIFT.withColor(farbe));
	}
}
