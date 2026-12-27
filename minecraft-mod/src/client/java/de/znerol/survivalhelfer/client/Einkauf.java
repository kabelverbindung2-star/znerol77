package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Einkaufen im Shop und im Auktionshaus vom Server (seit 1.83.0), mit denselben Klicks wie ein Spieler. Vor jedem "Bestätigen" liest er
 * noch einmal, was es ist und was es kostet; mehr als erlaubt gibt er nie aus.
 */
final class Einkauf implements HolBot.Schritt {
	/** {@code hoechstens}: so viel darf alles zusammen kosten. */
	record Wunsch(Item item, int anzahl, double hoechstens) {
	}

	private record Angebot(int stueck, double preis, List<Integer> weg, int slot) {
		double einzeln() {
			return preis / Math.max(1, stueck);
		}
	}

	private enum Was {
		OEFFNEN, KATALOG, WARE, ANKLICKEN, MENGE, GEKAUFT, FERTIG
	}

	/** Was der Shop hat: einmal ansehen, dann merken. */
	private static final Map<Item, Angebot> SHOP = new HashMap<>();
	private static String shopWelt;
	private static boolean shopGelesen;
	/** Was es hier gerade nirgends gibt (bis zum nächsten Auftrag). */
	static final Set<Item> NICHT_DA = new HashSet<>();
	private static final Map<Item, Long> SEIT = new HashMap<>();

	/** Andere Spieler stellen ständig Neues hinein: Was es vor so vielen Sekunden nicht gab, danach darf er wieder suchen. */
	static void nochmal(int sekunden, Item... was) {
		for (Item i : was) {
			if (System.currentTimeMillis() - SEIT.getOrDefault(i, 0L) > sekunden * 1000L) {
				NICHT_DA.remove(i);
			}
		}
	}

	/** Zu diesem Preis hat er es zuletzt gesehen (je Stück). */
	private static final Map<Item, Double> GESEHEN = new HashMap<>();

	/** Ein fairer Preis je Stück zum Bestellen: etwas mehr, als es sonst kostet, damit jemand liefert. */
	static double richtwert(Item i) {
		Double g = GESEHEN.get(i);
		Angebot a = SHOP.get(i);
		return a != null ? a.einzeln() : g != null ? g * 1.1 : 250;
	}

	/** Was ein Stück kostet, soweit er es schon gesehen hat, sonst -1. */
	static double preis(Item i) {
		Double g = GESEHEN.get(i);
		Angebot a = SHOP.get(i);
		return a != null ? a.einzeln() : g != null ? g : -1;
	}

	/** Beim Umsehen im Auktionshaus: alle Angebote {Stück, Preis je Stück}, das billigste zuerst. {@code mehr}: die Seite war voll. */
	private record Lage(List<double[]> angebote, boolean mehr) {
		/** Wucher zählt nicht als Angebot. */
		int stueck() {
			return (int) angebote.stream().filter(a -> a[1] <= angebote.get(0)[1] * 3).mapToDouble(a -> a[0]).sum();
		}

		/** Was ein Stück im Schnitt kostet, wenn er die billigsten nimmt, bis er {@code n} hat. */
		double einzeln(double n) {
			double hat = 0, summe = 0;
			for (double[] a : angebote) {
				if (hat >= n || a[1] > angebote.get(0)[1] * 3) {
					break;
				}
				hat += a[0];
				summe += a[0] * a[1];
			}
			return summe / hat;
		}
	}

	private static final Map<Item, Lage> LAGE = new HashMap<>();

	/** Eine Spitzhacke im Auktionshaus. {@code bloecke}: so viele Blöcke hält sie (mit Haltbarkeit länger). */
	record Hacke(Item item, double preis, int eff, double bloecke) {
		/** Sekunden für einen Block Tiefenschiefer, mit der kleinen Pause danach. */
		double sekunden() {
			return (Math.ceil(90D / ((item == net.minecraft.world.item.Items.IRON_PICKAXE ? 6 : 8) + (eff > 0 ? eff * eff + 1 : 0))) + 6) / 20;
		}
	}

	/** Was er sich ausgerechnet hat: diese Sorte, so viele davon, im Schnitt so teuer. */
	record HackenWahl(Item item, int eff, int stueck, double jede) {
	}

	private static final Map<Item, List<Hacke>> HACKEN = new HashMap<>();

	/**
	 * Welche Spitzhacke lohnt sich für so viele Blöcke? Rechnet Geld und Zeit zusammen (eine Stunde ist ihm 5 % vom Budget wert):
	 * Mit wenig Geld werden das viele billige, mit viel Geld eine mit Effizienz. null = hat er sich noch nicht angesehen.
	 */
	static HackenWahl hacke(double bloecke, double budget) {
		HackenWahl beste = null;
		double wert = 0;
		for (List<Hacke> alle : HACKEN.values()) {
			for (int eff = 0; eff <= 5; eff++) {
				int stufe = eff;
				double rest = Math.max(1, bloecke), geld = 0, zeit = 0;
				int n = 0;
				Hacke letzte = null;
				for (Hacke h : alle.stream().filter(x -> x.eff == stufe).sorted(java.util.Comparator.comparingDouble(x -> x.preis / x.bloecke)).toList()) {
					geld += h.preis;
					zeit += Math.min(rest, h.bloecke) * h.sekunden();
					rest -= h.bloecke;
					n++;
					letzte = h;
					if (rest <= 0) {
						break;
					}
				}
				if (letzte == null) {
					continue;
				}
				if (rest > 0) { // so viele gibt es gerade nicht: die nächsten werden teurer
					int mehr = (int) Math.ceil(rest / letzte.bloecke);
					geld += mehr * letzte.preis * 1.3;
					zeit += rest * letzte.sekunden();
					n += mehr;
				}
				double w = geld + zeit / 3600 * budget * 0.05 + Math.max(0, geld - budget * 0.4) * 3;
				if (beste == null || w < wert) {
					beste = new HackenWahl(letzte.item, eff, n, geld / n);
					wert = w;
				}
			}
		}
		return beste;
	}

	/** Was ein Stück im Schnitt kostet, wenn er {@code n} davon braucht, unbekannt = -1. Das billigste Angebot allein täuscht. */
	static double mittel(Item i, double n) {
		Angebot a = SHOP.get(i);
		Lage l = LAGE.get(i);
		double ah = l != null && !l.angebote.isEmpty() ? l.einzeln(Math.max(1, n)) : GESEHEN.getOrDefault(i, -1.0);
		return a == null ? ah : ah < 0 ? a.einzeln() : Math.min(a.einzeln(), ah);
	}

	/** Gibt es davon ungefähr genug? Was er sich noch nicht angesehen hat, gilt als genug. */
	static boolean genug(Item i, double n) {
		Lage l = LAGE.get(i);
		return SHOP.containsKey(i) || l == null || l.mehr || l.stueck() >= n * 0.7;
	}

	/** Muss er sich dafür noch im Auktionshaus umsehen? */
	static boolean unbekannt(Item i) {
		return !SHOP.containsKey(i) && !LAGE.containsKey(i) && !NICHT_DA.contains(i);
	}

	/** Nur umsehen, nichts kaufen. */
	private boolean nurSchauen;

	static Einkauf umsehen(List<Item> l) {
		Einkauf e = new Einkauf(l.stream().map(i -> new Wunsch(i, 100_000, 0)).toList(), 1, d -> {
		});
		e.nurSchauen = true;
		return e;
	}

	private final List<Wunsch> liste;
	private final List<String> gekauft = new ArrayList<>();
	private double rest, ausgegeben;
	private final java.util.function.DoubleConsumer bezahlt;

	private Was was = Was.OEFFNEN;
	private int pause, warten, ticks, versuche;
	private int alt, alt2, ruhig, zuletzt;
	private String befehl;
	private List<Integer> weg = new ArrayList<>();
	private int wegNr;
	// Katalog lesen
	private List<Integer> kategorien;
	private int kategorie = -1, seite;
	// Kaufen
	private Wunsch jetzt;
	private boolean imShop, shopVersucht;
	private Angebot angebot;
	private int vorher, ziel;
	private double erwartet;

	Einkauf(List<Wunsch> liste, double budget, java.util.function.DoubleConsumer bezahlt) {
		this.liste = new ArrayList<>(liste);
		this.rest = budget;
		this.bezahlt = bezahlt;
	}

	private static void log(String text, Object... was) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("EINKAUF " + text, was);
		}
	}

	@Override
	public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		HolBot.tastenLos(mc);
		String w = Besucht.welt(mc);
		if (!java.util.Objects.equals(w, shopWelt)) {
			shopWelt = w;
			shopGelesen = false;
			SHOP.clear();
			LAGE.clear();
		}
		if (++ticks > 20 * 60 * 15) {
			Markt.zu(mc, p);
			return ergebnis();
		}
		if (pause > 0) {
			pause--;
			return null;
		}
		if (befehl != null) {
			losschicken(mc);
			return null;
		}
		// Erst weiter, wenn die Seite da ist und sich nichts mehr bewegt
		int a = Markt.abdruck(mc, p);
		ruhig = a == zuletzt ? ruhig + 1 : 0;
		zuletzt = a;
		if (warten > 0) {
			warten--;
			if (warten == 0) {
				log("Seite ändert sich nicht: \"{}\", {} (vorher {}, nach dem Klick {})", Markt.titel(mc), a, alt, alt2);
			}
			if (a == alt || a == alt2 || ruhig < 2) {
				return null;
			}
			warten = 0;
			pause = Mensch.ticks(3, 8); // hinsehen, bevor er klickt
			return null;
		}
		switch (was) {
			case OEFFNEN -> oeffnen(mc, p);
			case KATALOG -> katalog(mc, p);
			case WARE -> ware(mc, p);
			case ANKLICKEN -> anklicken(mc, p);
			case MENGE -> menge(mc, p);
			case GEKAUFT -> gekauft(mc, p);
			case FERTIG -> {
				Markt.zu(mc, p);
				return ergebnis();
			}
		}
		return null;
	}

	private String ergebnis() {
		if (nurSchauen) {
			return "Preise angesehen.";
		}
		return gekauft.isEmpty() ? "!Ich habe nichts Passendes zum Kaufen gefunden." : "Eingekauft: " + String.join(", ", gekauft) + " (für " + Markt.kurz(ausgegeben) + ").";
	}

	private void klick(Minecraft mc, LocalPlayer p, int slot) {
		alt = Markt.abdruck(mc, p);
		Markt.klick(mc, p, slot);
		alt2 = Markt.abdruck(mc, p); // das Spiel nimmt das Teil kurz an den Mauszeiger, bis der Server antwortet
		warten = 50;
		pause = Mensch.ticks(2, 5);
	}

	/** Erst das alte Menü zu, einen Moment später der Befehl: Kommt beides auf einmal an, macht der Server das neue gleich wieder zu. */
	private void senden(Minecraft mc, LocalPlayer p, String b, Was dann) {
		befehl = b;
		was = dann;
		if (p.containerMenu != p.inventoryMenu) {
			Markt.zu(mc, p);
			pause = Mensch.ticks(6, 11);
			return;
		}
		losschicken(mc);
	}

	private void losschicken(Minecraft mc) {
		String b = befehl;
		befehl = null;
		alt = 0;
		alt2 = 0;
		zuletzt = 0;
		ruhig = 0;
		mc.getConnection().sendCommand(b);
		log("/{}", b);
		warten = 80;
		pause = Mensch.ticks(3, 7);
	}

	// ------------------------------------------------------------------ Was als Nächstes?

	private void oeffnen(Minecraft mc, LocalPlayer p) {
		String shop = Markt.shop(mc);
		if (shop != null && !shopGelesen) {
			kategorien = null;
			kategorie = -1;
			senden(mc, p, shop, Was.KATALOG);
			return;
		}
		if (jetzt == null) {
			while (!liste.isEmpty() && fehlt(p, liste.get(0)) <= 0) {
				liste.remove(0);
			}
			if (liste.isEmpty() || rest <= 0) {
				was = Was.FERTIG;
				return;
			}
			jetzt = liste.get(0);
			versuche = 0;
			shopVersucht = false;
		}
		int n = fehlt(p, jetzt);
		if (n <= 0 || versuche > 6 + jetzt.anzahl / 24) {
			abhaken(n > 0 && Griff.zaehlen(p, s -> s.is(jetzt.item)) == 0); // ein Teil ist da: dann gibt es das ja
			return;
		}
		if (!nurSchauen && p.getInventory().getFreeSlot() < 0 && p.getInventory().getSlotWithRemainingSpace(jetzt.item.getDefaultInstance()) < 0) {
			log("kein Platz mehr für {}", jetzt.item); // sonst bezahlt er und bekommt nichts
			liste.remove(jetzt);
			jetzt = null;
			return;
		}
		// Shop und Auktionshaus vergleichen: der Shop ist gemerkt, im Auktionshaus schaut er nach
		String ah = Markt.auktion(mc);
		if (ah != null && !shopVersucht) {
			imShop = false;
			String s = Markt.suchwort(jetzt.item);
			senden(mc, p, ah + (Markt.zusatz(mc, ah, "search") ? " search " : " ") + s, Was.WARE);
		} else if (SHOP.containsKey(jetzt.item)) {
			imShop = true;
			angebot = SHOP.get(jetzt.item);
			weg = angebot.weg;
			wegNr = 0;
			senden(mc, p, shop, Was.ANKLICKEN);
		} else {
			abhaken(true);
		}
	}

	private static int fehlt(LocalPlayer p, Wunsch w) {
		return w.anzahl - Griff.zaehlen(p, s -> s.is(w.item));
	}

	private void abhaken(boolean nichts) {
		if (nichts) {
			NICHT_DA.add(jetzt.item);
			SEIT.put(jetzt.item, System.currentTimeMillis());
			log("{} gibt es gerade nicht (oder zu teuer)", jetzt.item);
		}
		liste.remove(jetzt);
		jetzt = null;
		was = Was.OEFFNEN;
	}

	/** Zurück zum Vergleich: im Auktionshaus war nichts (Besseres), also der Shop, sonst abhaken. */
	private void andererWeg() {
		if (!imShop && SHOP.containsKey(jetzt.item)) {
			shopVersucht = true;
			was = Was.OEFFNEN;
		} else {
			abhaken(true);
		}
	}

	// ------------------------------------------------------------------ Shop ansehen

	private static boolean scheibe(ItemStack s) {
		return Markt.suchwort(s.getItem()).endsWith("glass pane") || Markt.name(s).isBlank();
	}

	private void katalog(Minecraft mc, LocalPlayer p) {
		if (!Markt.offen(mc, p)) {
			log("Shop geht nicht auf (Seite {})", kategorie);
			if (kategorien == null || ++kategorie >= kategorien.size()) {
				shopGelesen = true;
				was = Was.OEFFNEN;
				return;
			}
			senden(mc, p, Markt.shop(mc), Was.KATALOG);
			return;
		}
		if (kategorien == null) {
			kategorien = new ArrayList<>();
			lesen(p, List.of());
			for (Slot s : Markt.plaetze(p)) {
				if (Markt.preis(s.getItem()) < 0 && !scheibe(s.getItem()) && !Markt.knopf(s.getItem(), Markt.BEDIENUNG)) {
					kategorien.add(s.index);
				}
			}
			log("Shop \"{}\": {} Kategorien, {} Waren", Markt.titel(mc), kategorien.size(), SHOP.size());
			kategorie = -1;
			naechsteKategorie(mc, p);
			return;
		}
		if (weg.isEmpty()) { // wieder auf der ersten Seite: in die Kategorie hinein
			weg = new ArrayList<>(List.of(kategorien.get(kategorie)));
			seite = 0;
			klick(mc, p, weg.get(0));
			return;
		}
		int neu = lesen(p, List.copyOf(weg));
		log("Kategorie {} Seite {}: {} neue Waren", kategorie, seite, neu);
		Slot weiter = Markt.plaetze(p).stream().filter(s -> Markt.knopf(s.getItem(), Markt.WEITER)).findFirst().orElse(null);
		if (weiter != null && neu > 0 && ++seite < 6) {
			weg.add(weiter.index);
			klick(mc, p, weiter.index);
			return;
		}
		naechsteKategorie(mc, p);
	}

	private void naechsteKategorie(Minecraft mc, LocalPlayer p) {
		if (++kategorie >= kategorien.size()) {
			shopGelesen = true;
			was = Was.OEFFNEN;
			Markt.zu(mc, p);
			pause = Mensch.ticks(5, 10);
			return;
		}
		weg = new ArrayList<>();
		senden(mc, p, Markt.shop(mc), Was.KATALOG);
	}

	private static int lesen(LocalPlayer p, List<Integer> weg) {
		int n = 0;
		for (Slot s : Markt.plaetze(p)) {
			double preis = Markt.preis(s.getItem());
			if (preis > 0 && !scheibe(s.getItem())) {
				Angebot a = new Angebot(s.getItem().getCount(), preis, weg, s.index), da = SHOP.get(s.getItem().getItem());
				if (da == null || a.einzeln() < da.einzeln()) {
					SHOP.put(s.getItem().getItem(), a);
					n++;
				}
			}
		}
		return n;
	}

	// ------------------------------------------------------------------ Auktionshaus

	/** So viel darf ein Stück kosten. */
	private double grenze(int n) {
		return Math.min(rest, jetzt.hoechstens) / Math.max(1, n);
	}

	private void ware(Minecraft mc, LocalPlayer p) {
		if (!Markt.offen(mc, p)) {
			log("Auktionshaus geht nicht auf");
			andererWeg();
			return;
		}
		List<double[]> angebote = new ArrayList<>();
		for (Slot s : Markt.plaetze(p)) {
			double preis = Markt.preis(s.getItem());
			if (s.getItem().is(jetzt.item) && preis > 0) {
				angebote.add(new double[] {s.getItem().getCount(), preis / s.getItem().getCount()});
			}
		}
		angebote.sort(java.util.Comparator.comparingDouble(a -> a[1]));
		Lage lage = new Lage(angebote, angebote.size() >= 40); // volle Seite: dahinter gibt es noch mehr
		LAGE.put(jetzt.item, lage);
		if (jetzt.item.getDefaultInstance().is(net.minecraft.tags.ItemTags.PICKAXES)) {
			List<Hacke> l = new ArrayList<>();
			for (Slot s : Markt.plaetze(p)) {
				ItemStack i = s.getItem();
				if (i.is(jetzt.item) && Markt.preis(i) > 0 && i.getDamageValue() * 4 <= i.getMaxDamage()) {
					l.add(new Hacke(jetzt.item, Markt.preis(i), Math.min(5, Markt.effizienz(i)), (i.getMaxDamage() - i.getDamageValue())
							* (1D + Markt.zauber(i, net.minecraft.world.item.enchantment.Enchantments.UNBREAKING))));
				}
			}
			HACKEN.put(jetzt.item, l);
		}
		if (nurSchauen) {
			log("umgesehen: {} mal {}, im Schnitt {}", lage.stueck(), jetzt.item, angebote.isEmpty() ? -1 : Math.round(lage.einzeln(500)));
			abhaken(angebote.isEmpty());
			return;
		}
		int n = fehlt(p, jetzt);
		Angebot laden = SHOP.get(jetzt.item);
		String ich = Markt.klar(p.getGameProfile().name());
		Angebot beste = null;
		double wert = 0;
		for (Slot s : Markt.plaetze(p)) {
			ItemStack i = s.getItem();
			double preis = Markt.preis(i);
			if (!i.is(jetzt.item) || preis <= 0 || Markt.zeilen(i).stream().anyMatch(z -> z.contains("seller") && z.contains(ich) || z.contains("verkäufer") && z.contains(ich))
					|| i.isDamaged() && i.getDamageValue() * 4 > i.getMaxDamage()) {
				continue;
			}
			Angebot a = new Angebot(i.getCount(), preis, List.of(), s.index);
			GESEHEN.merge(jetzt.item, a.einzeln(), Math::min);
			// Zählen soll, was er davon braucht: Ein ganzer Stapel für zwei fehlende Blöcke lohnt sich nur, wenn er billig ist
			double w = preis / Math.min(n, i.getCount());
			boolean bezahlbar = w <= grenze(n);
			// Eine Spitzhacke mit Effizienz gräbt bis zu viermal so schnell: dafür darf sie mehr kosten
			int eff = Markt.effizienz(i);
			double tempo = eff > 0 ? (8 + eff * eff + 1) / 8D : 1;
			w /= tempo * tempo;
			if (preis <= rest && preis <= jetzt.hoechstens && bezahlbar && (beste == null || w < wert)) {
				beste = a;
				wert = w;
			}
		}
		if (beste == null || laden != null && laden.einzeln() <= wert) {
			log("{}: Auktionshaus {}, Shop {}", jetzt.item, beste, laden);
			andererWeg();
			return;
		}
		imShop = false;
		angebot = beste;
		vorher = Griff.zaehlen(p, s -> s.is(jetzt.item));
		erwartet = beste.preis;
		log("{}: {} Stück für {} im Auktionshaus", jetzt.item, beste.stueck, beste.preis);
		klick(mc, p, beste.slot);
		was = Was.MENGE;
	}

	// ------------------------------------------------------------------ Shop: hinklicken

	private void anklicken(Minecraft mc, LocalPlayer p) {
		if (!Markt.offen(mc, p)) {
			versuche += 2;
			was = Was.OEFFNEN;
			return;
		}
		if (wegNr < weg.size()) {
			klick(mc, p, weg.get(wegNr++));
			return;
		}
		Slot s = p.containerMenu.slots.stream().filter(x -> x.index == angebot.slot && x.getItem().is(jetzt.item)).findFirst().orElse(null);
		double preis = s == null ? -1 : Markt.preis(s.getItem());
		int n = fehlt(p, jetzt);
		if (preis < 0) {
			SHOP.remove(jetzt.item); // der Shop sieht inzwischen anders aus
			shopGelesen = false;
			versuche += 3;
			was = Was.OEFFNEN;
			return;
		}
		double einzeln = preis / s.getItem().getCount();
		if (einzeln > grenze(n)) {
			log("{} ist mir zu teuer: {} je Stück", jetzt.item, einzeln);
			abhaken(true);
			return;
		}
		ziel = Math.min(n, jetzt.item.getDefaultMaxStackSize());
		erwartet = einzeln * ziel;
		vorher = Griff.zaehlen(p, x -> x.is(jetzt.item));
		klick(mc, p, s.index);
		was = Was.MENGE;
	}

	private static final Pattern PLUS = Pattern.compile("^[^\\w−-]*(?:add |set to |auf )?\\+?\\s*(\\d+)$"), MINUS = Pattern.compile("^\\W*[-−]\\s*(\\d+)$"),
			MENGE = Pattern.compile(".*\\b(?:amount|menge|anzahl|quantity)\\b\\D*(\\d+).*");
	private int knoepfe;

	/** Die Seite danach: Menge wählen, bestätigen, oder es war schon gekauft. */
	private void menge(Minecraft mc, LocalPlayer p) {
		if (Griff.zaehlen(p, s -> s.is(jetzt.item)) > vorher) {
			was = Was.GEKAUFT;
			return;
		}
		if (!Markt.offen(mc, p)) {
			log("Menü zu, nichts gekauft: {}", Markt.meldung);
			fehlschlag();
			return;
		}
		List<Slot> l = Markt.plaetze(p);
		Slot ja = null, ware = null;
		for (Slot s : l) {
			ItemStack i = s.getItem();
			if (ja == null && Markt.knopf(i, Markt.JA) && !Markt.knopf(i, Markt.NEIN)) {
				ja = s;
			}
			if (i.is(jetzt.item) && ware == null && s != ja) {
				ware = s;
			}
		}
		for (Slot s : l) {
			// Ohne Beschriftung: der grüne Knopf
			String id = Markt.suchwort(s.getItem().getItem());
			if (ja == null && id.startsWith("lime ") && !Markt.name(s.getItem()).matches("\\W*[+\\d].*")) {
				ja = s;
			}
		}
		if (ja == null || ware == null) {
			// Noch dieselbe Seite wie vorher (Klick kam nicht an) oder etwas ganz anderes
			log("Seite \"{}\" ohne Bestätigen: {}", Markt.titel(mc), Markt.meldung);
			fehlschlag();
			return;
		}
		int menge = ware.getItem().getCount();
		for (Slot s : l) {
			for (String z : Markt.zeilen(s.getItem())) {
				Matcher m = MENGE.matcher(z);
				if (m.matches()) {
					menge = Integer.parseInt(m.group(1));
				}
			}
		}
		if (imShop && menge != ziel && knoepfe < 24) {
			Slot knopf = null;
			int weite = 0;
			for (Slot s : l) {
				Matcher m = (menge < ziel ? PLUS : MINUS).matcher(Markt.name(s.getItem()));
				if (s != ja && s != ware && m.matches() && Integer.parseInt(m.group(1)) <= Math.abs(ziel - menge) && Integer.parseInt(m.group(1)) > weite) {
					weite = Integer.parseInt(m.group(1));
					knopf = s;
				}
			}
			if (knopf != null) {
				knoepfe++;
				klick(mc, p, knopf.index);
				return;
			}
		}
		knoepfe = 0;
		// Kassenzettel: steht auf der Seite ein höherer Preis als ausgemacht, wird nichts gekauft
		double einzeln = imShop ? erwartet / ziel : 0, gesamt = imShop ? einzeln * menge : erwartet;
		double steht = Math.max(Markt.preis(ware.getItem()), Markt.preis(ja.getItem()));
		if (steht > gesamt * 1.03 + 0.01 && !(imShop && Math.abs(steht - einzeln * menge * menge) < 1)) {
			log("Preis passt nicht: {} statt {}", steht, gesamt);
			Markt.zu(mc, p);
			fehlschlag();
			return;
		}
		if (gesamt > rest || !imShop && ware.getItem().getCount() != angebot.stueck) {
			log("Nicht gekauft: {} von {}, {} Stück", gesamt, rest, ware.getItem().getCount());
			Markt.zu(mc, p);
			fehlschlag();
			return;
		}
		erwartet = gesamt;
		ziel = menge;
		log("bestätigt: {} {} für {}", menge, jetzt.item, gesamt);
		klick(mc, p, ja.index);
		warten = 0;
		pause = Mensch.ticks(6, 10);
		nachsehen = 60;
		was = Was.GEKAUFT;
	}

	private int nachsehen;

	private void fehlschlag() {
		knoepfe = 0;
		versuche += 2;
		if (Markt.meldung.matches(".*(not enough|can't afford|cannot afford|nicht genug|zu wenig|insufficient).*(money|funds|geld|guthaben|balance)?.*") && System.currentTimeMillis() - Markt.meldungUm < 5000) {
			if (Markt.meldung.matches(".*(space|platz|inventory|inventar).*")) {
				was = Was.FERTIG; // nichts passt mehr hinein
				return;
			}
			rest = Math.min(rest, Math.max(0, Markt.geld(Minecraft.getInstance())));
			abhaken(true);
			return;
		}
		was = Was.OEFFNEN;
	}

	private void gekauft(Minecraft mc, LocalPlayer p) {
		int n = Griff.zaehlen(p, s -> s.is(jetzt.item)) - vorher;
		if (n <= 0) {
			if (nachsehen-- > 0) {
				return;
			}
			log("nichts bekommen: {}", Markt.meldung);
			Markt.zu(mc, p);
			fehlschlag();
			return;
		}
		if (ruhig < 3) {
			return;
		}
		// Ohne Mengen-Seite kommt manchmal nur ein Stück: dann auch nur das anrechnen
		double kosten = imShop ? Math.min(erwartet, erwartet / Math.max(1, ziel) * n) : erwartet;
		rest -= kosten;
		ausgegeben += kosten;
		bezahlt.accept(kosten);
		gekauft.add(n + "x " + jetzt.item.getName(jetzt.item.getDefaultInstance()).getString());
		log("gekauft: {} {} für {}, Rest {}", n, jetzt.item, kosten, rest);
		jetzt = new Wunsch(jetzt.item, jetzt.anzahl, jetzt.hoechstens - kosten);
		liste.set(0, jetzt);
		versuche = Math.max(0, versuche - 1);
		was = Was.OEFFNEN;
		pause = Mensch.ticks(5, 12);
	}

	@Override
	public void unterbrochen() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			Markt.zu(mc, mc.player);
		}
		warten = 0;
		befehl = null;
		if (was != Was.FERTIG) {
			was = Was.OEFFNEN;
		}
	}

	@Override
	public String was() {
		return jetzt == null ? "schaut sich den Shop an" : "kauft ein: " + jetzt.item.getName(jetzt.item.getDefaultInstance()).getString();
	}
}
