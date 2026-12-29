package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/** Welche Einstellungen das Rechtsklick-Fenster einer Kachel zeigt. */
public final class KachelOptionen {

	/** Eine Zeile im Fenster. */
	public sealed interface Option permits Regler, Schalter, Knopf {
		String name();

		String text();
	}

	/** Schieberegler für eine Zahl von min bis max. */
	public record Regler(String name, String text, int min, int max, IntSupplier holen, IntConsumer setzen,
			IntFunction<String> anzeige) implements Option {
		public int wert() {
			return Math.max(min, Math.min(max, holen.getAsInt()));
		}

		public void neu(int wert) {
			int w = Math.max(min, Math.min(max, wert));
			if (w != holen.getAsInt()) {
				setzen.accept(w);
			}
		}
	}

	/** An/Aus-Schalter. */
	public record Schalter(String name, String text, BooleanSupplier holen, Consumer<Boolean> setzen) implements Option {
	}

	/** Knopf mit Wert (klick null = nur Anzeige). */
	public record Knopf(String name, String text, Supplier<String> wert, Runnable klick) implements Option {
	}

	private KachelOptionen() {
	}

	private static Regler regler(Einstellungen.Zahl zahl, String name, String text, IntFunction<String> anzeige) {
		return new Regler(name, text, zahl.min(), zahl.max(), zahl::wert, zahl::setzen, anzeige);
	}

	private static Schalter schalter(Einstellungen.Zahl zahl, String name, String text) {
		return new Schalter(name, text, zahl::an, an -> zahl.setzen(an ? 1 : 0));
	}

	/** Regler, der durch eine feste Liste von Werten geht. */
	private static Regler liste(String name, String text, int[] werte, IntSupplier aktuell, IntConsumer setzen,
			IntFunction<String> anzeige) {
		return new Regler(name, text, 0, werte.length - 1, () -> index(werte, aktuell.getAsInt()),
				i -> setzen.accept(werte[i]), i -> anzeige.apply(werte[i]));
	}

	private static int index(int[] werte, int wert) {
		int beste = 0;
		for (int i = 1; i < werte.length; i++) {
			if (Math.abs(werte[i] - wert) < Math.abs(werte[beste] - wert)) {
				beste = i;
			}
		}
		return beste;
	}

	private static Knopf mobs(Minecraft mc) {
		return new Knopf("Mobs", "Welche Mobs Mob-ESP, Mob-Radar und Mob-Warnung beachten.",
				() -> Einstellungen.mobAuswahl().size() + " Arten  ›", () -> mc.setScreenAndShow(new MobAuswahlScreen()));
	}

	private static Regler warnAbstand() {
		return liste("Warn-Abstand", "Ab welcher Entfernung die Mob-Warnung kommt.", Einstellungen.WARN_ABSTAENDE,
				Einstellungen::warnAbstand, Einstellungen::warnAbstand, w -> w + " m");
	}

	private static Regler flugHoehe() {
		return new Regler("Höchste Höhe", "Wie hoch du über dem Boden fliegen kannst. Ganz links: unbegrenzt.",
				0, 64, Einstellungen::flugHoehe, Einstellungen::flugHoehe, h -> h == 0 ? "Unbegrenzt" : h + " Blöcke");
	}

	private static Knopf buch() {
		return new Knopf("Gesuchtes Buch", "Welche Verzauberung der Auto-Bibliothekar sucht (höchste Stufe).",
				Bibliothekar::zielName, Einstellungen::naechstesBibliothekarZiel);
	}

	/** Die Einstellungen für eine Kachel (leer, wenn es keine gibt). */
	public static List<Option> fuer(String id, Minecraft mc) {
		List<Option> l = new ArrayList<>();
		switch (id) {
			case "xray", "xray_bloecke" -> {
				l.add(new Knopf("Gezeigt", "Ändern mit der KI, z. B. „!ki zeig nur Diamanten“.", Xray::beschreibung, null));
				l.add(new Knopf("Zurücksetzen", "X-Ray zeigt wieder alle Erze, antiken Schrott und Spawner.",
						() -> "Alle Erze", () -> Xray.auswahlSetzen(mc, null)));
			}
			case "truhen_esp" -> {
				l.add(regler(Einstellungen.TRUHEN_WEITE, "Reichweite", "Wie weit um dich herum Truhen gesucht werden.", c -> c * 16 + " Blöcke"));
				l.add(Esp.schalter("truhen_esp"));
			}
			case "kleine_offhand" -> l.add(regler(PvpOptik.OFFHAND_GROESSE, "Größe", "Wie groß das Item in der zweiten Hand ist.", v -> v + " %"));
			case "musik" -> {
				l.add(new Knopf("Lied", "Klick: das nächste Lied.", Musik::kurz, () -> Musik.naechstes(1)));
				l.add(regler(Musik.LAUT, "Lautstärke", "Wie laut die Musik ist (Minecraft bleibt, wie es ist).", v -> v + " %"));
				l.add(schalter(Musik.ZUFALL, "Zufall", "Spielt die Lieder durcheinander."));
				l.add(schalter(Musik.KARTE, "Anzeige", "Kleine Karte mit dem Lied. Verschieben im HUD-Editor."));
				l.add(new Knopf("Lieder", "Leg hier deine mp3-, ogg- oder wav-Dateien hinein.", () -> "Ordner öffnen  ›", Musik::ordnerOeffnen));
			}
			case "low_fire" -> l.add(regler(PvpOptik.FEUER_HOEHE, "Höhe", "Wie viel vom Feuer noch zu sehen ist.", v -> v + " %"));
			case "esp_pfeile" -> l.addAll(Esp.liste());
			case "kuchen" -> {
				l.add(regler(Einstellungen.KUCHEN_SEKUNDEN, "Neu zählen alle", "Wie oft die Pie-Chart neu zählt.", v -> v + " s"));
				l.add(regler(Einstellungen.KUCHEN_WEITE, "Reichweite", "Wie viele Chunks um dich herum gezählt werden.",
						v -> (v * 2 + 1) * 16 + " Blöcke breit"));
				l.add(regler(Einstellungen.KUCHEN_ECKE, "Wo im Bild", "In welcher Ecke die Pie-Chart steht.", v -> Einstellungen.KUCHEN_ECKEN[v]));
			}
			case "block_esp" -> {
				l.add(new Knopf("Blöcke wählen", "Welche Blöcke umrandet werden – mit Suche.",
						() -> Einstellungen.blockEspBloecke().size() + " Blöcke  ›", () -> mc.setScreenAndShow(new BlockAuswahlScreen())));
				l.add(regler(Einstellungen.BLOCK_ESP_WEITE, "Reichweite", "Wie viele Chunks um dich herum gesucht wird.", c -> c * 16 + " Blöcke"));
				l.add(Esp.schalter("block_esp"));
			}
			case "spieler_esp" -> l.add(Esp.schalter("spieler_esp"));
			case "aim_assist" -> {
				l.add(regler(Einstellungen.AIM_STAERKE, "Stärke", "Wie sehr er hilft. 1: dreht ganz wenig und nur bei Gegnern fast im "
						+ "Fadenkreuz (sonst nichts). 5: dreht schneller, auch weiter zur Seite.",
						s -> s == 1 ? "1 (ganz leicht)" : s == 5 ? "5 (stark)" : String.valueOf(s)));
				l.addAll(Ziele.schalter("aim_assist"));
			}
			case "trigger_bot" -> l.addAll(Ziele.schalter("trigger_bot"));
			case "mace_helfer" -> {
				l.add(regler(Einstellungen.MACE_MODUS, "Was er macht", "Zielen + Hauen: dreht leicht hin und haut. Nur zielen: "
						+ "dreht nur, hauen musst du. Nur hauen: du zielst, er haut im richtigen Moment.", m -> Einstellungen.MACE_MODUS_NAMEN[m]));
				l.add(regler(Einstellungen.MACE_STAERKE, "Stärke", "Wie sehr er hilft. 1: dreht ganz wenig und nur, wenn der Gegner "
						+ "fast genau vor dir ist (sonst gar nichts) – sieht am wenigsten nach Hack aus. 5: dreht schneller, auch weiter zur Seite.",
						s -> s == 1 ? "1 (ganz leicht)" : s == 5 ? "5 (stark)" : String.valueOf(s)));
				l.add(schalter(Einstellungen.MACE_ELYTRA, "Elytra-Wechsel", "Im Gleitflug steil über dem Gegner zieht er kurz vorher "
						+ "den Brustpanzer aus der Leiste an (nur ohne Gleitflug gibt es den Sturz-Schlag). Brustpanzer muss in der Leiste sein."));
				l.add(schalter(Einstellungen.MACE_ELYTRA_ZURUECK, "Danach Elytra an", "Nach dem Schlag die Elytra aus der Leiste wieder "
						+ "anziehen, damit du gleich weiterfliegen kannst."));
				l.add(schalter(Einstellungen.MACE_STATUS, "Status anzeigen", "Zeigt über der Leiste, was der Helfer gerade macht "
						+ "(oder warum nicht)."));
				l.addAll(Ziele.schalter("mace_helfer"));
			}
			case "base_esp" -> {
				l.add(regler(Einstellungen.BASE_PUNKTE, "Ab Punkten", "Wie sicher es eine Base sein muss. Wenig: findet mehr, "
						+ "auch Fehlalarme (z. B. Dörfer). Viel: nur deutliche Basen. Beispiel: Shulker 8, Endertruhe 6, "
						+ "Zaubertisch 6, Amboss 5, Schild 3, Kiste 1,5.", String::valueOf));
				l.add(schalter(Einstellungen.BASE_MELDEN, "Im Chat melden", "Neue Basen mit Koordinaten und Inhalt im Chat."));
				l.add(Esp.schalter("base_esp"));
				l.add(regler(Einstellungen.BASE_VERPASST, "Verpasst-Warnung", "Hast du eine Base noch nie angeschaut und sie kommt "
						+ "an den Rand deiner Sichtweite: kurzes helles Leuchten in der Mitte mit Pfeil hin. Schaust du dann immer "
						+ "noch nicht hin und es ist sicher eine Base (viele Punkte): ein leiser Glocken-Ton.",
						v -> Einstellungen.BASE_VERPASST_NAMEN[v]));
				l.add(regler(Einstellungen.BASE_RADIUS, "Zusammenfassen", "Fundstellen so nah beieinander zählen als EINE Base "
						+ "(Punkte werden addiert). 0 = jeder Chunk einzeln.", v -> v == 0 ? "aus" : v + " Blöcke"));
				l.add(schalter(Einstellungen.BASE_STRUKTUREN, "Bauwerke anzeigen", "Erkannte natürliche Bauwerke grau beschriften: Trial "
						+ "Chamber (Kupfer), Dorf (Glocke, Dorfbewohner), Ruined Portal (Obsidian + Netherrack/Gold), Antike Stadt, Stronghold, "
						+ "Mine, Verlies, Netherfestung, Bastion, Endstadt, Tempel … Sie zählen nicht als Base, außer es gibt klare "
						+ "Spieler-Zeichen (Shulker, Endertruhe, Schilder, Rahmen …)."));
				l.add(regler(Einstellungen.BASE_WEG_AB, "Weg zeigen ab", "Grüne Linie zum nächsten Ziel (Base ab so vielen Punkten oder ein angehaktes Bauwerk unten): "
						+ "der einfachste Weg hin, am liebsten durch Höhlen und schon gegrabene Gänge. Rot = müsstest du abbauen. 0 = aus.",
						v -> v == 0 ? "aus" : v + " P"));
				l.add(schalter(Einstellungen.WEG_BESUCHT, "Besuchte weglassen", "Warst du schon in einer Base oder bei einem Spawner, zeigt "
						+ "kein Weg und kein Pfeil mehr dorthin. Bleibt auch nach dem Neustart gemerkt."));
				l.add(new Knopf("Besuchte vergessen", "Klick: Alle besuchten Orte in dieser Welt vergessen, die Wege dorthin kommen wieder.",
						() -> Besucht.anzahl() + " Orte", Besucht::vergessen));
				l.add(schalter(Einstellungen.WEG_LEICHT, "Nur leichte Wege", "Den Weg (z. B. zum Spawner) nur zeigen, wenn du fast nichts abbauen "
						+ "musst. Ist das nächste Ziel zu fest eingebaut, probiert er die nächsten."));
				l.add(regler(Einstellungen.WEG_LEICHT_BLOECKE, "Leicht heißt", "So viele Blöcke müssen es weniger sein, damit ein Weg als leicht gilt "
						+ "(nur mit „Nur leichte Wege“).", v -> "unter " + v + (v == 1 ? " Block" : " Blöcken")));
				l.addAll(BaseWeg.liste());
				l.add(regler(Einstellungen.BASE_WEG_GRABEN, "Graben vermeiden", "1: kürzester Weg, gräbt viel. 10: lieber lange Umwege "
						+ "durch Höhlen und Gänge, gräbt nur wenn nötig.", String::valueOf));
			}
			case "grab_spuren" -> {
				l.add(Esp.schalter("grab_spuren"));
				l.add(regler(Einstellungen.SPUREN_WEITE, "Weite", "Wie viele Chunks um dich herum gesucht wird.", v -> v + " Chunks"));
				l.add(regler(Einstellungen.SPUREN_MIN, "Ab Länge", "Wie lang ein Gang mindestens sein muss. Kürzer: findet mehr, "
						+ "aber auch mal Zufälle der Natur.", v -> v + " Blöcke"));
			}
			case "mob_esp" -> {
				l.add(mobs(mc));
				l.add(Esp.schalter("mob_esp"));
			}
			case "mob_auswahl" -> l.add(mobs(mc));
			case "item_esp" -> {
				l.add(Esp.schalter("item_esp"));
				l.add(schalter(Einstellungen.ITEM_NAMEN, "Namen", "Name und Anzahl über wertvollen Items. Beim Schleichen siehst du sie über allen."));
				l.add(schalter(Einstellungen.ITEM_STRAHL, "Lichtstrahl", "Ein leuchtender Strahl geht vom Item nach oben."));
				l.add(regler(Einstellungen.ITEM_WEITE, "Reichweite", "Bis wie weit weg Namen und Strahlen gezeigt werden.",
						w -> w + " Blöcke"));
			}
			case "mob_radar" -> {
				l.add(mobs(mc));
				l.add(regler(Einstellungen.RADAR_WEITE, "Reichweite", "Bis wie weit weg das Radar Mobs zeigt.",
						w -> w + " Blöcke"));
				l.add(regler(Einstellungen.RADAR_ZEILEN, "Anzahl", "Wie viele Mobs höchstens in der Liste stehen.",
						String::valueOf));
			}
			case "mob_warnung", "warn_abstand" -> {
				l.add(mobs(mc));
				l.add(warnAbstand());
				l.add(schalter(Einstellungen.WARN_TON, "Ton", "Glocke, wenn ein Mob zu nah kommt."));
			}
			case "freecam" -> {
				l.add(regler(Einstellungen.FREECAM_TEMPO, "Tempo",
						"Wie schnell die Kamera fliegt. Sprint-Taste: 3x so schnell. Doppelt W tippen: schneller, doppelt S: langsamer.",
						t -> t == 4 ? "4 (normal)" : String.valueOf(t)));
				l.add(schalter(Einstellungen.FREECAM_WARNUNG, "Angriffs-Warnung", "Wirst du in der Freecam getroffen, "
						+ "leuchtet der Bildschirmrand und oben steht, wer dich haut."));
				l.add(regler(Einstellungen.FREECAM_FARBE, "Farbe", "Farbe der Angriffs-Warnung.", f -> f == 0 ? "Blau" : "Rot"));
				l.add(regler(Einstellungen.BOT_SICHT, "Bot-Fenster", "Arbeitet der Hol-Bot, während du in der Freecam bist, zeigt ein "
						+ "kleines Fenster unten rechts, was er sieht und macht.",
						v -> new String[] {"aus", "klein", "mittel", "groß"}[v]));
				l.add(regler(Einstellungen.BOT_SICHT_FPS, "Bot-Fenster: Bilder", "So oft in der Sekunde wird das Bot-Fenster neu gezeichnet. "
						+ "Weniger = mehr FPS im Spiel.", v -> v + " pro Sekunde"));
			}
			case "fliegen", "flug_hoehe" -> {
				l.add(flugHoehe());
				l.add(regler(Einstellungen.FLUG_TEMPO, "Tempo", "Wie schnell du fliegst. 1x ist wie im Kreativmodus.",
						t -> t + "x"));
			}
			case "abbau_3x3" -> l.add(new Knopf("Größe", "Wie viele Blöcke auf einmal abgebaut werden.",
					() -> Einstellungen.ABBAU_GROESSE.wert() == 2 ? "5x5" : "3x3",
					() -> Einstellungen.ABBAU_GROESSE.setzen(Einstellungen.ABBAU_GROESSE.wert() == 2 ? 1 : 2)));
			case "auto_essen" -> {
				l.add(regler(Einstellungen.ESSEN_AB, "Essen ab",
						"Gegessen wird, wenn nur noch so viele von 10 Hungerkeulen voll sind.", k -> k + " Keulen"));
				l.add(schalter(Einstellungen.ESSEN_GOLD, "Gold-Essen",
						"Darf auch Goldäpfel und goldene Karotten essen."));
			}
			case "leben_warnung" -> {
				l.add(regler(Einstellungen.LEBEN_AB, "Warnen ab", "Ab wie vielen Herzen (oder weniger) gewarnt wird.",
						h -> h + (h == 1 ? " Herz" : " Herzen")));
				l.add(schalter(Einstellungen.LEBEN_TON, "Ton", "Piepen, solange du wenig Leben hast."));
			}
			case "bibliothekar", "bibliothekar_ziel" -> {
				l.add(buch());
				l.add(schalter(Einstellungen.BIB_ECHT, "Echt abbauen", "An: Das Lesepult wird wirklich abgebaut und wieder "
						+ "hingestellt, wie von Hand (stell dich direkt davor). Aus: schnell, das Pult verschwindet kurz."));
			}
			case "zeit" -> l.add(new Knopf("Zeit", "Immer Tag oder Nacht, nur für dich.",
					() -> Einstellungen.ZEIT_NAMEN[Einstellungen.zeit()], Einstellungen::naechsteZeit));
			case "sichtfeld" -> l.add(liste("Sichtfeld", "Wie weit du zur Seite siehst. Ganz links: normal.",
					Einstellungen.FOV_WERTE, Einstellungen::fov, Einstellungen::fov, f -> f == 0 ? "Normal" : String.valueOf(f)));
			case "fadenkreuz", "farbe" -> {
				l.add(new Knopf("Form", "Form vom Fadenkreuz.",
						() -> Einstellungen.FADENKREUZ_NAMEN[Einstellungen.fadenkreuz()], Einstellungen::naechstesFadenkreuz));
				l.add(new Knopf("Farbe", "Farbe vom Fadenkreuz.", Einstellungen::farbName, Einstellungen::naechsteFarbe));
			}
			case "kristall_aura" -> {
				l.add(regler(Kampf.KRISTALL_SELBST, "Eigener Schaden", "So viele Herzen darf ein Kristall dir höchstens abziehen. Würde er dich töten, zündet sie ihn nie.",
						h -> "bis " + h + " ♥"));
				l.add(schalter(Kampf.KRISTALL_MONSTER, "Auch Monster", "Geht auch auf Monster in der Nähe, wenn kein Spieler da ist."));
			}
			case "reichweite" -> l.add(regler(Bewegung.REICHWEITE, "Schlag-Reichweite", "Normal sind 3 Blöcke, über 6 lehnt jeder Server ab.",
					w -> String.format(java.util.Locale.GERMANY, "%.1f Blöcke", w / 10.0)));
			case "kein_rueckstoss" -> l.add(regler(Bewegung.RUECKSTOSS, "Rückstoß", "Wie viel vom Stoß noch ankommt. Ganz links: gar nichts.", w -> w + " %"));
			case "truhen_leerer" -> {
				l.add(regler(Alltag.TRUHE_TEMPO, "Pause", "Pause zwischen zwei Items.", w -> w * 50 + " ms"));
				l.add(schalter(Alltag.TRUHE_ZU, "Danach zumachen", "Schließt die Truhe, wenn alles raus ist."));
			}
			case "ader_abbau" -> {
				l.add(regler(Alltag.ADER_MAX, "Höchstens", "So viele Blöcke baut er nach dem ersten von selbst ab.", w -> w + " Blöcke"));
				l.add(schalter(Alltag.ADER_BAUM, "Auch Bäume", "Baut auch Baumstämme als Ader ab."));
			}
			case "ziel_anzeige", "ruestung_anzeige", "tasten_anzeige", "status_leiste" -> l.add(new Knopf("Verschieben",
					"Im HUD-Editor mit der Maus dahin ziehen, wo du sie haben willst.", () -> "HUD bearbeiten  ›", () -> mc.setScreenAndShow(new HudEditor())));
			case "kill_aura" -> {
				l.add(schalter(Einstellungen.AURA_EIN_ZIEL, "Nur ein Ziel", "An: bleibt bei einem Gegner, bis er tot "
						+ "oder außer Reichweite ist. Aus: haut immer den nächsten."));
				l.add(regler(Einstellungen.AURA_WEITE, "Reichweite", "Wie weit die Aura haut. Normal sind 3 Blöcke. "
						+ "Mehr als etwa 3,5 merken Anti-Cheats leicht, über 6 lehnt jeder Server ab.",
						w -> String.format(java.util.Locale.ROOT, "%.1f Blöcke", w / 10.0)));
				l.add(regler(Einstellungen.AURA_HALTEN, "Erst beim Halten", "So lange musst du die Angriffstaste (Linksklick) halten, bis die Aura "
						+ "loslegt. Lässt du los, hört sie sofort auf. Ein kurzer Klick ist ein normaler Schlag. Ganz links: haut immer von selbst.",
						t -> t == 0 ? "haut immer" : String.format(java.util.Locale.GERMANY, "%.1f s", t / 10.0)));
				l.addAll(Ziele.schalter("kill_aura"));
				l.add(regler(Einstellungen.AURA_MENSCH, "Menschlich", "Aus: haut sofort, ohne hinzuschauen. Leicht: dreht "
						+ "sich zum Gegner. Normal: dazu Reaktionszeit, haut nur mit dem Gegner im Blick, ab und zu daneben. "
						+ "Stark: langsamer, unregelmäßiger, öfter daneben.", m -> Einstellungen.AURA_MENSCH_NAMEN[m]));
			}
			case "auto_mlg" -> {
				l.add(regler(Einstellungen.MLG_AB, "Ab Fallhöhe", "Ab wie vielen Blöcken Fall der Mod Wasser setzt. "
						+ "Es reicht irgendetwas davon in Leiste oder Inventar: Wassereimer, Pulverschnee, Süßbeeren, Leiter, Netz, Schleimblock, Heu.", b -> b + " Blöcke"));
				l.add(schalter(Einstellungen.MLG_AUFHEBEN, "Wasser aufheben", "Nach der Landung das Wasser wieder in den Eimer."));
			}
			case "holbot" -> {
				l.add(regler(Einstellungen.BOT_STUFE, "Cheats", "Ohne: Er weiß nur, was er selbst sieht. Etwas: Er weiß, wo in der Nähe Höhlen mit Erz sind, und läuft hin, gräbt sich aber nicht zu Erz hinter Wänden. "
						+ "Voll: Er weiß, wo das nächste Erz liegt, und gräbt sich direkt hin. Laufen und Kämpfen bleiben auch hier normal. Geht nur in deiner Welt und auf deinen Mod-Servern.", b -> Stufen.NAMEN[b]));
				l.add(schalter(Einstellungen.BOT_RUHE, "Ruhige Anzeige", "Solange der Hol-Bot arbeitet, siehst du nur Basen: keine Wege, "
						+ "Pfeile, Bauwerke, Items und Mobs."));
				l.add(schalter(Einstellungen.BOT_BERICHT, "Fehlerbericht", "Verlässt du die Welt, zeigt ein Fenster alles, was beim Hol-Bot schiefging, mit einem Knopf zum Kopieren. Jederzeit öffnen: !hol bericht"));
				l.add(schalter(Einstellungen.BOT_LERNT, "Lernt aus Fehlern", "Merkt sich je Welt, woran er gestorben ist, wo er hängen blieb und was zu lange gedauert hat, und macht es "
						+ "danach anders. Steuerst du kurz selbst und findest klar schneller Erz, schaut er sich das ab. Ansehen: !hol was hast du gelernt. Löschen: !hol vergiss was du gelernt hast."));
				l.add(schalter(Einstellungen.BOT_ANZEIGE, "Sagt, was er macht", "Zeigt oben, was der Hol-Bot gerade macht, und schreibt Zwischenmeldungen in den Chat (nur für dich). "
						+ "Aus: Es steht nirgends etwas, nur Antworten und das Ergebnis."));
				l.add(schalter(Einstellungen.BOT_ZEIGEN, "Plan zeigen", "Zeigt den Weg (orange = hier sprintet er), "
						+ "das Ziel, Monster und oben, was er gleich macht."));
				l.add(regler(Einstellungen.BOT_MONSTER, "Bei Monstern", "Was der Hol-Bot macht, wenn ein Monster "
					+ "kommt. Verteidigen: er wehrt sich nur gegen Monster, nie gegen Spieler; vor Creepern und bei wenig Leben läuft er weg.", b -> HolBot.MONSTER_MODI[b]));
				l.add(schalter(Einstellungen.BOT_AURA, "Kill-Aura im Kampf", "Wird er angegriffen, haut er jeden Gegner in Reichweite, sobald "
						+ "der Schlag geladen ist. Aus: er kämpft langsamer, dafür mit Pausen und Fehlschlägen."));
				l.add(regler(Einstellungen.BOT_ESSEN, "Essen-Vorrat", "So viel Essen will der Hol-Bot dabeihaben. Hat er weniger, "
					+ "jagt er nebenbei ein Tier, das er sieht, und macht danach weiter. 0 = aus.", b -> b == 0 ? "aus" : b + " Stück"));
			}
			case "speer" -> l.add(schalter(Einstellungen.SPEER_ZURUECK, "Zurückwechseln",
					"Nach deinem Stich wieder das Item von vorher in die Hand nehmen."));
			default -> {
				ModLaden.Eintrag mod = id.startsWith("mod:") ? ModLaden.finden(id.substring(4)) : null;
				if (mod != null) {
					l.add(new Knopf("Version", "Diese Version passt zu Minecraft 26.2 und zu den anderen Mods hier.",
							() -> mod.haupt().version(), null));
					l.add(new Knopf("Auf Modrinth", "Öffnet die Seite des Mods im Browser.", () -> "Öffnen",
							() -> Util.getPlatform().openUri(mod.seite())));
					l.add(new Knopf("Mods-Ordner", "Öffnet den Ordner mit allen Mods.", () -> "Öffnen",
							() -> Util.getPlatform().openPath(ModLaden.ordner())));
				}
			}
		}
		return l;
	}
}
