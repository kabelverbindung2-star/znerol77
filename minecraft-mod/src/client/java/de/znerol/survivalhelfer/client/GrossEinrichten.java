package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Zum Schluss bei der großen Stash: Pearl-Platz, Aquarium, Falltüren, Axolotl und Rüstungsständer, alles mit normalen Klicks.
 *
 * <p>Pearl-Platz: sieben Wassersäulen (6 tief) über Seelensand. Neben dem Schacht gräbt er sich eine kleine Treppe, damit er von der Seite
 * an den Boden herankommt, legt den Seelensand und gießt von unten nach oben Reihe für Reihe Wasser hinein. Nach je zwei Reihen macht er
 * die Treppe unter sich wieder zu. So steht er nie im Wasser (die Blasen würden ihn hochwerfen). In jeder Reihe gießt er nur jede zweite
 * Stelle, dazwischen entsteht die Quelle von selbst, und aus so einer Stelle kann er immer wieder schöpfen.
 *
 * <p>Aquarium: Die oberste Reihe Glas bleibt offen. Von einem kleinen Turm davor gießt er oben Wasser hinein (es fällt bis zum Boden) und
 * macht das Glas gleich danach zu. Von links nach rechts läuft dabei nichts heraus.
 */
final class GrossEinrichten implements HolBot.Schritt {
	private static final double WEIT = 4.35;
	/** Von hier aus gießt er das Aquarium (x), immer drei Spalten. */
	private static final int[] TURM = {-3, 0, 3};
	private static final int TURM_Z = -16, TURM_HOCH = 5;

	private final BlockPos o;
	private final Bauplan plan;
	private int ticks, pause, zielTicks, steht, holen, wasserWeg, sandWeg, glasWeg, leerWeg, daneben, stabil;
	private boolean perleAus, beckenAus;
	private String was = "richtet die Stash ein";
	private BlockPos ziel;
	private List<BlockPos> weg = new ArrayList<>();
	private BlockPos hin;
	private Vec3 letzte = Vec3.ZERO;
	private int basis = Integer.MIN_VALUE;
	private final Set<BlockPos> lassen = new HashSet<>();
	private final Map<BlockPos, Integer> fehler = new HashMap<>();
	private final Map<BlockPos, Set<BlockPos>> nichtVon = new HashMap<>();
	private final Set<String> probleme = new TreeSet<>();

	GrossEinrichten(ClientLevel level, Stash.Merk m) {
		o = Haus.ort(m.mitte);
		plan = Bauplan.laden(level, "stash");
	}

	// ------------------------------------------------------------------ Was erst hier dran ist

	/** Diese Stellen (im Plan, Mitte des Bodens = 0/0/0) lässt der große Bau aus, sie kommen erst in diesem Schritt. */
	static boolean spaeter(BlockPos b) {
		int x = b.getX(), h = b.getY(), z = b.getZ();
		if (h < 0) {
			return x >= 8 && x <= 10 && Math.abs(z) <= 4; // der ganze Pearl-Schacht mit seinen Wänden (heiler Fels reicht)
		}
		return x == 9 && Math.abs(z) <= 3 && h <= 1 // Wasser und Falltüren
				|| h == 0 && x == 10 && Math.abs(z) <= 3 // Wand hinter dem Wasser
				|| h == 0 && x == 8 && z >= -2 && z <= 5 // da ist seine Treppe
				|| h == 6 && z == -17 && Math.abs(x) <= 4; // oberste Reihe Glas vom Aquarium
	}

	/** Was er dafür noch kaufen muss. Was es nicht gibt, lässt er weg (dann fehlt nur dieser Teil). */
	static List<Einkauf.Wunsch> braucht(ClientLevel level, LocalPlayer p, Stash.Merk m) {
		GrossEinrichten g = new GrossEinrichten(level, m);
		List<Einkauf.Wunsch> l = new ArrayList<>();
		boolean perle = !g.alleQuellen(level), becken = g.glasFehlt(level) >= -4 || g.luecke(level, false) != null;
		if (perle) {
			int sand = 0;
			for (int z = -3; z <= 3; z++) {
				sand += level.getBlockState(g.w(9, g.tief(level), z)).is(Blocks.SOUL_SAND) ? 0 : 1;
			}
			g.wunsch(l, p, m, Items.SOUL_SAND, sand == 0 ? 0 : sand + 3, 0.02); // liegt eine Höhle darunter, muss er manche zweimal setzen
		}
		if (perle || becken) {
			// Leere Eimer zählen mit: die füllt er im Schacht
			int da = zahl(p, s -> s.is(Items.BUCKET) || s.is(Items.WATER_BUCKET));
			int n = 4 - da;
			if (n > 0 || zahl(p, s -> s.is(Items.WATER_BUCKET)) < 2 && perle) {
				g.wunsch(l, p, m, Items.WATER_BUCKET, zahl(p, s -> s.is(Items.WATER_BUCKET)) + Math.max(2, n), 0.05);
			}
		}
		if (becken) {
			g.wunsch(l, p, m, Items.AXOLOTL_BUCKET, 3, 0.05);
			int glas = 0;
			for (int h = 1; h <= 6; h++) {
				for (int x = -4; x <= 4; x++) {
					glas += leer(level, g.w(x, h, -17)) ? 1 : 0;
				}
			}
			g.wunsch(l, p, m, Items.GLASS, glas + 2, 0.04); // eine zerbricht beim Nachfüllen
		}
		if ((perle || becken) && zahl(p, Werkbank::bauBlock) < 32) {
			g.wunsch(l, p, m, Items.COBBLED_DEEPSLATE, 64, 0.02); // für den Turm am Aquarium und zum Zumachen
		}
		int tueren = 0;
		for (int z = -3; z <= 3; z++) {
			tueren += level.getBlockState(g.w(9, 1, z)).getBlock() instanceof TrapDoorBlock ? 0 : 1;
		}
		if (tueren > zahl(p, s -> s.is(ItemTags.WOODEN_TRAPDOORS))) {
			g.wunsch(l, p, m, Einkauf.NICHT_DA.contains(Items.BIRCH_TRAPDOOR) ? Items.OAK_TRAPDOOR : Items.BIRCH_TRAPDOOR, tueren, 0.02);
		}
		int staender = (int) g.plan.extras.stream().filter(e -> e.was().equals("ruestung") && !g.stehtDa(level, g.o.offset(e.ort()))).count();
		g.wunsch(l, p, m, Items.ARMOR_STAND, staender, 0.03);
		return l;
	}

	private void wunsch(List<Einkauf.Wunsch> l, LocalPlayer p, Stash.Merk m, Item i, int n, double anteil) {
		if (n > zahl(p, s -> s.is(i)) && !Einkauf.NICHT_DA.contains(i)) {
			l.add(new Einkauf.Wunsch(i, n, Math.min(m.budget * 0.6, (m.budget + m.ausgegeben) * anteil)));
		}
	}

	// ------------------------------------------------------------------ Kleine Helfer

	private BlockPos w(int x, int h, int z) {
		return o.offset(x, h, z);
	}

	private static int leiste = 4;

	/** In die Hand: mit der Zifferntaste auf einen Platz der Leiste tauschen (am Mauszeiger ginge es im Schacht verloren). */
	private static boolean nimm(Minecraft mc, LocalPlayer p, Predicate<ItemStack> was) {
		if (was.test(p.getInventory().getSelectedItem()) || Werkbank.leisteMit(p, was) >= 0 || p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) {
			return HolBot.nimm(p, was);
		}
		for (int k = 9; k < 36; k++) {
			if (was.test(p.getInventory().getItem(k))) {
				for (int v = 0; v < 9; v++) {
					leiste = leiste >= 8 ? 0 : leiste + 1;
					ItemStack s = p.getInventory().getItem(leiste);
					if (s.isEmpty() || !s.is(ItemTags.PICKAXES) && !s.is(ItemTags.SWORDS) && !s.is(ItemTags.AXES) && !HolBot.istEssen(s) && !s.is(Items.SHIELD)) {
						break;
					}
				}
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, k, leiste, ContainerInput.SWAP, p);
				return false;
			}
		}
		return false;
	}

	private static boolean hat(LocalPlayer p, Predicate<ItemStack> was) {
		return Werkbank.hat(p, was);
	}

	private static int zahl(LocalPlayer p, Predicate<ItemStack> was) {
		return Griff.zaehlen(p, was);
	}

	private static boolean hat(LocalPlayer p, Item i) {
		return Werkbank.hat(p, s -> s.is(i));
	}

	private static boolean schutt(ItemStack s) {
		return s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.COBBLESTONE) || s.is(Items.TUFF) || s.is(Items.DEEPSLATE) || s.is(Items.ANDESITE) || s.is(Items.DIORITE) || s.is(Items.GRANITE);
	}

	private static Predicate<ItemStack> stein(LocalPlayer p) {
		return Werkbank.hat(p, GrossEinrichten::schutt) ? GrossEinrichten::schutt : Werkbank::bauBlock;
	}

	private static boolean quelle(ClientLevel level, BlockPos b) {
		return level.getFluidState(b).isSource() && level.getFluidState(b).is(net.minecraft.tags.FluidTags.WATER);
	}

	private static boolean leer(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).canBeReplaced();
	}

	/** Dicht genug, dass kein Wasser herausläuft und er darauf stehen kann. */
	private static boolean fest(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).isCollisionShapeFullBlock(level, b) || level.getBlockState(b).is(Blocks.SOUL_SAND);
	}

	private boolean alleQuellen(ClientLevel level) {
		for (int h = tief(level) + 1; h <= 0; h++) {
			for (int z = -3; z <= 3; z++) {
				if (!quelle(level, w(9, h, z))) {
					return false;
				}
			}
		}
		return true;
	}

	/** Erste Spalte (von links), in der oben noch Glas fehlt; -99 = alles zu. */
	private int glasFehlt(ClientLevel level) {
		for (int x : new int[] {-4, -2, -3, -1, 1, 0, 2, 4, 3}) { // die Mitte vor jedem Turm zuletzt, nur dort gießt er
			if ((leer(level, w(x, 6, -17)) || !beckenAus && trocken(level, x)) && !lassen.contains(w(x, 6, -17))) {
				return x;
			}
		}
		return -99;
	}

	/** Die unterste Scheibe unter der letzten Reihe, die noch fehlt. {@code gelassen}: nur, was er nicht hinbekommt. */
	private BlockPos luecke(ClientLevel level, boolean gelassen) {
		for (int h = 1; h <= 5; h++) {
			for (int x = -4; x <= 4; x++) {
				BlockPos b = w(x, h, -17);
				if (leer(level, b) && lassen.contains(b) == gelassen) {
					return b;
				}
			}
		}
		return null;
	}

	/** Das Glas ist schon zu, aber dahinter fehlt Wasser (beim ersten Mal hatte er zu wenig). */
	private boolean trocken(ClientLevel level, int x) {
		// Fließt es von nebenan herein, sieht man keinen Unterschied; aufmachen würde nur die Halle fluten
		return x == mitte(x) && level.getFluidState(w(x, 6, -19)).isEmpty() && level.getFluidState(w(x, 6, -18)).isEmpty() && !lassen.contains(w(x, 6, -19));
	}

	private boolean stehtDa(ClientLevel level, BlockPos b) {
		return !level.getEntitiesOfClass(ArmorStand.class, new AABB(b).inflate(0.2)).isEmpty();
	}

	/** Neues Ziel: Uhr auf null. false = daran hat er es schon zu oft versucht. */
	private boolean ziel(BlockPos b) {
		if (lassen.contains(b)) {
			return false;
		}
		if (!b.equals(ziel)) {
			ziel = b.immutable();
			zielTicks = 0;
			stabil = 0;
			weg.clear();
		}
		if (++zielTicks > 20 * 25) {
			fehl(b);
			return false;
		}
		return true;
	}

	private void fehl(BlockPos b) {
		weg.clear();
		zielTicks = 0;
		if (fehler.merge(b.immutable(), 1, Integer::sum) >= 3) {
			lassen.add(b.immutable());
			probleme.add(b.subtract(o).toShortString());
		}
	}

	private void nichtVonHier(LocalPlayer p, BlockPos b) {
		nichtVon.computeIfAbsent(b.immutable(), x -> new HashSet<>()).add(p.blockPosition());
	}

	// ------------------------------------------------------------------ Ablauf

	@Override
	public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (++ticks > 20 * 60 * 40) {
			probleme.add("Zeit um");
			return fertig(mc);
		}
		if (pause > 0) {
			pause--;
			HolBot.tastenLos(mc);
			return null;
		}
		if (imSchacht(p) && rausAusSchacht(mc, p, level)) {
			return null;
		}
		if (ticks % 20 == 0) {
			// Unter der Treppe kann eine Höhle sein: Liegt er da unten, kommt er an nichts mehr heran
			unten = !imSchacht(p) && Grossbau.abgeschnitten(level, Stash.merk(mc), p) ? unten + 1 : 0;
			if (unten >= 4) {
				HolBot.tastenLos(mc);
				mc.options.keyShift.setDown(false);
				Sicht.loslassen(mc);
				log("in eine Höhle gefallen bei {}", p.blockPosition().subtract(o).toShortString());
				return "Ich bin in eine Höhle gefallen, ich gehe zurück.";
			}
		}
		if (dran("perle", 15)) {
			if (perle(mc, p, level, perleAus |= um("perle", 15))) {
				return null;
			}
			erledigt.add("perle");
		}
		if (dran("aquarium", 12)) {
			if (becken(mc, p, level, beckenAus |= um("aquarium", 12))) {
				return null;
			}
			erledigt.add("aquarium");
		}
		if (dran("tueren", 4)) {
			if (!um("tueren", 4) && tueren(mc, p, level)) {
				return null;
			}
			erledigt.add("tueren");
		}
		if (dran("staender", 4)) {
			if (!um("staender", 4) && staender(mc, p, level)) {
				return null;
			}
			erledigt.add("staender");
		}
		return fertig(mc);
	}

	private final Set<String> erledigt = new HashSet<>();
	private int unten;
	private static int nochmal;

	private final Map<String, Integer> zeit = new HashMap<>();

	/** Jeder Teil hat seine Zeit; ist sie um, räumt er nur noch auf. */
	private boolean dran(String name, int minuten) {
		if (erledigt.contains(name)) {
			return false;
		}
		int t = zeit.merge(name, 1, Integer::sum);
		if (t == 1) {
			log("weiter mit {} nach {} s", name, ticks / 20);
		} else if (t == 20 * 60 * minuten) {
			probleme.add(name + ": Zeit um");
			lassen.clear(); // fürs Aufräumen noch einmal alles versuchen
			fehler.clear();
			nichtVon.clear();
		}
		return true;
	}

	private boolean um(String name, int minuten) {
		return zeit.getOrDefault(name, 0) >= 20 * 60 * minuten;
	}

	private String fertig(Minecraft mc) {
		HolBot.tastenLos(mc);
		mc.options.keyShift.setDown(false);
		Sicht.loslassen(mc);
		int leereSpalten = 0;
		for (int x = -4; x <= 4; x++) {
			leereSpalten += mc.level.getFluidState(w(x, 6, -18)).isEmpty() || mc.level.getFluidState(w(x, 6, -19)).isEmpty() ? 1 : 0;
		}
		if (leereSpalten > 0) {
			probleme.add("Aquarium: nicht überall Wasser");
		}
		if (!probleme.isEmpty() && nochmal++ < 2) {
			log("Einrichten nach {} s, noch einmal wegen: {}", ticks / 20, probleme);
			return "Ein paar Sachen fehlen noch, ich versuche es noch einmal.";
		}
		nochmal = 0;
		Stash.merk(mc).eingerichtet = true;
		// Ehrlich sagen, was fehlt (einzelne Stellen nur als Zahl)
		List<String> namen = new ArrayList<>(probleme.stream().filter(s -> !Character.isDigit(s.charAt(0)) && s.charAt(0) != '-').toList());
		int stellen = probleme.size() - namen.size();
		if (stellen > 0) {
			namen.add(stellen + (stellen == 1 ? " einzelne Stelle" : " einzelne Stellen"));
		}
		if (!namen.isEmpty()) {
			HolBot.melden("Beim Einrichten ging nicht alles: " + String.join(", ", namen) + ".", true);
		}
		Stash.speichern();
		log("Einrichten fertig nach {} s, ging nicht: {}", ticks / 20, probleme);
		return "Alles eingerichtet.";
	}

	private static void log(String text, Object... was) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("GROSS " + text, was);
		}
	}

	@Override
	public void unterbrochen() {
		weg.clear();
		ziel = null;
		Griff.eilig = false;
		Minecraft mc = Minecraft.getInstance();
		mc.options.keyShift.setDown(false);
		Sicht.loslassen(mc);
	}

	@Override
	public String was() {
		return was;
	}

	// ------------------------------------------------------------------ Pearl-Platz

	/** So tief stehen seine Füße auf der Treppe neben dem Schacht, wenn sie bis {@code f} hinunter geht. */
	private static int stufe(int z, int f) {
		return z <= 2 ? f : Math.max(f, z - 5);
	}

	private int schlagIn, schlaege;

	/** Steht vom letzten Versuch ein Rüstungsständer auf der Treppe zum Schacht (oder ist er hineingefallen)? Den nimmt er erst wieder mit. */
	private boolean staenderWeg(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (schlaege > 40) {
			return false;
		}
		ArmorStand s = level.getEntitiesOfClass(ArmorStand.class, new AABB(w(8, -4, -2)).minmax(new AABB(w(8, 1, 5)))).stream()
				.min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		if (s == null) {
			return false;
		}
		was = "nimmt den Rüstungsständer wieder mit";
		Vec3 mitte = s.position().add(0, 1.2, 0);
		if (!stehen(mc, p, level, s.blockPosition(), e -> e.distanceTo(mitte) < 2.7 && level.clip(new net.minecraft.world.level.ClipContext(e, mitte, net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS, x -> true)) {
			schlaege += lassen.contains(s.blockPosition()) ? 50 : 0; // kommt nicht heran: dann bleibt er stehen
			return true;
		}
		if (Mensch.schauen(p, mitte, 30F) && --schlagIn <= 0) {
			mc.gameMode.attack(p, s); // zweimal kurz hintereinander, dann fällt er als Gegenstand herunter
			p.swing(InteractionHand.MAIN_HAND);
			schlagIn = 4;
			schlaege++;
		}
		return true;
	}

	/** true = er ist noch dabei. {@code aus}: kein Wasser mehr, nur noch alles zumachen. */
	private boolean perle(Minecraft mc, LocalPlayer p, ClientLevel level, boolean aus) {
		if (zeit.getOrDefault("perle", 0) > 20 * 60 * 19) {
			return false;
		}
		boolean sand = true;
		for (int z = -3; z <= 3; z++) {
			sand &= level.getBlockState(w(9, tief(level), z)).is(Blocks.SOUL_SAND);
		}
		int reihe = 1;
		for (int h = 0; h > tief; h--) {
			for (int z = -3; z <= 3; z++) {
				if (!quelle(level, w(9, h, z))) {
					reihe = h;
				}
			}
		}
		boolean fertig = reihe == 1;
		if ((!fertig || leer(level, w(8, 0, 5))) && staenderWeg(mc, p, level)) {
			return true;
		}
		if (!fertig && !aus) {
			// Ohne Seelensand oder ohne Eimer fängt er gar nicht erst an
			boolean wasser = hat(p, Items.WATER_BUCKET) || hat(p, Items.BUCKET) && schoepfStelle(level) != null;
			sandWeg = !sand && !hat(p, Items.SOUL_SAND) ? sandWeg + 1 : 0; // beim Umräumen hängt er kurz am Mauszeiger
			if (sandWeg > 60 || !wasser && ++wasserWeg > 60) {
				perleAus = true;
				aus = true;
				probleme.add(sand ? "Pearl-Platz: kein Wasser" : "Pearl-Platz: kein Seelensand");
			}
			wasserWeg = wasser ? 0 : wasserWeg;
		}
		int f = fertig || aus ? 1 : !sand || reihe <= -4 ? -3 : reihe <= -2 ? -1 : 1;
		was = aus ? "macht den Boden zu" : "baut den Pearl-Platz";
		// Erst alles zu, was unter ihm oder um das Wasser herum offen ist (von hinten nach vorn, damit die Treppe bleibt)
		for (int z = -2; z <= 5; z++) {
			for (int h = -4; h <= 0; h++) {
				BlockPos b = w(8, h, z);
				if (h < stufe(z, f) && h >= (z <= 2 ? -4 : z - 6) && leer(level, b) && leer(level, b.above()) && ziel(b)) { // ist es darüber zu, kommt er noch nicht hin
					boden(mc, p, level, b, h == 0);
					return true;
				}
			}
		}
		if (fertig || aus) {
			// Der sichtbare Boden: roher Fels und Notsteine heraus, die richtigen hinein
			for (int z = -3; z <= 5; z++) {
				for (int x = 8; x <= (aus && z <= 3 ? 9 : 8); x++) {
					BlockPos b = w(x, 0, z);
					BlockState s = level.getBlockState(b);
					BlockState soll = plan.bloecke.get(b.subtract(o));
					if ((x == 9 || z >= -2) && !leer(level, b) && !(soll != null && s.is(soll.getBlock())) && !s.is(Blocks.POLISHED_DEEPSLATE) && !s.is(Blocks.DEEPSLATE_TILES) && (hat(p, Items.POLISHED_DEEPSLATE) || hat(p, Items.DEEPSLATE_TILES)) && ziel(b)) {
						graben(mc, p, level, b);
						return true;
					}
				}
			}
		}
		if (aus) {
			for (int z = -3; z <= 3; z++) {
				BlockPos b = w(9, 0, z);
				if (leer(level, b) && !quelle(level, b) && ziel(b)) {
					boden(mc, p, level, b, true);
					return true;
				}
			}
			return false;
		}
		if (f < 1) {
			for (int z = 5; z >= -2; z--) {
				for (int h = 0; h >= stufe(z, f); h--) {
					BlockPos b = w(8, h, z);
					if (!leer(level, b) && ziel(b)) {
						graben(mc, p, level, b);
						return true;
					}
				}
			}
		}
		if (!fertig) {
			// Den Schacht selbst, oben zuerst (auch nach einer Pause: da war er oben zugemacht)
			for (int h = 0; h >= tief; h--) {
				BlockPos b = null;
				for (int z = -3; z <= 3; z++) {
					BlockPos n = w(9, h, z);
					if (!leer(level, n) && !level.getBlockState(n).is(Blocks.SOUL_SAND) && !lassen.contains(n) && (b == null || n.distSqr(p.blockPosition()) < b.distSqr(p.blockPosition()))) {
						b = n;
					}
					if (n.equals(ziel) && !leer(level, n) && !level.getBlockState(n).is(Blocks.SOUL_SAND) && !lassen.contains(n)) {
						b = n; // dabei bleiben, sonst überlegt er es sich auf der Kante jeden Tick anders
						break;
					}
				}
				if (b != null && ziel(b)) {
					graben(mc, p, level, b);
					return true;
				}
			}
		}
		if (f == -3) {
			BlockPos auf = offeneWand(level, false);
			if (auf != null && ziel(auf)) {
				boden(mc, p, level, auf, false);
				return true;
			}
			// Unter dem Schacht ist eine Höhle, und an die Löcher kommt er nicht heran: dann keinen
			if (!sand && tief < -3 && offeneWand(level, true) != null) {
				zuFlach();
				return true;
			}
			for (int i = 0; i < 7; i++) {
				BlockPos b = w(9, tief, i % 2 == 0 ? 3 - i / 2 : i / 2 - 3); // von beiden Enden zur Mitte, da ist am ehesten Halt
				boolean halt = java.util.Arrays.stream(Direction.values()).anyMatch(d -> !leer(level, b.relative(d)));
				if (halt && !level.getBlockState(b).is(Blocks.SOUL_SAND) && ziel(b)) {
					setzen(mc, p, level, b, s -> s.is(Items.SOUL_SAND));
					return true;
				}
			}
			if (!sand && tief < -3) {
				zuFlach();
				return true;
			}
			if (!sand) { // eine Stelle ging nicht: dann lieber ganz lassen
				perleAus = true;
				probleme.add("Pearl-Platz: Seelensand");
				return true;
			}
		}
		if (fertig) {
			return false;
		}
		// Wasser: jede zweite Stelle, der Rest füllt sich von selbst
		int[] folge = {-1, 1, -3, 3, 0, -2, 2};
		for (int i = 0; i < folge.length; i++) {
			BlockPos b = w(9, reihe, folge[i]);
			if (quelle(level, b)) {
				continue;
			}
			if (i > 3 && leerSeit(b) < 25) {
				HolBot.tastenLos(mc);
				return true; // das läuft gleich von selbst voll
			}
			if (hat(p, Items.WATER_BUCKET)) {
				if (!ziel(b)) {
					perleAus |= lassen.contains(b);
					return true;
				}
				giessen(mc, p, level, b, s -> s.is(Items.WATER_BUCKET));
				return true;
			}
			BlockPos q = schoepfStelle(level);
			if (q != null && ziel(q)) {
				schoepfen(mc, p, level, q);
			} else {
				HolBot.tastenLos(mc);
			}
			return true;
		}
		return true;
	}

	private BlockPos gegossen;
	private int gegossenOft;
	private BlockPos wartet;
	private int wartetSeit;

	private int leerSeit(BlockPos b) {
		if (!b.equals(wartet)) {
			wartet = b;
			wartetSeit = ticks;
		}
		return ticks - wartetSeit;
	}

	/** Aus dieser Stelle im Schacht läuft es nach dem Schöpfen von selbst wieder voll (oberste Reihe, die es gibt). */
	private BlockPos schoepfStelle(ClientLevel level) {
		for (int h = 0; h > tief(level); h--) {
			for (int z : new int[] {0, -2, 2, -1, 1}) {
				BlockPos b = w(9, h, z);
				if (quelle(level, b) && quelle(level, b.north()) && quelle(level, b.south()) && (h == tief + 1 || quelle(level, b.below())) && !lassen.contains(b)
						&& level.getFluidState(b.above()).isEmpty()) {
					return b;
				}
			}
		}
		return null;
	}

	/** So tief liegt der Seelensand unter dem Boden; 0 = noch nicht nachgesehen. */
	private int tief;

	private int tief(ClientLevel level) {
		if (tief == 0) {
			tief = -6;
			for (int h = -5; h <= -3; h++) {
				for (int z = -3; z <= 3; z++) {
					tief = level.getBlockState(w(9, h, z)).is(Blocks.SOUL_SAND) ? h : tief;
				}
			}
		}
		return tief;
	}

	/** Mit weniger als sechs Blöcken Wasser schlägt die Perle unten auf und schwebt nicht (nachgemessen): dann lieber keinen Pearl-Platz. */
	private void zuFlach() {
		weg.clear();
		perleAus = true;
		probleme.add("Pearl-Platz: nicht tief genug");
	}

	private BlockPos offeneWand(ClientLevel level, boolean gelassen) {
		for (int h = tief(level) + 1; h <= 0; h++) { // neben und unter dem Seelensand darf es offen sein, da ist kein Wasser
			for (int z = -4; z <= 4; z++) {
				for (int x = 8; x <= 10; x++) {
					boolean neben = (x == 9) != (Math.abs(z) <= 3);
					BlockPos b = w(x, h, z);
					boolean treppe = x == 8 && z >= -2 && z <= 5 && h >= -3;
					if (neben && !treppe && leer(level, b) && (gelassen ? lassen.contains(b) : !lassen.contains(b))) {
						return b;
					}
				}
			}
		}
		return null;
	}

	/** Boden oder Wand: wenn man es sieht, mit dem richtigen Block, sonst reicht ein Stein. */
	private void boden(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b, boolean sichtbar) {
		BlockState s = plan.bloecke.get(b.subtract(o));
		Item i = s == null ? Items.AIR : s.getBlock().asItem();
		Item schoen = i != Items.AIR && hat(p, i) ? i : hat(p, Items.POLISHED_DEEPSLATE) ? Items.POLISHED_DEEPSLATE : hat(p, Items.DEEPSLATE_TILES) ? Items.DEEPSLATE_TILES : null;
		setzen(mc, p, level, b, sichtbar && schoen != null ? x -> x.is(schoen) : stein(p));
	}

	/** Ist er in den Schacht gerutscht? */
	private boolean imSchacht(LocalPlayer p) {
		BlockPos b = p.blockPosition().subtract(o);
		return b.getX() == 9 && Math.abs(b.getZ()) <= 3 && b.getY() <= 0 && b.getY() >= -6;
	}

	private boolean rausAusSchacht(Minecraft mc, LocalPlayer p, ClientLevel level) {
		was = "klettert aus dem Schacht";
		BlockPos b = leer(level, p.blockPosition()) ? p.blockPosition() : p.blockPosition().above(); // im Seelensand sinkt er etwas ein
		if (p.isInWater()) {
			// Auftauchen und zur Seite hinaus
			HolBot.tastenLos(mc);
			HolBot.gehe(mc, p, new Vec3(o.getX() + 7.5, p.getY(), p.getZ()), true);
			mc.options.keyJump.setDown(true);
			return true;
		}
		if (!weg.isEmpty()) {
			laufen(mc, p, level);
			return true;
		}
		if (!p.onGround()) {
			return true;
		}
		if (suchen(level, p, s -> s.getX() < o.getX() + 9)) {
			return true;
		}
		for (BlockPos n : b.getZ() > o.getZ() ? new BlockPos[] {b.north(), b.south()} : new BlockPos[] {b.south(), b.north()}) {
			if (leer(level, n) && fest(level, n.below()) && Math.abs(n.getZ() - o.getZ()) <= 3) {
				Griff.setzen(mc, p, n, stein(p)); // eine Stufe zum Hinaufhüpfen, die gräbt er danach wieder weg
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ Aquarium

	private boolean becken(Minecraft mc, LocalPlayer p, ClientLevel level, boolean aus) {
		if (zeit.getOrDefault("aquarium", 0) > 20 * 60 * 15) {
			return false;
		}
		int x = glasFehlt(level);
		was = "füllt das Aquarium";
		// Erst die Scheiben darunter: durch ein Loch läuft das Wasser in die Halle
		BlockPos luecke = luecke(level, false);
		if (luecke == null && luecke(level, true) != null) {
			beckenAus = true;
			aus = true;
			probleme.add("Aquarium: Loch in der Scheibe");
		}
		if (x == -99 && luecke == null) {
			return turmWeg(mc, p, level);
		}
		boolean glas = Werkbank.hat(p, GrossEinrichten::glas);
		if ((!glas || zahl(p, stein(p)) < 4 && !aufTurm(p)) && ++glasWeg < 60) {
			HolBot.tastenLos(mc);
			return true;
		}
		glasWeg = glas ? 0 : glasWeg;
		if (!glas || zahl(p, stein(p)) < 4 && !aufTurm(p)) {
			if (probleme.add(glas ? "Aquarium: keine Steine für den Turm" : "Aquarium: kein Glas")) {
				log("Aquarium geht nicht: Glas {}", glas);
			}
			return turmWeg(mc, p, level);
		}
		if (luecke != null) {
			was = "macht die Scheibe vom Aquarium zu";
			int hoch = luecke.getY() - o.getY();
			if (hoch <= 2 || !leer(level, luecke.above())) { // ist die Scheibe darüber schon da, sieht er das Loch nur von unten
				if (turmWeg(mc, p, level)) {
					return true;
				}
				if (ziel(luecke)) {
					setzen(mc, p, level, luecke, GrossEinrichten::glas);
				}
				return true;
			}
			int turm = mitte(luecke.getX() - o.getX());
			if (!p.blockPosition().equals(w(turm, TURM_HOCH, TURM_Z)) || !p.onGround() && leer(level, w(turm, TURM_HOCH - 1, TURM_Z))) {
				if (lassen.contains(w(turm, 1, TURM_Z)) || lassen.contains(w(turm, TURM_HOCH, TURM_Z))) {
					lassen.add(luecke);
					return true;
				}
				return hinauf(mc, p, level, turm);
			}
			if (!p.onGround()) {
				HolBot.tastenLos(mc);
				return true;
			}
			basis = Integer.MIN_VALUE;
			if (ziel(luecke)) {
				mc.options.keyShift.setDown(false);
				Griff.eilig = true;
				int r = Griff.setzen(mc, p, luecke, GrossEinrichten::glas);
				Griff.eilig = false;
				if (r == Griff.GEHT_NICHT || r == Griff.FEHLT) {
					fehl(luecke);
				}
			}
			return true;
		}
		int x0 = mitte(x);
		BlockPos hinten = w(x, 6, -19), vorn = w(x, 6, -18), scheibe = w(x, 6, -17);
		// Nur geradeaus gießen, zu den Seiten fließt es von selbst: Ist seitlich schon Wasser, spült es ihn durch das offene Glas vom Turm
		BlockPos fehlt = aus || x != x0 ? null : !quelle(level, hinten) && !lassen.contains(hinten) ? hinten : !quelle(level, vorn) && !lassen.contains(vorn) ? vorn : null;
		boolean fisch = hat(p, Items.AXOLOTL_BUCKET) && level.getEntitiesOfClass(Axolotl.class, new AABB(o).inflate(8, 8, 24)).size() < 3;
		if (fehlt != null && !hat(p, Items.WATER_BUCKET) && !fisch) {
			// Eimer leer: am Pearl-Platz nachfüllen
			if (hat(p, Items.BUCKET) && holen < 8 && (schoepfStelle(level) != null || nachfuellen)) {
				nachfuellen = true;
			} else {
				beckenAus = true;
				probleme.add("Aquarium: nicht genug Wasser");
				return true;
			}
		}
		if (nachfuellen) {
			if (!hat(p, Items.BUCKET)) {
				nachfuellen = false;
				holen++;
				return true;
			}
			if (turmWeg(mc, p, level)) {
				return true;
			}
			BlockPos q = schoepfStelle(level);
			if (q == null && ++wasserWeg < 60) {
				HolBot.tastenLos(mc);
				return true;
			}
			if (q == null || !ziel(q)) {
				nachfuellen = false;
				holen += hat(p, Items.WATER_BUCKET) ? 1 : 9;
				wasserWeg = 0;
				return true;
			}
			wasserWeg = 0;
			was = "füllt die Eimer";
			schoepfen(mc, p, level, q);
			return true;
		}
		BlockPos fuss = w(x0, TURM_HOCH, TURM_Z);
		if (!p.blockPosition().equals(fuss) || !p.onGround() && leer(level, fuss.below())) { // im Sprung ist er noch nicht oben
			return hinauf(mc, p, level, x0);
		}
		if (!p.onGround()) {
			HolBot.tastenLos(mc);
			return true;
		}
		basis = Integer.MIN_VALUE;
		if (fehlt != null) {
			if (!leer(level, scheibe)) {
				if (ziel(scheibe)) {
					was = "macht das Aquarium noch einmal auf";
					if (Sicht.durch(mc, p, scheibe, 50F, scheibe::equals) == Sicht.NICHT_ZU_SEHEN && ++zu > 20) {
						zu = 0;
						fehl(scheibe);
					}
				}
				return true;
			}
		}
		if (fehlt != null) {
			Sicht.loslassen(mc);
			if (ziel(fehlt)) {
				// Die Axolotl kommen in die Mitte der hinteren Reihe, sonst normales Wasser
				boolean hierFisch = fisch && (fehlt.equals(hinten) || !hat(p, Items.WATER_BUCKET));
				Predicate<ItemStack> eimer = s -> s.is(hierFisch ? Items.AXOLOTL_BUCKET : Items.WATER_BUCKET);
				Vec3 v = giessPunkt(level, p, p.getEyePosition(), fehlt);
				if (v == null) {
					lassen.add(fehlt);
					probleme.add("Aquarium " + fehlt.subtract(o).toShortString());
				} else {
					ausgiessen(mc, p, fehlt, v, eimer);
				}
			}
			return true;
		}
		if (ziel(scheibe)) {
			// Das Glas macht er vom Turm aus zu, dafür läuft er nirgends hin
			mc.options.keyShift.setDown(false);
			Griff.eilig = true;
			int r = Griff.setzen(mc, p, scheibe, GrossEinrichten::glas);
			Griff.eilig = false;
			if (r == Griff.GEHT_NICHT || r == Griff.FEHLT) {
				fehl(scheibe);
			}
		}
		return true;
	}

	private boolean nachfuellen;
	private int zu;

	private static boolean glas(ItemStack s) {
		return s.is(Items.GLASS) || BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith("stained_glass");
	}

	/** Der Turm, von dem aus er diese Spalte erreicht. */
	private static int mitte(int x) {
		return x <= -2 ? TURM[0] : x <= 1 ? TURM[1] : TURM[2];
	}

	private boolean aufTurm(LocalPlayer p) {
		BlockPos b = p.blockPosition().subtract(o);
		return b.getZ() == TURM_Z && b.getY() > 1 && b.getY() <= TURM_HOCH + 1 && Math.abs(b.getX()) <= 4;
	}

	/** Hüpfen und einen Stein unter sich setzen, bis er oben ist. */
	private boolean hinauf(Minecraft mc, LocalPlayer p, ClientLevel level, int x0) {
		BlockPos b = p.blockPosition().subtract(o);
		boolean saeule = b.getX() == x0 && b.getZ() == TURM_Z;
		if (!saeule || p.onGround() && b.getY() > TURM_HOCH) {
			if (turmWeg(mc, p, level)) {
				return true;
			}
			BlockPos unten = w(x0, 1, TURM_Z);
			if (!ziel(unten)) {
				beckenAus = lassen.contains(unten) || beckenAus;
				if (beckenAus && lassen.contains(unten)) {
					for (int x = -4; x <= 4; x++) {
						lassen.add(w(x, 6, -17));
					}
				}
				return true;
			}
			if (!weg.isEmpty()) {
				laufen(mc, p, level);
			} else if (!suchen(level, p, s -> s.equals(unten))) {
				fehl(unten);
			}
			return true;
		}
		if (!ziel(w(x0, TURM_HOCH, TURM_Z))) {
			beckenAus = true;
			for (int x = -4; x <= 4; x++) {
				if (lassen.contains(w(x0, TURM_HOCH, TURM_Z))) {
					lassen.add(w(x, 6, -17));
				}
			}
			return true;
		}
		was = "baut sich ein kleines Gerüst";
		weg.clear();
		Vec3 m = Vec3.atBottomCenterOf(p.blockPosition());
		if (p.onGround()) {
			basis = p.getBlockY();
			if (Math.hypot(p.getX() - m.x, p.getZ() - m.z) > 0.2) {
				HolBot.gehe(mc, p, m, false);
				mc.options.keyJump.setDown(false);
				mc.options.keySprint.setDown(false);
				mc.options.keyUp.setDown(mc.options.keyUp.isDown() && p.tickCount % 3 == 0);
				return true;
			}
		}
		HolBot.tastenLos(mc);
		if (!nimm(mc, p, stein(p))) {
			return true;
		}
		boolean schaut = drehen(p, p.getYRot(), 89F);
		if (p.onGround()) {
			mc.options.keyJump.setDown(schaut);
			return true;
		}
		mc.options.keyJump.setDown(false);
		if (basis != Integer.MIN_VALUE && p.getY() > basis + 1.02) {
			BlockPos leer = new BlockPos(p.getBlockX(), basis, p.getBlockZ());
			BlockHitResult h = Sicht.fadenkreuz(p);
			if (leer(level, leer) && h != null && h.getBlockPos().equals(leer.below()) && h.getDirection() == Direction.UP) {
				HolBot.gesetztUm = System.currentTimeMillis();
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
				basis = Integer.MIN_VALUE;
			}
		}
		return true;
	}

	/** Vom Turm herunter (er gräbt sich hinunter) und die Reste weg. false = nichts mehr da. */
	private boolean turmWeg(Minecraft mc, LocalPlayer p, ClientLevel level) {
		basis = Integer.MIN_VALUE;
		// Steht er nur auf einer Kante daneben (unter ihm ist Luft), ist das nicht der Turm
		if (aufTurm(p) && !(p.onGround() && leer(level, p.blockPosition().below()))) {
			was = "baut das Gerüst wieder ab";
			HolBot.tastenLos(mc);
			BlockPos b = p.blockPosition().below();
			if (p.onGround() && !leer(level, b) && b.getY() > o.getY()) {
				Sicht.durch(mc, p, b, 50F, b::equals);
			}
			return true;
		}
		for (int x = -4; x <= 4; x++) {
			for (int h = 4; h >= 1; h--) {
				BlockPos b = w(x, h, TURM_Z);
				if (!leer(level, b) && ziel(b)) {
					graben(mc, p, level, b);
					return true;
				}
			}
		}
		Sicht.loslassen(mc);
		return false;
	}

	// ------------------------------------------------------------------ Falltüren und Rüstungsständer

	private boolean tueren(Minecraft mc, LocalPlayer p, ClientLevel level) {
		was = "macht die Falltüren hin";
		for (int z = -3; z <= 3; z++) {
			BlockPos b = w(9, 1, z), wand = w(10, 1, z);
			BlockState s = level.getBlockState(b);
			boolean da = s.getBlock() instanceof TrapDoorBlock;
			if (da && s.getValue(TrapDoorBlock.OPEN) || lassen.contains(b) || !fest(level, wand)) {
				continue;
			}
			if (!da && (!leer(level, b) || !Werkbank.hat(p, x -> x.is(ItemTags.WOODEN_TRAPDOORS)))) {
				probleme.add("Falltür " + z);
				continue;
			}
			if (!da && !quelle(level, w(9, 0, z))) {
				continue; // ohne Wasser darunter braucht es keine
			}
			if (!ziel(b)) {
				continue;
			}
			// Auf die Wand dahinter klicken, untere Hälfte: dann hängt sie richtig herum. Danach einmal anklicken = auf.
			Vec3 v = da ? null : Vec3.atCenterOf(wand).add(-0.5, -0.3, 0);
			int zz = o.getZ() + z;
			if (!stehen(mc, p, level, b, e -> da ? sieht(level, p, e, b) != null : trifft(level, p, e, v, wand, Direction.WEST), q -> Math.abs(q.getZ() - zz) <= 1 && q.getX() < o.getX() + 9)) {
				return true;
			}
			Vec3 punkt = da ? sieht(level, p, p.getEyePosition(), b) : v;
			if (punkt == null || !da && !nimm(mc, p, x -> x.is(ItemTags.WOODEN_TRAPDOORS))) {
				return true;
			}
			boolean ruhe = Mensch.schauen(p, punkt, 26F);
			BlockHitResult h = Sicht.fadenkreuz(p);
			boolean gut = h != null && (da ? h.getBlockPos().equals(b) : h.getBlockPos().equals(wand) && h.getDirection() == Direction.WEST && h.getLocation().y - wand.getY() < 0.45);
			stabil = gut && ruhe ? stabil + 1 : 0;
			if (stabil >= 3) {
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
				stabil = 0;
				pause = Mensch.ticks(6, 10);
			}
			return true;
		}
		return false;
	}

	private boolean staender(Minecraft mc, LocalPlayer p, ClientLevel level) {
		was = "stellt Rüstungsständer auf";
		for (Bauplan.Extra e : plan.extras) {
			BlockPos b = o.offset(e.ort());
			if (!e.was().equals("ruestung") || lassen.contains(b) || stehtDa(level, b)) {
				continue;
			}
			if (!hat(p, Items.ARMOR_STAND)) {
				probleme.add("Rüstungsständer");
				return false;
			}
			if (!HolBot.frei(level, b) || !HolBot.frei(level, b.above()) || !ziel(b)) {
				continue;
			}
			// Der Ständer schaut dem entgegen, der ihn hinstellt: also von vorn, höchstens etwas schräg
			Vec3 v = Vec3.atBottomCenterOf(b);
			float soll = e.yaw() + 180;
			Predicate<Vec3> geht = a -> {
				Vec3 d = v.subtract(a);
				float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
				return d.horizontalDistance() > 1.1 && Math.abs(Mth.wrapDegrees(yaw - soll)) < (fehler.getOrDefault(b, 0) > 0 ? 65 : 20) && trifft(level, p, a, v, b.below(), Direction.UP);
			};
			if (!stehen(mc, p, level, b, geht, q -> true) || !nimm(mc, p, s -> s.is(Items.ARMOR_STAND))) {
				return true;
			}
			boolean ruhe = Mensch.schauen(p, v, 26F);
			BlockHitResult h = Sicht.fadenkreuz(p);
			stabil = ruhe && h != null && h.getBlockPos().equals(b.below()) && h.getDirection() == Direction.UP ? stabil + 1 : 0;
			if (stabil >= 4) { // der Server muss seinen Blick kennen
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
				stabil = 0;
				pause = 14;
			}
			return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ Handgriffe

	private static boolean drehen(LocalPlayer p, float yaw, float pitch) {
		Vec3 d = Vec3.directionFromRotation(pitch, yaw);
		return Mensch.schauen(p, p.getEyePosition().add(d.scale(3)), 40F) || p.getXRot() > 80F;
	}

	private static Vec3 auge(BlockPos s) {
		return Vec3.atBottomCenterOf(s).add(0, 1.62, 0);
	}

	/** Trifft er von dort diesen Punkt auf dieser Seite des Blocks? */
	private static boolean trifft(ClientLevel level, LocalPlayer p, Vec3 auge, Vec3 v, BlockPos b, Direction d) {
		if (auge.distanceTo(v) > p.blockInteractionRange() - 0.15) {
			return false;
		}
		BlockHitResult h = level.clip(new ClipContext(auge, v.subtract(d.getStepX() * 0.02, d.getStepY() * 0.02, d.getStepZ() * 0.02), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		return h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(b) && h.getDirection() == d;
	}

	/** Ein Punkt auf dem Block, den er von dort sieht und erreicht. */
	private static Vec3 sieht(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b) {
		var form = level.getBlockState(b).getShape(level, b);
		AABB k = form.isEmpty() ? new AABB(b) : form.bounds().move(b);
		for (double x : new double[] {0.5, 0.1, 0.9}) {
			for (double y : new double[] {0.5, 0.95, 0.05}) {
				for (double z : new double[] {0.5, 0.1, 0.9}) {
					Vec3 v = new Vec3(Mth.lerp(x, k.minX, k.maxX), Mth.lerp(y, k.minY, k.maxY), Mth.lerp(z, k.minZ, k.maxZ));
					if (auge.distanceTo(v) > p.blockInteractionRange() - 0.15) {
						continue;
					}
					BlockHitResult h = level.clip(new ClipContext(auge, v, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
					if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(b)) {
						return h.getLocation();
					}
				}
			}
		}
		return null;
	}

	/** Eine Fläche neben {@code b}, auf die er klicken muss, damit das Wasser genau dort hinein kommt. */
	private static Vec3 giessPunkt(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b) {
		Vec3 beste = null;
		double wert = -1;
		for (Direction d : Direction.values()) {
			BlockPos n = b.relative(d);
			if (leer(level, n) || !level.getFluidState(n).isEmpty() || Sicht.geht(level, n)) {
				continue;
			}
			for (double u : new double[] {0, 0.3, -0.3, 0.42}) {
				for (double v : new double[] {0, 0.3, -0.3}) {
					Vec3 q = Vec3.atCenterOf(n).add(d.getStepX() * -0.5 + (d.getAxis() == Direction.Axis.X ? 0 : v), d.getStepY() * -0.5 + (d.getAxis() == Direction.Axis.Y ? 0 : u),
							d.getStepZ() * -0.5 + (d.getAxis() == Direction.Axis.Z ? 0 : d.getAxis() == Direction.Axis.Y ? u : v));
					// Je gerader er auf die Fläche schaut, desto sicherer trifft er
					Vec3 k = q.subtract(auge).normalize();
					double g = k.x * d.getStepX() + k.y * d.getStepY() + k.z * d.getStepZ() - (Math.abs(u) + Math.abs(v)) * 0.2;
					if (g > wert && trifft(level, p, auge, q, n, d.getOpposite())) {
						beste = q;
						wert = g;
					}
				}
			}
		}
		return beste;
	}

	/**
	 * Hingehen, bis es von da aus geht. true = er steht ruhig und es geht von hier. {@code wo}: nur diese Plätze.
	 */
	private boolean stehen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b, Predicate<Vec3> geht, Predicate<BlockPos> wo) {
		if (!weg.isEmpty()) {
			laufen(mc, p, level);
			return false;
		}
		HolBot.tastenLos(mc);
		mc.options.keyShift.setDown(false);
		Set<BlockPos> nicht = nichtVon.getOrDefault(b, Set.of());
		if (p.onGround() && !nicht.contains(p.blockPosition()) && wo.test(p.blockPosition()) && geht.test(p.getEyePosition())) {
			return p.getDeltaMovement().horizontalDistance() < 0.03;
		}
		if (!p.onGround()) {
			return false;
		}
		if (!suchen(level, p, s -> !nicht.contains(s) && wo.test(s) && geht.test(auge(s)))) {
			log("{}: kein Platz mehr (er steht bei {})", b.subtract(o).toShortString(), p.position().subtract(Vec3.atLowerCornerOf(o)));
			nichtVon.remove(b);
			fehl(b);
			pause = 5;
		} else if (weg.isEmpty()) {
			nichtVonHier(p, b); // er steht schon da, aber von hier geht es doch nicht
		}
		return false;
	}

	private void graben(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b) {
		boolean unten = b.equals(p.blockPosition().below());
		if (stehen(mc, p, level, b, e -> sieht(level, p, e, b) != null, s -> !s.equals(b.above()) || unten && b.getX() == o.getX() + 8)) {
			int r = Sicht.durch(mc, p, b, 45F, b::equals);
			BlockHitResult h = Sicht.fadenkreuz(p);
			daneben = h != null && h.getBlockPos().equals(b) ? 0 : daneben + 1;
			if (r == Sicht.NICHT_ZU_SEHEN || daneben > 30) { // er zielt immer knapp daneben: von woanders
				log("{} geht von {} nicht ({})", b.subtract(o).toShortString(), p.blockPosition().subtract(o).toShortString(), h == null ? "-" : h.getBlockPos().subtract(o).toShortString());
				daneben = 0;
				nichtVonHier(p, b);
			}
		}
	}

	private void setzen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b, Predicate<ItemStack> was) {
		AABB k = new AABB(b);
		if (!stehen(mc, p, level, b, e -> {
			Griff.steht = true;
			boolean geht = Griff.setzbar(level, p, e, b);
			Griff.steht = false;
			return geht;
		}, s -> !s.equals(b) && !s.above().equals(b) && !(s.equals(p.blockPosition()) && k.intersects(p.getBoundingBox())))) {
			return;
		}
		if (hat(p, was) && !nimm(mc, p, was)) {
			return;
		}
		Griff.eilig = Griff.steht = true;
		int r = Griff.setzen(mc, p, b, was);
		Griff.eilig = Griff.steht = false;
		if (r == Griff.GEHT_NICHT) {
			log("{} setzen geht von {} nicht", b.subtract(o).toShortString(), p.blockPosition().subtract(o).toShortString());
			nichtVonHier(p, b);
		} else if (r == Griff.FEHLT && ++leerWeg > 60) { // beim Umräumen hängt der Stapel kurz am Mauszeiger
			leerWeg = 0;
			lassen.add(b);
			probleme.add("kein Block für " + b.subtract(o).toShortString());
		} else if (r != Griff.FEHLT) {
			leerWeg = 0;
		}
	}

	private void giessen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b, Predicate<ItemStack> eimer) {
		if (stehen(mc, p, level, b, e -> giessPunkt(level, p, e, b) != null, s -> true)) {
			Vec3 v = giessPunkt(level, p, p.getEyePosition(), b);
			if (v != null) {
				ausgiessen(mc, p, b, v, eimer);
			}
		}
	}

	private void ausgiessen(Minecraft mc, LocalPlayer p, BlockPos b, Vec3 v, Predicate<ItemStack> eimer) {
		HolBot.tastenLos(mc);
		if (!nimm(mc, p, eimer)) {
			return;
		}
		boolean ruhe = Mensch.schauen(p, v, 26F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		stabil = ruhe && h != null && h.getBlockPos().relative(h.getDirection()).equals(b) ? stabil + 1 : 0;
		daneben = stabil > 0 ? 0 : daneben + 1;
		if (daneben > 40) {
			log("{} gießen geht von {} nicht ({}, Ziel {})", b.subtract(o).toShortString(), p.blockPosition().subtract(o).toShortString(), h == null ? "-" : h.getBlockPos().subtract(o).toShortString() + " " + h.getDirection(), v.subtract(Vec3.atLowerCornerOf(o)));
			daneben = 0;
			nichtVonHier(p, b);
		}
		if (stabil >= 2) {
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
			p.swing(InteractionHand.MAIN_HAND);
			stabil = 0;
			if (b.equals(gegossen) && ++gegossenOft > 4) {
				log("{} gießen von {} bringt nichts", b.subtract(o).toShortString(), p.blockPosition().subtract(o).toShortString());
				gegossenOft = 0;
				nichtVonHier(p, b);
			} else if (!b.equals(gegossen)) {
				gegossen = b.immutable();
				gegossenOft = 0;
			}
			pause = Mensch.ticks(8, 13);
		}
	}

	/** Eine Stelle, an der er dieses Wasser sieht: von der Kante aus oft nur das hintere Stück. */
	private static Vec3 wasserPunkt(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b) {
		for (double u : new double[] {0, 0.25, -0.25, 0.42, -0.42}) {
			for (double w : new double[] {0, 0.3, -0.3}) {
				Vec3 v = Vec3.atCenterOf(b).add(u, 0.3, w);
				Vec3 d = v.subtract(auge);
				if (d.length() > p.blockInteractionRange() - 0.2) {
					continue;
				}
				BlockHitResult h = level.clip(new ClipContext(auge, auge.add(d.scale(1.05)), ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
				if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(b)) {
					return v;
				}
			}
		}
		return null;
	}

	private void schoepfen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos b) {
		if (!stehen(mc, p, level, b, e -> wasserPunkt(level, p, e, b) != null, s -> true)) {
			return;
		}
		if (!nimm(mc, p, s -> s.is(Items.BUCKET))) {
			return;
		}
		Vec3 a = p.getEyePosition(), punkt = wasserPunkt(level, p, a, b);
		if (punkt == null) {
			return;
		}
		boolean ruhe = Mensch.schauen(p, punkt, 26F);
		BlockHitResult h = level.clip(new ClipContext(a, a.add(p.getViewVector(1F).scale(p.blockInteractionRange())), ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
		stabil = ruhe && h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(b) ? stabil + 1 : 0;
		if (stabil >= 2) {
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
			p.swing(InteractionHand.MAIN_HAND);
			stabil = 0;
			zielTicks = 0; // an derselben Stelle darf er oft schöpfen
			pause = Mensch.ticks(10, 15); // so lange braucht die Stelle, bis sie wieder voll ist
		}
	}

	// ------------------------------------------------------------------ Laufen

	private static boolean begehbar(ClientLevel level, BlockPos b) {
		return HolBot.frei(level, b) && HolBot.frei(level, b.above()) && !Graben.offen(level, b.below());
	}

	private boolean schacht(BlockPos b) {
		return b.getX() == o.getX() + 9 && Math.abs(b.getZ() - o.getZ()) <= 3 && b.getY() <= o.getY() + 1;
	}

	/** Den nächsten passenden Platz suchen und den Weg dahin merken. false = es gibt keinen. */
	private boolean suchen(ClientLevel level, LocalPlayer p, Predicate<BlockPos> passt) {
		BlockPos start = p.blockPosition();
		if (!HolBot.frei(level, start) || Graben.offen(level, start.below())) {
			BlockPos s = start; // er steht auf einer Kante oder Stufe
			start = Direction.Plane.HORIZONTAL.stream().map(s::relative).filter(n -> begehbar(level, n) && !schacht(n)).min(Comparator.comparingDouble(n -> p.position().distanceToSqr(Vec3.atBottomCenterOf(n)))).orElse(HolBot.frei(level, s) ? s : s.above());
		}
		boolean unten = schacht(start);
		LinkedHashMap<BlockPos, BlockPos> da = new LinkedHashMap<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		da.put(start, start);
		q.add(start);
		while (!q.isEmpty() && da.size() < 5000) {
			BlockPos b = q.poll();
			if (passt.test(b)) {
				weg = new ArrayList<>();
				for (BlockPos x = b; !da.get(x).equals(x); x = da.get(x)) {
					weg.add(x);
				}
				Collections.reverse(weg);
				if (!start.equals(p.blockPosition())) {
					weg.add(0, start);
				} else if (weg.isEmpty() && Math.hypot(p.getX() - b.getX() - 0.5, p.getZ() - b.getZ() - 0.5) > 0.27) {
					weg.add(b); // genau in die Mitte
				}
				hin = b;
				steht = 0;
				return true;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = b.relative(d);
				if (Math.abs(n.getX() - o.getX()) > plan.bisX + 1 || Math.abs(n.getZ() - o.getZ()) > plan.bisZ + 1) {
					continue;
				}
				BlockPos z = null;
				if (begehbar(level, n)) {
					z = n;
				} else if (begehbar(level, n.above()) && HolBot.frei(level, b.above(2))) {
					z = n.above();
				} else if (HolBot.frei(level, n) && HolBot.frei(level, n.above())) {
					for (int i = 1; i <= 3 && z == null && HolBot.frei(level, n.below(i)); i++) {
						z = begehbar(level, n.below(i)) ? n.below(i) : null;
					}
				}
				if (z != null && !da.containsKey(z) && (unten || !schacht(z))) {
					da.put(z, b);
					q.add(z);
				}
			}
		}
		return false;
	}

	private void laufen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		BlockPos n = weg.get(0);
		boolean amSchacht = p.getX() > o.getX() + 6.8 && Math.abs(p.getZ() - o.getZ() - 0.5) < 6.5;
		// Auf ebener Strecke geradeaus statt im Zickzack, neben dem Schacht aber genau von Feld zu Feld
		int weit = 0;
		for (int i = 1; i < Math.min(9, weg.size()) && weg.get(i).getY() == p.getBlockY() && n.getY() == p.getBlockY() && !amSchacht && weg.get(i).getX() < o.getX() + 7; i++) {
			if (geradeaus(level, p.position(), Vec3.atBottomCenterOf(weg.get(i)))) {
				weit = i;
			}
		}
		for (int i = 0; i < weit; i++) {
			weg.remove(0);
		}
		n = weg.get(0);
		Vec3 z = Vec3.atBottomCenterOf(n);
		double d = Math.hypot(p.getX() - z.x, p.getZ() - z.z);
		boolean letzter = weg.size() == 1;
		if (d < 0.25 && Math.abs(p.getY() - n.getY()) < 0.6 && p.onGround()) {
			weg.remove(0);
			steht = 0;
			if (weg.isEmpty()) {
				HolBot.tastenLos(mc);
				mc.options.keyShift.setDown(false);
				pause = 2;
			}
			return;
		}
		steht = letzte.distanceToSqr(p.position()) < 0.0009 ? steht + 1 : Math.max(0, steht - 1);
		letzte = p.position();
		if (steht > 40) {
			weg.clear();
			steht = 0;
			HolBot.tastenLos(mc);
			mc.options.keyShift.setDown(false);
			if (ziel != null && hin != null) {
				nichtVon.computeIfAbsent(ziel, x -> new HashSet<>()).add(hin);
			}
			return;
		}
		HolBot.gehe(mc, p, z, n.getY() > p.getY() + 0.6);
		if (amSchacht || letzter && d < 1.2) {
			mc.options.keySprint.setDown(false);
			if (d < 0.6) {
				mc.options.keyUp.setDown(mc.options.keyUp.isDown() && p.tickCount % 3 == 0);
			}
		}
		if (n.getY() <= p.getY() + 0.6) {
			mc.options.keyJump.setDown(false);
		}
		// Neben dem Schacht schleicht er, dann fällt er nicht hinein (hinunter auf die nächste Stufe geht das nicht)
		mc.options.keyShift.setDown(amSchacht && n.getY() >= p.getY() - 0.1 && p.onGround());
	}

	private boolean geradeaus(ClientLevel level, Vec3 a, Vec3 b) {
		double l = a.distanceTo(b);
		int y = Mth.floor(a.y + 0.01);
		for (double t = 0; t <= l; t += 0.25) {
			Vec3 v = a.lerp(b, t / Math.max(0.01, l));
			for (int e = 0; e < 4; e++) {
				if (!begehbar(level, BlockPos.containing(v.x + (e < 2 ? 0.32 : -0.32), y, v.z + ((e & 1) == 0 ? 0.32 : -0.32)))) {
					return false;
				}
			}
		}
		return true;
	}
}
