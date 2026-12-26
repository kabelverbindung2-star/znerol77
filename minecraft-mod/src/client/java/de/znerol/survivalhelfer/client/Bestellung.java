package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Bestellungen (/orders) wie auf Donut-Servern (seit 1.83.0): Was es im Shop und im Auktionshaus nicht gibt, bestellt er, andere Spieler
 * liefern es, und er holt es ab. Die Menüs sind auf jedem Server etwas anders, deshalb geht er nach den Beschriftungen. Findet er sich
 * nicht zurecht, lässt er es sein und macht das Material selbst.
 */
final class Bestellung implements HolBot.Schritt {
	/** Was bestellt ist (bleibt gemerkt). */
	static final class Offen {
		String item;
		int anzahl;
		long um;
	}

	private final Item item;
	private final int anzahl;
	private final double stueckpreis;
	private final java.util.function.DoubleConsumer bezahlt;
	private final boolean abholen;

	private int ticks, pause, warten, ruhig, zuletzt, alt, alt2, seiten, vorher = -1, leer;
	private String befehl;
	private boolean geoeffnet, neuGeklickt, gewaehlt, mengeDa, preisDa, bestaetigt;
	private double geldVorher;
	/** Was gerade eingetippt werden soll: suche, menge, preis. */
	private String erwarte;
	private long erwarteUm;

	private Bestellung(Item item, int anzahl, double stueckpreis, boolean abholen, java.util.function.DoubleConsumer bezahlt) {
		this.item = item;
		this.anzahl = anzahl;
		this.stueckpreis = stueckpreis;
		this.abholen = abholen;
		this.bezahlt = bezahlt;
	}

	static Bestellung anlegen(Item item, int anzahl, double stueckpreis, java.util.function.DoubleConsumer bezahlt) {
		return new Bestellung(item, anzahl, stueckpreis, false, bezahlt);
	}

	static Bestellung abholen(Item item, int anzahl) {
		return new Bestellung(item, anzahl, 0, true, null);
	}

	private static void log(String text, Object... was) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("BESTELLUNG " + text, was);
		}
	}

	private String ende(Minecraft mc, LocalPlayer p, String text) {
		log("{}", text);
		if (mc.gui.screen() instanceof AbstractSignEditScreen || mc.gui.screen() instanceof AnvilScreen) {
			mc.gui.setScreen(null);
		}
		Markt.zu(mc, p);
		return text;
	}

	private String name() {
		return item.getName(item.getDefaultInstance()).getString();
	}

	@Override
	public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		HolBot.tastenLos(mc);
		if (vorher < 0) {
			vorher = Griff.zaehlen(p, s -> s.is(item));
			geldVorher = Markt.geld(mc);
		}
		if (++ticks > 20 * 75) {
			return ende(mc, p, abholen ? "Noch nichts zum Abholen." : "!Bestellen geht hier anders, als ich es kenne.");
		}
		if (pause > 0) {
			pause--;
			return null;
		}
		if (befehl != null) {
			String b = befehl;
			befehl = null;
			mc.getConnection().sendCommand(b);
			alt = alt2 = zuletzt = ruhig = 0;
			warten = 80;
			return null;
		}
		if (!geoeffnet) {
			geoeffnet = true;
			befehl = Markt.bestellen(mc);
			Markt.zu(mc, p);
			pause = Mensch.ticks(6, 11);
			return befehl == null ? "!Bestellungen gibt es hier nicht." : null;
		}
		// Schild oder Amboss zum Eintippen
		if (mc.gui.screen() instanceof AbstractSignEditScreen || mc.gui.screen() instanceof AnvilScreen) {
			tippen(mc, p);
			return null;
		}
		if (System.currentTimeMillis() - Markt.meldungUm < 3000 && !abholen) {
			if (Markt.meldung.matches(".*(max\\w*|limit|too many|zu viele).*(order|bestellung).*|.*(order|bestellung).*(limit|max\\w*|full|voll).*")) {
				return ende(mc, p, "!Meine Bestellungen sind voll.");
			}
			if (erwarte != null && System.currentTimeMillis() - erwarteUm < 6000 && !Markt.offen(mc, p) && Markt.meldung.matches(".*\\b(type|enter|write|chat|schreib\\w*|gib|eingeben)\\b.*")) {
				String t = text();
				log("im Chat gefragt: {} -> {}", Markt.meldung, t);
				mc.getConnection().sendChat(t);
				getippt();
				Markt.meldungUm = 0;
				return null;
			}
		}
		int a = Markt.abdruck(mc, p);
		ruhig = a == zuletzt ? ruhig + 1 : 0;
		zuletzt = a;
		if (warten > 0) {
			warten--;
			if (a == alt || a == alt2 || ruhig < 2) {
				return null;
			}
			warten = 0;
			pause = Mensch.ticks(3, 8);
			return null;
		}
		if (bestaetigt) {
			double g = Markt.geld(mc), weg = geldVorher - g;
			boolean gut = Markt.meldung.matches(".*(order|bestellung).*(created|placed|erstellt|aufgegeben|success\\w*|erfolgreich).*|.*(created|placed|erstellt).*(order|bestellung).*")
					&& System.currentTimeMillis() - Markt.meldungUm < 8000 || g >= 0 && weg > 0;
			if (!gut) {
				return ende(mc, p, "!Die Bestellung kam nicht an.");
			}
			bezahlt.accept(stueckpreis * anzahl);
			return ende(mc, p, "Bestellt: " + anzahl + "x " + name() + " für " + Markt.kurz(stueckpreis * anzahl) + ".");
		}
		if (!Markt.offen(mc, p)) {
			if (abholen && Griff.zaehlen(p, s -> s.is(item)) > vorher) {
				return ende(mc, p, "Abgeholt: " + (Griff.zaehlen(p, s -> s.is(item)) - vorher) + "x " + name() + ".");
			}
			return ++leer < 30 ? null : ende(mc, p, abholen ? "Noch nichts zum Abholen." : "!Das Bestell-Menü geht nicht auf.");
		}
		leer = 0;
		return abholen ? abholen(mc, p) : anlegen(mc, p);
	}

	private void klick(Minecraft mc, LocalPlayer p, Slot s) {
		log("Seite \"{}\": klickt {} ({})", Markt.titel(mc), Markt.name(s.getItem()), s.index);
		alt = Markt.abdruck(mc, p);
		Markt.klick(mc, p, s.index);
		alt2 = Markt.abdruck(mc, p);
		warten = 50;
		pause = Mensch.ticks(2, 5);
	}

	private static Slot knopf(List<Slot> l, String muster) {
		return l.stream().filter(s -> Markt.knopf(s.getItem(), muster)).findFirst().orElse(null);
	}

	private static final String NEU = ".*\\b(new|create|place|neue?|erstellen|anlegen)\\b.*\\b(order|bestellung)\\b.*|.*\\b(order|bestellung)\\b.*\\b(create|erstellen|anlegen|aufgeben)\\b.*",
			MEINE = ".*\\b(your|my|meine|deine)\\b.*\\b(orders?|bestellung(en)?)\\b.*", SUCHE = ".*\\b(search|suche|suchen)\\b.*";
	private static final Pattern STAND = Pattern.compile("(\\d[\\d.,]*\\s*k?)\\s*/\\s*(\\d[\\d.,]*\\s*k?)");

	// ------------------------------------------------------------------ Neue Bestellung

	private String anlegen(Minecraft mc, LocalPlayer p) {
		List<Slot> l = Markt.plaetze(p);
		if (!gewaehlt) {
			Slot neu = knopf(l, NEU), meine = knopf(l, MEINE), suche = knopf(l, SUCHE), weiter = knopf(l, Markt.WEITER);
			// Die Auswahl der Waren: das nackte Item ohne Preis und ohne Lieferstand
			Slot ware = l.stream().filter(s -> s.getItem().is(item) && Markt.preis(s.getItem()) < 0 && Markt.zeilen(s.getItem()).stream().noneMatch(z -> STAND.matcher(z).find()))
					.findFirst().orElse(null);
			if (neuGeklickt && ware != null) {
				gewaehlt = true;
				klick(mc, p, ware);
			} else if (neuGeklickt && suche != null && !"suche".equals(erwarte)) {
				tippenAls("suche");
				klick(mc, p, suche);
			} else if (neuGeklickt && weiter != null && seiten++ < 12) {
				klick(mc, p, weiter);
			} else if (!neuGeklickt && neu != null) {
				neuGeklickt = true;
				klick(mc, p, neu);
			} else if (!neuGeklickt && meine != null && seiten++ < 3) {
				klick(mc, p, meine);
			} else {
				return ende(mc, p, "!" + name() + " kann ich hier nicht bestellen.");
			}
			return null;
		}
		Slot menge = knopf(l, ".*\\b(amount|quantity|menge|anzahl)\\b.*"), preis = knopf(l, ".*\\b(price|preis)\\b.*"), ja = knopf(l, Markt.JA + "|" + NEU);
		if (!mengeDa && menge != null) {
			tippenAls("menge");
			klick(mc, p, menge);
			return null;
		}
		if (!preisDa && preis != null) {
			tippenAls("preis");
			klick(mc, p, preis);
			return null;
		}
		if (ja == null) {
			ja = l.stream().filter(s -> Markt.suchwort(s.getItem().getItem()).startsWith("lime ")).findFirst().orElse(null);
		}
		if (ja == null || !mengeDa || !preisDa) {
			return ende(mc, p, "!Das Bestell-Menü kenne ich so nicht.");
		}
		// Noch einmal nachlesen, was es am Ende kostet
		double steht = 0;
		for (Slot s : l) {
			for (String z : Markt.zeilen(s.getItem())) {
				if (z.matches(".*(total|gesamt|cost|kosten).*") && Markt.zahl(z) > steht) {
					steht = Markt.zahl(z);
				}
			}
		}
		if (steht > stueckpreis * anzahl * 1.05 + 1) {
			return ende(mc, p, "!Die Bestellung wäre teurer als ausgemacht (" + Markt.kurz(steht) + ").");
		}
		bestaetigt = true;
		klick(mc, p, ja);
		return null;
	}

	private void tippenAls(String was) {
		erwarte = was;
		erwarteUm = System.currentTimeMillis();
	}

	private String text() {
		return "suche".equals(erwarte) ? Markt.suchwort(item) : "menge".equals(erwarte) ? "" + anzahl : stueckpreis >= 10 ? "" + (long) stueckpreis : String.format(java.util.Locale.ROOT, "%.2f", stueckpreis);
	}

	private void getippt() {
		mengeDa |= "menge".equals(erwarte);
		preisDa |= "preis".equals(erwarte);
		erwarteUm = 0;
		alt = alt2 = zuletzt = 0;
		warten = 60;
		pause = Mensch.ticks(4, 9);
	}

	private int tippTicks;

	private void tippen(Minecraft mc, LocalPlayer p) {
		if (++tippTicks < 14) {
			return; // so lange, wie man zum Tippen braucht
		}
		tippTicks = 0;
		if (erwarte == null) {
			erwarte = !gewaehlt ? "suche" : !mengeDa ? "menge" : "preis";
		}
		String t = text();
		log("tippt \"{}\" ({})", t, erwarte);
		if (mc.gui.screen() instanceof AbstractSignEditScreen && mc.gui.screen() instanceof de.znerol.survivalhelfer.client.mixin.SchildAccessor a) {
			// Meist steht die Frage auf den unteren Zeilen, die Antwort kommt in die erste. Beim Zumachen schickt das Fenster alles ab
			a.survivalhelfer$zeilen()[0] = t;
			mc.gui.setScreen(null);
		} else if (mc.gui.screen() instanceof AnvilScreen) {
			mc.getConnection().send(new ServerboundRenameItemPacket(t));
			mc.gameMode.handleContainerInput(p.containerMenu.containerId, 2, 0, ContainerInput.PICKUP, p);
		}
		getippt();
	}

	// ------------------------------------------------------------------ Abholen

	private boolean inMeinen, drin;
	private int nachlauf;

	private String abholen(Minecraft mc, LocalPlayer p) {
		int neu = Griff.zaehlen(p, s -> s.is(item)) - vorher;
		if (neu > 0 && ruhig > 6) {
			return ende(mc, p, "Abgeholt: " + neu + "x " + name() + ".");
		}
		List<Slot> l = Markt.plaetze(p);
		if (!inMeinen) {
			Slot meine = knopf(l, MEINE);
			inMeinen = true;
			if (meine != null) {
				klick(mc, p, meine);
			}
			return null;
		}
		Slot holen = knopf(l, ".*\\b(collect|claim|abholen|einsammeln|withdraw|take)\\b.*");
		if (drin && holen != null && seiten++ < 6) {
			klick(mc, p, holen);
			return null;
		}
		List<Slot> meins = new ArrayList<>(l.stream().filter(s -> s.getItem().is(item)).toList());
		if (drin && seiten++ < 40 && !meins.isEmpty() && Markt.zeilen(meins.get(0).getItem()).isEmpty()) {
			// Die Ware selbst liegt im Menü: herausnehmen
			mc.gameMode.handleContainerInput(p.containerMenu.containerId, meins.get(0).index, 0, ContainerInput.QUICK_MOVE, p);
			pause = Mensch.ticks(3, 6);
			return null;
		}
		for (Slot s : meins) {
			for (String z : Markt.zeilen(s.getItem())) {
				Matcher m = STAND.matcher(z);
				if (!drin && m.find() && Markt.zahl(m.group(1)) > 0) {
					drin = true;
					klick(mc, p, s);
					return null;
				}
			}
		}
		if (drin && neu <= 0 && ++nachlauf < 25) {
			return null; // die Ware kommt einen Moment später im Inventar an
		}
		return ende(mc, p, neu > 0 ? "Abgeholt: " + neu + "x " + name() + "." : "Noch nichts zum Abholen.");
	}

	@Override
	public void unterbrochen() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			Markt.zu(mc, mc.player);
		}
		geoeffnet = neuGeklickt = gewaehlt = mengeDa = preisDa = inMeinen = drin = false;
		erwarte = null;
		warten = seiten = 0;
	}

	@Override
	public String was() {
		return (abholen ? "schaut nach seiner Bestellung: " : "bestellt: ") + name();
	}
}
