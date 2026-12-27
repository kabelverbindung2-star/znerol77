package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Sich auf einem Server mit Geld zurechtfinden (seit 1.83.0): welche Befehle es gibt, wie viel Geld da ist und was in den Menüs
 * von Shop und Auktionshaus steht. Er liest nur, was jeder Spieler auch sieht, und probiert unbekannte Befehle nie aus.
 */
final class Markt {
	private Markt() {
	}

	// ------------------------------------------------------------------ Text und Zahlen

	private static final String KLEIN = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢѕғ", GROSS = "abcdefghijklmnopqrstuvwyzsf";

	/** Ohne Farbcodes und Zierschrift, klein geschrieben. */
	static String klar(String s) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '§') {
				i++;
				continue;
			}
			int k = KLEIN.indexOf(c);
			b.append(k >= 0 ? GROSS.charAt(k) : c);
		}
		return b.toString().toLowerCase(Locale.ROOT).strip();
	}

	private static final Pattern ZAHL = Pattern.compile("(\\d+(?:[.,']\\d+)*)\\s*(k|tsd|tausend|mio|millionen|million|mill|m|mrd|milliarden|milliarde|billion|b)?(?![a-zäöü])");

	/** Die erste Zahl im Text: "$1.2K", "1,250,000", "1.250.000", "100 Millionen", "1,5 Mio". -1 = keine da. */
	static double zahl(String text) {
		Matcher m = ZAHL.matcher(klar(text));
		while (m.find()) {
			String z = m.group(1).replace("'", ""), mal = m.group(2) == null ? "" : m.group(2);
			int punkt = z.lastIndexOf('.'), komma = z.lastIndexOf(',');
			int letzte = Math.max(punkt, komma);
			if (letzte >= 0) {
				char trenner = z.charAt(letzte);
				boolean oefter = z.indexOf(trenner) != letzte, beide = punkt >= 0 && komma >= 0;
				// Einmal ein Trenner und genau drei Ziffern danach heißt Tausender ("1,250"), außer es folgt noch K oder Mio
				boolean tausender = !beide && (oefter || z.length() - letzte == 4 && mal.isEmpty());
				String vorn = z.substring(0, letzte).replaceAll("[.,]", "");
				z = vorn + (tausender ? "" : ".") + z.substring(letzte + 1);
			}
			double faktor = switch (mal) {
				case "k", "tsd", "tausend" -> 1e3;
				case "m", "mio", "mill", "million", "millionen" -> 1e6;
				case "b", "mrd", "milliarde", "milliarden", "billion" -> 1e9;
				default -> 1;
			};
			return Double.parseDouble(z) * faktor;
		}
		return -1;
	}

	/** "1,2 Mio" statt 1200000. */
	static String kurz(double d) {
		if (d >= 1e9) {
			return eins(d / 1e9) + " Mrd";
		}
		if (d >= 1e6) {
			return eins(d / 1e6) + " Mio";
		}
		return d >= 1e4 ? eins(d / 1e3) + " Tsd" : eins(d);
	}

	private static String eins(double d) {
		String s = String.format(Locale.GERMANY, "%.1f", d);
		return s.endsWith(",0") ? s.substring(0, s.length() - 2) : s;
	}

	// ------------------------------------------------------------------ Befehle

	/** Alle Befehle, die der Server uns verraten hat (die erste Ebene, ohne Schrägstrich). */
	static Set<String> befehle(Minecraft mc) {
		Set<String> s = new TreeSet<>();
		if (mc.getConnection() != null) {
			mc.getConnection().getCommands().getRoot().getChildren().forEach(k -> s.add(k.getName().toLowerCase(Locale.ROOT)));
		}
		return s;
	}

	/** Der erste von diesen Befehlen, den es hier gibt (oder null). */
	static String befehl(Minecraft mc, String... namen) {
		if (mc.getConnection() == null) {
			return null;
		}
		for (String n : namen) {
			if (mc.getConnection().getCommands().getRoot().getChild(n) != null) {
				return n;
			}
		}
		return null;
	}

	/** Hat dieser Befehl so einen Zusatz (z. B. /ah search)? */
	static boolean zusatz(Minecraft mc, String befehl, String zusatz) {
		var k = mc.getConnection() == null ? null : mc.getConnection().getCommands().getRoot().getChild(befehl);
		return k != null && k.getChild(zusatz) != null;
	}

	static String shop(Minecraft mc) {
		return befehl(mc, "shop", "shopgui");
	}

	static String auktion(Minecraft mc) {
		return befehl(mc, "ah", "auctionhouse", "auction", "auctions");
	}

	static String bestellen(Minecraft mc) {
		return befehl(mc, "orders", "order");
	}

	/** Kann man hier etwas kaufen? */
	static boolean da(Minecraft mc) {
		return shop(mc) != null || auktion(mc) != null;
	}

	private static final String[][] BEKANNT = {
			{"Shop", "shop", "shopgui"}, {"Auktionshaus", "ah", "auctionhouse", "auction", "auctions"}, {"Bestellungen", "orders", "order"},
			{"Geld ansehen", "bal", "balance", "money"}, {"weit weg teleportieren", "rtp", "wild", "randomtp"}, {"nach Hause", "home", "homes"},
			{"Zuhause setzen", "sethome"}, {"zum Spawn", "spawn"}, {"verkaufen", "sell", "sellgui"}, {"Geld senden", "pay"}, {"zu Spielern", "tpa"}};

	/** "!hol befehle": was es hier gibt und was er davon benutzt. */
	static String uebersicht(Minecraft mc) {
		Set<String> alle = befehle(mc);
		List<String> da = new ArrayList<>();
		for (String[] b : BEKANNT) {
			for (int i = 1; i < b.length; i++) {
				if (alle.contains(b[i])) {
					da.add("/" + b[i] + " (" + b[0] + ")");
					break;
				}
			}
		}
		double g = geld(mc);
		return "Der Server zeigt mir " + alle.size() + " Befehle. Davon kenne ich: " + (da.isEmpty() ? "keinen zum Einkaufen" : String.join(", ", da)) + "."
				+ (g >= 0 ? " Du hast " + kurz(g) + " Geld." : "") + " Selbst benutze ich nur Shop, Auktionshaus, Bestellungen, Geld ansehen und das weite Teleportieren. "
				+ "Befehle, die ich nicht kenne, probiere ich nicht aus: Sie könnten etwas verkaufen oder löschen.";
	}

	// ------------------------------------------------------------------ Geld

	private static double ausChat = -1;
	private static long chatUm, gefragtUm;
	/** Letzte Meldung vom Server (klein, ohne Farben) und wann sie kam. */
	static String meldung = "";
	static long meldungUm;

	static void meldung(Component text) {
		String s = klar(text.getString());
		meldung = s;
		meldungUm = System.currentTimeMillis();
		if (System.currentTimeMillis() - gefragtUm < 4000 && s.matches(".*(balance|money|geld|guthaben|kontostand|\\$|€).*") && zahl(s) >= 0) {
			ausChat = zahl(s);
			chatUm = System.currentTimeMillis();
			gefragtUm = 0;
		}
	}

	/** Wie viel Geld auf dem Bildschirm steht (Punktetafel rechts), sonst die letzte Antwort auf /bal. -1 = weiß er nicht. */
	static double geld(Minecraft mc) {
		if (mc.level == null) {
			return -1;
		}
		var tafel = mc.level.getScoreboard();
		var o = tafel.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (o != null) {
			for (var e : tafel.listPlayerScores(o)) {
				if (e.isHidden()) {
					continue;
				}
				String z = klar(PlayerTeam.formatNameForTeam(tafel.getPlayersTeam(e.owner()), e.ownerName()).getString());
				if (z.matches(".*(shard|kill|death|tode|playtime|spielzeit|keyall|team|ping).*") || !z.matches(".*(money|geld|balance|\\bbal\\b|guthaben|kontostand|coins|\\$|€).*")) {
					continue;
				}
				double d = zahl(z);
				if (d < 0) {
					d = zahl(e.formatValue(o.numberFormatOrDefault(net.minecraft.network.chat.numbers.StyledFormat.NO_STYLE)).getString());
				}
				if (d >= 0) {
					return d;
				}
			}
		}
		return System.currentTimeMillis() - chatUm < 1000 * 60 * 10 ? ausChat : -1;
	}

	/** Steht das Geld nirgends, einmal mit /bal nachsehen. true = jetzt gefragt. */
	static boolean geldFragen(Minecraft mc) {
		String b = befehl(mc, "bal", "balance", "money");
		if (b == null || System.currentTimeMillis() - gefragtUm < 15000) {
			return false;
		}
		gefragtUm = System.currentTimeMillis();
		mc.getConnection().sendCommand(b);
		return true;
	}

	// ------------------------------------------------------------------ Menüs

	/** Ist gerade ein Menü vom Server offen (nicht das eigene Inventar)? */
	static boolean offen(Minecraft mc, LocalPlayer p) {
		return p.containerMenu != p.inventoryMenu && mc.gui.screen() instanceof AbstractContainerScreen<?>;
	}

	/** Die Plätze vom Menü selbst, ohne das eigene Inventar darunter. */
	static List<Slot> plaetze(LocalPlayer p) {
		AbstractContainerMenu m = p.containerMenu;
		List<Slot> l = new ArrayList<>();
		for (Slot s : m.slots) {
			if (s.container != p.getInventory() && s.hasItem()) {
				l.add(s);
			}
		}
		return l;
	}

	static String name(ItemStack s) {
		return klar(s.getHoverName().getString());
	}

	static List<String> zeilen(ItemStack s) {
		var l = s.get(DataComponents.LORE);
		return l == null ? List.of() : l.lines().stream().map(c -> klar(c.getString())).toList();
	}

	static String titel(Minecraft mc) {
		return mc.gui.screen() == null ? "" : klar(mc.gui.screen().getTitle().getString());
	}

	/** Alles, was im Menü steht, als Zahl: Ändert sie sich, ist die neue Seite da. */
	static int abdruck(Minecraft mc, LocalPlayer p) {
		if (!offen(mc, p)) {
			return 0;
		}
		int h = titel(mc).hashCode() * 31 + p.containerMenu.containerId;
		for (Slot s : plaetze(p)) {
			h = h * 31 + s.index * 7 + s.getItem().getCount() * 131 + BuiltInRegistries.ITEM.getId(s.getItem().getItem());
			h = h * 31 + name(s.getItem()).hashCode() + zeilen(s.getItem()).hashCode();
		}
		return h == 0 ? 1 : h;
	}

	private static final Pattern PREISWORT = Pattern.compile("price|preis|cost|kosten|kaufen|buy|total|gesamt|worth|\\$|€");

	/** Der Preis aus der Beschreibung (für den ganzen Stapel), -1 = keiner. Shards und andere Währungen zählen nicht. */
	/** Stufe von Effizienz auf dem Werkzeug (0 = keine). */
	static int effizienz(ItemStack i) {
		return zauber(i, net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY);
	}

	static int zauber(ItemStack i, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> was) {
		for (var e : i.getEnchantments().entrySet()) {
			if (e.getKey().is(was)) {
				return e.getIntValue();
			}
		}
		return 0;
	}

	static double preis(ItemStack s) {
		double stueck = -1, ganz = -1;
		boolean fremd = false;
		for (String z : zeilen(s)) {
			if (z.matches(".*\\b(shards?|points?|punkte|tokens?|kristalle|crystals)\\b.*")) {
				fremd = true;
			}
			if (!PREISWORT.matcher(z).find() || z.matches(".*\\b(sell|verkauf\\w*|worth|wert)\\b.*") || zahl(z) < 0) {
				continue;
			}
			// "$ 2.5K each" ist der Preis für einen
			if (z.matches(".*\\b(each|per|pro|je|stück|einzel\\w*)\\b.*")) {
				stueck = stueck < 0 ? zahl(z) : stueck;
			} else if (ganz < 0 || z.matches(".*(total|gesamt).*")) {
				ganz = zahl(z);
			}
		}
		return fremd ? -1 : ganz >= 0 ? ganz : stueck >= 0 ? stueck * s.getCount() : -1;
	}

	/** Englischer Name zum Suchen (auch wenn das Spiel auf Deutsch steht): deepslate_bricks wird "deepslate bricks". */
	static String suchwort(Item i) {
		return BuiltInRegistries.ITEM.getKey(i).getPath().replace('_', ' ');
	}

	static boolean knopf(ItemStack s, String muster) {
		return name(s).matches(muster);
	}

	static final String JA = ".*\\b(confirm|accept|bestätigen|kaufen|buy|purchase|yes|ja|annehmen)\\b.*", NEIN = ".*\\b(cancel|abbrechen|back|zurück|decline|no|nein|close|schließen)\\b.*",
			WEITER = ".*\\b(next|nächste|weiter)\\b.*", BEDIENUNG = "\\W*|.*\\b(cancel|abbrechen|back|zurück|close|schließen|exit|next|nächste|weiter|previous|prev|vorherige|page|seite|search|suche|"
					+ "sort|sortieren|filter|refresh|aktualisieren|your|my|meine|deine|info|help|hilfe|balance|guthaben|sell|verkaufen)\\b.*";

	static void klick(Minecraft mc, LocalPlayer p, int slot) {
		mc.gameMode.handleContainerInput(p.containerMenu.containerId, slot, 0, ContainerInput.PICKUP, p);
	}

	static void zu(Minecraft mc, LocalPlayer p) {
		if (p.containerMenu != p.inventoryMenu) {
			p.closeContainer();
		}
	}
}
