package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.znerol.survivalhelfer.SurvivalHelfer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LoadState;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaThread;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.Bit32Lib;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.StringLib;
import org.luaj.vm2.lib.TableLib;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.jse.JseBaseLib;
import org.luaj.vm2.lib.jse.JseMathLib;

/**
 * Der Skript-Motor: lädt Lua-Skripte aus config/survivalhelfer/skripte,
 * lädt sie neu, wenn sich eine Datei ändert, und ruft sie bei Ereignissen auf.
 * Skripte sind eingesperrt: kein Zugriff auf Dateien, Internet oder Java.
 */
public final class Skripte {
	private static final Set<String> EREIGNISSE = Set.of(
			"tick", "sekunde", "item_bekommen", "item_verloren", "leben", "hunger", "block_abgebaut", "mob_nah");
	private static final String[] BEISPIELE = {"diamant_jubel.lua", "befehle.lua"};
	private static final long LADEN_MS = 500;
	private static final long AUFRUF_MS = 50;

	/** Ein geladenes Skript. */
	public static final class Skript {
		public final String name;
		public String beschreibung = "";
		public String fehler;
		private Globals globals;
		private final Map<String, List<LuaValue>> ereignisse = new HashMap<>();
		private final Map<String, LuaValue> befehle = new LinkedHashMap<>();
		private final List<Spaeter> spaeter = new ArrayList<>();
		private final Map<Integer, LuaValue> tasten = new HashMap<>();

		Skript(String name) {
			this.name = name;
		}

		public boolean an() {
			return !Einstellungen.skriptAus(name);
		}

		boolean laeuft() {
			return globals != null && fehler == null && an();
		}

		void stoppen() {
			globals = null;
			ereignisse.clear();
			befehle.clear();
			spaeter.clear();
			tasten.clear();
		}
	}

	private record Spaeter(long tick, LuaValue funktion) {
	}

	/** Wird geworfen, wenn ein Skript zu lange braucht. Ist ein Error, damit pcall es nicht abfangen kann. */
	private static final class Zeitlimit extends Error {
		Zeitlimit() {
			super("Skript braucht zu lange (Endlosschleife?)", null, false, false);
		}
	}

	private static final List<Skript> SKRIPTE = new ArrayList<>();
	private static String signatur = "";
	private static long ende;
	private static long ticks;
	private static Map<String, Integer> inventarVorher;
	private static float lebenVorher = -1;
	private static int hungerVorher = -1;

	private Skripte() {
	}

	public static List<Skript> alle() {
		return SKRIPTE;
	}

	public static Path ordner() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer").resolve("skripte");
	}

	// ------------------------------------------------------------------ Laden

	/** Beim Start: Ordner anlegen (mit Beispielen beim ersten Mal) und alles laden. */
	public static void start() {
		Path ordner = ordner();
		try {
			if (!Files.isDirectory(ordner)) {
				Files.createDirectories(ordner);
				for (String beispiel : BEISPIELE) {
					kopieren(beispiel, ordner.resolve(beispiel));
				}
			}
			kopieren("ANLEITUNG.md", ordner.resolve("ANLEITUNG.md"));
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte den Skript-Ordner nicht anlegen", e);
		}
		neuLaden(false);
	}

	private static void kopieren(String name, Path ziel) throws IOException {
		try (InputStream in = Skripte.class.getResourceAsStream("/assets/survivalhelfer/skripte/" + name)) {
			if (in != null) {
				Files.write(ziel, in.readAllBytes());
			}
		}
	}

	// ------------------------------------------------------------------ Skripte von der KI

	/** Am Ende der Beschreibung steht das bei Skripten, die die KI geschrieben hat. */
	static final String KI_MARKE = "(von der KI)";

	/** Die Anleitung für Skripte (für die KI). */
	static String anleitung() {
		try (InputStream in = Skripte.class.getResourceAsStream("/assets/survivalhelfer/skripte/ANLEITUNG.md")) {
			return in == null ? "Anleitung fehlt." : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			return "Anleitung fehlt.";
		}
	}

	static String dateiName(String name) {
		String n = name.toLowerCase(Locale.ROOT).strip().replace(".lua", "")
				.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
				.replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
		if (n.length() > 32) {
			n = n.substring(0, 32);
		}
		return n.isEmpty() ? "ki_skript" : n;
	}

	static boolean vonKi(Path datei) {
		try {
			return beschreibung(Files.readString(datei, StandardCharsets.UTF_8)).endsWith(KI_MARKE);
		} catch (IOException e) {
			return false;
		}
	}

	/**
	 * Speichert ein Skript der KI, lädt alle Skripte neu und sagt, ob es läuft oder welcher Fehler drin ist.
	 * Eigene Skripte von dir überschreibt die KI nie. Läuft im Spiel-Thread.
	 */
	static String vonKiSpeichern(String name, String beschreibung, String code) {
		String n = dateiName(name);
		Path datei = ordner().resolve(n + ".lua");
		if (Files.exists(datei) && !vonKi(datei)) {
			n = dateiName(n + "_ki");
			datei = ordner().resolve(n + ".lua");
			if (Files.exists(datei) && !vonKi(datei)) {
				return "Es gibt schon ein eigenes Skript mit diesem Namen. Nimm einen anderen Namen.";
			}
		}
		// Code-Zäune (```lua … ```) entfernen, die KIs oft drumherum schreiben
		String c = code.strip();
		if (c.startsWith("```")) {
			c = c.replaceFirst("^```[a-zA-Z]*\\s*", "");
			int ende = c.lastIndexOf("```");
			if (ende >= 0) {
				c = c.substring(0, ende);
			}
		}
		if (c.isBlank()) {
			return "Kein Code bekommen. Schick den kompletten Lua-Code im Feld code.";
		}
		String b = beschreibung.strip().replace('\n', ' ');
		if (b.isEmpty()) {
			b = n;
		}
		String text = "-- " + b + " " + KI_MARKE + "\n" + c.strip() + "\n";
		try {
			Files.createDirectories(ordner());
			Files.writeString(datei, text, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return "Konnte die Datei nicht speichern: " + e.getMessage();
		}
		if (Einstellungen.skriptAus(n)) {
			Einstellungen.skriptUmschalten(n);
		}
		neuLaden(false);
		for (Skript s : SKRIPTE) {
			if (s.name.equals(n)) {
				if (s.fehler != null) {
					nachricht(Component.literal("[KI] Skript " + n + ".lua hat einen Fehler: " + s.fehler).withStyle(ChatFormatting.RED));
					return "Skript " + n + ".lua gespeichert, aber es hat einen FEHLER und ist gestoppt: " + s.fehler
							+ " (Zeile 1 ist die Beschreibung, dein Code beginnt in Zeile 2.) Verbessere den Code und rufe skript_schreiben nochmal mit demselben Namen auf.";
				}
				List<String> b2 = new ArrayList<>();
				for (String bf : s.befehle.keySet()) {
					b2.add("!" + bf);
				}
				nachricht(Component.literal("[KI] Skript " + n + ".lua geschrieben und gestartet"
						+ (b2.isEmpty() ? "." : ". Befehle: " + String.join(", ", b2))).withStyle(ChatFormatting.GREEN));
				return "Skript " + n + ".lua läuft." + (b2.isEmpty() ? "" : " Chat-Befehle: " + String.join(", ", b2));
			}
		}
		return "Skript gespeichert, aber nicht gefunden.";
	}

	/** Löscht ein Skript, das die KI geschrieben hat. Eigene Skripte nicht. */
	static String vonKiLoeschen(String name) {
		Path datei = ordner().resolve(dateiName(name) + ".lua");
		if (!Files.exists(datei)) {
			return "Dieses Skript gibt es nicht.";
		}
		if (!vonKi(datei)) {
			return "Das ist ein eigenes Skript des Spielers, das lösche ich nicht.";
		}
		try {
			Files.delete(datei);
		} catch (IOException e) {
			return "Konnte es nicht löschen: " + e.getMessage();
		}
		neuLaden(false);
		nachricht(Component.literal("[KI] Skript " + dateiName(name) + ".lua gelöscht.").withStyle(ChatFormatting.GRAY));
		return "Skript gelöscht.";
	}

	/** Kurze Liste aller Skripte für die KI. */
	static String uebersicht() {
		List<String> teile = new ArrayList<>();
		for (Skript s : SKRIPTE) {
			teile.add(s.name + (s.an() ? "" : " (aus)") + (s.fehler != null ? " (Fehler)" : "")
					+ (s.beschreibung.endsWith(KI_MARKE) ? " [von dir]" : ""));
		}
		return teile.isEmpty() ? "keine" : String.join(", ", teile);
	}

	private static List<Path> dateien() {
		List<Path> liste = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(ordner(), "*.lua")) {
			for (Path p : stream) {
				if (Files.isRegularFile(p)) {
					liste.add(p);
				}
			}
		} catch (IOException e) {
			// Ordner fehlt: dann gibt es eben keine Skripte
		}
		liste.sort(null);
		return liste;
	}

	private static String signaturBerechnen(List<Path> dateien) {
		StringBuilder sb = new StringBuilder();
		for (Path p : dateien) {
			try {
				sb.append(p.getFileName()).append(':').append(Files.getLastModifiedTime(p).toMillis())
						.append(':').append(Files.size(p)).append(';');
			} catch (IOException e) {
				sb.append(p.getFileName()).append(":?;");
			}
		}
		return sb.toString();
	}

	/** Lädt alle Skripte neu. Mit {@code melden} steht es auch im Chat. */
	public static void neuLaden(boolean melden) {
		for (Skript s : SKRIPTE) {
			s.stoppen();
		}
		SKRIPTE.clear();
		List<Path> dateien = dateien();
		signatur = signaturBerechnen(dateien);
		int fehler = 0;
		for (Path datei : dateien) {
			String name = datei.getFileName().toString();
			name = name.substring(0, name.length() - 4);
			Skript s = new Skript(name);
			SKRIPTE.add(s);
			String text;
			try {
				text = Files.readString(datei, StandardCharsets.UTF_8);
			} catch (IOException e) {
				s.fehler = "Datei lässt sich nicht lesen";
				fehler++;
				continue;
			}
			s.beschreibung = beschreibung(text);
			if (s.an()) {
				try {
					starten(s, text);
				} catch (RuntimeException | StackOverflowError e) {
					// Ein kaputtes Skript darf nie das Spiel abstürzen lassen
					kaputt(s, e.toString());
				}
				if (s.fehler != null) {
					fehler++;
				}
			}
		}
		if (melden) {
			nachricht(Component.literal("[Skripte] ").withStyle(ChatFormatting.AQUA)
					.append(Component.literal(SKRIPTE.size() + " geladen"
							+ (fehler > 0 ? ", " + fehler + " mit Fehler (siehe Menü)" : "")).withStyle(ChatFormatting.GRAY)));
		}
	}

	private static String beschreibung(String text) {
		for (String zeile : text.split("\n", 6)) {
			String z = zeile.strip();
			if (z.startsWith("--")) {
				return z.substring(2).strip();
			}
			if (!z.isEmpty()) {
				break;
			}
		}
		return "";
	}

	/** Schaltet ein Skript an oder aus (bleibt gespeichert). */
	public static void umschalten(Skript s) {
		Einstellungen.skriptUmschalten(s.name);
		if (s.an()) {
			neuLaden(false);
		} else {
			s.stoppen();
		}
	}

	private static void starten(Skript s, String text) {
		Globals g = new Globals();
		g.load(new JseBaseLib());
		g.load(new PackageLib());
		g.load(new Bit32Lib());
		g.load(new TableLib());
		g.load(new StringLib());
		g.load(new JseMathLib());
		g.load(new DebugLib());
		LoadState.install(g);
		LuaC.install(g);
		// Alles weg, womit ein Skript an Dateien oder fremden Code käme
		for (String weg : new String[] {"debug", "dofile", "loadfile", "load", "loadstring", "require", "package", "collectgarbage"}) {
			g.set(weg, LuaValue.NIL);
		}

		// Zeitwächter: alle 1000 Befehle wird geprüft, ob das Skript zu lange braucht
		LuaThread.State zustand = g.running.state;
		zustand.hookfunc = new VarArgFunction() {
			@Override
			public Varargs invoke(Varargs args) {
				if (System.nanoTime() > ende) {
					throw new Zeitlimit();
				}
				return NONE;
			}
		};
		zustand.hookcount = 1000;

		s.globals = g;
		Api.einbauen(s, g);
		try {
			LuaValue chunk = g.load(text, "@" + s.name + ".lua");
			aufrufen(s, chunk, LuaValue.NONE, LADEN_MS);
		} catch (LuaError e) {
			kaputt(s, e.getMessage());
		}
	}

	private static final Set<Integer> GEDRUECKT = new java.util.HashSet<>();

	/** Vom Tastatur-Mixin: eine Taste wurde gedrückt (ohne offenes Fenster). */
	public static void tasteGedrueckt(int code) {
		GEDRUECKT.add(code);
	}

	private static void tastenPruefen(Minecraft mc) {
		if (GEDRUECKT.isEmpty()) {
			return;
		}
		List<Integer> codes = List.copyOf(GEDRUECKT);
		GEDRUECKT.clear();
		if (mc.gui.screen() != null) {
			return;
		}
		for (Skript s : List.copyOf(SKRIPTE)) {
			if (!s.laeuft() || s.tasten.isEmpty()) {
				continue;
			}
			for (int code : codes) {
				LuaValue funktion = s.tasten.get(code);
				if (funktion != null) {
					aufrufen(s, funktion, LuaValue.NONE, AUFRUF_MS);
				}
			}
		}
	}

	/** Rechtsklick wie mit der Maus: auf den angeschauten Block, sonst das Item benutzen. Nie ein Angriff. */
	private static boolean benutzen() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null) {
			return false;
		}
		if (mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
			InteractionResult r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, b);
			if (r.consumesAction()) {
				p.swing(InteractionHand.MAIN_HAND);
				return true;
			}
		}
		InteractionResult r = mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		if (r.consumesAction()) {
			p.swing(InteractionHand.MAIN_HAND);
		}
		return r.consumesAction();
	}

	/** Ruft eine Lua-Funktion mit Zeitlimit auf. Bei einem Fehler wird das Skript gestoppt. */
	static Varargs aufrufen(Skript s, LuaValue funktion, Varargs args, long limitMs) {
		if (s.globals == null || s.fehler != null) {
			return LuaValue.NONE;
		}
		s.globals.running.state.bytecodes = 0;
		ende = System.nanoTime() + limitMs * 1_000_000L;
		try {
			return funktion.invoke(args);
		} catch (Zeitlimit e) {
			kaputt(s, e.getMessage());
		} catch (LuaError e) {
			kaputt(s, e.getMessage());
		} catch (StackOverflowError e) {
			kaputt(s, "Zu tiefe Verschachtelung (ruft sich eine Funktion endlos selbst auf?)");
		} catch (RuntimeException e) {
			kaputt(s, e.toString());
		}
		return LuaValue.NONE;
	}

	private static void kaputt(Skript s, String meldung) {
		String text = meldung == null ? "Unbekannter Fehler" : meldung;
		// Nur die eigentliche Meldung, ohne "stack traceback" und Sonderzeichen
		int spur = text.indexOf("stack traceback");
		if (spur >= 0) {
			text = text.substring(0, spur);
		}
		text = text.replace('\t', ' ').replace('\n', ' ').strip();
		if (text.startsWith("@")) {
			text = text.substring(1);
		}
		if (text.length() > 240) {
			text = text.substring(0, 240) + " …";
		}
		s.fehler = text;
		s.stoppen();
		nachricht(Component.literal("[" + s.name + "] ").withStyle(ChatFormatting.RED)
				.append(Component.literal(text).withStyle(ChatFormatting.GRAY)));
	}

	// ------------------------------------------------------------------ Ereignisse

	/** Jeden Tick aufrufen. Lädt bei Änderungen neu und verteilt Ereignisse (nur in der eigenen Welt). */
	public static void tick(Minecraft mc, boolean eigeneWelt) {
		ticks++;
		if (ticks % 40 == 0) {
			String neu = signaturBerechnen(dateien());
			if (!neu.equals(signatur)) {
				neuLaden(true);
			}
		}

		LocalPlayer player = mc.player;
		if (!eigeneWelt || player == null) {
			GEDRUECKT.clear();
			inventarVorher = null;
			lebenVorher = -1;
			hungerVorher = -1;
			return;
		}

		ausloesen("tick");
		if (ticks % 20 == 0) {
			ausloesen("sekunde");
		}

		// Später-Aufgaben
		for (Skript s : List.copyOf(SKRIPTE)) {
			if (!s.laeuft() || s.spaeter.isEmpty()) {
				continue;
			}
			List<Spaeter> faellig = new ArrayList<>();
			for (Iterator<Spaeter> it = s.spaeter.iterator(); it.hasNext(); ) {
				Spaeter sp = it.next();
				if (sp.tick() <= ticks) {
					faellig.add(sp);
					it.remove();
				}
			}
			for (Spaeter sp : faellig) {
				aufrufen(s, sp.funktion(), LuaValue.NONE, AUFRUF_MS);
			}
		}

		// Makro-Tasten: taste("x", function() ... end), nur ohne offenes Fenster
		tastenPruefen(mc);

		// Leben und Hunger
		float leben = player.getHealth();
		if (lebenVorher >= 0 && leben != lebenVorher) {
			ausloesen("leben", LuaValue.valueOf(leben), LuaValue.valueOf(lebenVorher));
		}
		lebenVorher = leben;
		int hunger = player.getFoodData().getFoodLevel();
		if (hungerVorher >= 0 && hunger != hungerVorher) {
			ausloesen("hunger", LuaValue.valueOf(hunger), LuaValue.valueOf(hungerVorher));
		}
		hungerVorher = hunger;

		// Inventar: nur vergleichen, wenn kein Fenster offen ist (sonst zählt das Item an der Maus nicht mit)
		if (mc.gui.screen() == null) {
			Map<String, Integer> jetzt = inventarZaehlen(player.getInventory());
			if (inventarVorher != null) {
				for (Map.Entry<String, Integer> e : jetzt.entrySet()) {
					int vorher = inventarVorher.getOrDefault(e.getKey(), 0);
					if (e.getValue() > vorher) {
						ausloesen("item_bekommen", LuaValue.valueOf(e.getKey()), LuaValue.valueOf(e.getValue() - vorher));
					}
				}
				for (Map.Entry<String, Integer> e : inventarVorher.entrySet()) {
					int nachher = jetzt.getOrDefault(e.getKey(), 0);
					if (nachher < e.getValue()) {
						ausloesen("item_verloren", LuaValue.valueOf(e.getKey()), LuaValue.valueOf(e.getValue() - nachher));
					}
				}
			}
			inventarVorher = jetzt;
		}
	}

	private static Map<String, Integer> inventarZaehlen(Inventory inv) {
		Map<String, Integer> zaehler = new HashMap<>();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (!stack.isEmpty()) {
				zaehler.merge(itemName(stack), stack.getCount(), Integer::sum);
			}
		}
		return zaehler;
	}

	/** Hat ein laufendes Skript dieses Ereignis? */
	public static boolean hatEreignis(String ereignis) {
		for (Skript s : SKRIPTE) {
			if (s.laeuft() && s.ereignisse.containsKey(ereignis)) {
				return true;
			}
		}
		return false;
	}

	/** Ein ausgewählter Mob ist in den Warn-Abstand gekommen (vom Mob-Radar). */
	public static void mobNah(String mob, int abstand) {
		ausloesen("mob_nah", LuaValue.valueOf(mob), LuaValue.valueOf(abstand));
	}

	/** Ein Block wurde abgebaut (von Fabric gemeldet). */
	public static void blockAbgebaut(BlockPos pos, BlockState state) {
		if (Minecraft.getInstance().getSingleplayerServer() == null) {
			return;
		}
		ausloesen("block_abgebaut", LuaValue.valueOf(kurz(BuiltInRegistries.BLOCK.getKey(state.getBlock()))),
				LuaValue.valueOf(pos.getX()), LuaValue.valueOf(pos.getY()), LuaValue.valueOf(pos.getZ()));
	}

	private static void ausloesen(String ereignis, LuaValue... args) {
		Varargs werte = LuaValue.varargsOf(args);
		for (Skript s : List.copyOf(SKRIPTE)) {
			if (!s.laeuft()) {
				continue;
			}
			List<LuaValue> funktionen = s.ereignisse.get(ereignis);
			if (funktionen == null) {
				continue;
			}
			for (LuaValue f : List.copyOf(funktionen)) {
				aufrufen(s, f, werte, AUFRUF_MS);
			}
		}
	}

	/**
	 * Chat-Nachricht vor dem Senden. Gibt false zurück, wenn ein Skript-Befehl (!name) sie übernommen hat.
	 */
	public static boolean chat(String nachricht) {
		if (!nachricht.startsWith("!") || Minecraft.getInstance().getSingleplayerServer() == null) {
			return true;
		}
		String rest = nachricht.substring(1).strip();
		String name = rest.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
		String text = rest.length() > name.length() ? rest.substring(name.length()).strip() : "";
		if (name.isEmpty()) {
			return true;
		}
		if (name.equals("skripte")) {
			List<String> namen = new ArrayList<>();
			for (Skript s : SKRIPTE) {
				if (s.laeuft()) {
					for (String b : s.befehle.keySet()) {
						namen.add("!" + b);
					}
				}
			}
			nachricht(Component.literal("[Skripte] ").withStyle(ChatFormatting.AQUA).append(Component.literal(
					namen.isEmpty() ? "Keine Befehle." : "Befehle: " + String.join(", ", namen)).withStyle(ChatFormatting.GRAY)));
			return false;
		}
		for (Skript s : List.copyOf(SKRIPTE)) {
			LuaValue f = s.laeuft() ? s.befehle.get(name) : null;
			if (f != null) {
				LuaTable woerter = new LuaTable();
				if (!text.isEmpty()) {
					String[] teile = text.split("\\s+");
					for (int i = 0; i < teile.length; i++) {
						woerter.set(i + 1, LuaValue.valueOf(teile[i]));
					}
				}
				aufrufen(s, f, LuaValue.varargsOf(LuaValue.valueOf(text), woerter), AUFRUF_MS);
				return false;
			}
		}
		nachricht(Component.literal("Kein Skript hat den Befehl !" + name + ". Tipp: !skripte").withStyle(ChatFormatting.GRAY));
		return false;
	}

	// ------------------------------------------------------------------ Hilfen

	static String itemName(ItemStack stack) {
		return kurz(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	private static String kurz(Identifier id) {
		return id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
	}

	static void nachricht(Component text) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			player.sendSystemMessage(text);
		}
	}

	// ------------------------------------------------------------------ Was Skripte aufrufen können

	/** Die Befehle, die ein Skript benutzen darf. */
	private static final class Api {
		private Api() {
		}

		static void einbauen(Skript s, Globals g) {
			g.set("wenn", f(args -> {
				String ereignis = args.checkjstring(1);
				LuaValue funktion = args.checkfunction(2);
				if (!EREIGNISSE.contains(ereignis)) {
					throw new LuaError("Unbekanntes Ereignis \"" + ereignis + "\". Es gibt: " + String.join(", ", EREIGNISSE));
				}
				s.ereignisse.computeIfAbsent(ereignis, k -> new ArrayList<>()).add(funktion);
				return LuaValue.NONE;
			}));
			g.set("befehl", f(args -> {
				String name = args.checkjstring(1).toLowerCase(Locale.ROOT).strip();
				if (name.isEmpty() || name.contains(" ")) {
					throw new LuaError("Befehlsname darf nicht leer sein und keine Leerzeichen haben");
				}
				s.befehle.put(name, args.checkfunction(2));
				return LuaValue.NONE;
			}));
			g.set("taste", f(args -> {
				String name = args.checkjstring(1).toLowerCase(Locale.ROOT).strip();
				InputConstants.Key key;
				try {
					key = InputConstants.getKey("key.keyboard." + name);
				} catch (IllegalArgumentException e) {
					key = null;
				}
				if (key == null || key.getType() != InputConstants.Type.KEYSYM || key.getValue() < 0) {
					throw new LuaError("Unbekannte Taste: " + name + " (Beispiele: \"x\", \"g\", \"f6\", \"keypad.1\")");
				}
				s.tasten.put(key.getValue(), args.checkfunction(2));
				return LuaValue.NONE;
			}));
			g.set("benutzen", f(args -> LuaValue.valueOf(benutzen())));
			g.set("spaeter", f(args -> {
				double sekunden = args.checkdouble(1);
				LuaValue funktion = args.checkfunction(2);
				if (s.spaeter.size() >= 1000) {
					throw new LuaError("Zu viele spaeter()-Aufgaben auf einmal");
				}
				s.spaeter.add(new Spaeter(ticks + Math.max(1, Math.round(sekunden * 20)), funktion));
				return LuaValue.NONE;
			}));
			g.set("nachricht", f(args -> {
				nachricht(Component.literal("[" + s.name + "] ").withStyle(ChatFormatting.AQUA)
						.append(Component.literal(text(args)).withStyle(ChatFormatting.WHITE)));
				return LuaValue.NONE;
			}));
			g.set("print", g.get("nachricht"));
			g.set("anzeige", f(args -> {
				LocalPlayer player = Minecraft.getInstance().player;
				if (player != null) {
					player.sendOverlayMessage(Component.literal(text(args)));
				}
				return LuaValue.NONE;
			}));
			g.set("ton", f(args -> {
				float hoehe = (float) Math.max(0.5, Math.min(2.0, args.optdouble(1, 1.0)));
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, hoehe));
				return LuaValue.NONE;
			}));
			g.set("spieler", f(args -> {
				Minecraft mc = Minecraft.getInstance();
				LocalPlayer p = mc.player;
				if (p == null || mc.level == null) {
					return LuaValue.NIL;
				}
				BlockPos pos = p.blockPosition();
				LuaTable t = new LuaTable();
				t.set("x", pos.getX());
				t.set("y", pos.getY());
				t.set("z", pos.getZ());
				t.set("leben", p.getHealth());
				t.set("max_leben", p.getMaxHealth());
				t.set("hunger", p.getFoodData().getFoodLevel());
				t.set("richtung", HelferHud.richtungName(p.getYRot()));
				t.set("dimension", mc.level.dimension().identifier().getPath());
				t.set("name", p.getName().getString());
				return t;
			}));
			g.set("inventar", f(args -> {
				LocalPlayer p = Minecraft.getInstance().player;
				LuaTable liste = new LuaTable();
				if (p == null) {
					return liste;
				}
				Inventory inv = p.getInventory();
				int n = 1;
				for (int i = 0; i < 36; i++) {
					ItemStack stack = inv.getItem(i);
					if (!stack.isEmpty()) {
						LuaTable e = new LuaTable();
						e.set("slot", i + 1);
						e.set("item", itemName(stack));
						e.set("anzahl", stack.getCount());
						liste.set(n++, e);
					}
				}
				return liste;
			}));
			g.set("auswahl", f(args -> {
				LocalPlayer p = Minecraft.getInstance().player;
				return p == null ? LuaValue.NIL : LuaValue.valueOf(p.getInventory().getSelectedSlot() + 1);
			}));
			g.set("waehle_slot", f(args -> {
				int slot = args.checkint(1);
				LocalPlayer p = Minecraft.getInstance().player;
				if (slot < 1 || slot > Inventory.SELECTION_SIZE) {
					throw new LuaError("Slot muss zwischen 1 und 9 sein");
				}
				if (p != null) {
					p.getInventory().setSelectedSlot(slot - 1);
				}
				return LuaValue.NONE;
			}));
			g.set("nimm_in_hand", f(args -> LuaValue.valueOf(nimmInHand(args.checkjstring(1)))));
			g.set("block", f(args -> {
				Minecraft mc = Minecraft.getInstance();
				if (mc.level == null) {
					return LuaValue.NIL;
				}
				BlockPos pos = new BlockPos(args.checkint(1), args.checkint(2), args.checkint(3));
				return LuaValue.valueOf(kurz(BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock())));
			}));
			g.set("craften", f(args -> {
				Craften.starten(Minecraft.getInstance(), args.checkjstring(1), args.optint(2, 1), true);
				return LuaValue.NONE;
			}));
			g.set("hilfe", f(args -> LuaValue.valueOf(hack(args.checkjstring(1)).istAn())));
			g.set("hilfe_an", f(args -> {
				hilfeSetzen(args.checkjstring(1), true);
				return LuaValue.NONE;
			}));
			g.set("hilfe_aus", f(args -> {
				hilfeSetzen(args.checkjstring(1), false);
				return LuaValue.NONE;
			}));
		}

		private static void hilfeSetzen(String id, boolean an) {
			Hacks.Hack hack = hack(id);
			Minecraft mc = Minecraft.getInstance();
			if (hack.istAn() != an && mc.getSingleplayerServer() != null) {
				SurvivalHelferClient.setzen(mc, hack, an, true);
			}
		}

		private static Hacks.Hack hack(String id) {
			for (Hacks.Hack h : Hacks.ALLE) {
				if (h.id().equals(id)) {
					return h;
				}
			}
			throw new LuaError("Unbekannte Hilfe \"" + id + "\"");
		}

		private static boolean nimmInHand(String item) {
			return Hand.nimm(stack -> itemName(stack).equals(item));
		}

		private static String text(Varargs args) {
			StringBuilder sb = new StringBuilder();
			for (int i = 1; i <= args.narg(); i++) {
				if (i > 1) {
					sb.append(' ');
				}
				sb.append(args.arg(i).tojstring());
			}
			return sb.length() > 500 ? sb.substring(0, 500) : sb.toString();
		}

		private interface Koerper {
			Varargs rufen(Varargs args);
		}

		private static VarArgFunction f(Koerper k) {
			return new VarArgFunction() {
				@Override
				public Varargs invoke(Varargs args) {
					return k.rufen(args);
				}
			};
		}
	}
}
