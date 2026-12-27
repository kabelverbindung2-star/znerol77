package de.znerol.survivalhelfer.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** "!c": alle Chat-Befehle des Saskia Clients auflisten (seit 1.28.0). Es gibt keine Vorschläge beim Tippen. */
final class Befehle {
	private Befehle() {
	}

	private static final String[][] LISTE = {
			{"!c", "diese Liste"},
			{"!hol <Sache> [Anzahl]", "Hol-Bot holt etwas, z. B. !hol holz 10, !hol dirt 64"},
			{"!hol pickaxe / steinpickaxe / starter", "Werkzeug bauen (starter = Holzwerkzeug + Essen)"},
			{"!hol eisenspitzhacke / diamantrüstung / schild", "Ausrüstung aus Eisen oder Diamant, er holt alles dafür selbst"},
			{"!hol schmelzen", "schmilzt Erz und brät Fleisch, das er dabeihat"},
			{"!hol eisen / diamanten / kohle", "Erz abbauen (gräbt eine Treppe nach unten)"},
			{"!hol essen [Anzahl] / !hol brot", "holt Essen aus allem, was da ist (Felder, Heu, Melonen, Beeren, Tiere), bis du stoppst"},
			{"!hol keine Tiere töten / keine Höhlen …", "daran hält er sich, bis du es wieder erlaubst (du darfst wieder …)"},
			{"!hol notizen / was machst du", "was er sich gemerkt hat, was er gerade macht"},
			{"!hol farm / jagen / verstauen", "ernten, Tiere jagen, Sachen in eine Kiste"},
			{"!hol monster [Anzahl]", "Monster töten"},
			{"!hol pvp / !hol spieler <Name>", "gegen Spieler kämpfen (nur freigegebene Server)"},
			{"!haus", "baut ein Haus mit Kisten, Ofen, Fackeln und Weizenfeld (holt alles selbst)"},
			{"!haus besser", "macht das Haus schöner: Holzboden, Fenster, Bett, mehr Licht, Gehege mit Kühen, Zuckerrohrbeet, Bücherregale um den Zaubertisch"},
			{"!haus bewohner", "holt einen Dorfbewohner aus dem nächsten Dorf nach Hause (im Boot an der Leine) und baut einen Zaun und einen Arbeitsblock dazu"},
			{"!haus dorf", "sucht ein Dorf und baut das Haus daneben (die Häuser der Dorfbewohner bleiben ganz)"},
			{"!haus zaubern", "baut einen Zaubertisch ins Haus und verzaubert deine gute Ausrüstung"},
			{"!baue eine Stash", "im Kreativ-Modus: baut in etwa 7 Minuten eine riesige, schöne Stash (168 Doppelkisten, Auto-Regear, Pearl-Platz, Gamble, Aquarium)"},
			{"!baue eine sichere Base mit 100 Mio", "baut eine versteckte Base tief unter der Erde (einfach, schöne oder sichere), kauft auf Servern mit Shop das Material"},
			{"!hol befehle / wo ist meine Base", "was der Server kann, wo die Base ist"},
			{"!haus neu", "vergisst das alte Haus und baut woanders ein neues"},
			{"!hol besser", "Modus \"Immer besser werden\" (plant selbst, bis du stoppst)"},
			{"!hol durchspielen", "das ganze Spiel so schnell es geht durchspielen, nur mit dem Nötigsten (merkt sich, wie weit er ist)"},
			{"!hol durchspielen sicher", "durchspielen mit voller Eisenrüstung und Diamanten: dauert länger, ist aber sicherer"},
			{"!hol durchspielen neu", "noch einmal von vorne anfangen"},
			{"!hol gold [Anzahl]", "Gold abbauen"},
			{"!hol netherit [Barren]", "Netherit holen (Ausrüstung, Nether, graben, schmelzen, craften)"},
			{"!sauber", "vom Client ist nichts mehr zu sehen (nochmal: alles wieder da). Der Hol-Bot arbeitet weiter"},
			{"!hol such ein Dorf", "sucht einen Ort und geht hin: Dorf, Fluss, Meer, Strand, Wald, Wüste, Berge, Dschungel … oder Tiere (such Schafe)"},
			{"!hol geh im Fluss schwimmen", "geht zum Wasser und schwimmt, bis du stoppst (oder: schwimmen 5 min)"},
			{"!hol geh 100 -200 / geh westen 300", "zu Koordinaten oder in eine Richtung gehen"},
			{"!hol schlafen / geh nach hause", "ins nächste Bett oder zum eigenen Haus"},
			{"!hol handeln", "mit Dorfbewohnern handeln: Übriges verkaufen, bessere Ausrüstung, Essen und Enderperlen kaufen"},
			{"!hol mending", "Buch beim Bibliothekar im Dorf suchen (nur eigene Welt)"},
			{"!hol eisen 8 dann diamanten", "mehrere Aufträge nacheinander"},
			{"!ki der Hol-Bot soll …", "dasselbe in eigenen Worten, z. B. Mending holen und danach Netherit"},
			{"!hol verteidigen / weglaufen / anhalten / weiter", "was er bei Monstern macht"},
			{"!hol such base", "Basen suchen (verstecken, melden, eingraben; Ausloggen bei Gefahr)"},
			{"!hol such base west", "Basen suchen, stur in eine Richtung (west/ost/nord/süd …)"},
			{"!hol nein", "Ersatz-Rüstung nicht anziehen (wenn er fragt)"},
			{"!hol stop / hör auf", "Hol-Bot stoppen"},
			{"!hol weiter", "nach dem Stoppen: mit dem letzten Auftrag weitermachen"},
			{"!farm / !jagen / !verstauen", "Kurzformen"},
			{"!musik", "eigene Lieder spielen (!musik hilfe)"},
			{"!craft <Item> [Anzahl]", "craften wie ein Mensch"},
			{"!bibliothekar <Verzauberung> / !bib", "Auto-Bibliothekar"},
			{"!ki wie hat der Bot das gefunden?", "der Hol-Bot erklärt, woher er etwas weiß (auch bei Cheats)"},
			{"!ki <Frage>", "lokale KI fragen oder steuern"},
			{"!an / !aus / eigene Befehle", "aus deinen Lua-Skripten"},
	};

	/** false = Nachricht war "!c" (nicht senden). */
	static boolean chat(String nachricht) {
		String n = nachricht.strip().toLowerCase(java.util.Locale.ROOT);
		if (n.equals("!sauber") || n.equals("!clean")) {
			Sauber.umschalten(Minecraft.getInstance());
			return false;
		}
		if (!(n.equals("!c") || n.equals("!befehle") || n.equals("!hilfe"))) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return false;
		}
		mc.player.sendSystemMessage(Component.literal("Saskia Client – Befehle:").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		for (String[] z : LISTE) {
			mc.player.sendSystemMessage(Component.literal(z[0]).withStyle(ChatFormatting.AQUA)
					.append(Component.literal(" – " + z[1]).withStyle(ChatFormatting.GRAY)));
		}
		return false;
	}
}
