package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Bestimmte Ausrüstung holen: "!hol eisenspitzhacke", "!hol diamantrüstung", "!hol schild". Der Bot plant wie bei "Immer besser werden",
 * hört aber auf, sobald das Gewünschte da ist. Braucht ein anderer Auftrag erst eine Eisenspitzhacke (Diamanten, Gold, Redstone),
 * holt er sie so und macht danach mit dem Auftrag weiter.
 */
final class Ziel {
	static boolean an;
	private static String name = "";
	private static String danach;
	/** Was am Ende da sein soll. */
	private static List<Item> will = List.of();

	/** Wort → Ende des Item-Namens. */
	private static final Map<String, String> TEILE = new LinkedHashMap<>();

	static {
		TEILE.put("(?:spitz(?:hacke|haue)|picke|pickel|pickaxe|pic)", "_pickaxe");
		TEILE.put("(?:schwert|sword)", "_sword");
		TEILE.put("(?:axt|(?<!pick)axe)", "_axe");
		TEILE.put("(?:helm|helmet)", "_helmet");
		TEILE.put("(?:brustpanzer|brustplatte|chestplate|harnisch)", "_chestplate");
		TEILE.put("(?:hose|beinschutz|beinschützer|leggings)", "_leggings");
		TEILE.put("(?:schuhe|stiefel|boots)", "_boots");
	}

	private Ziel() {
	}

	static String name() {
		return name;
	}

	/** Gehört dieses Teil zum Ziel (oder braucht er es dafür)? */
	static boolean brauche(Item i) {
		return !an || will.contains(i) || i == Items.IRON_PICKAXE && will.stream().anyMatch(w -> metall(w) == 4);
	}

	private static String id(Item i) {
		return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getPath();
	}

	/** Eisen 3, Diamant 4, sonst 0. */
	private static int metall(Item i) {
		String id = id(i);
		return id.startsWith("iron_") ? 3 : id.startsWith("diamond_") ? 4 : 0;
	}

	/** Reicht das Metall (Eisen auch roh) für mindestens ein Teil, das noch fehlt? */
	static boolean metallDa(LocalPlayer p, int stufe) {
		int hab = stufe == 3 ? Griff.zaehlen(p, s -> s.is(Items.IRON_INGOT) || s.is(Items.RAW_IRON)) : Griff.zaehlen(p, s -> s.is(Items.DIAMOND));
		if (stufe == 3 && (will.contains(Items.SHIELD) && !da(p, Items.SHIELD) && hab >= 1 || will.contains(Items.BUCKET) && !da(p, Items.BUCKET) && hab >= 3)) {
			return true;
		}
		for (HolBot.Teil t : stufe == 3 ? HolBot.EISEN : HolBot.DIAMANT) {
			if (brauche(t.item()) && !da(p, t.item()) && t.kosten() <= hab) {
				return true;
			}
		}
		return false;
	}

	private static boolean da(LocalPlayer p, Item i) {
		int m = metall(i);
		if (m > 0) {
			String id = id(i);
			return HolBot.stufe(p, id.substring(id.indexOf('_'))) >= m;
		}
		return i == Items.BUCKET ? Werkbank.hat(p, s -> s.is(Items.BUCKET) || s.is(Items.WATER_BUCKET) || s.is(Items.LAVA_BUCKET))
				: p.getOffhandItem().is(i) || Werkbank.hat(p, s -> s.is(i));
	}

	/**
	 * "mach mir eine Eisenrüstung", "diamant schwert", "schild" → kurzer Befehl ("eisenrüstung", "diamantschwert", "schild");
	 * null, wenn der Satz etwas anderes meint.
	 */
	static String erkennen(String satz) {
		String w = " " + satz.toLowerCase(Locale.ROOT).replaceAll("[.!,\"„“]", " ").replace("ruestung", "rüstung") + " ";
		if (w.matches(".*(verzauber|zauber|enchant|reparier|heil|\\bleg|\\bzieh|anzieh|auszieh|trag|kauf|wirf|weg|benutz|nimm|nutz|ohne|kein|gold|netherit|stein|holz|kupfer|leder|kette).*")) {
			return null;
		}
		String metall = w.matches(".*(eisen|iron).*") ? "eisen" : w.matches(".*(diamant|diamond|\\bdia).*") ? "diamant" : "";
		String t = null;
		if (w.matches(".*(rüstung|armou?r)\\b.*")) {
			t = "rüstung";
		} else if (w.matches(".*(ausrüstung|werkzeuge?|sachen|tools|set)\\b.*") && !metall.isEmpty()) {
			t = "ausrüstung";
		}
		if (w.matches(".*ausrüstung\\b.*")) {
			t = metall.isEmpty() ? null : "ausrüstung";
		}
		for (Map.Entry<String, String> e : TEILE.entrySet()) {
			if (t == null && Pattern.compile("(?:\\b|eisen|iron|diamant(?:en)?|diamond|dia)[ _-]?" + e.getKey() + "\\b").matcher(w).find()) {
				t = e.getValue().substring(1);
			}
		}
		if (t == null && metall.isEmpty()) {
			if (w.matches(".*\\b(schild|shield)\\b.*")) {
				return "schild";
			}
			return w.matches(".*\\b(eimer|bucket)\\b.*") && !w.matches(".*(wasser|water|lava|milch).*") ? "eimer" : null;
		}
		return t == null ? null : metall + (metall.isEmpty() ? "" : " ") + t;
	}

	/** Setzt das Ziel; null = verstanden, sonst die Antwort (schon da). {@code befehl} kommt aus {@link #erkennen}. */
	static String setzen(LocalPlayer p, String befehl) {
		List<Item> l = new ArrayList<>();
		int m = befehl.startsWith("eisen") ? 3 : befehl.startsWith("diamant") ? 4 : 0;
		String t = befehl.substring(befehl.indexOf(' ') + 1);
		if (t.equals("schild")) {
			l.add(Items.SHIELD);
		} else if (t.equals("eimer")) {
			l.add(Items.BUCKET);
		} else {
			List<String> endungen = switch (t) {
				case "rüstung" -> List.of("_chestplate", "_leggings", "_helmet", "_boots");
				case "ausrüstung" -> List.of("_pickaxe", "_sword", "_chestplate", "_leggings", "_helmet", "_boots", "_axe");
				default -> List.of("_" + t);
			};
			if (m == 0) { // nur "Rüstung", "Schwert": die nächstbessere
				m = endungen.stream().allMatch(e -> HolBot.stufe(p, e) >= 3) ? 4 : 3;
			}
			for (HolBot.Teil teil : m == 3 ? HolBot.EISEN : HolBot.DIAMANT) {
				if (endungen.stream().anyMatch(e -> id(teil.item()).endsWith(e))) {
					l.add(teil.item());
				}
			}
		}
		String schoen = l.size() == 1 ? l.get(0).getName(l.get(0).getDefaultInstance()).getString()
				: (m == 3 ? "Eisen" : "Diamant") + (t.equals("rüstung") ? "rüstung" : "-Ausrüstung");
		if (l.stream().allMatch(i -> da(p, i))) {
			return "Das ist schon da (oder besser): " + schoen + ".";
		}
		will = l;
		name = schoen;
		danach = null;
		an = true;
		return null;
	}

	/** Erst eine Eisenspitzhacke, dann der Auftrag. */
	static void eisenspitzhacke(LocalPlayer p, String auftrag) {
		setzen(p, "eisen pickaxe");
		danach = auftrag;
	}

	/** Ist alles da? Dann hängt er den letzten Schritt an und der Rest entfällt. */
	static boolean planen(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		if (!will.stream().allMatch(i -> da(p, i))) {
			return false;
		}
		plan.clear();
		plan.add(new Object[] {"Fertig", (Runnable) () -> HolBot.schrittStarten(name, new Ende())});
		return true;
	}

	private static final class Ende implements HolBot.Schritt {
		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			an = false;
			String text = "GESCHAFFT! Ich habe jetzt: " + name + ".";
			if (danach != null) {
				Auftraege.zuerst(danach);
				text += " Weiter mit: " + danach + ".";
				danach = null;
			}
			return text;
		}

		@Override
		public String was() {
			return "ist fertig";
		}
	}
}
