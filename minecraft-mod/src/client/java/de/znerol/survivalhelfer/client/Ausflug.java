package de.znerol.survivalhelfer.client;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * "Such ein Dorf", "geh zum Fluss", "find einen Wald", "such Schafe", "geh im Fluss schwimmen", "geh nach Hause" (seit 1.68.0). Vorher
 * gab es das nicht: Die KI sagte Ja, und es passierte nichts.
 */
final class Ausflug {
	private Ausflug() {
	}

	/** Was die Leute sagen → Schlüssel, Anzeige (mit Artikel), Biome (Teile des Namens; leer = kein Biom). */
	private record Ort(String worte, String name, String anzeige, String biome) {
	}

	private static final Ort[] ORTE = {
			new Ort("d[oö]rf\\w*|villages?|dorfbewohner\\w*|villagers?", "dorf", "ein Dorf", ""),
			new Ort("fl[uü]ss\\w*|bach|river", "fluss", "einen Fluss", "river"),
			new Ort("meer\\w*|ozean\\w*|ocean", "meer", "das Meer", "ocean"),
			new Ort("strand\\w*|str[aä]nde|küste|kueste|beach", "strand", "einen Strand", "beach|shore"),
			new Ort("see|teich|wasser|water", "wasser", "Wasser", ""),
			new Ort("land|festland|ufer", "land", "Land", ""),
			new Ort("kirsch(?:hain|wald|w[aä]lder|baum|bäume|blüten?)\\w*", "kirschhain", "einen Kirschhain", "cherry"),
			new Ort("dschungel\\w*|jungle", "dschungel", "einen Dschungel", "jungle"),
			new Ort("bambuswald", "bambuswald", "einen Bambuswald", "bamboo"),
			new Ort("sümpfe|sumpf\\w*|swamp|mangroven?\\w*", "sumpf", "einen Sumpf", "swamp"),
			new Ort("w[uü]e?sten?|desert", "wüste", "eine Wüste", "desert"),
			new Ort("savannen?|savanna", "savanne", "eine Savanne", "savanna"),
			new Ort("taiga|fichtenwald", "taiga", "eine Taiga", "taiga"),
			new Ort("tafelberge?|mesa|badlands", "tafelberge", "Tafelberge (Badlands)", "badlands"),
			new Ort("pilzinsel\\w*|pilzland|mushroom", "pilzinsel", "eine Pilzinsel", "mushroom"),
			new Ort("schnee\\w*|snow\\w*", "schnee", "ein Schneegebiet", "snowy|ice_spikes|frozen_peaks|grove"),
			new Ort("berge?n?|gebirge|mountains?", "berge", "Berge", "peaks|slopes|windswept|grove"),
			new Ort("w[aä]e?ld\\w*|forest", "wald", "einen Wald", "forest|birch|grove"),
			new Ort("ebenen?|flachland|wiesen?|plains", "ebene", "eine Ebene", "plains|meadow"),
	};

	private static final String[][] TIERE = {{"k[uü]e?he?n?|rind\\w*|cows?", "cow", "eine Kuh"}, {"schweine?n?|pigs?", "pig", "ein Schwein"},
			{"schafe?n?|sheep", "sheep", "ein Schaf"}, {"h[uü]e?hn\\w*|chickens?", "chicken", "ein Huhn"}, {"pferde?n?|horses?", "horse", "ein Pferd"},
			{"esel|donkeys?", "donkey", "einen Esel"}, {"w[oö]lfe?n?|hunde?n?|wolves|wolf", "wolf", "einen Wolf"}, {"katzen?|cats?", "cat", "eine Katze"},
			{"hasen?|kaninchen|rabbits?", "rabbit", "einen Hasen"}, {"f[uü]e?chse?n?|fox", "fox", "einen Fuchs"}, {"lamas?|llamas?", "llama", "ein Lama"},
			{"bienen?|bees?", "bee", "eine Biene"}, {"ziegen?|goats?", "goat", "eine Ziege"}, {"kamele?n?|camels?", "camel", "ein Kamel"},
			{"axolotl\\w*", "axolotl", "einen Axolotl"}, {"schildkröten?|turtles?", "turtle", "eine Schildkröte"}, {"pandas?", "panda", "einen Panda"},
			{"papageien?|parrots?", "parrot", "einen Papagei"}, {"tiere?n?|animals?", "", "Tiere"}};

	private static final Pattern HOEFLICH = Pattern.compile("^(?:(?:hey|bitte|jetzt|mal|also|dann|und|kannst du|könntest du|kanns tdu|kannst|würdest du|du sollst|ich will dass du|ich möchte dass du"
			+ "|(?:der |mein )?(?:hol ?)?bot(?: soll)?|er soll|soll)\\s+)+");
	private static final String LOS = "geh|gehe|gehen|lauf|laufe|laufen|such|suche|suchen|sucht|find|finde|finden|findest|reise|reisen|renn|renne|bring mich|zeig mir";
	private static final String SCHWIMMEN = ".*\\b(?:schwimm\\w*|baden|bade|tauch|tauche|tauchen|swim)\\b.*";

	private static String glatt(String satz) {
		String w = satz.toLowerCase(Locale.ROOT).replaceAll("[.,!?;:\"„“]", " ").replace('-', ' ').replaceAll("\\s+", " ").strip();
		return HOEFLICH.matcher(w).replaceFirst("").strip();
	}

	/** Ist das ein Auftrag dieser Art? Dann der kurze Befehl ("such dorf", "schwimmen fluss", "nach hause"), sonst null. */
	static String erkennen(String satz) {
		String w = glatt(satz);
		if (w.isEmpty() || w.matches("(?:wie|was|wo|wer|warum|wieso|wann|welche\\w*|gibt|gibts|erklär\\w*|kann man|kann ich)\\b.*")) {
			return null;
		}
		Matcher z = Pattern.compile("\\b(\\d{1,3}) ?(?:min\\w*|m)\\b").matcher(w);
		if (w.matches(SCHWIMMEN) && !w.matches(".*\\b(?:nicht|kein\\w*|nie|lava|schalt\\w*|aus|an)\\b.*")) {
			return "schwimmen" + (w.matches(".*\\bfl[uü]ss.*") ? " fluss" : w.matches(".*\\b(?:meer|ozean|ocean)\\b.*") ? " meer" : "")
					+ (z.find() ? " " + z.group(1) + " min" : "");
		}
		if (w.matches("(?:geh |gehe |leg dich |lege dich )?(?:mal )?(?:schlafen|pennen|ins bett|zum bett|hinlegen|zu bett)(?: gehen)?|schlaf(?:e)?|sleep")) {
			return "schlafen";
		}
		if (w.matches("(?:(?:geh|gehe|lauf|laufe|komm|renn|bring mich) )?(?:zurück )?(?:nach hause|heim|zum haus|zu meinem haus|zu deinem haus|zurück zum haus)(?: zurück| gehen| laufen)?")) {
			return "nach hause";
		}
		if (!w.matches(".*\\b(?:" + LOS + ")\\b.*") && !w.matches("(?:such|zum|zur|in den|in die|ans?|ins) .*")) {
			return null;
		}
		if (w.matches(".*\\b(?:nicht|kein\\w*|nie|haus|hütte|bas[ei]\\w*|bauen?|baue?|handel\\w*|töte\\w*|jag\\w*|esp|x ?ray|menü|kachel|skript|bild|radar|waypoint|name\\w*|zurück)\\b.*")) {
			return null;
		}
		for (Ort o : ORTE) {
			if (w.matches(".*\\b(?:" + o.worte + ")\\b.*")) {
				return "such " + o.name;
			}
		}
		for (String[] t : TIERE) {
			if (w.matches(".*\\b(?:" + t[0] + ")\\b.*")) {
				return "such tier " + (t[1].isEmpty() ? "alle" : t[1]);
			}
		}
		return null;
	}

	/** Startet einen erkannten Auftrag; null = ist keiner von hier. */
	static String starten(Minecraft mc, String satz) {
		String b = satz.matches("such tier \\w+|such \\S+|schwimmen(?: fluss| meer)?(?: \\d+ min)?|nach hause|schlafen") ? satz : null;
		String e = erkennen(satz);
		b = b != null && (e == null || satz.startsWith("such tier")) && bekannt(b) ? b : e;
		if (b == null) {
			return null;
		}
		if (mc.player.isCreative() || mc.player.isSpectator()) {
			return "Der Hol-Bot geht nur im Überleben-Modus.";
		}
		if (b.equals("nach hause")) {
			BlockPos h = Haus.ort(Haus.merk(mc).mitte);
			if (h == null || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
				return h == null ? "Ich habe hier noch kein Haus gebaut. Mit \"!haus\" baue ich eins." : "Zum Haus gehe ich nur in der Oberwelt.";
			}
			HolBot.geheZu(h, 3, "zum Haus");
			return "Ich gehe zu meinem Haus bei " + h.getX() + " / " + h.getZ() + ". Stoppen: !hol stop";
		}
		if (mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return "Das geht nur in der Oberwelt. Hier im " + (mc.level.dimension() == net.minecraft.world.level.Level.NETHER ? "Nether" : "Ende") + " gibt es das nicht.";
		}
		if (b.equals("schlafen")) {
			long zeit = mc.level.getOverworldClockTime() % 24000;
			if ((zeit < 12600 || zeit > 23400) && !mc.level.isThundering()) {
				return "Schlafen geht erst, wenn es Nacht ist.";
			}
			HolBot.schrittStarten("Schlafen", new Schlafen());
			return "Okay, ich gehe schlafen, wenn hier irgendwo ein Bett steht. Stoppen: !hol stop";
		}
		if (b.startsWith("schwimmen")) {
			Matcher m = Pattern.compile("(\\d+) min").matcher(b);
			int min = m.find() ? Math.max(1, Integer.parseInt(m.group(1))) : 0;
			String wo = b.contains("fluss") ? "fluss" : b.contains("meer") ? "meer" : "wasser";
			HolBot.schrittStarten("Schwimmen", new Schwimmen(ort(wo), min));
			return "Okay, ich gehe " + (wo.equals("fluss") ? "im Fluss" : wo.equals("meer") ? "im Meer" : "im Wasser") + " schwimmen, "
					+ (min > 0 ? min + " Minuten lang." : "bis du stoppst.") + " Stoppen: !hol stop";
		}
		if (b.startsWith("such tier ")) {
			String art = b.substring(10);
			for (String[] t : TIERE) {
				if (t[1].equals(art.equals("alle") ? "" : art)) {
					HolBot.schrittStarten(gross(t[2]) + " suchen", new Suchen(null, t[1], t[2]));
					return "Okay, ich suche " + t[2] + " und gehe hin. Stoppen: !hol stop";
				}
			}
			return null;
		}
		Ort o = ort(b.substring(5));
		HolBot.schrittStarten(gross(o.anzeige) + " suchen", new Suchen(o, null, o.anzeige));
		return "Okay, ich suche " + o.anzeige + " und gehe hin. Das kann ein paar Minuten dauern. Stoppen: !hol stop";
	}

	private static String gross(String s) {
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private static boolean bekannt(String b) {
		return !b.startsWith("such ") || b.startsWith("such tier ") || ort(b.substring(5)) != null;
	}

	private static Ort ort(String name) {
		for (Ort o : ORTE) {
			if (o.name.equals(name)) {
				return o;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ Umschauen

	private static BlockPos oben(ClientLevel level, int x, int z) {
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	private static boolean nass(ClientLevel level, BlockPos b) {
		return level.getFluidState(b.below()).is(FluidTags.WATER);
	}

	/** Hier kann man richtig schwimmen: zwei Blöcke tief und nicht nur eine Pfütze. */
	private static boolean tief(ClientLevel level, BlockPos b) {
		if (!nass(level, b) || !nass(level, b.below())) {
			return false;
		}
		int n = 0;
		for (int i = 0; i < 8; i++) {
			Vec3 r = Vec3.directionFromRotation(0, i * 45F);
			n += nass(level, new BlockPos(Mth.floor(b.getX() + 0.5 + r.x * 4), b.getY(), Mth.floor(b.getZ() + 0.5 + r.z * 4))) ? 1 : 0;
		}
		return n >= 3;
	}

	/** Die nächste passende Stelle in Ringen um ihn herum; nur, was schon geladen ist. */
	private static BlockPos schauen(ClientLevel level, BlockPos hier, int schritt, Predicate<BlockPos> passt) {
		for (int r = 0; r <= 192; r += schritt) {
			BlockPos beste = null;
			for (int x = -r; x <= r; x += schritt) {
				for (int z = -r; z <= r; z += Math.abs(x) == r || r == 0 ? schritt : 2 * r) {
					int bx = hier.getX() + x, bz = hier.getZ() + z;
					if (!level.hasChunk(bx >> 4, bz >> 4)) {
						continue;
					}
					BlockPos b = oben(level, bx, bz);
					if ((beste == null || b.distSqr(hier) < beste.distSqr(hier)) && passt.test(b)) {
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

	private static boolean biom(ClientLevel level, BlockPos b, String teile) {
		String n = level.getBiome(b).unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		return Pattern.compile(teile).matcher(n).find();
	}

	private static boolean passt(ClientLevel level, Ort o, BlockPos b) {
		return switch (o.name) {
			case "wasser" -> tief(level, b);
			case "land" -> !nass(level, b);
			case "fluss", "meer" -> tief(level, b) && biom(level, b, o.biome);
			default -> biom(level, b, o.biome) && !nass(level, b);
		};
	}

	/** Gemeinsam für alles hier: Ist er fertig und noch im Wasser, geht er zuerst an Land, sonst sinkt er danach einfach unter. */
	abstract static class Weg extends Durchspielen.Basis {
		private String fertig;
		private BlockPos ufer;
		private int an;

		protected abstract String los(Minecraft mc, LocalPlayer p, ClientLevel level);

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (fertig == null) {
				String r = los(mc, p, level);
				if (r == null || !p.isInWater()) {
					return r;
				}
				fertig = r;
				Reise.stopp();
				HolBot.tastenLos(mc);
			}
			was = "geht an Land";
			if (!p.isInWater() && p.onGround() || ++an > 20 * 40) {
				return fertig;
			}
			if (!Reise.unterwegs()) {
				BlockPos u = ufer == null ? schauen(level, p.blockPosition(), 2, b -> !nass(level, b)) : ufer;
				if (u == null) {
					return fertig;
				}
				ufer = u;
				Reise.zu(ufer, 0.9);
			}
			if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
				Reise.stopp();
				ufer = null;
			}
			return null;
		}
	}

	// ------------------------------------------------------------------ Suchen und hingehen

	/** Umherlaufen, bis er den Ort oder das Tier sieht, und dann hingehen. */
	static final class Suchen extends Weg {
		private final Ort ort;
		private final String tier;
		private final String name;
		private BlockPos ziel;
		private Entity wen;
		private boolean gemerkt;
		private Vec3 start;
		private Notizen.Ort bekannt;
		private int daneben;
		private final java.util.Set<BlockPos> nie = new java.util.HashSet<>();

		Suchen(Ort ort, String tier, String name) {
			this.ort = ort;
			this.tier = tier;
			this.name = name;
		}

		boolean tier() {
			return tier != null;
		}

		/** Nachts draußen ohne gute Rüstung, und das Ziel ist noch nicht gleich da. */
		boolean nachtWarten(LocalPlayer p) {
			long zeit = p.level().getOverworldClockTime() % 24000;
			if (zeit < 13000 || zeit > 22800 || p.getArmorValue() >= 14 || ziel != null && p.blockPosition().closerThan(ziel, 70)) {
				return false;
			}
			net.minecraft.world.level.block.state.BlockState unten = p.level().getBlockState(p.blockPosition().below());
			return p.onGround() && !p.isInWater() && p.level().canSeeSky(p.blockPosition()) && Schutz.lochMoeglich(p)
					&& (Werkbank.hat(p, Werkbank::bauBlock) || unten.is(net.minecraft.tags.BlockTags.DIRT) || unten.is(Blocks.GRASS_BLOCK));
		}

		private boolean dorf() {
			return ort != null && ort.name.equals("dorf");
		}

		@Override
		protected String los(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (ticks > 20 * 60 * 40) {
				Reise.stopp();
				return "!Ich habe 40 Minuten gesucht und " + name + " nicht gefunden.";
			}
			if (ziel != null) {
				return hin(mc, p, level);
			}
			was = "sucht " + name;
			BlockPos neu = null;
			if (tier != null) {
				wen = ticks % 10 == 1 ? tierDa(level, p) : null;
				neu = wen == null ? null : wen.blockPosition();
			} else if (dorf()) {
				if (!gemerkt && ticks % 20 == 1) {
					gemerkt = true;
					Notizen.Ort n = Notizen.naechster(mc, p, 1500, Notizen.DORF::equals);
					if (n != null) {
						neu = n.pos();
						bekannt = n;
						HolBot.melden("Ich kenne schon ein Dorf, " + weit(p, neu) + " Blöcke weg. Ich gehe hin.", true);
					}
				}
				List<BlockPos> l = neu != null ? null : nebenbei(p, 60, 8, s -> s.is(Blocks.BELL), (w, b) -> true);
				if (l != null) {
					neu = l.stream().filter(b -> !nie.contains(b)).findFirst().orElse(null);
				}
			} else if (ticks % 40 == 1) {
				neu = schauen(level, p.blockPosition(), 8, b -> passt(level, ort, b) && nie.stream().noneMatch(n -> n.closerThan(b, 24)));
			}
			if (neu != null) {
				ziel = neu;
				daneben = 0;
				Reise.stopp();
				if (bekannt == null) {
					HolBot.melden("Ich sehe " + name + ", " + weit(p, ziel) + " Blöcke entfernt. Ich gehe hin.", true);
				}
				return null;
			}
			if (start == null) {
				start = p.position();
			} else if (ticks % (20 * 180) == 0) {
				HolBot.melden("Ich suche noch " + name + ", bisher bin ich " + (int) start.distanceTo(p.position()) + " Blöcke weit weg vom Start.", true);
			}
			return weiterziehen(mc, p, 110) ? null : "!Ich komme hier nicht weiter.";
		}

		private String hin(Minecraft mc, LocalPlayer p, ClientLevel level) {
			was = "geht zu: " + name;
			if (wen != null) {
				if (!wen.isAlive() || wen.isRemoved()) {
					ziel = null;
					wen = null;
					return null;
				}
				if (!wen.blockPosition().closerThan(ziel, 4)) {
					ziel = wen.blockPosition();
					Reise.stopp();
				}
			}
			if (!Reise.unterwegs()) {
				if (dorf()) {
					Reise.zu(ziel, 12);
				} else if (wen != null) {
					Reise.zu(ziel, 2.5);
				} else {
					Reise.zuXZ(ziel.getX(), ziel.getZ(), ort.name.matches("fluss|meer|wasser") ? 5 : 2);
				}
			}
			Reise.Stand r = Reise.tick(mc, p);
			if (r == Reise.Stand.LAEUFT) {
				return null;
			}
			Reise.stopp();
			if (r == Reise.Stand.KEIN_WEG && !p.blockPosition().closerThan(ziel, 10)) {
				if (++daneben >= 3) {
					bekannt = null;
					nie.add(ziel); // hier kommt er nicht hin, woanders weitersuchen
					ziel = null;
					wen = null;
				}
				return null;
			}
			if (!dorf()) {
				return "Geschafft: Ich habe " + name + " gefunden, bei " + ziel.getX() + " / " + ziel.getZ() + ".";
			}
			int n = Dorf.bewohner(level, ziel);
			if (n == 0 && bekannt != null && !level.getBlockState(ziel).is(Blocks.BELL)) {
				Notizen.streichen(mc, bekannt); // das gemerkte Dorf ist weg
				bekannt = null;
				nie.add(ziel);
				ziel = null;
				return null;
			}
			Notizen.merken(mc, Notizen.DORF, ziel);
			return "Dorf gefunden bei " + ziel.getX() + " / " + ziel.getZ() + (n > 0 ? " (" + n + " Dorfbewohner gesehen). Handeln: !hol handeln" : ". Bewohner sehe ich noch keine.");
		}

		private int weit(LocalPlayer p, BlockPos b) {
			return (int) Math.sqrt(b.distToCenterSqr(p.position()));
		}

		private Entity tierDa(ClientLevel level, LocalPlayer p) {
			Entity beste = null;
			for (Entity e : level.entitiesForRendering()) {
				if (e instanceof LivingEntity l && l.isAlive() && e != p
						&& (tier.isEmpty() ? e instanceof Animal : BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().endsWith(tier))
						&& !(e instanceof Villager) && nie.stream().noneMatch(n -> n.closerThan(e.blockPosition(), 8))
						&& (beste == null || e.distanceToSqr(p) < beste.distanceToSqr(p))) {
					beste = e;
				}
			}
			return beste;
		}
	}

	// ------------------------------------------------------------------ Schlafen

	/** Zum nächsten Bett gehen und sich hinlegen. */
	static final class Schlafen extends Weg {
		private BlockPos bett;
		private int klicks;
		private boolean gelegen;

		@Override
		protected String los(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (p.isSleeping()) {
				gelegen = true;
				return null;
			}
			if (klicks > 0 && level.getOverworldClockTime() % 24000 < 12500) {
				return "Ausgeschlafen.";
			}
			if (gelegen && klicks > 1) {
				return "!Ich habe mich hingelegt, aber die Nacht ging nicht vorbei.";
			}
			if (ticks > 20 * 90 || klicks > 5) {
				return "!Schlafen geht gerade nicht (sind Monster in der Nähe?).";
			}
			was = "geht schlafen";
			if (bett == null) {
				List<BlockPos> l = finden(p, 1, s -> s.is(net.minecraft.tags.BlockTags.BEDS), null);
				if (l == null) {
					return null;
				}
				if (l.isEmpty()) {
					return "!Ich sehe hier kein Bett.";
				}
				bett = l.get(0);
				HolBot.melden("Bett gefunden, " + (int) Math.sqrt(bett.distToCenterSqr(p.position())) + " Blöcke entfernt.", false);
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(bett)) > 3) {
				if (!Reise.unterwegs()) {
					Reise.zu(bett, 1.6);
				}
				Reise.Stand r = Reise.tick(mc, p);
				if (r == Reise.Stand.KEIN_WEG) {
					Reise.stopp();
					return "!Ich komme nicht zum Bett.";
				}
				if (r == Reise.Stand.LAEUFT) {
					return null;
				}
			}
			Reise.stopp();
			if (ticks % 20 == 0 && Griff.klicken(mc, p, bett, null, null) == Griff.GEKLICKT) {
				klicks++;
			}
			return null;
		}
	}

	// ------------------------------------------------------------------ Schwimmen

	/** Zum Wasser gehen und dort herumschwimmen: an der Oberfläche kraulen, ab und zu tauchen, dem Fluss folgen. */
	static final class Schwimmen extends Weg {
		private final Ort ort;
		private final int ende;
		private BlockPos ziel;
		private float kurs = Float.NaN;
		private boolean unterwegs;
		private int imWasser, trocken, tauchen, ohne, fest, frei;
		private Vec3 zuletzt = Vec3.ZERO;
		private final java.util.Set<BlockPos> nie = new java.util.HashSet<>();

		Schwimmen(Ort ort, int minuten) {
			this.ort = ort;
			this.ende = minuten * 60 * 20;
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			ziel = null;
			unterwegs = false;
		}

		@Override
		protected String los(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (ende > 0 && imWasser > ende) {
				HolBot.tastenLos(mc);
				return "Fertig geschwommen, " + ende / 1200 + " Minuten.";
			}
			BlockPos hier = oben(level, p.getBlockX(), p.getBlockZ());
			if (unterwegs) { // zu einer anderen Stelle im Wasser
				was = "schwimmt woanders hin";
				if (Reise.tick(mc, p) == Reise.Stand.LAEUFT) {
					return null;
				}
				Reise.stopp();
				unterwegs = false;
				ziel = null;
			}
			if (p.isInWater() && !p.isPassenger() && (tief(level, hier) || !Float.isNaN(kurs) && nass(level, hier))) {
				if (Reise.unterwegs()) {
					Reise.stopp();
				}
				ziel = null;
				trocken = 0;
				imWasser++;
				// Hängt er irgendwo fest? Erst woanders hin schwimmen, hilft das nicht, geht er zu einer anderen Stelle
				if (imWasser % 60 == 0) {
					fest = p.position().distanceToSqr(zuletzt) < 4 ? fest + 1 : 0;
					zuletzt = p.position();
					if (fest > 0) {
						kurs = (float) Mensch.zufall(-180, 180);
						frei = 40;
					}
					if (fest >= 3) {
						fest = 0;
						nie.add(p.blockPosition());
						ziel = weitWeg(level, p);
						if (ziel != null) {
							kurs = Float.NaN;
							Reise.zuXZ(ziel.getX(), ziel.getZ(), 1);
							unterwegs = true;
							return null;
						}
					}
				}
				was = "schwimmt" + (ort.name.equals("fluss") ? " im Fluss" : ort.name.equals("meer") ? " im Meer" : "");
				schwimmen(mc, p, level);
				return null;
			}
			if (!Float.isNaN(kurs) && ++trocken < 20 && p.isInWater()) {
				schwimmen(mc, p, level);
				return null;
			}
			kurs = Float.NaN;
			if (ziel == null && ticks % 20 == 1) {
				ziel = schauen(level, p.blockPosition(), 4, b -> passt(level, ort, b) && nie.stream().noneMatch(n -> n.closerThan(b, 8)));
				if (ziel == null && !ort.name.equals("wasser") && ++ohne > 90) {
					ziel = schauen(level, p.blockPosition(), 4, b -> tief(level, b)); // lieber ein See als gar nichts
				}
				if (ziel != null) {
					Reise.stopp();
				}
			}
			if (ziel == null) {
				was = "sucht " + ort.anzeige + " zum Schwimmen";
				return ticks > 20 * 60 * 40 ? "!Ich finde hier kein Wasser zum Schwimmen." : weiterziehen(mc, p, 110) ? null : "!Ich komme hier nicht weiter.";
			}
			was = "geht zum Wasser";
			if (!Reise.unterwegs()) {
				Reise.zuXZ(ziel.getX(), ziel.getZ(), 1);
			}
			if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
				Reise.stopp();
				ziel = null;
			}
			return null;
		}

		private void schwimmen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (frei > 0) {
				frei--;
			} else if (Float.isNaN(kurs) || ticks % 10 == 0) {
				kurs = kurs(level, p);
			}
			int spiegel = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ());
			int tief = 0;
			while (tief < 12 && level.getFluidState(new BlockPos(p.getBlockX(), spiegel - 1 - tief, p.getBlockZ())).is(FluidTags.WATER)) {
				tief++;
			}
			if (tauchen > 0) {
				tauchen--;
			} else if (tauchen < 0) {
				tauchen++;
			} else {
				tauchen = tief >= 4 && p.getAirSupply() > 250 ? 20 * 5 : -20 * 6; // fünf Sekunden tauchen, dann wieder eine Weile oben
			}
			if (p.getAirSupply() < 120 && tauchen > 0) {
				tauchen = -20 * 8;
			}
			boolean satt = p.getFoodData().getFoodLevel() > 6;
			double tiefer = tauchen > 0 ? Math.min(tief - 1.2, 3.5) : 0.75; // so weit sind die Füße unter dem Wasserspiegel
			double soll = spiegel - 0.1 - tiefer;
			boolean flach = p.onGround() && tief < 2; // hier kann er nur waten
			boolean abtauchen = satt && !flach && !p.isUnderWater() && !p.isSwimming();
			float pitch = !satt ? 0F : abtauchen ? 35F : (float) Mth.clamp((p.getY() - soll) * 40, -35, 35);
			Mensch.drehenWeich(p, kurs, pitch, 14F);
			boolean hin = Math.abs(Mth.wrapDegrees(kurs - p.getYRot())) < 70F;
			mc.options.keyUp.setDown(hin);
			mc.options.keySprint.setDown(hin && satt);
			mc.options.keyLeft.setDown(false);
			mc.options.keyRight.setDown(false);
			mc.options.keyDown.setDown(false);
			mc.options.keyUse.setDown(false);
			mc.options.keyAttack.setDown(false);
			// Luft holen: ganz hinauf
			mc.options.keyJump.setDown(!satt || p.getAirSupply() < 100 || p.horizontalCollision || flach && frei > 0);
			mc.options.keyShift.setDown(abtauchen && !p.onGround() && !p.horizontalCollision && p.getAirSupply() > 150); // am Boden würde Schleichen ihn an der Kante festhalten
		}

		private BlockPos weitWeg(ClientLevel level, LocalPlayer p) {
			return schauen(level, p.blockPosition(), 4, b -> passt(level, ort, b) && nie.stream().noneMatch(n -> n.closerThan(b, 14)));
		}

		/** Dorthin, wo das Wasser am längsten weitergeht; möglichst geradeaus, damit er dem Fluss folgt und nicht im Kreis schwimmt. */
		private float kurs(ClientLevel level, LocalPlayer p) {
			float beste = Float.isNaN(kurs) ? p.getYRot() : kurs;
			double viel = -1e9;
			for (int i = 0; i < 24; i++) {
				float w = i * 15F;
				Vec3 r = Vec3.directionFromRotation(0, w);
				int k = 1;
				for (; k <= 36; k++) {
					int x = Mth.floor(p.getX() + r.x * k), z = Mth.floor(p.getZ() + r.z * k);
					if (!level.hasChunk(x >> 4, z >> 4) || !nass(level, oben(level, x, z))) {
						break;
					}
				}
				double wert = Math.min(k, 30) - (Float.isNaN(kurs) ? 0 : Math.abs(Mth.wrapDegrees(w - kurs)) * 0.13);
				if (wert > viel) {
					viel = wert;
					beste = w;
				}
			}
			return beste;
		}
	}
}
