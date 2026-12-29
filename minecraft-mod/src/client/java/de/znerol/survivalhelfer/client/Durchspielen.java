package de.znerol.survivalhelfer.client;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import de.znerol.survivalhelfer.CraftPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * "!hol durchspielen" (seit 1.49.0): der ganze Weg bis zum Enderdrachen. Er schaut jedes Mal neu, was er schon hat und
 * wo er ist, und nimmt den nächsten Schritt: Ausrüstung → Vorräte → Feuerzeug und Obsidian → Netherportal → Festung und
 * Lohenruten → Enderperlen → zurück → Enderaugen → Stronghold → Endportal → Drache. Stirbt er oder startest du später
 * neu, geht es da weiter, wo er war (Portale und Bauwerke merkt er sich je Welt).
 */
final class Durchspielen {
	private Durchspielen() {
	}

	/** Läuft der Modus gerade? Gesetzt von "!hol durchspielen", aus bei jedem anderen Auftrag. */
	static boolean an;

	/** So viele Enderaugen will er haben: 12 fürs Portal und eins zum Werfen; kennt er das Portal, nur die leeren Rahmen. */
	static int augenZiel() {
		Merk m = merk(Minecraft.getInstance());
		return m.leereRahmen >= 0 ? m.leereRahmen : m.sparsam ? 12 : 13;
	}

	// ------------------------------------------------------------------ Merken, je Welt

	/** Orte als {x, y, z}; null = noch nicht bekannt. */
	static final class Merk {
		int[] portalOben;
		int[] portalNether;
		int[] spawner;
		int[] endportal;
		int[] stronghold;
		/** Wo er zuletzt in der Netherfestung war, und welche Teile er schon abgesucht hat. */
		int[] festung;
		List<int[]> festungTeile = new ArrayList<>();
		/** Wo er zuletzt Lohen gesehen hat (solange er den Spawner nicht kennt). */
		List<int[]> lohen = new ArrayList<>();
		/** Höhlen, in die er ohne Rüstung nicht hineinwollte. Mit Brustpanzer holt er sich dort das Eisen. */
		List<int[]> hoehlen = new ArrayList<>();
		/** Stellen in Höhlen, an denen er schon war: dort ist nichts mehr zu holen. */
		List<int[]> hoehlenLeer = new ArrayList<>();
		/** Eisen, Gold und Diamanten, die er im Vorbeigehen gesehen hat. */
		List<int[]> erze = new ArrayList<>();
		/** Lavaseen, die er unterwegs gesehen hat (für Obsidian). */
		List<int[]> lava = new ArrayList<>();
		/** Wasser, das er unterwegs gesehen hat (für den Eimer). */
		List<int[]> wasser = new ArrayList<>();
		/** Augen-Würfe: {x, z, Richtung x, Richtung z}. */
		List<double[]> wuerfe = new ArrayList<>();
		/** Nether-Gebiete (432er-Raster), in denen er schon war. */
		List<int[]> gebiete = new ArrayList<>();
		boolean gewonnen;
		/** Wo seine Sachen seit dem letzten Tod liegen: x, y, z, Welt (0 oben, 1 Nether), Spielzeit in Sekunden. */
		int[] tod;
		/** Bei den Lohen wurde es brenzlig: mit 12 Augen auskommen (in den meisten Portalen stecken schon ein paar). */
		boolean sparsam;
		/** So viele Rahmen am Endportal sind noch leer; -1 = noch nicht gesehen. */
		int leereRahmen = -1;
	}

	private static Map<String, Merk> alle;
	private static int goldVersuche;

	/** Unterwegs einen Lavasee gesehen: merken, für das Netherportal braucht er später Obsidian. */
	static void lavaGesehen(ClientLevel level, BlockPos b) {
		if (!an || !level.getBlockState(b.above()).isAir()) {
			return;
		}
		Merk m = merk(Minecraft.getInstance());
		if (m.lava == null) {
			m.lava = new ArrayList<>();
		}
		if (m.lava.size() < 40 && m.lava.stream().noneMatch(x -> ort(x).closerThan(b, 24)) && Obsidian.see(level, b)) {
			m.lava.add(new int[] {b.getX(), b.getY(), b.getZ()});
			speichern();
		}
	}

	/** Unterwegs Wasser gesehen: merken, für das Netherportal braucht er später einen vollen Eimer. */
	/** Lohen fliegen nicht weit weg vom Spawner: jede, die er sieht, ist eine Spur. */
	static void loheGesehen(Minecraft mc, BlockPos b) {
		Merk m = merk(mc);
		if (!an || m.spawner != null || m.lohen.stream().anyMatch(x -> ort(x).closerThan(b, 5))) {
			return;
		}
		if (!m.lohen.isEmpty() && !ort(m.lohen.get(0)).closerThan(b, 80)) {
			m.lohen.clear(); // eine andere Festung
		}
		m.lohen.add(ort(b));
		if (m.lohen.size() > 12) {
			m.lohen.remove(0);
		}
		speichern();
	}

	/** Wie oft sein Blick in eine gemerkte Höhle ging: ein Maß dafür, wie groß sie ist. */
	private static final Map<Long, Integer> GROSS = new HashMap<>();

	static void hoehleGesehen(BlockPos b) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.level.dimension() != Level.OVERWORLD) {
			return;
		}
		Merk m = merk(mc);
		if (m.hoehlen == null) {
			m.hoehlen = new ArrayList<>();
		}
		for (int[] x : m.hoehlen) {
			if (ort(x).closerThan(b, 14)) {
				GROSS.merge(ort(x).asLong(), 1, Integer::sum); // je öfter sein Blick dort hineingeht, desto größer ist sie
				return;
			}
		}
		if ( m.hoehlenLeer != null && m.hoehlenLeer.stream().anyMatch(x -> ort(x).closerThan(b, 14)) || mc.player != null && HolBot.hoehlenBereit(mc.player) && b.closerThan(mc.player.blockPosition(), 14)) {
			return; // kennt er schon, oder er ist gerade selbst dort und schaut sich um
		}
		m.hoehlen.add(ort(b));
		if (m.hoehlen.size() > 30) {
			m.hoehlen.remove(0);
		}
		speichern();
	}

	private static final Map<Long, Integer> ERZ_VERSUCH = new HashMap<>();
	private static final Map<Long, Double> ERZ_WEIT = new HashMap<>();
	private static long erzOrt;
	private static int erzZeit;

	static void erzGesehen(BlockPos b) {
		Minecraft mc = Minecraft.getInstance();
		Merk m = merk(mc);
		if (m.erze == null) {
			m.erze = new ArrayList<>();
		}
		if (m.erze.stream().anyMatch(x -> ort(x).closerThan(b, 4))) {
			return;
		}
		m.erze.add(ort(b));
		if (m.erze.size() > 60) {
			m.erze.remove(0);
		}
		speichern();
	}

	/** Ein passendes Erz in der Nähe, das er früher gesehen hat. Ohne Brustpanzer nur, wenn es draußen liegt. Jedes nur einmal. null = keins. */
	static BlockPos gemerktesErz(ClientLevel level, LocalPlayer p, java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> passt) {
		return gemerktesErz(level, p, passt, 90);
	}

	/** {@code weit}: so weit (mit Aufschlag für die Höhe) darf es höchstens weg sein. */
	static BlockPos gemerktesErz(ClientLevel level, LocalPlayer p, java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> passt, double weit0) {
		Merk m = merk(Minecraft.getInstance());
		if (m.erze == null || level.dimension() != Level.OVERWORLD) {
			return null;
		}
		m.erze.removeIf(x -> level.hasChunkAt(ort(x)) && !Gesehen.wertvoll(level.getBlockState(ort(x))));
		boolean sicher = HolBot.hoehlenBereit(p);
		boolean graebt = HolBot.unterErde(p) && !Hoehlen.geraeumig(level, p.blockPosition()); // aus dem engen Gang müsste er sich hinbuddeln
		int[] beste = null;
		double best = weit0;
		for (int[] x : m.erze) {
			BlockPos b = ort(x);
			double k = Math.hypot(x[0] - p.getX(), x[2] - p.getZ()) * (graebt ? 1.8 : 1) + (x[1] > p.getY() ? 2.5 : 1.5) * Math.abs(x[1] - p.getY());
			if (k < best && level.hasChunkAt(b) && passt.test(level.getBlockState(b)) && (sicher || draussen(level, b))) {
				best = k;
				beste = x;
			}
		}
		if (beste == null) {
			return null;
		}
		// Kommt ein Kampf dazwischen, geht er danach wieder hin. Erst nach vier Versuchen vergisst er es
		double weit = Math.sqrt(ort(beste).distSqr(p.blockPosition()));
		Double vorher = ERZ_WEIT.put(ort(beste).asLong(), weit);
		if (vorher != null && weit < vorher - 3) {
			ERZ_VERSUCH.remove(ort(beste).asLong()); // er kommt voran
		}
		// Im Kampf entscheidet er jede Sekunde neu: Das ist derselbe Versuch, sonst hat er das Erz nach vier Sekunden vergessen
		boolean derselbe = erzOrt == ort(beste).asLong() && Math.abs(p.tickCount - erzZeit) < 20 * 5 && !HolBot.unerreichbar(ort(beste)) && !Reise.gemieden(ort(beste));
		if (!derselbe) {
			erzOrt = ort(beste).asLong();
			erzZeit = p.tickCount;
		}
		if (!derselbe && ERZ_VERSUCH.merge(ort(beste).asLong(), 1, Integer::sum) >= 4) {
			ERZ_VERSUCH.remove(ort(beste).asLong());
			m.erze.remove(beste);
			speichern();
		}
		return ort(beste);
	}

	private static boolean draussen(ClientLevel level, BlockPos b) {
		for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
			if (level.getBrightness(net.minecraft.world.level.LightLayer.SKY, b.relative(d)) >= 11) {
				return true;
			}
		}
		return false;
	}

	/** Hier hat er sich umgesehen und nichts mehr gefunden: nicht noch einmal herkommen. */
	static void hoehleLeer(Minecraft mc, BlockPos b) {
		Merk m = merk(mc);
		if (m.hoehlen == null) {
			return;
		}
		m.hoehlen.removeIf(x -> ort(x).closerThan(b, 14));
		if (m.hoehlenLeer == null) {
			m.hoehlenLeer = new ArrayList<>();
		}
		if (m.hoehlenLeer.stream().noneMatch(x -> ort(x).closerThan(b, 6))) {
			m.hoehlenLeer.add(ort(b));
			if (m.hoehlenLeer.size() > 80) {
				m.hoehlenLeer.remove(0);
			}
			speichern();
		}
	}

	/** Die beste gemerkte Höhle in der Nähe, wenn er auf dieser Höhe Erz sucht. Jede nur einmal. null = keine. */
	static BlockPos naechsteHoehle(Minecraft mc, LocalPlayer p, int hoehe, boolean nehmen) {
		Merk m = merk(mc);
		if (m.hoehlen == null) {
			return null;
		}
		int[] beste = null;
		double best = 110;
		for (int[] x : m.hoehlen) {
			double k = Math.hypot(x[0] - p.getX(), x[2] - p.getZ()) + (x[1] > p.getY() + 4 ? 2 : 1) * Math.abs(x[1] - p.getY()) + Math.max(0, Math.abs(x[1] - hoehe) - 15);
			// Die beste, nicht nur die nächste: große Höhlen und solche, in denen er schon Erz gesehen hat
			k -= Math.min(25, GROSS.getOrDefault(ort(x).asLong(), 0) / 2.0);
			if (m.erze != null) {
				k -= 12 * Math.min(3, m.erze.stream().filter(e -> ort(e).closerThan(ort(x), 16)).count());
			}
			if (k < best) {
				best = k;
				beste = x;
			}
		}
		if (beste == null) {
			return null;
		}
		if (nehmen) {
			m.hoehlen.remove(beste);
			speichern();
		}
		return ort(beste);
	}

	static void wasserGesehen(ClientLevel level, BlockPos b) {
		if (!an || !level.getFluidState(b).isSource() || !level.getBlockState(b.above()).isAir()) {
			return;
		}
		Merk m = merk(Minecraft.getInstance());
		if (m.wasser == null) {
			m.wasser = new ArrayList<>();
		}
		if (m.portalOben == null && m.wasser.stream().noneMatch(x -> ort(x).closerThan(b, 32))) {
			if (m.wasser.size() >= 40) {
				m.wasser.remove(0);
			}
			m.wasser.add(new int[] {b.getX(), b.getY(), b.getZ()});
			speichern();
		}
	}

	/** Wo die Sachen liegen, auch nach einem Neustart noch wissen. {@code ort} null = erledigt. */
	static void todMerken(Minecraft mc, BlockPos ort, net.minecraft.resources.ResourceKey<Level> welt, long zeit) {
		if (!an || ort == null && merk(mc).tod == null) {
			return;
		}
		merk(mc).tod = ort == null || welt != Level.OVERWORLD && welt != Level.NETHER ? null
				: new int[] {ort.getX(), ort.getY(), ort.getZ(), welt == Level.NETHER ? 1 : 0, (int) (zeit / 20)};
		speichern();
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-durchspielen.json");
	}

	static Merk merk(Minecraft mc) {
		if (alle == null) {
			alle = new HashMap<>();
			try {
				if (Files.exists(datei())) {
					Map<String, Merk> da = new Gson().fromJson(Files.readString(datei()), new TypeToken<Map<String, Merk>>() {
					}.getType());
					if (da != null) {
						alle.putAll(da);
					}
				}
			} catch (IOException | JsonParseException e) {
				alle.clear(); // kaputte Datei: neu anfangen
			}
		}
		String w = Besucht.welt(mc);
		return alle.computeIfAbsent(w == null ? "?" : w, k -> new Merk());
	}

	static void speichern() {
		try {
			Files.writeString(datei(), new Gson().toJson(alle));
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Durchspielen: konnte nicht speichern", e);
		}
	}

	/** Alles über diese Welt vergessen und wieder bei null anfangen. */
	static void vergessen(Minecraft mc) {
		merk(mc);
		String w = Besucht.welt(mc);
		alle.put(w == null ? "?" : w, new Merk());
		goldVersuche = 0;
		Fernwaffe.neuerLauf();
		speichern();
	}

	static int[] ort(BlockPos b) {
		return new int[] {b.getX(), b.getY(), b.getZ()};
	}

	static BlockPos ort(int[] a) {
		return a == null ? null : new BlockPos(a[0], a[1], a[2]);
	}

	private static Item ding(String id) {
		return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(id));
	}

	/** Kann er ein Portal anzünden? (Feuerkugeln liegen oft in Portal-Ruinen.) */
	static boolean zuenden(LocalPlayer p) {
		return hat(p, Items.FLINT_AND_STEEL) + hat(p, Items.FIRE_CHARGE) > 0;
	}

	static int hat(LocalPlayer p, Item i) {
		return Griff.zaehlen(p, s -> s.is(i));
	}

	// ------------------------------------------------------------------ Plan

	/** Wie weit er ist, für die Anzeige: {Nummer, Name}. */
	static String stand(Minecraft mc, LocalPlayer p) {
		if (netherit > 0) {
			return "Netherit: " + schrott(p) + "/" + netherit * 4 + " Schrott";
		}
		Merk m = merk(mc);
		int ruten = hat(p, Items.BLAZE_ROD) * 2 + hat(p, Items.BLAZE_POWDER), perlen = hat(p, Items.ENDER_PEARL), augen = hat(p, Items.ENDER_EYE);
		if (m.gewonnen) {
			return "Geschafft";
		}
		if (p.level().dimension() == Level.END) {
			return "7/7 Enderdrache";
		}
		if (augen >= augenZiel() || sucheEnde(m, augen)) {
			return "6/7 Stronghold und Endportal";
		}
		if (ruten + augen >= augenZiel()) {
			return perlen + augen >= augenZiel() ? "5/7 Enderaugen" : "4/7 Enderperlen (" + (perlen + augen) + "/" + augenZiel() + ")";
		}
		if (p.level().dimension() == Level.NETHER) {
			return "3/7 Lohenruten (" + hat(p, Items.BLAZE_ROD) + "/" + (augenZiel() + 1) / 2 + ")";
		}
		return bereit(p) ? "2/7 Netherportal" : "1/7 Ausrüstung";
	}

	/** So viele Netheritbarren will der Spieler (0 = normales Durchspielen). */
	static int netherit;

	private static int schrott(LocalPlayer p) {
		return hat(p, Items.ANCIENT_DEBRIS) + hat(p, Items.NETHERITE_SCRAP) + 4 * hat(p, Items.NETHERITE_INGOT);
	}

	/** Plan für Netherit im Nether oder mit genug Schrott; false = erst wie beim Durchspielen in den Nether. */
	private static boolean netheritPlanen(LocalPlayer p, List<Object[]> plan) {
		boolean nether = p.level().dimension() == Level.NETHER;
		int fehlt = netherit * 4 - schrott(p);
		if (nether) {
			if (fehlt > 0 && HolBot.stufe(p, "_pickaxe") >= 4) {
				if (hungert(p)) {
					schritt(plan, "Zurück, Essen holen", () -> new NetherSchritte.DurchPortal(false));
				}
				plan.add(new Object[] {"Antiker Schrott", (Runnable) () -> HolBot.schrottStarten(fehlt)});
			}
			schritt(plan, "Zurück in die Oberwelt", () -> new NetherSchritte.DurchPortal(false));
			return true;
		}
		if (fehlt > 0 || p.level().dimension() != Level.OVERWORLD) {
			return false;
		}
		int barren = hat(p, Items.NETHERITE_INGOT);
		if (barren >= netherit) {
			schritt(plan, "Fertig", () -> new Basis() {
				@Override
				public String tick(Minecraft mc, LocalPlayer sp, ClientLevel l) {
					return "GESCHAFFT! Ich habe " + barren + "x Netheritbarren. Zum Aufwerten braucht man noch eine Schmiedevorlage aus einer Bastion, die hole ich nicht.";
				}
			});
			return true;
		}
		if (hat(p, Items.ANCIENT_DEBRIS) > 0) {
			if (!Werkbank.hat(p, Ofen::brennstoff)) {
				plan.add(new Object[] {"Holz zum Heizen", "holz 4"});
			}
			plan.add(new Object[] {"Schrott schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
			return true;
		}
		int gold = 4 * (netherit - barren);
		if (hat(p, Items.GOLD_INGOT) >= gold) {
			plan.add(new Object[] {"Netheritbarren", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.NETHERITE_INGOT, netherit)), "Netheritbarren")});
		} else if (hat(p, Items.RAW_GOLD) + hat(p, Items.GOLD_INGOT) >= gold) {
			plan.add(new Object[] {"Gold schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
		} else {
			plan.add(new Object[] {"Gold", (Runnable) () -> HolBot.goldStarten(gold - hat(p, Items.RAW_GOLD) - hat(p, Items.GOLD_INGOT))});
		}
		return true;
	}

	/** Essen (fast) alle, und er wird schwach: ohne Essen heilt er nicht mehr, dann muss er zurück und neues holen. */
	static boolean hungert(LocalPlayer p) {
		int essen = Griff.zaehlen(p, HolBot::istEssen), satt = p.getFoodData().getFoodLevel();
		return essen < 2 && satt < 12 || essen == 0 && satt < 18 && p.getHealth() < 15;
	}

	/** Rechtzeitig umkehren, solange er noch stark genug für den Rückweg ist. Gilt, bis er wieder oben ist. */
	static boolean essenHolen;

	static int essen(LocalPlayer p) {
		return Griff.zaehlen(p, HolBot::istEssen);
	}

	/** Durchspielen wie ein Speedrunner: nur holen, was er wirklich braucht. false = mit voller Eisenrüstung und Diamantspitzhacke. */
	static boolean flott = true;

	/**
	 * Gilt bis zum Ende-Portal: keine Rüstung, kein Diamant, nur Spitzhacke, Axt, Eimer, Feuerzeug und ein Schild. Klappt das Gießen des
	 * Portals nicht, holt er doch Diamanten.
	 */
	static boolean nurNoetig() {
		if (!an || !flott || netherit > 0) {
			return false;
		}
		LocalPlayer p = Minecraft.getInstance().player;
		int augen = p == null ? 0 : hat(p, Items.ENDER_EYE);
		return augen < augenZiel() && !sucheEnde(merk(Minecraft.getInstance()), augen);
	}

	/** Zweimal nicht geklappt: dann doch mit Diamantspitzhacke. */
	private static boolean giessen(Minecraft mc) {
		return nurNoetig() && !HolBot.gesperrt(mc, "Netherportal gießen");
	}

	/** Zum schnellen Durchspielen reicht die Spitzhacke aus Stein: das Portal gießt er. Spart drei Eisen und die Suche danach. */
	static boolean ohneEisenpicke() {
		return giessen(Minecraft.getInstance());
	}

	/** Gut genug für den Nether? Eisenrüstung, Schwert, Schild, Diamantspitzhacke, Eimer. */
	private static boolean bereit(LocalPlayer p) {
		if (nurNoetig()) {
			// Zum Gießen reicht auch eine aus Stein, wenn die eiserne beim Graben zerbrochen ist: dafür holt er nicht noch einmal Eisen
			boolean eimer = zuenden(p) && hat(p, Items.BUCKET) + hat(p, Items.WATER_BUCKET) + hat(p, Items.LAVA_BUCKET) > 0;
			return HolBot.stufe(p, "_pickaxe") >= (eimer && ohneEisenpicke() ? 1 : ohneEisenpicke() ? 2 : merk(Minecraft.getInstance()).portalOben != null || hat(p, Items.OBSIDIAN) >= 10 ? 3 : 4)
					&& (HolBot.stufe(p, "_axe") >= 2 || HolBot.stufe(p, "_sword") >= 2) && (p.getOffhandItem().is(Items.SHIELD) || hat(p, Items.SHIELD) > 0);
		}
		// Die Diamantspitzhacke braucht er nur für den Obsidian. Steht das Portal schon (z. B. nach einem Tod), reicht Eisen
		return geruestet(p) && HolBot.stufe(p, "_pickaxe") >= (netherit == 0 && merk(Minecraft.getInstance()).portalOben != null ? 3 : 4);
	}

	private static int nachruesten;

	private static boolean geruestet(LocalPlayer p) {
		return HolBot.stufe(p, "_helmet") >= 3 && HolBot.stufe(p, "_chestplate") >= 3 && HolBot.stufe(p, "_leggings") >= 3
				&& HolBot.stufe(p, "_boots") >= 3 && HolBot.stufe(p, "_sword") >= 3;
	}

	/** Hängt die nächsten sinnvollen Schritte an den Plan ({Name, Befehl oder Runnable}); true = sonst nichts mehr planen. */
	static boolean planen(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		if (netherit > 0 && netheritPlanen(p, plan)) {
			return true;
		}
		Merk m = merk(mc);
		var welt = p.level().dimension();
		int perlen = hat(p, Items.ENDER_PEARL), augen = hat(p, Items.ENDER_EYE);
		int pulver = hat(p, Items.BLAZE_ROD) * 2 + hat(p, Items.BLAZE_POWDER);
		if (welt == Level.END) {
			schritt(plan, "Enderdrache", EndSchritte.Drache::new);
			return true;
		}
		boolean ruten = pulver + augen >= augenZiel(), genugPerlen = perlen + augen >= augenZiel();
		boolean endeOffen = sucheEnde(m, augen);
		if (welt == Level.NETHER) {
			int bloecke = Griff.zaehlen(p, Werkbank::bauBlock);
			if (bloecke >= bloeckeZiel) {
				bloeckeZiel = 0;
			} else {
				plan.add(new Object[] {"Blöcke für die Brücke", "netherrack " + Math.max(16, bloeckeZiel - bloecke)});
			}
			if (augen >= augenZiel() || ruten && genugPerlen || endeOffen) {
				schritt(plan, "Zurück in die Oberwelt", () -> new NetherSchritte.DurchPortal(false));
				return true;
			}
			if (hungert(p) || essenHolen) {
				schritt(plan, "Zurück, Essen holen", () -> new NetherSchritte.DurchPortal(false));
			}
			if (!ruten) {
				schritt(plan, "Lohenruten", NetherSchritte.Lohen::new);
			}
			if (!genugPerlen) {
				schritt(plan, "Enderperlen", NetherSchritte.Perlen::new);
			}
			schritt(plan, "Zurück in die Oberwelt", () -> new NetherSchritte.DurchPortal(false));
			return true;
		}
		// Oberwelt
		essenHolen = false;
		if (p.isInWater() && !endeOffen && !HolBot.unterErde(p) && p.level().getFluidState(p.blockPosition().below(2)).is(net.minecraft.tags.FluidTags.WATER)) {
			schritt(plan, "An Land gehen", EndSchritte.AnLand::new);
			return true;
		}
		// Nachts draußen verliert er nur Leben und Zeit: schlafen, wenn er kann
		if (Nachtlager.planen(mc, p, plan)) {
			return true;
		}
		if (netherit == 0 && (augen >= augenZiel() || endeOffen)) {
			// Ohne Rüstung ist der Drache nicht zu schaffen: erst nachrüsten (aber nicht ewig)
			if (!geruestet(p) && nachruesten++ < 40) {
				return false;
			}
			endeVorbereiten(p, plan);
			schritt(plan, "Endportal", EndSchritte.Endportal::new);
			return true;
		}
		if (netherit == 0 && ruten && genugPerlen) {
			int fehlt = augenZiel() - augen;
			plan.add(new Object[] {"Enderaugen", (Runnable) () -> {
				// Den Lohenstaub macht er dabei selbst aus den Ruten
				List<CraftPlan.Wunsch> l = List.of(new CraftPlan.Wunsch(Items.ENDER_EYE, augen + fehlt));
				HolBot.herstellen(l, "Enderaugen");
			}});
			return true;
		}
		if (!bereit(p)) {
			return false; // erst die Ausrüstung (macht der normale Plan)
		}
		// Vorräte für den Nether
		int essen = Griff.zaehlen(p, HolBot::istEssen);
		int roh = Griff.zaehlen(p, Ofen::schmelzbar);
		// Etwas zu schmelzen, aber keine Kohle und kein Holz mehr: erst Brennstoff (sonst sucht er dasselbe Erz nochmal)
		boolean goldRoh = hat(p, Items.RAW_GOLD) > 0 && hat(p, Items.RAW_GOLD) + hat(p, Items.GOLD_INGOT) >= 4 && hat(p, Items.GOLDEN_BOOTS) == 0
				&& !p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET).is(Items.GOLDEN_BOOTS);
		if ((roh > 3 || goldRoh || hat(p, Items.RAW_IRON) > 0) && !Werkbank.hat(p, Ofen::brennstoff)) {
			plan.add(new Object[] {"Brennstoff", "holz 8"});
		}
		// Gebraten macht es dreimal so satt: erst braten, dann weiterjagen (sonst isst er alles roh wieder auf)
		if (roh > 3 && Werkbank.hat(p, Ofen::brennstoff)) {
			plan.add(new Object[] {"Fleisch braten", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
		}
		// Ist er gerade tief unten (nach den Diamanten), erledigt er dort erst alles andere: Eisen, Gold, Obsidian. Sonst läuft er den Weg zweimal
		boolean tief = p.getY() < 5 && essen >= 4 && p.getFoodData().getFoodLevel() >= 10;
		boolean knapp = nurNoetig();
		// Flott: unter der Erde oder nachts nicht zum Jagen hoch, solange noch etwas zu essen da ist
		boolean unten = knapp && HolBot.unterErde(p);
		tief |= knapp && (unten || !p.level().isBrightOutside()) && (essen >= 3 && p.getFoodData().getFoodLevel() >= 12 || p.getY() < 20 && p.getFoodData().getFoodLevel() >= 14);
		boolean steinZuerst = unten && Griff.zaehlen(p, Werkbank::bauBlock) < 64;
		if (steinZuerst) { // hier unten ist überall Stein, oben müsste er erst wieder graben
			plan.add(new Object[] {"Bau-Blöcke", "stein 72"});
		}
		Object[] jagen = null;
		// Ist fürs Portal schon alles da, reicht unten auch etwas weniger: hochlaufen und jagen kostet zehn Minuten
		boolean portalFertig = m.portalOben == null ? hat(p, Items.OBSIDIAN) >= 10 && zuenden(p) : ort(m.portalOben).closerThan(p.blockPosition(), 100);
		if (essen < 8) {
			jagdReicht = false;
		}
		if (essen < (knapp ? (tief ? 4 : jagdReicht ? 5 : 7) : tief && portalFertig ? 10 : jagdReicht ? 12 : 16) && !(essen >= 8 && Tempo.lassen("Essen für die Reise"))) { // im Nether heilt nur Essen, und jeder Kampf kostet Leben
			jagen = new Object[] {"Essen für die Reise", "jagen " + (knapp ? Math.max(2, (9 - essen) / 2) : Math.max(4, (24 - essen) / 2))};
			if (!tief) {
				plan.add(jagen);
			}
		}
		// Ein Schild hält nur etwa 12 Endermen aus: Ersatz mitnehmen
		int schilde = hat(p, Items.SHIELD), schildZiel = knapp ? 1 : genugPerlen ? 2 : 3;
		// Tief unten ohne Holz: dafür läuft er nicht extra ganz nach oben und wieder zurück
		boolean holzDa = Griff.zaehlen(p, x -> x.is(net.minecraft.tags.ItemTags.LOGS)) * 4 + Griff.zaehlen(p, x -> x.is(net.minecraft.tags.ItemTags.PLANKS)) >= 6 * (schildZiel - schilde);
		if (schilde < schildZiel && (!tief || holzDa || schilde == 0)) {
			if (hat(p, Items.IRON_INGOT) >= schildZiel - schilde) {
				plan.add(new Object[] {"Ersatz-Schild", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.SHIELD, p.getOffhandItem().is(Items.SHIELD) ? schildZiel - 1 : schildZiel)), "Ersatz-Schild")});
			} else if (hat(p, Items.IRON_INGOT) + hat(p, Items.RAW_IRON) >= schildZiel - schilde && Werkbank.hat(p, Ofen::brennstoff)) {
				plan.add(new Object[] {"Eisen schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
			} else if (schilde == 0 || !Tempo.lassen("Eisen für Ersatz-Schilde")) {
				plan.add(new Object[] {"Eisen für Ersatz-Schilde", "eisen " + (schildZiel - schilde)});
			}
		}
		if (!steinZuerst && Griff.zaehlen(p, Werkbank::bauBlock) < (knapp ? 64 : 96)) {
			plan.add(new Object[] {"Bau-Blöcke", knapp ? "stein 72" : "stein 96"});
		}
		// Bogen und Goldstiefel liegen noch bei seinen Sachen im Nether: nicht alles doppelt besorgen
		boolean drueben = m.tod != null && m.tod[3] == 1;
		if (!knapp && !drueben && !tief && !ruten && frei(plan) && Fernwaffe.planen(p, plan)) {
			return true;
		}
		// Goldene Stiefel: dann greifen Piglins im Nether nicht an. Klappt es nicht, geht es auch ohne
		if (!knapp && !drueben && hat(p, Items.GOLDEN_BOOTS) == 0 && !p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET).is(Items.GOLDEN_BOOTS)) {
			if (hat(p, Items.GOLD_INGOT) >= 4) {
				plan.add(new Object[] {"Goldstiefel", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.GOLDEN_BOOTS, 1)), "Goldstiefel")});
			} else if (hat(p, Items.RAW_GOLD) + hat(p, Items.GOLD_INGOT) >= 4 && Werkbank.hat(p, Ofen::brennstoff)) {
				plan.add(new Object[] {"Gold schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
			} else if (goldVersuche < 2 && !Tempo.lassen("Gold für Goldstiefel (gegen Piglins)")) {
				plan.add(new Object[] {"Gold für Goldstiefel (gegen Piglins)", (Runnable) () -> {
					goldVersuche++;
					HolBot.goldStarten(4 - hat(p, Items.RAW_GOLD) - hat(p, Items.GOLD_INGOT));
				}});
			}
		}
		if (hat(p, Items.IRON_NUGGET) >= 9 && hat(p, Items.IRON_INGOT) < 3) {
			plan.add(klumpen(p));
		}
		if (m.portalOben == null) {
			if (!zuenden(p)) {
				if (hat(p, Items.FLINT) == 0) {
					schritt(plan, "Feuerstein", Feuerstein::new);
				} else if (hat(p, Items.IRON_INGOT) == 0 && hat(p, Items.RAW_IRON) > 0) { // Eisen hat er schon, nur noch nicht geschmolzen
					plan.add(Werkbank.hat(p, Ofen::brennstoff) ? new Object[] {"Eisen schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)}
							: new Object[] {"Brennstoff", "holz 6"});
				} else if (hat(p, Items.IRON_INGOT) == 0) {
					plan.add(new Object[] {"Eisen", "eisen 2"});
				} else {
					plan.add(new Object[] {"Feuerzeug", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.FLINT_AND_STEEL, 1)), "Feuerzeug")});
				}
			}
			if (hat(p, Items.OBSIDIAN) < 10) {
				if (hat(p, Items.WATER_BUCKET) == 0) {
					if (hat(p, Items.BUCKET) == 0 && hat(p, Items.IRON_INGOT) < 3) { // ohne Eimer kein Wasser, ohne Wasser kaum Obsidian
						if (hat(p, Items.RAW_IRON) + hat(p, Items.IRON_INGOT) >= 3 && Werkbank.hat(p, Ofen::brennstoff)) {
							plan.add(new Object[] {"Eisen schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
						} else {
							plan.add(new Object[] {"Eisen für einen Eimer", "eisen 3"});
						}
					}
					schritt(plan, "Wassereimer", WasserHolen::new);
				}
				if (giessen(Minecraft.getInstance())) {
					schritt(plan, "Netherportal gießen", PortalGiessen::new);
				}
				if (HolBot.stufe(p, "_pickaxe") >= 4) {
					schritt(plan, "Obsidian", () -> new Obsidian(10));
				}
			}
			if (tief && jagen != null) {
				plan.add(jagen);
			}
			if (hat(p, Items.OBSIDIAN) >= 10) { // ging das Obsidian nicht, nicht trotzdem losbauen
				schritt(plan, "Netherportal bauen", PortalBauen::new);
			}
		} else if (tief && jagen != null) {
			plan.add(jagen);
		} else if (!knapp && !drueben && !ruten && frei(plan) && Fernwaffe.warten(p)) {
			schritt(plan, "Auf die Nacht warten (Bogen und Pfeile)", Fernwaffe.Abend::new);
		} else {
			schritt(plan, "In den Nether", () -> new NetherSchritte.DurchPortal(true));
		}
		return true;
	}

	/** Eisenklumpen aus der Kiste einer Ruine zu Barren machen. */
	static Object[] klumpen(LocalPlayer p) {
		int n = hat(p, Items.IRON_INGOT) + hat(p, Items.IRON_NUGGET) / 9;
		return new Object[] {"Eisen aus Klumpen", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.IRON_INGOT, n)), "Eisen aus Klumpen")};
	}

	/** So viele Bau-Blöcke braucht er für den nächsten Weg im Nether (0 = egal). */
	static int bloeckeZiel;

	/** Für die Reise ist fast genug zu essen da und kein Tier mehr in der Nähe: nicht für drei Hühner minutenlang weiterlaufen. */
	static boolean jagdReicht;

	/** Während der Jagd für die Reise: Reicht das Fleisch, wenn hier nichts mehr zu finden ist? */
	static boolean genugGejagt(LocalPlayer p) {
		return Griff.zaehlen(p, HolBot::istEssen) >= 13;
	}

	/** Steht nichts Dringenderes an, das gerade auch geht? Was eben nicht ging (z. B. Fleisch braten), hält den Rest nicht auf. */
	private static boolean frei(List<Object[]> plan) {
		Minecraft mc = Minecraft.getInstance();
		return plan.stream().allMatch(s -> HolBot.gesperrt(mc, (String) s[0]));
	}

	/** Ist er schon auf dem Weg zum Endportal (und hat noch genug Augen dafür)? */
	private static boolean sucheEnde(Merk m, int augen) {
		return m.endportal != null ? augen >= Math.max(0, m.leereRahmen) && m.leereRahmen >= 0 || augen >= 12
				: (m.stronghold != null || !m.wuerfe.isEmpty()) && augen >= 9;
	}

	/** Vor dem Ende: Bogen und Pfeile, Essen, Blöcke. */
	private static void endeVorbereiten(LocalPlayer p, List<Object[]> plan) {
		if (Griff.zaehlen(p, HolBot::istEssen) < 8) {
			plan.add(new Object[] {"Essen für das Ende", "jagen 5"});
		}
		if (Griff.zaehlen(p, Werkbank::bauBlock) < 96) {
			plan.add(new Object[] {"Bau-Blöcke", "stein 96"});
		}
		if (!Boot.hatBoot(p) && merk(Minecraft.getInstance()).endportal == null) {
			for (String holz : new String[] {"oak", "birch", "spruce", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak"}) {
				if (4 * hat(p, ding(holz + "_log")) + hat(p, ding(holz + "_planks")) >= 5) {
					plan.add(new Object[] {"Boot", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(ding(holz + "_boat"), 1)), "Boot")});
					break;
				}
			}
		}
		if (hat(p, Items.BOW) == 0 && hat(p, Items.STRING) >= 3) {
			plan.add(new Object[] {"Bogen", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BOW, 1)), "Bogen")});
		}
		int pfeile = Griff.zaehlen(p, s -> s.is(ItemTags.ARROWS));
		if (pfeile < 32 && hat(p, Items.FLINT) > 0 && hat(p, Items.FEATHER) > 0) {
			int n = Math.min(hat(p, Items.FLINT), hat(p, Items.FEATHER)) * 4;
			plan.add(new Object[] {"Pfeile", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.ARROW, hat(p, Items.ARROW) + n)), "Pfeile")});
		}
		if ((hat(p, Items.BOW) == 0 || pfeile < 16) && !p.level().isBrightOutside()) {
			plan.add(new Object[] {"Bogen und Pfeile (Skelette, Spinnen)", "monster 6"});
		}
	}

	/** Nach dem Tod: zum Todesort zurück (wenn nötig durchs Netherportal) und alles wieder einsammeln. */
	static final class Zurueck extends Basis {
		private final BlockPos ort;
		private final net.minecraft.resources.ResourceKey<Level> welt;
		private NetherSchritte.DurchPortal portal;
		private int da;
		private int sammeln;
		private int fehler;

		private static String ende(Minecraft mc, String s) {
			if (s.startsWith("!") && HolBot.rueckwegNochmal()) {
				return s; // später noch einmal versuchen, dort liegt seine ganze Ausrüstung
			}
			todMerken(mc, null, null, 0);
			return s;
		}

		Zurueck(BlockPos ort, net.minecraft.resources.ResourceKey<Level> welt) {
			this.ort = ort;
			this.welt = welt;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (ticks > 20 * 60 * 25) {
				return ende(mc, "!Der Weg zu meinen Sachen dauert zu lange, ich fange neu an.");
			}
			if (welt != null && level.dimension() != welt) {
				if (welt == Level.END || level.dimension() == Level.END || (welt == Level.NETHER ? merk(mc).portalOben : merk(mc).portalNether) == null) {
					return ende(mc, "!Zu meinen Sachen komme ich nicht mehr.");
				}
				if (portal == null) {
					portal = new NetherSchritte.DurchPortal(welt == Level.NETHER);
				}
				String r = portal.tick(mc, p, level);
				was = "geht zu seinen Sachen zurück (durchs Portal)";
				return r != null && r.startsWith("!") ? ende(mc, r) : null;
			}
			double d = Math.sqrt(p.blockPosition().distSqr(ort));
			was = "läuft zu seinen Sachen zurück (" + (int) d + " m)";
			if (d < 6 || da > 0) {
				was = "sammelt seine Sachen ein";
				// Kram liegen lassen, sonst sammelt er ein, was er gerade erst weggeworfen hat
				if (++sammeln > 20 * 45 || Griff.aufheben(mc, p, s -> !Ballast.kram(p, s), 12)) {
					da++;
					HolBot.tastenLos(mc);
				}
				return da > 30 ? ende(mc, "Ich habe meine Sachen wieder.") : null;
			}
			if (!Reise.unterwegs()) {
				if (Math.hypot(ort.getX() - p.getX(), ort.getZ() - p.getZ()) > 120) {
					Reise.zuXZ(ort.getX(), ort.getZ(), 60);
				} else {
					Reise.zu(ort, 2.5);
				}
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG && ++fehler > 4) {
				return ende(mc, "!Ich komme nicht zu meinen Sachen.");
			}
			return null;
		}
	}

	static void schritt(List<Object[]> plan, String name, java.util.function.Supplier<HolBot.Schritt> s) {
		plan.add(new Object[] {name, (Runnable) () -> HolBot.schrittStarten(name, s.get())});
	}

	// ------------------------------------------------------------------ Gemeinsames

	/** Ein Schritt mit Anzeige-Text und Blocksuche. */
	abstract static class Basis implements HolBot.Schritt {
		protected String was = "";
		protected int ticks;
		protected Griff.Blocksuche suche;
		private int sucheAb;

		@Override
		public String was() {
			return was;
		}

		@Override
		public void unterbrochen() {
			suche = null;
		}

		/** Sucht immer wieder Blöcke in der geladenen Welt; null = sucht noch. */
		protected List<BlockPos> finden(LocalPlayer p, int hoechstens, Predicate<BlockState> was,
				java.util.function.BiPredicate<ClientLevel, BlockPos> auch) {
			if (suche == null) {
				suche = Griff.Blocksuche.los(p, 16, hoechstens, was, auch);
				sucheAb = ticks;
			}
			if (!suche.fertig()) {
				return null;
			}
			List<BlockPos> l = suche.funde();
			suche = null;
			umgeschaut = true;
			return l;
		}

		/** Alle {@code alle} Ticks im Vorbeigehen suchen: null = gerade kein neues Ergebnis. */
		protected List<BlockPos> nebenbei(LocalPlayer p, int alle, int hoechstens, Predicate<BlockState> was,
				java.util.function.BiPredicate<ClientLevel, BlockPos> auch) {
			if (suche == null && ticks - sucheAb < alle) {
				return null;
			}
			return finden(p, hoechstens, was, auch);
		}

		private float winkel = (float) Mensch.zufall(0, 360);
		private int fehler;
		private boolean umgeschaut;
		private int warten;
		/** Was er sucht, gibt es an der Oberfläche. */
		protected boolean nachOben = true;

		/** Ein Stück in eine Richtung laufen, wenn hier nichts ist. false = es geht nirgends weiter. */
		protected boolean weiterziehen(Minecraft mc, LocalPlayer p, int weit) {
			// Erst fertig umschauen, dann loslaufen: oft ist es gleich nebenan
			if (!umgeschaut && suche != null && ++warten < 20 * 6) {
				HolBot.tastenLos(mc);
				return true;
			}
			if (!Reise.unterwegs()) {
				Vec3 r = Vec3.directionFromRotation(0, winkel);
				// Unten im Gang gibt es weder Zuckerrohr noch Gras oder Tiere: erst nach oben, dann dort weitersuchen
				if (nachOben && p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && !p.level().canSeeSky(p.blockPosition())) {
					for (int d = 24; d >= 0; d -= 8) {
						int x = (int) Math.floor(p.getX() + r.x * d), z = (int) Math.floor(p.getZ() + r.z * d);
						int y = p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
						if (y > p.getY() + 8 && p.level().getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) {
							Reise.zu(new BlockPos(x, y, z), 3);
							break;
						}
					}
				}
			}
			if (!Reise.unterwegs()) {
				if (p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && p.level().canSeeSky(p.blockPosition())) {
					winkel = Meer.trocken((ClientLevel) p.level(), p.position(), winkel, 90); // nicht hinaus aufs Meer
				}
				Vec3 r = Vec3.directionFromRotation(0, winkel);
				Reise.zuXZ((int) (p.getX() + r.x * weit), (int) (p.getZ() + r.z * weit), 6);
			}
			switch (Reise.tick(mc, p)) {
				case KEIN_WEG -> {
					winkel += 100;
					fehler++;
				}
				case DA -> fehler = 0;
				default -> {
				}
			}
			return fehler < 6;
		}
	}

	// ------------------------------------------------------------------ Feuerstein

	/** Kies abbauen, bis Feuerstein dabei ist. */
	static final class Feuerstein extends Basis {
		private BlockPos kies;
		private BlockPos platz;
		private int legeFehler;
		private final java.util.Set<BlockPos> meiden = new java.util.HashSet<>();
		private int versuche;
		private final int genug;

		private int legeZeit, nische;

		Feuerstein() {
			this(1);
		}

		Feuerstein(int genug) {
			this.genug = genug;
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			kies = null;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (hat(p, Items.FLINT) >= genug) {
				return "Feuerstein gefunden.";
			}
			if (ticks > 20 * 60 * 8) {
				return hat(p, Items.FLINT) > 0 ? "Etwas Feuerstein gefunden." : "!Ich finde keinen Kies mit Feuerstein.";
			}
			if (kies == null) {
				if (!Griff.aufheben(mc, p, s -> s.is(Items.FLINT) || s.is(Items.GRAVEL), 5)) {
					was = "hebt Kies und Feuerstein auf";
					return null;
				}
				// Kies dabei: hinstellen und wieder abbauen, bis Feuerstein herausfällt (kein Suchen nötig)
				if (hat(p, Items.GRAVEL) > 0 && legeFehler < 60) {
					was = "stellt Kies hin und baut ihn wieder ab (Feuerstein)";
					if (nische > 0) {
						nische = Werkbank.nischeGraben(mc, p) ? nische - 1 : 0;
						return null;
					}
					if (platz == null) {
						platz = Werkbank.platzFuerTisch(p);
						if (platz == null) {
							if (!Werkbank.nischeGraben(mc, p)) {
								legeFehler += 20;
							}
							return null;
						}
						Werkbank.anhalten(mc);
						platz = platz.above();
					}
					if (level.getBlockState(platz).is(Blocks.GRAVEL)) {
						kies = platz;
						platz = null;
						versuche = 0;
						return null;
					}
					int r = Griff.setzen(mc, p, platz, s -> s.is(Items.GRAVEL));
					if (r == Griff.GEHT_NICHT || r == Griff.FEHLT || ++legeZeit > 90) {
						platz = null;
						legeZeit = 0;
						legeFehler += 15;
						nische = 50; // auf einer Treppe geht es oft nicht: kurz eine Nische graben, dann nochmal
					}
					return null;
				}
				List<BlockPos> l = nebenbei(p, 40, 40, s -> s.is(Blocks.GRAVEL), (w, b) -> !meiden.contains(b) && Griff.offen(w, b) && w.getFluidState(b.above()).isEmpty());
				if (l != null && !l.isEmpty()) {
					Reise.stopp();
					// Kies, bei dem er danach nicht so weit laufen muss
					kies = l.get(0);
					versuche = 0;
					Reise.zu(kies, 3.3);
					return null;
				}
				was = "sucht Kies";
				return weiterziehen(mc, p, 90) ? null : "!Ich komme hier nicht weiter.";
			}
			if (!level.getBlockState(kies).is(Blocks.GRAVEL)) {
				Sicht.loslassen(mc);
				kies = null;
				legeFehler = 0;
				legeZeit = 0;
				ticks = Math.max(ticks, 41);
				return null;
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(kies)) < p.blockInteractionRange() - 0.5 && Sicht.sichtbar(level, p, kies)) {
				Reise.stopp();
				HolBot.tastenLos(mc);
				was = "gräbt Kies ab";
				BlockPos z = kies;
				Sicht.durch(mc, p, kies, 20F, b -> b.distManhattan(z) <= 2 && level.getBlockState(b).is(Blocks.GRAVEL));
				if (++versuche > 160) {
					meiden.add(kies);
					Sicht.loslassen(mc);
					kies = null;
				}
				return null;
			}
			was = "geht zum Kies";
			if (!Reise.unterwegs()) {
				Reise.zu(kies, 2.5);
				if (++versuche > 4) {
					meiden.add(kies);
					kies = null;
					return null;
				}
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				meiden.add(kies);
				kies = null;
			}
			return null;
		}
	}

	// ------------------------------------------------------------------ Wasser holen

	/** Eimer an einer Wasserquelle füllen. */
	static final class WasserHolen extends Basis {
		private BlockPos quelle, bekannt;
		private int versuche;
		private final List<BlockPos> weg = new ArrayList<>();

		/** Nichts zu sehen: zum nächsten Wasser, das er von unterwegs kennt. Hoch laufen dauert länger als geradeaus. */
		private boolean zuBekanntem(Minecraft mc, LocalPlayer p) {
			Merk m = merk(mc);
			if (bekannt == null && m.wasser != null) {
				double nah = 260;
				for (int[] x : m.wasser) {
					BlockPos o = ort(x);
					double d = Math.sqrt(o.distSqr(p.blockPosition())) + Math.abs(o.getY() - p.getY());
					if (d < nah && !weg.contains(o)) {
						nah = d;
						bekannt = o;
					}
				}
				if (bekannt != null) {
					HolBot.melden("Ich habe unterwegs Wasser gesehen, da gehe ich hin.", false);
					Reise.zu(bekannt, 5);
				}
			}
			if (bekannt == null) {
				return false;
			}
			was = "geht zu dem Wasser, das er gesehen hat";
			if (!Reise.unterwegs() || Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
				weg.add(bekannt); // da und nichts gefunden, oder kein Weg
				bekannt = null;
				Reise.stopp();
				HolBot.tastenLos(mc);
			}
			return true;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (hat(p, Items.WATER_BUCKET) > 0) {
				return "Wassereimer ist voll.";
			}
			if (hat(p, Items.BUCKET) == 0) {
				if (hat(p, Items.IRON_INGOT) < 3) {
					return "!Mir fehlt Eisen für einen Eimer.";
				}
				HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BUCKET, 1)), "Eimer");
				return null;
			}
			if (quelle == null) {
				List<BlockPos> l = nebenbei(p, 60, 60, s -> s.is(Blocks.WATER) && s.getFluidState().isSource(),
						(w, b) -> w.getBlockState(b.above()).isAir());
				if (l != null && !l.isEmpty()) {
					// Lieber ein Teich unter freiem Himmel als ein See in einer Höhle voller Monster
					List<BlockPos> himmel = l.stream().filter(b -> level.canSeeSky(b.above())).toList();
					List<BlockPos> wahl = himmel.isEmpty() || !level.canSeeSky(p.blockPosition()) ? l : himmel;
					quelle = wahl.get(Math.min(wahl.size() - 1, versuche * 7));
					bekannt = null;
					Reise.zu(quelle, 2.8);
				} else {
					if (zuBekanntem(mc, p)) {
						return null;
					}
					was = "sucht Wasser";
					return weiterziehen(mc, p, 90) ? null : "!Ich komme hier nicht weiter.";
				}
			}
			was = "füllt den Eimer";
			if (Reise.unterwegs()) {
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					quelle = null;
					versuche++;
				}
				return versuche > 6 ? "!Ich komme an kein Wasser heran." : null;
			}
			if (Griff.schoepfen(mc, p, quelle) == Griff.GEHT_NICHT) {
				quelle = null;
				if (++versuche > 6) {
					return "!Das Wasser ließ sich nicht aufnehmen.";
				}
			}
			return null;
		}
	}

	// ------------------------------------------------------------------ Obsidian

	/**
	 * Obsidian: liegt schon welches frei, das abbauen. Sonst einen Lavasee suchen, Wasser an den Rand kippen (die Lava
	 * wird zu Obsidian) und es abbauen, solange das Wasser läuft. Dann das Wasser wieder mitnehmen.
	 */
	static final class Obsidian extends Basis {
		{
			nachOben = false;
		}

		private enum Stufe { SUCHEN, HIN, KIPPEN, WARTEN, ABBAUEN, EIMER }

		/** Lavasee, den er von früher kennt und zu dem er gerade geht. */
		private int[] bekannt;
		/** So lange sucht er schon vergeblich (Ticks). Oben gibt es selten Lava, ganz unten fast überall. */
		private int vergeblich;
		private float gang = Float.NaN;

		private final int braucht;
		private Stufe stufe = Stufe.SUCHEN;
		private BlockPos rand;
		private BlockPos quelle;
		private BlockPos block;
		private int seit;
		private int blockSeit;
		private Vec3 halt;
		private final List<BlockPos> schlecht = new ArrayList<>();

		/** Er sucht nur einen Lavasee (zum Gießen) und bleibt am Ufer stehen. */
		private boolean nurLava;

		Obsidian(int braucht) {
			this.braucht = braucht;
		}

		private void zu(Stufe s) {
			stufe = s;
			seit = ticks;
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			block = null;
		}

		/** Genug Lavaquellen für ein ganzes Portal? */
		private static boolean grosserSee(ClientLevel level, BlockPos b) {
			int n = 0;
			for (BlockPos x : BlockPos.betweenClosed(b.offset(-5, -1, -5), b.offset(5, 0, 5))) {
				n += level.getFluidState(x).is(FluidTags.LAVA) && level.getFluidState(x).isSource() ? 1 : 0;
			}
			return n >= 12;
		}

		private static boolean see(ClientLevel level, BlockPos b) {
			if (!level.getBlockState(b.above()).isAir()) {
				return false;
			}
			int n = 0;
			for (BlockPos x : BlockPos.betweenClosed(b.offset(-2, 0, -2), b.offset(2, 0, 2))) {
				if (level.getFluidState(x).is(FluidTags.LAVA) && level.getFluidState(x).isSource()) {
					n++;
				}
			}
			return n >= 4;
		}

		/** Fester Platz am Ufer, von dem aus Wasser auf die Lava läuft. */
		private BlockPos ufer(ClientLevel level, BlockPos lava) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos fest = lava.relative(d);
				BlockState s = level.getBlockState(fest);
				if (s.isFaceSturdy(level, fest, Direction.UP) && level.getBlockState(fest.above()).canBeReplaced()
						&& level.getFluidState(fest.above()).isEmpty() && level.getBlockState(fest.above(2)).isAir()) {
					BlockPos u = fest.above();
					if (schlecht.stream().noneMatch(x -> x.distManhattan(u) < 6)) {
						return u;
					}
				}
			}
			return null;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (ticks > 20 * 60 * 40) {
				return "!Obsidian holen dauert zu lange.";
			}
			boolean genug = hat(p, Items.OBSIDIAN) >= braucht;
			if (p.onGround() && !p.isInWater() && !p.isInLava() && (rand == null || Math.sqrt(rand.distSqr(p.blockPosition())) > 10)) {
				trocken = p.blockPosition();
			}
			if (genug && stufe != Stufe.EIMER) {
				if (quelle == null) {
					// Raus aus dem Loch, bevor das Wasser weg ist und die Lava nachläuft
					was = "geht weg von der Lava";
					Sicht.loslassen(mc);
					if (trocken == null || trocken.closerThan(p.blockPosition(), 3) || ticks - wegSeit > 20 * 40 && wegSeit > 0) {
						Reise.stopp();
						return "Genug Obsidian.";
					}
					if (wegSeit == 0) {
						wegSeit = ticks;
						Reise.zu(trocken, 1.5);
					}
					if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
						trocken = null;
					}
					return null;
				}
				Sicht.loslassen(mc);
				Reise.stopp();
				zu(Stufe.EIMER);
			}
			switch (stufe) {
				case SUCHEN -> {
					was = "sucht Obsidian oder Lava";
					boolean wasser = hat(p, Items.WATER_BUCKET) > 0;
					List<BlockPos> l = nebenbei(p, 60, 30, s -> !nurLava && s.is(Blocks.OBSIDIAN) || (wasser || nurLava) && s.is(Blocks.LAVA) && s.getFluidState().isSource(),
							(w, b) -> w.getBlockState(b).is(Blocks.OBSIDIAN) ? Griff.offen(w, b) : see(w, b) && (!nurLava || grosserSee(w, b)));
					if (l != null) {
						for (BlockPos b : l) {
							if (level.getBlockState(b).is(Blocks.OBSIDIAN)) {
								if (schlecht.stream().noneMatch(x -> x.distManhattan(b) < 3)) {
									Reise.stopp();
									rand = b;
									zu(Stufe.ABBAUEN);
									return null;
								}
							} else {
								BlockPos u = ufer(level, b);
								if (u != null) {
									bekannt = null;
									Reise.zu(u, 0.4);
									rand = u;
									zu(Stufe.HIN);
									return null;
								}
							}
						}
					}
					return wohin(mc, p, level);
				}
				case HIN -> {
					was = "geht zur Lava";
					Reise.Stand s = Reise.tick(mc, p);
					if (s == Reise.Stand.KEIN_WEG) {
						schlecht.add(rand);
						zu(Stufe.SUCHEN);
					} else if (s == Reise.Stand.DA) {
						if (nurLava) {
							return "Lava gefunden.";
						}
						zu(Stufe.KIPPEN);
					}
				}
				case KIPPEN -> {
					was = "kippt Wasser auf die Lava";
					HolBot.tastenLos(mc);
					mc.options.keyShift.setDown(true); // nicht vom Rand rutschen
					if (level.getFluidState(rand).isSource() && level.getFluidState(rand).is(FluidTags.WATER)) {
						quelle = rand;
						mc.options.keyShift.setDown(false);
						zu(Stufe.WARTEN);
						return null;
					}
					if (ticks - seit > 80) {
						schlecht.add(rand);
						zu(Stufe.SUCHEN);
						return null;
					}
					if (HolBot.nimm(p, s -> s.is(Items.WATER_BUCKET))) {
						boolean unten = Mensch.schauen(p, Vec3.atBottomCenterOf(rand).add(0.1, 0, 0.1), 24F);
						var h = Sicht.fadenkreuz(p);
						if (unten && h != null && h.getBlockPos().relative(h.getDirection()).equals(rand) && (ticks - seit) % 10 == 5) {
							mc.gameMode.useItem(p, net.minecraft.world.InteractionHand.MAIN_HAND);
							p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
						}
					}
				}
				case WARTEN -> {
					was = "wartet, bis die Lava zu Obsidian wird";
					HolBot.tastenLos(mc);
					if (ticks - seit > 70) {
						zu(Stufe.ABBAUEN);
					}
				}
				case ABBAUEN -> {
					return abbauen(mc, p, level);
				}
				case EIMER -> {
					was = "nimmt das Wasser wieder mit";
					if (!level.getFluidState(quelle).isSource() || ticks - seit > 20 * 30) {
						quelle = null;
						Reise.stopp();
						schlecht.add(rand);
						zu(Stufe.SUCHEN);
						return null;
					}
					if (p.getEyePosition().distanceTo(Vec3.atCenterOf(quelle)) > 4 && !Reise.unterwegs()) {
						Reise.zu(quelle, 2.5);
					}
					if (Reise.unterwegs()) {
						if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
							quelle = null;
						}
						return null;
					}
					if (Griff.schoepfen(mc, p, quelle) == Griff.GEHT_NICHT) {
						Reise.zu(quelle, 1.2);
					}
				}
			}
			return null;
		}

		/** Nichts zu sehen: zu einem Lavasee, den er kennt. Sonst kurz oben suchen, dann ganz nach unten (unter Höhe -54 ist jede Höhle voll Lava). */
		private String wohin(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (bekannt == null && m.lava != null && (vergeblich & 63) == 0) {
				double nah = 350;
				for (int[] x : m.lava) {
					double d = Math.sqrt(ort(x).distSqr(p.blockPosition()));
					if (d < nah && schlecht.stream().noneMatch(y -> y.closerThan(ort(x), 12))) {
						nah = d;
						bekannt = x;
					}
				}
				if (bekannt != null) {
					HolBot.melden("Ich habe unterwegs Lava gesehen, da gehe ich hin.", false);
					Reise.zu(ort(bekannt).above(), 7);
				}
			}
			vergeblich++;
			if (p.onGround() && !p.isInWater() && !level.getFluidState(p.blockPosition().below()).is(FluidTags.WATER)) {
				land = p.blockPosition();
			}
			if (bekannt != null) {
				was = "geht zu der Lava, die er gesehen hat";
				if (!Reise.unterwegs() || Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					if (++ankunft > 80) { // da, aber nichts gefunden (oder kein Weg)
						schlecht.add(ort(bekannt));
						bekannt = null;
						ankunft = 0;
						Reise.stopp();
					} else {
						HolBot.tastenLos(mc);
						Mensch.drehen(p, (float) Math.toDegrees(Math.atan2(p.getX() - bekannt[0] - 0.5, bekannt[2] + 0.5 - p.getZ())), 30F, 12F);
					}
				}
				return null;
			}
			if (vergeblich == 1 && HolBot.unterErde(p) && p.getY() < 58) {
				vergeblich = 20 * 100; // schon unter der Erde: von hier weiter hinunter, nicht erst wieder hinauf
			}
			if (vergeblich < 20 * (nurNoetig() ? 40 : 80) && p.getY() > 20) {
				return weiterziehen(mc, p, 80) ? null : "!Ich komme hier nicht weiter.";
			}
			if (Float.isNaN(gang) && p.isInWater() && zumLand < 20 * 90) { // nicht mitten im Meer hinuntergraben: erst zurück ans Land
				was = "geht zum Graben an Land";
				zumLand++;
				if (land == null || !land.closerThan(p.blockPosition(), 200)) {
					return weiterziehen(mc, p, 80) ? null : "!Ich komme hier nicht weiter.";
				}
				if (!landWeg) {
					landWeg = true;
					Reise.zu(land, 2);
				}
				if (!Reise.unterwegs() || Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					land = null;
				}
				return null;
			}
			// Ins Grundwasser gegraben, der Schacht ist voll: nicht immer wieder in dasselbe Loch, sondern ein Stück weiter weg neu anfangen
			nass = Math.max(0, nass + (p.isInWater() ? 2 : -1));
			if (umzug == null && nass > 20 * 16 && umzuege < 4) {
				umzuege++;
				double w = Math.toRadians(gang + 90 + 60 * umzuege);
				umzug = HolBot.trockenerPlatz(level, p.blockPosition().offset((int) (-Math.sin(w) * 34), 0, (int) (Math.cos(w) * 34)));
				if (umzug != null) {
					HolBot.melden("Der Schacht läuft voll Wasser. Ich grabe ein Stück weiter weg neu.", false);
					Reise.stopp();
					Reise.zu(umzug, 3);
				}
				nass = 0;
			}
			if (umzug != null) {
				was = "sucht eine trockene Stelle zum Graben";
				if (!Reise.unterwegs() || Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					umzug = null;
					gang = Float.NaN;
					Reise.stopp();
				}
				return null;
			}
			if (vergeblich % 40 == 0 && HolBot.stufe(p, "_pickaxe") < 2 && HolBot.steinpickenNoetig(p)) {
				return "Zuerst eine neue Spitzhacke."; // mit der aus Holz dauert jeder Block ewig
			}
			was = "gräbt nach unten zur Lava";
			if (Float.isNaN(gang)) {
				if (umzuege == 0) HolBot.melden((HolBot.unterErde(p) ? "Ich bin schon unter der Erde." : "Oben sehe ich keine Lava.") + " Ganz unten gibt es fast immer welche, ich grabe mich hinunter.", false);
				gang = Math.round(p.getYRot() / 90) * 90F;
				Reise.stopp();
			}
			BlockPos laut = Gehoer.lava(p);
			if (laut != null && schlecht.stream().noneMatch(y -> y.closerThan(laut, 12)) && (gehoert == null || !gehoert.closerThan(laut, 12))) {
				gehoert = laut;
				HolBot.melden("Ich höre Lava blubbern, da grabe ich hin.", false);
				Herkunft.merken("Lava", "Ich habe sie hinter dem Stein blubbern gehört.");
				Reise.stopp();
				Reise.zu(laut.above(), 4);
			}
			if (!Reise.unterwegs()) {
				if (gehoert != null) {
					schlecht.add(gehoert); // dort war er schon
					gehoert = null;
				}
				Vec3 r = Vec3.directionFromRotation(0, gang);
				int runter = Math.min(24, Math.max(0, p.getBlockY() + 54)), vor = runter > 4 ? 2 : 32; // eng im Zickzack hinunter: zwei Blöcke je Stufe statt drei wie bei der langen Treppe
				Reise.zu(new BlockPos((int) Math.floor(p.getX() + r.x * vor), p.getBlockY() - runter, (int) Math.floor(p.getZ() + r.z * vor)), 1.5);
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				gang += 90;
				if (++sackgasse > 10) {
					return "!Ich komme hier nicht weiter.";
				}
			}
			return null;
		}

		private int ankunft, sackgasse, zumLand, nass, umzuege;
		private BlockPos umzug;
		/** Lava, die er hinter dem Stein gehört hat. */
		private BlockPos gehoert;
		/** Zuletzt weit genug weg von der Lava, und seit wann er dorthin zurückgeht. */
		private BlockPos trocken;
		private int wegSeit;
		/** Zuletzt trockener Boden unter den Füßen. */
		private BlockPos land;
		private boolean landWeg;

		private String abbauen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (p.isUnderWater()) {
				was = "steigt aus dem Wasserloch"; // unter Wasser dauert Obsidian viel zu lange
				Luft.schwimmen(mc, p);
				return null;
			}
			if (block != null && !level.getBlockState(block).is(Blocks.OBSIDIAN)) {
				Sicht.loslassen(mc);
				block = null;
				seit = ticks;
			}
			if (block == null) {
				if (ticks - seit < 12) {
					HolBot.tastenLos(mc);
					return null; // kurz warten, bis das Item liegt
				}
				if (!Griff.aufheben(mc, p, s -> s.is(Items.OBSIDIAN), 7)) {
					was = "hebt Obsidian auf";
					return null;
				}
				double best = 1e9;
				for (BlockPos b : BlockPos.betweenClosed(rand.offset(-7, -3, -7), rand.offset(7, 2, 7))) {
					if (level.getBlockState(b).is(Blocks.OBSIDIAN) && Griff.offen(level, b) && !b.equals(p.blockPosition().below())
							&& schlecht.stream().noneMatch(x -> x.equals(b))) {
						// Nah dran und lieber weit weg von offener Lava
						double k = Math.sqrt(b.distToCenterSqr(p.position())) + (lavaDaneben(level, b) ? 4 : 0);
						if (k < best) {
							best = k;
							block = b.immutable();
						}
					}
				}
				if (block == null) {
					Reise.stopp();
					schlecht.add(rand);
					if (quelle != null) {
						zu(Stufe.EIMER);
					} else {
						zu(Stufe.SUCHEN);
					}
					return null;
				}
				blockSeit = ticks;
			}
			was = "baut Obsidian ab (" + hat(p, Items.OBSIDIAN) + "/" + braucht + ")";
			if (ticks - blockSeit > 20 * 40 + (Reise.unterwegs() ? 20 * 60 : 0)) {
				schlecht.add(block);
				block = null;
				return null;
			}
			boolean nah = p.getEyePosition().distanceTo(Vec3.atCenterOf(block)) < p.blockInteractionRange() - 0.4 && Sicht.sichtbar(level, p, block);
			if (nah && !Reise.unterwegs()) {
				HolBot.tastenLos(mc);
				mc.options.keyJump.setDown(false);
				// Fließendes Wasser schiebt ihn sonst langsam weiter, bis in die Lava dahinter
				if (halt == null || halt.distanceTo(p.position()) > 2) {
					halt = p.position();
				}
				if (p.isInWater()) {
					Mensch.halten(mc, p, halt);
				} else {
					mc.options.keyShift.setDown(true);
				}
				if (Sicht.abbauen(mc, p, block, 18F) != Sicht.LAEUFT) {
					schlecht.add(block);
					block = null;
				}
				return null;
			}
			halt = null;
			if (!Reise.unterwegs()) {
				Reise.zu(block, 2.6);
				Reise.hoechstens(120 + (int) Math.sqrt(block.distSqr(p.blockPosition())) * 8); // auch weit weg (Ruinenportal) lohnt sich
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				schlecht.add(block);
				block = null;
			}
			return null;
		}

		private static boolean lavaDaneben(ClientLevel level, BlockPos b) {
			for (Direction d : Direction.values()) {
				if (level.getFluidState(b.relative(d)).is(FluidTags.LAVA)) {
					return true;
				}
			}
			return false;
		}
	}

	// ------------------------------------------------------------------ Portal bauen

	/** Rahmen aus 10 Obsidian mit Ecken aus normalen Blöcken, dann anzünden. */
	static final class PortalBauen extends Basis {
		{
			nachOben = false;
		}

		private BlockPos ecke;
		private Direction lang;
		private Direction vorn;
		private int index;
		private int versuche;
		private final List<BlockPos> schlecht = new ArrayList<>();
		private int oben;

		private BlockPos stelle(int seite, int hoch, int davor) {
			return ecke.relative(lang, seite).above(hoch).relative(vorn, davor);
		}

		/** {seite, höhe, obsidian?} in der Reihenfolge, in der ein Mensch bauen würde. */
		private static final int[][] TEILE = {{0, 0, 0}, {1, 0, 1}, {2, 0, 1}, {3, 0, 0}, {0, 1, 1}, {3, 1, 1}, {0, 2, 1}, {3, 2, 1}, {0, 3, 1},
				{3, 3, 1}, {0, 4, 0}, {3, 4, 0}, {1, 4, 1}, {2, 4, 1}};

		private boolean platz(ClientLevel level, BlockPos e, Direction l, Direction v) {
			for (int s = 0; s < 4; s++) {
				for (int d = 0; d <= 2; d++) {
					BlockPos b = e.relative(l, s).relative(v, d);
					BlockState u = level.getBlockState(b.below());
					if (!u.isFaceSturdy(level, b.below(), Direction.UP)) {
						return false;
					}
					for (int h = 0; h < (d == 2 ? 6 : d == 0 ? 5 : 4); h++) {
						BlockState st = level.getBlockState(b.above(h));
						if (!st.canBeReplaced() || !st.getFluidState().isEmpty()) {
							return false;
						}
					}
				}
			}
			return true;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (ticks > 20 * 60 * 6) {
				return "!Das Portal zu bauen dauert zu lange.";
			}
			if (ecke == null) {
				was = "sucht einen Platz für das Portal";
				BlockPos f = p.blockPosition();
				double best = 1e9;
				for (BlockPos b : BlockPos.betweenClosed(f.offset(-14, -4, -14), f.offset(14, 4, 14))) {
					double k = b.distSqr(f);
					if (k >= best || schlecht.contains(b)) {
						continue;
					}
					for (Direction v : Direction.Plane.HORIZONTAL) {
						if (platz(level, b, v.getClockWise(), v)) {
							best = k;
							ecke = b.immutable();
							vorn = v;
							lang = v.getClockWise();
						}
					}
				}
				if (ecke == null) {
					if (!level.canSeeSky(f.above(2)) && hat(p, Items.DIAMOND_PICKAXE) + hat(p, Items.NETHERITE_PICKAXE) + hat(p, Items.IRON_PICKAXE) + hat(p, Items.STONE_PICKAXE) > 0
							&& graben < 3 && kammer(mc, p, level)) {
						return null;
					}
					return weiterziehen(mc, p, 30) ? null : "!Hier ist kein Platz für ein Portal.";
				}
				raum = null;
				Sicht.loslassen(mc);
				Reise.stopp();
				index = 0;
			}
			while (index < TEILE.length) {
				int[] t = TEILE[index];
				BlockPos b = stelle(t[0], t[1], 0);
				BlockState s = level.getBlockState(b);
				if (t[2] == 1 ? s.is(Blocks.OBSIDIAN) : !s.canBeReplaced()) {
					index++;
					versuche = 0;
					continue;
				}
				was = "baut das Netherportal (" + index + "/" + TEILE.length + ")";
				int hoch = Math.max(0, t[1] - 1); // er muss von oben auf den Block darunter schauen können
				BlockPos platz = stelle(fehlversuche % 2 == 1 ? t[0] : 1, hoch, 2); // trifft er von der Mitte nicht, stellt er sich direkt davor
				if (hoch != oben || !p.blockPosition().closerThan(platz, 1.5) && !Reise.unterwegs() && versuche == 0) {
					oben = hoch;
					Reise.zu(platz, 0.5);
				}
				if (Reise.unterwegs()) {
					Reise.Stand st = Reise.tick(mc, p);
					if (st == Reise.Stand.KEIN_WEG) {
						schlecht.add(ecke);
						ecke = null;
					}
					return null;
				}
				if (hoch == 0 && maehen < 20 * 25) { // hohes Gras davor: sonst trifft er die Blöcke dahinter nicht
					for (int d = 1; d >= 0; d--) {
						for (int seite = 0; seite < 4; seite++) {
							for (int h = 1; h >= 0; h--) {
								BlockPos g = stelle(seite, h, d);
								BlockState gs = level.getBlockState(g);
								if (!gs.isAir() && gs.getFluidState().isEmpty() && gs.getCollisionShape(level, g).isEmpty() && Sicht.sichtbar(level, p, g)) {
									maehen++;
									was = "macht den Bauplatz frei";
									Sicht.abbauen(mc, p, g, 22F);
									return null;
								}
							}
						}
					}
				}
				Predicate<ItemStack> mit = t[2] == 1 ? x -> x.is(Items.OBSIDIAN) : Werkbank::bauBlock;
				int r = Griff.setzen(mc, p, b, mit);
				versuche++;
				if (r == Griff.FEHLT) {
					return t[2] == 1 ? "!Mir fehlt Obsidian." : "!Mir fehlen Bau-Blöcke.";
				}
				if (r == Griff.GEHT_NICHT) {
					versuche = 0;
					Reise.zu(platz, 0.5);
					if (++fehlversuche > 6) {
						schlecht.add(ecke);
						return "!Ich konnte den Rahmen nicht fertig bauen.";
					}
				}
				return null;
			}
			// Anzünden
			BlockPos innen = stelle(1, 1, 0);
			if (level.getBlockState(innen).is(Blocks.NETHER_PORTAL)) {
				Merk m = merk(mc);
				m.portalOben = ort(innen);
				speichern();
				return "Das Netherportal steht und ist an!";
			}
			was = "zündet das Portal an";
			BlockPos platz = stelle(1, 0, 2);
			if (!p.blockPosition().closerThan(platz, 1.6) && !Reise.unterwegs()) {
				Reise.zu(platz, 0.5);
			}
			if (Reise.unterwegs()) {
				Reise.tick(mc, p);
				return null;
			}
			int r = Griff.klicken(mc, p, stelle(1, 0, 0), Direction.UP, x -> x.is(Items.FLINT_AND_STEEL) || x.is(Items.FIRE_CHARGE));
			if (r == Griff.FEHLT) {
				return "!Mir fehlt ein Feuerzeug.";
			}
			if (r == Griff.GEHT_NICHT && ++fehlversuche > 8) {
				return "!Das Portal geht nicht an.";
			}
			return null;
		}

		private int fehlversuche, maehen;
		/** So hoch muss der Raum sein: am Rahmen, davor, dort wo er steht. */
		private int[] hoehen = {5, 4, 6};
		/** Unter der Erde gibt es selten Platz: dann gräbt er sich selbst einen Raum, statt den ganzen Gang zurückzulaufen. */
		private BlockPos raum;
		private Direction raumVorn;
		private int graben, grabenSeit, nass;

		/** true = gräbt gerade am Raum. */
		private boolean kammer(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (raum == null) {
				if (!p.onGround() || p.isInWater()) {
					if (++nass > 40) {
						return false; // erst woandershin, hier ist Wasser
					}
					HolBot.tastenLos(mc);
					return true;
				}
				nass = 0;
				for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-4, -2, -4), p.blockPosition().offset(4, 4, 4))) {
					if (!level.getFluidState(b).isEmpty() && Sicht.sichtbar(level, p, b)) {
						return false; // so nah an Lava oder Wasser nicht
					}
				}
				raumVorn = Direction.fromYRot(p.getYRot()).getOpposite();
				// Er steht dabei schon mitten im Raum: zwei Blöcke vor dem Rahmen
				raum = p.blockPosition().relative(raumVorn.getOpposite(), 2).relative(raumVorn.getClockWise(), -1);
				grabenSeit = ticks;
				HolBot.melden("Hier ist kein Platz für das Portal, ich grabe mir einen Raum.", false);
			}
			was = "gräbt einen Raum für das Portal";
			BlockPos ziel = null, fern = null;
			double nah = 1e9;
			boolean schlimm = ticks - grabenSeit > 20 * 150;
			for (int d = 2; d >= 0 && !schlimm; d--) {
				for (int s = 0; s < 4 && !schlimm; s++) {
					BlockPos b = raum.relative(raumVorn.getClockWise(), s).relative(raumVorn, d);
					for (int h = -1; h < hoehen[d]; h++) {
						BlockPos x = b.above(h);
						BlockState st = level.getBlockState(x);
						if (!Sicht.sichtbar(level, p, x)) {
							fern = h >= 0 && !st.canBeReplaced() && fern == null ? x : fern;
							continue; // was er nicht sieht, weiß er nicht
						}
						if (!st.getFluidState().isEmpty() || h >= 0 && (st.hasBlockEntity() || st.getDestroySpeed(level, x) < 0)
								|| h < 0 && !st.isFaceSturdy(level, x, Direction.UP)) {
							schlimm = true; // Wasser, Lava, ein Loch im Boden oder eine Kiste: hier nicht
							break;
						}
						double k = p.getEyePosition().distanceToSqr(Vec3.atCenterOf(x));
						if (h >= 0 && !st.canBeReplaced() && k < nah) {
							nah = k;
							ziel = x;
						}
					}
				}
			}
			if (schlimm || ziel == null && fern == null) {
				graben++;
				raum = null;
				Sicht.loslassen(mc);
				Reise.stopp();
				return false;
			}
			if (ziel == null || nah > Math.pow(p.blockInteractionRange() - 0.4, 2)) {
				if (!Reise.unterwegs()) {
					Reise.zu(ziel != null ? ziel : fern, 2.5);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					grabenSeit -= 20 * 40;
				}
				return true;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			Sicht.abbauen(mc, p, ziel, 22F);
			return true;
		}
	}

	// ------------------------------------------------------------------ Portal gießen

	/**
	 * Netherportal ohne Diamantspitzhacke: Neben einem Lavasee stellt er eine Rückwand hin, lässt von oben Wasser daran herunterlaufen und
	 * gießt den Rahmen Eimer für Eimer aus Lava. Im Wasser wird sie sofort zu Obsidian. So machen es auch Speedrunner. Ein Eimer reicht.
	 */
	static final class PortalGiessen extends Basis {
		/** {seite, höhe} in der Reihenfolge, in der überall schon Wasser daneben läuft. */
		private static final int[][] RAHMEN = {{1, 0}, {2, 0}, {0, 1}, {0, 2}, {0, 3}, {1, 4}, {3, 1}, {3, 2}, {3, 3}, {2, 4}};
		/** Die Rückwand (davor: -1), an die er klickt, die zwei unteren Ecken (davor: 0) und zwei Stufen, auf denen er beim Gießen steht. */
		private static final int[][] WAND = {{1, 0, -1}, {2, 0, -1}, {0, 0, -1}, {3, 0, -1}, {0, 0, 0}, {3, 0, 0}, {0, 1, -1}, {1, 1, -1}, {2, 1, -1}, {3, 1, -1},
				{3, 0, 2}, {2, 0, 2}, {2, 1, 2}, {0, 2, -1}, {1, 2, -1}, {2, 2, -1}, {3, 2, -1}, {0, 3, -1}, {1, 3, -1}, {2, 3, -1}, {3, 3, -1}, {1, 4, -1}, {2, 4, -1}, {1, 5, -1}};

		private Obsidian suchen = neueSuche();
		private final PortalBauen raum = new PortalBauen();
		private final java.util.ArrayDeque<BlockPos> spur = new java.util.ArrayDeque<>();
		private final List<BlockPos> schlecht = new ArrayList<>();
		private WasserHolen wasser;
		private BlockPos ufer, ecke, weg;
		private Direction lang, vorn;
		private int fehler, pause, platzSeit, trockenSeit, zielTicks, gegossen;

		{
			nachOben = false;
			raum.hoehen = new int[] {6, 6, 6};
		}

		private static Obsidian neueSuche() {
			Obsidian o = new Obsidian(99);
			o.nurLava = true;
			return o;
		}

		private BlockPos stelle(int seite, int hoch, int davor) {
			return ecke.relative(lang, seite).above(hoch).relative(vorn, davor);
		}

		private boolean platz(ClientLevel level, BlockPos e, Direction l, Direction v) {
			for (int s = 0; s < 4; s++) {
				for (int d = 0; d <= 2; d++) {
					BlockPos b = e.relative(l, s).relative(v, d);
					if (!level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)) {
						return false;
					}
					for (int h = 0; h < raum.hoehen[d]; h++) {
						BlockState st = level.getBlockState(b.above(h));
						if (!st.canBeReplaced() || !st.getFluidState().isEmpty()) {
							return false;
						}
					}
				}
			}
			return true;
		}

		/** Hingehen. true = er ist da. */
		private boolean geh(Minecraft mc, LocalPlayer p, BlockPos b, double nah) {
			if (!Reise.unterwegs() && Vec3.atBottomCenterOf(b).distanceTo(p.position()) < nah + 0.35 && p.onGround()) {
				return true;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(b, nah);
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				fehler++;
			}
			return false;
		}

		/** Läuft an dieser Stelle Wasser daneben oder darüber? Nur dann wird die Lava sofort fest. */
		private static boolean nass(ClientLevel level, BlockPos b) {
			for (Direction d : Direction.values()) {
				if (d != Direction.DOWN && level.getFluidState(b.relative(d)).is(FluidTags.WATER)) {
					return true;
				}
			}
			return false;
		}

		/** Den vollen Eimer genau an dieser Stelle ausleeren (Rechtsklick auf einen festen Nachbarn). */
		private boolean giessen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b, Item eimer) {
			HolBot.tastenLos(mc);
			if (!HolBot.nimm(p, s -> s.is(eimer))) {
				return false;
			}
			Vec3 wo = null;
			for (Direction d : Direction.values()) {
				BlockPos n = b.relative(d);
				if (!level.getFluidState(n).isEmpty() || Graben.offen(level, n)) {
					continue;
				}
				Vec3 s = Griff.seite(level, p, n, d.getOpposite());
				if (s != null && (wo == null || d == vorn.getOpposite())) {
					wo = s;
				}
			}
			if (wo == null) {
				zielTicks++;
				return false;
			}
			boolean da = Mensch.schauen(p, wo, 24F);
			var h = Sicht.fadenkreuz(p);
			if (h != null && h.getBlockPos().relative(h.getDirection()).equals(b) && pause == 0) {
				mc.gameMode.useItem(p, net.minecraft.world.InteractionHand.MAIN_HAND);
				p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
				pause = 8;
				zielTicks = 0;
				return true;
			}
			zielTicks += da ? 1 : 0;
			if (zielTicks == 30 && Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE giessen {} wo={} kreuz={} {} auge={}", b, wo, h == null ? null : h.getBlockPos(), h == null ? null : h.getDirection(), p.getEyePosition());
			}
			return false;
		}

		private static BlockPos getroffeneQuelle(LocalPlayer p, Vec3 richtung) {
			Vec3 auge = p.getEyePosition();
			var h = p.level().clip(new net.minecraft.world.level.ClipContext(auge, auge.add(richtung.scale(p.blockInteractionRange())),
					net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.SOURCE_ONLY, p));
			return h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? h.getBlockPos() : null;
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			suchen.unterbrochen();
			zielTicks = 0;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			pause = Math.max(0, pause - 1);
			if (ticks > 20 * 60 * 25 || fehler > 14) {
				return "!Das Portal zu gießen klappt hier nicht.";
			}
			if (ticks % 10 == 0 && p.onGround() && !p.isInWater() && (spur.isEmpty() || !spur.getLast().closerThan(p.blockPosition(), 2))) {
				spur.addLast(p.blockPosition());
				if (spur.size() > 60) {
					spur.removeFirst();
				}
			}
			if (ufer == null) {
				String r = suchen.tick(mc, p, level);
				was = suchen.was();
				if (r == null) {
					return null;
				}
				if (r.startsWith("!")) {
					return r;
				}
				ufer = suchen.rand;
				Reise.stopp();
				HolBot.melden("Hier ist genug Lava. Ich gieße das Netherportal, dafür brauche ich keine Diamanten.", false);
			}
			if (ecke == null) {
				return platzSuchen(mc, p, level);
			}
			BlockPos innen = stelle(1, 1, 0), quelle = stelle(1, 5, 0);
			if (level.getBlockState(innen).is(Blocks.NETHER_PORTAL)) {
				Merk m = merk(mc);
				m.portalOben = ort(innen);
				speichern();
				return "Das Netherportal steht und ist an!";
			}
			for (int[] t : WAND) {
				BlockPos b = stelle(t[0], t[1], t[2]);
				if (gegossen > 0 || !level.getBlockState(b).canBeReplaced()) {
					continue;
				}
				was = "baut die Rückwand für das Portal";
				if (!geh(mc, p, stelle(1, Math.max(0, t[1] - 1), 2), 0.5)) { // er muss von oben auf den Block darunter schauen können
					return null;
				}
				int r = Griff.setzen(mc, p, b, Werkbank::bauBlock);
				if (r == Griff.FEHLT) {
					return "!Mir fehlen Bau-Blöcke.";
				}
				if (r == Griff.GEHT_NICHT) {
					fehler++;
				}
				return null;
			}
			BlockPos naechster = null;
			int offen = 0;
			for (int[] t : RAHMEN) {
				BlockPos b = stelle(t[0], t[1], 0);
				if (!level.getBlockState(b).is(Blocks.OBSIDIAN)) {
					offen++;
					if (naechster == null && nass(level, b)) {
						naechster = b;
					}
				}
			}
			BlockPos podest = stelle(2, 2, 2);
			boolean laeuft = level.getFluidState(quelle).is(FluidTags.WATER) && level.getFluidState(quelle).isSource();
			if (offen == 0) {
				if (laeuft) {
					was = "nimmt das Wasser wieder mit";
					if (geh(mc, p, podest, 0.4) && HolBot.nimm(p, s -> s.is(Items.BUCKET))) {
						Vec3 z = Vec3.atCenterOf(quelle).add(vorn.getStepX() * 0.45, 0.15, vorn.getStepZ() * 0.45);
						Mensch.schauen(p, z, 24F);
						if (pause == 0 && quelle.equals(getroffeneQuelle(p, p.getViewVector(1F)))) {
							mc.gameMode.useItem(p, net.minecraft.world.InteractionHand.MAIN_HAND);
							p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
							pause = 10;
						} else if (++zielTicks > 160) {
							zielTicks = 0;
							fehler += 2;
						}
					}
					return null;
				}
				was = "zündet das Portal an";
				if (!geh(mc, p, podest, 0.4) || !level.getFluidState(innen).isEmpty()) {
					return null; // erst muss das Wasser abgelaufen sein
				}
				int r = Griff.klicken(mc, p, stelle(1, 0, 0), Direction.UP, x -> x.is(Items.FLINT_AND_STEEL) || x.is(Items.FIRE_CHARGE));
				if (r == Griff.FEHLT) {
					return "!Mir fehlt ein Feuerzeug.";
				}
				if (r == Griff.GEHT_NICHT) {
					fehler++;
				}
				return null;
			}
			if (!laeuft) {
				if (hat(p, Items.WATER_BUCKET) == 0) {
					if (wasser == null) {
						wasser = new WasserHolen();
					}
					String r = wasser.tick(mc, p, level);
					was = wasser.was();
					if (r != null) {
						wasser = null;
						return r.startsWith("!") ? r : null;
					}
					return null;
				}
				was = "lässt Wasser an der Rückwand herunterlaufen";
				if (geh(mc, p, podest, 0.4)) {
					giessen(mc, p, level, quelle, Items.WATER_BUCKET);
					if (zielTicks > 80) {
						zielTicks = 0;
						fehler += 2;
					}
				}
				return null;
			}
			was = "gießt das Netherportal (" + (10 - offen) + "/10)";
			if (hat(p, Items.LAVA_BUCKET) > 0) {
				if (!geh(mc, p, podest, 0.4)) {
					return null;
				}
				if (naechster == null) {
					trockenSeit++;
					HolBot.tastenLos(mc);
					return trockenSeit > 20 * 12 ? "!Das Wasser läuft hier nicht richtig." : null;
				}
				trockenSeit = 0;
				BlockState da = level.getBlockState(naechster);
				if (da.getFluidState().isEmpty() && !da.canBeReplaced()) {
					Sicht.abbauen(mc, p, naechster, 22F); // Bruchstein, wo Obsidian hin soll
					return null;
				}
				if (giessen(mc, p, level, naechster, Items.LAVA_BUCKET)) {
					gegossen++;
				} else if (zielTicks > 80) {
					zielTicks = 0;
					fehler += 2;
				}
				return null;
			}
			return lavaHolen(mc, p, level);
		}

		private String lavaHolen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (!geh(mc, p, ufer, 0.4)) {
				return null;
			}
			HolBot.tastenLos(mc);
			mc.options.keyShift.setDown(true); // nicht vom Rand rutschen
			BlockPos nimm = null;
			double nah = 4.4 * 4.4;
			Vec3 auge = p.getEyePosition();
			for (BlockPos b : BlockPos.betweenClosed(ufer.offset(-4, -3, -4), ufer.offset(4, 0, 4))) {
				if (level.getFluidState(b).is(FluidTags.LAVA) && level.getFluidState(b).isSource()) {
					Vec3 m = Vec3.atCenterOf(b).add(0, 0.3, 0);
					double d = m.distanceToSqr(auge);
					if (d < nah && b.equals(getroffeneQuelle(p, m.subtract(auge).normalize()))) {
						nah = d;
						nimm = b.immutable();
					}
				}
			}
			if (nimm == null) {
				// Hier ist alles ausgeschöpft: ein Stück weiter am Ufer entlang
				mc.options.keyShift.setDown(false);
				schlecht.add(ufer);
				BlockPos alt = ufer, neu = null;
				double best = 1e9;
				for (BlockPos b : BlockPos.betweenClosed(alt.offset(-12, -3, -12), alt.offset(12, 2, 12))) {
					if (!level.getFluidState(b).is(FluidTags.LAVA) || !level.getFluidState(b).isSource() || !level.getBlockState(b.above()).isAir()) {
						continue;
					}
					BlockPos u = suchen.ufer(level, b.immutable());
					if (u != null && schlecht.stream().noneMatch(x -> x.closerThan(u, 2)) && u.distSqr(alt) < best) {
						best = u.distSqr(alt);
						neu = u;
					}
				}
				if (neu == null) {
					return "!Hier ist nicht genug Lava.";
				}
				ufer = neu;
				return null;
			}
			if (!HolBot.nimm(p, s -> s.is(Items.BUCKET))) {
				return hat(p, Items.BUCKET) == 0 ? "!Mir fehlt der Eimer." : null;
			}
			Mensch.schauen(p, Vec3.atCenterOf(nimm).add(0, 0.3, 0), 24F);
			BlockPos vorne = getroffeneQuelle(p, p.getViewVector(1F));
			if (pause == 0 && vorne != null && level.getFluidState(vorne).is(FluidTags.LAVA) && level.getFluidState(vorne).isSource()) {
				mc.gameMode.useItem(p, net.minecraft.world.InteractionHand.MAIN_HAND);
				p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
				pause = 8;
			}
			return null;
		}

		/** Ein ebener Platz, weit genug weg, dass das Wasser die Lava nicht erreicht, und nah genug zum Hin- und Herlaufen. */
		private String platzSuchen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			was = "sucht einen Platz für das Portal";
			if (platzSeit == 0) {
				platzSeit = ticks;
				weg = null;
				for (BlockPos s : spur) {
					if (!s.closerThan(ufer, 10) && s.closerThan(ufer, 26)) {
						weg = s; // der letzte Punkt auf seinem Herweg, der weit genug weg war
					}
				}
			}
			if (ticks - platzSeit > 20 * 240) {
				return "!Hier ist kein Platz für ein Portal.";
			}
			BlockPos f = p.blockPosition();
			if (raum.raum == null) {
				double best = 1e9;
				for (BlockPos b : BlockPos.betweenClosed(f.offset(-16, -5, -16), f.offset(16, 5, 16))) {
					double k = Math.sqrt(b.distSqr(ufer)) + Math.sqrt(b.distSqr(f)) * 0.5 + Math.max(0, b.getY() - ufer.getY()) * 3;
					if (k >= best || b.closerThan(ufer, 11) || !b.closerThan(ufer, 30)) {
						continue;
					}
					for (Direction v : Direction.Plane.HORIZONTAL) {
						if (platz(level, b, v.getClockWise(), v)) {
							best = k;
							ecke = b.immutable();
							vorn = v;
							lang = v.getClockWise();
						}
					}
				}
				if (ecke != null) {
					Reise.stopp();
					Sicht.loslassen(mc);
					return null;
				}
			}
			if (weg != null && f.closerThan(ufer, 11)) {
				geh(mc, p, weg, 1);
				return null;
			}
			raum.ticks++;
			if (raum.graben < 3 && !f.closerThan(ufer, 9) && !level.canSeeSky(f.above(2)) && raum.kammer(mc, p, level)) {
				was = raum.was;
				return null;
			}
			weg = null;
			return weiterziehen(mc, p, 14) ? null : "!Hier ist kein Platz für ein Portal.";
		}
	}
}
