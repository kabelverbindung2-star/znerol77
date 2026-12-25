package de.znerol.survivalhelfer.client;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** Alle Hacks, die man an- und ausschalten kann. Das Menü und die Tasten nutzen diese Liste. */
public final class Hacks {
	public static final String SEHEN = "Sehen";
	public static final String BEWEGEN = "Bewegen";
	public static final String UEBERLEBEN = "Überleben";
	public static final String KAMPF = "Kampf";
	public static final String AUSSEHEN = "Aussehen";

	/**
	 * Ein Hack. {@code symbol} ist das Item, das im Menü als Bild gezeigt wird,
	 * {@code text} die kurze Erklärung, wenn man mit der Maus drauf zeigt.
	 */
	public record Hack(String id, String name, String kategorie, int standardTaste,
			BooleanSupplier an, Consumer<Boolean> setzen, Supplier<Item> symbol, String text) {
		public boolean istAn() {
			return an.getAsBoolean();
		}
	}

	private static final int KEINE = GLFW.GLFW_KEY_UNKNOWN;

	public static final List<Hack> ALLE = List.of(
			new Hack("xray", "X-Ray", SEHEN, GLFW.GLFW_KEY_J, () -> HelferState.xray, v -> HelferState.xray = v,
					() -> Items.DIAMOND_ORE, "Nur Erze, Spawner und Lava sind zu sehen."),
			new Hack("hell", "Hell", SEHEN, GLFW.GLFW_KEY_H, () -> HelferState.fullbright, v -> HelferState.fullbright = v,
					() -> Items.TORCH, "Alles ist hell, auch nachts und in Höhlen."),
			new Hack("truhen_esp", "Truhen-ESP", SEHEN, KEINE, () -> HelferState.truhenEsp, v -> HelferState.truhenEsp = v,
					() -> Items.CHEST, "Truhen, Fässer und Shulkerkisten in der Nähe werden markiert."),
			new Hack("base_esp", "Base-ESP", SEHEN, KEINE, () -> HelferState.baseEsp, v -> HelferState.baseEsp = v,
					() -> Items.SHULKER_BOX, "Findet Basen in geladenen Chunks: Shulker, Endertruhen, Zaubertische, Ambosse, Schilder, viele Kisten, "
							+ "Redstone, Rahmen, zahme Tiere … Liest nur, was dein Spiel schon hat, schickt nichts an den Server."),
			new Hack("mob_esp", "Mob-ESP", SEHEN, KEINE, () -> HelferState.mobEsp, v -> HelferState.mobEsp = v,
					() -> Items.ZOMBIE_HEAD, "Die ausgewählten Mobs leuchten durch Wände."),
			new Hack("mob_radar", "Mob-Radar", SEHEN, KEINE, () -> HelferState.mobRadar, v -> HelferState.mobRadar = v,
					() -> Items.SCULK_SENSOR, "Zeigt die nächsten ausgewählten Mobs mit Entfernung, dazu Pfeile ums Fadenkreuz."),
			new Hack("mob_warnung", "Mob-Warnung", SEHEN, KEINE, () -> HelferState.mobWarnung, v -> HelferState.mobWarnung = v,
					() -> Items.BELL, "Ton und Anzeige, wenn ein ausgewählter Mob zu nah kommt."),
			new Hack("item_esp", "Item-ESP", SEHEN, KEINE, () -> HelferState.itemEsp, v -> HelferState.itemEsp = v,
					() -> Items.DIAMOND, "Gegenstände am Boden leuchten in ihrer Seltenheits-Farbe, mit Namen und Lichtstrahl (Rechtsklick)."),
			new Hack("spawn_anzeige", "Spawn-Anzeige", SEHEN, KEINE, () -> HelferState.spawnAnzeige, v -> HelferState.spawnAnzeige = v,
					() -> Items.REDSTONE_TORCH, "Rote Kreuze: hier können Monster entstehen. Gelb: nur nachts. Fackeln hin, dann ist Ruhe."),
			new Hack("freecam", "Freecam", SEHEN, KEINE, () -> HelferState.freecam, v -> HelferState.freecam = v,
					() -> Items.ENDER_EYE, "Die Kamera fliegt frei herum. Doppelt W/S: schneller/langsamer. Taste B: deine Figur steuern, die Kamera fliegt als Drohne mit."),
			new Hack("tracers", "Tracers", SEHEN, KEINE, () -> HelferState.tracers, v -> HelferState.tracers = v,
					() -> Items.LEAD, "Linien von der Bildmitte zu allen Spielern (rot = nah, gelb, grün = weit)."),
			new Hack("nametags", "Nametags", SEHEN, KEINE, () -> HelferState.nametags, v -> HelferState.nametags = v,
					() -> Items.NAME_TAG, "Große Namen über Spielern, auch durch Wände: Leben (Herzen) und Entfernung."),
			new Hack("loch_esp", "Hole-ESP", SEHEN, KEINE, () -> HelferState.lochEsp, v -> HelferState.lochEsp = v,
					() -> Items.OBSIDIAN, "Für Kristall-PvP: markiert 1-Block-Löcher, die rundum aus Obsidian/Bedrock sind. Darin bist du vor "
							+ "Endkristall-Explosionen geschützt (grün = nur Bedrock). Zeigt NICHT, wo gegraben wurde – dafür: Grab-Spuren."),
			new Hack("kuchen", "Pie-Chart", SEHEN, KEINE, () -> HelferState.kuchen, v -> HelferState.kuchen = v,
					() -> Items.PUMPKIN_PIE, "Winzig in der Ecke: wie viele Kisten, Endertruhen, Shulker, Spawner und Trichter um dich herum sind. Zählt alle paar Sekunden neu."),
			new Hack("esp_pfeile", "ESP-Pfeile", SEHEN, KEINE, Esp.PFEILE::an, v -> Esp.PFEILE.setzen(v ? 1 : 0),
					() -> Items.ARROW, "Kleine Pfeile am Fadenkreuz, die zum nächsten Ziel der ESPs zeigen. Aus = nirgends Pfeile. "
							+ "Rechtsklick: Haken-Liste, bei welchen ESPs."),
			new Hack("block_esp", "Block-ESP", SEHEN, KEINE, () -> HelferState.blockEsp, v -> HelferState.blockEsp = v,
					() -> Items.SPYGLASS, "Umrandet Blöcke, die du selbst aussuchst (Rechtsklick → Blöcke wählen, mit Suche), durch Wände."),
			new Hack("grab_spuren", "Grab-Spuren", SEHEN, KEINE, () -> HelferState.grabSpuren, v -> HelferState.grabSpuren = v,
					() -> Items.IRON_PICKAXE, "Zeigt unter der Erde, wo ein Spieler gegraben hat: gerade 1×2-Gänge (blau), 1×1-Schächte nach "
							+ "unten (rot), Treppen (orange). Die Natur macht so etwas nicht. Führt oft zu Basen."),
			new Hack("flugbahn", "Flugbahnen", SEHEN, KEINE, () -> HelferState.flugbahn, v -> HelferState.flugbahn = v,
					() -> Items.ENDER_PEARL, "Zeigt, wo Pfeil (beim Spannen), Perle, Dreizack, Windkugel oder Trank landet: Der Block wird markiert. Triffst du "
							+ "jemanden, leuchtet er grün."),
			new Hack("ziel_esp", "Ziel-ESP", SEHEN, KEINE, () -> HelferState.zielEsp, v -> HelferState.zielEsp = v,
					() -> Items.TARGET, "Markiert den Gegner, den du zuletzt gehauen hast, mit seinem Leben."),
			new Hack("info", "Koordinaten", SEHEN, GLFW.GLFW_KEY_K, () -> HelferState.infoAnzeige, v -> HelferState.infoAnzeige = v,
					() -> Items.COMPASS, "Zeigt X, Y, Z, Richtung und Waypoints."),

			new Hack("fliegen", "Fly", BEWEGEN, GLFW.GLFW_KEY_V, () -> HelferState.fly, v -> HelferState.fly = v,
					() -> Items.FEATHER, "2x Leertaste, dann fliegst du wie im Kreativmodus."),
			new Hack("kein_fallschaden", "Kein Fallschaden", BEWEGEN, GLFW.GLFW_KEY_M, () -> HelferState.noFall, v -> HelferState.noFall = v,
					() -> Items.SLIME_BLOCK, "Du kannst aus jeder Höhe fallen."),
			new Hack("auto_sprint", "Auto-Sprint", BEWEGEN, GLFW.GLFW_KEY_N, () -> HelferState.autoSprint, v -> HelferState.autoSprint = v,
					() -> Items.SUGAR, "Du sprintest immer, wenn du nach vorne läufst."),
			new Hack("sprung_ohne_pause", "Sprung ohne Pause", BEWEGEN, KEINE, () -> HelferState.sprungOhnePause, v -> HelferState.sprungOhnePause = v,
					() -> Items.RABBIT_FOOT, "Beim Halten der Leertaste springst du ohne Pause."),

			new Hack("auto_laufen", "Auto-Laufen", BEWEGEN, KEINE, () -> HelferState.autoLaufen, v -> HelferState.autoLaufen = v,
					() -> Items.LEATHER_BOOTS, "Du läufst von selbst geradeaus (wie W gedrückt halten)."),
			new Hack("speed", "Speed", BEWEGEN, KEINE, () -> HelferState.speed, v -> HelferState.speed = v,
					() -> Items.GOLDEN_BOOTS, "Am Boden läufst du deutlich schneller."),
			new Hack("jesus", "Jesus", BEWEGEN, KEINE, () -> HelferState.jesus, v -> HelferState.jesus = v,
					() -> Items.LILY_PAD, "Du läufst über Wasser und Lava. Schleichen: untertauchen."),
			new Hack("spider", "Spider", BEWEGEN, KEINE, () -> HelferState.spider, v -> HelferState.spider = v,
					() -> Items.COBWEB, "Lauf gegen eine Wand, dann kletterst du sie hoch."),
			new Hack("elytra_fly", "Elytra-Fly", BEWEGEN, KEINE, () -> HelferState.elytraFly, v -> HelferState.elytraFly = v,
					() -> Items.ELYTRA, "Mit der Elytra fliegen ohne Raketen: W = in Blickrichtung, Leertaste hoch, Schleichen runter, loslassen = schweben."),
			new Hack("boot_fly", "Boot-Fly", BEWEGEN, KEINE, () -> HelferState.bootFly, v -> HelferState.bootFly = v,
					() -> Items.OAK_BOAT, "Im Boot (oder auf dem Pferd): Leertaste hoch, Schleichen runter."),

			new Hack("scaffold", "Scaffold", BEWEGEN, KEINE, () -> HelferState.scaffold, v -> HelferState.scaffold = v,
					() -> Items.SCAFFOLDING, "Setzt beim Laufen Blöcke unter deine Füße (Brücke). Im Stehen springen: Turm. Nimmt Blöcke aus Leiste und Inventar. Schleichen: Pause."),
			new Hack("safe_walk", "Safe-Walk", BEWEGEN, KEINE, () -> HelferState.safeWalk, v -> HelferState.safeWalk = v,
					() -> Items.CHAINMAIL_BOOTS, "Du fällst nicht von Kanten, läufst aber normal schnell. Springen geht weiter."),
			new Hack("parkour", "Parkour", BEWEGEN, KEINE, () -> HelferState.parkour, v -> HelferState.parkour = v,
					() -> Items.RABBIT_HIDE, "Springt genau an der Kante von selbst ab."),
			new Hack("schnell_klettern", "Schnell-Klettern", BEWEGEN, KEINE, () -> HelferState.schnellKlettern, v -> HelferState.schnellKlettern = v,
					() -> Items.LADDER, "Leitern und Ranken doppelt so schnell hoch."),
			new Hack("no_slow", "No-Slow", BEWEGEN, KEINE, () -> HelferState.noSlow, v -> HelferState.noSlow = v,
					() -> Items.HONEY_BLOCK, "Beim Essen, Blocken und Bogenspannen läufst du normal schnell weiter."),
			new Hack("inv_laufen", "Inventar-Laufen", BEWEGEN, KEINE, () -> HelferState.invLaufen, v -> HelferState.invLaufen = v,
					() -> Items.CHEST_MINECART, "Im Inventar, in Truhen und in diesem Menü weiterlaufen und springen."),
			new Hack("elytra_wechsel", "Elytra-Wechsel", BEWEGEN, KEINE, () -> false, v -> {
						if (v) {
							Alltag.elytraWechsel(net.minecraft.client.Minecraft.getInstance());
						}
					},
					() -> Items.PHANTOM_MEMBRANE, "Ein Druck: Brustpanzer gegen Elytra tauschen und zurück. Am besten eine Taste geben (Rechtsklick)."),
			new Hack("auto_schleichen", "Auto-Schleichen", BEWEGEN, KEINE, () -> HelferState.autoSchleichen, v -> HelferState.autoSchleichen = v,
					() -> Items.LEATHER_LEGGINGS, "Du schleichst die ganze Zeit (fällst nicht von Kanten)."),

			new Hack("auto_tool", "Auto-Werkzeug", UEBERLEBEN, KEINE, () -> HelferState.autoTool, v -> HelferState.autoTool = v,
					() -> Items.DIAMOND_PICKAXE, "Nimmt beim Abbauen das beste Werkzeug aus der Leiste."),
			new Hack("abbau_3x3", "Flächen-Abbau", UEBERLEBEN, KEINE, () -> HelferState.abbau3x3, v -> HelferState.abbau3x3 = v,
					() -> Items.NETHERITE_PICKAXE, "Baut mit dem richtigen Werkzeug 3x3 (oder 5x5) Blöcke auf einmal ab."),
			new Hack("auto_essen", "Auto-Essen", UEBERLEBEN, KEINE, () -> HelferState.autoEssen, v -> HelferState.autoEssen = v,
					() -> Items.BREAD, "Isst automatisch, wenn du Hunger hast."),
			new Hack("leben_warnung", "Leben-Warnung", UEBERLEBEN, KEINE, () -> HelferState.lebenWarnung, v -> HelferState.lebenWarnung = v,
					() -> Items.TOTEM_OF_UNDYING, "Blinkt und piept, wenn du wenig Leben hast (ab wie vielen Herzen: Rechtsklick)."),
			new Hack("auto_mlg", "Auto-MLG", UEBERLEBEN, KEINE, () -> HelferState.autoMlg, v -> HelferState.autoMlg = v,
					() -> Items.WATER_BUCKET, "Rettet dich bei tiefen Stürzen, auch auf Blättern. Nimmt das Billigste, was du dabei hast: Wasser (hebt es wieder auf), Beeren, Leiter, Netz, Schleim, Heu, im Notfall Windkugel oder Enderperle."),
			new Hack("todespunkt", "Todespunkt", UEBERLEBEN, KEINE, () -> HelferState.todespunkt, v -> HelferState.todespunkt = v,
					() -> Items.RECOVERY_COMPASS, "Stirbst du, wird die Stelle als Waypoint gespeichert, damit du deine Sachen wiederfindest."),
			new Hack("fast_use", "Fast-Use", UEBERLEBEN, KEINE, () -> HelferState.fastUse, v -> HelferState.fastUse = v,
					() -> Items.EXPERIENCE_BOTTLE, "Rechtsklick ohne Pause: Blöcke setzen, Erfahrungsflaschen und Perlen werfen geht viel schneller."),
			new Hack("wetter_melder", "Wetter-Melder", UEBERLEBEN, KEINE, () -> HelferState.wetterMelder, v -> HelferState.wetterMelder = v,
					() -> Items.WATER_BUCKET, "Schreibt in den Chat, wenn es anfängt zu regnen, ein Gewitter kommt oder der Regen aufhört."),
			new Hack("auto_reconnect", "Auto-Reconnect", UEBERLEBEN, KEINE, () -> HelferState.autoReconnect, v -> HelferState.autoReconnect = v,
					() -> Items.REPEATER, "Fliegst du vom Mod-Server, verbindet der Mod nach 5 Sekunden neu."),
			new Hack("haltbarkeit", "Haltbarkeits-Warnung", UEBERLEBEN, KEINE, () -> HelferState.haltbarkeit, v -> HelferState.haltbarkeit = v,
					() -> Items.ANVIL, "Warnt mit Ton, bevor dein Werkzeug oder deine Waffe kaputtgeht."),

			new Hack("auto_ruestung", "Auto-Rüstung", UEBERLEBEN, KEINE, () -> HelferState.autoRuestung, v -> HelferState.autoRuestung = v,
					() -> Items.DIAMOND_CHESTPLATE, "Zieht immer die beste Rüstung aus deinem Inventar an. Eine Elytra lässt er an."),
			new Hack("truhen_leerer", "Truhen-Leerer", UEBERLEBEN, KEINE, () -> HelferState.truhenLeerer, v -> HelferState.truhenLeerer = v,
					() -> Items.HOPPER, "Machst du eine Truhe, ein Fass oder eine Shulkerkiste auf, holt er schnell alles raus. Endertruhen nicht. Tempo: Rechtsklick."),
			new Hack("nachfuellen", "Nachfüllen", UEBERLEBEN, KEINE, () -> HelferState.nachfuellen, v -> HelferState.nachfuellen = v,
					() -> Items.BUNDLE, "Ist ein Stapel in der Hand leer oder dein Werkzeug kaputt, kommt sofort Nachschub aus dem Inventar."),
			new Hack("auto_angeln", "Auto-Angeln", UEBERLEBEN, KEINE, () -> HelferState.autoAngeln, v -> HelferState.autoAngeln = v,
					() -> Items.FISHING_ROD, "Einmal selbst auswerfen: Beißt ein Fisch, holt er ihn ein und wirft neu aus."),
			new Hack("auto_ernte", "Auto-Ernte", UEBERLEBEN, KEINE, () -> HelferState.autoErnte, v -> HelferState.autoErnte = v,
					() -> Items.GOLDEN_HOE, "Lauf übers Feld: Reife Pflanzen werden geerntet und gleich neu gepflanzt."),
			new Hack("ader_abbau", "Ader-Abbau", UEBERLEBEN, KEINE, () -> HelferState.aderAbbau, v -> HelferState.aderAbbau = v,
					() -> Items.DIAMOND_PICKAXE, "Baust du ein Erz oder einen Stamm ab, folgt der Rest der Ader in Reichweite von selbst. Schleichen: nur ein Block."),
			new Hack("schnell_perle", "Schnell-Perle", KAMPF, KEINE, () -> false, v -> {
						if (v) {
							Alltag.perle(net.minecraft.client.Minecraft.getInstance());
						}
					},
					() -> Items.ENDER_PEARL, "Ein Druck wirft eine Enderperle, egal wo sie liegt, und wechselt zurück. Am besten eine Taste geben (Rechtsklick)."),
			new Hack("kein_rueckstoss", "Kein Rückstoß", KAMPF, KEINE, () -> HelferState.keinRueckstoss, v -> HelferState.keinRueckstoss = v,
					() -> Items.ANVIL, "Treffer und Explosionen stoßen dich nicht weg. Wie viel übrig bleibt: Rechtsklick."),
			new Hack("reichweite", "Reichweite", KAMPF, KEINE, () -> HelferState.reichweite, v -> HelferState.reichweite = v,
					() -> Items.TRIDENT, "Du haust und baust weiter als normal. Schläge bis 6 Blöcke (Rechtsklick), Blöcke 1 weiter."),
			new Hack("anker_helfer", "Anker-Helfer", KAMPF, KEINE, () -> HelferState.ankerHelfer, v -> HelferState.ankerHelfer = v,
					() -> Items.RESPAWN_ANCHOR, "Rechtsklick auf einen Seelenanker halten: lädt ihn mit Leuchtstein und zündet ihn. Nicht im Nether. Vorsicht, trifft dich auch!"),
			new Hack("schild_brecher", "Shield-Breaker", KAMPF, KEINE, () -> HelferState.schildBrecher, v -> HelferState.schildBrecher = v,
					() -> Items.SHIELD, "Blockt dein Gegner mit dem Schild, nimmt der Mod deine Axt (aus der Leiste): Ein Schlag und sein Schild ist 5 Sekunden aus. Danach zurück zum Schwert."),
			new Hack("auto_totem", "Auto-Totem", KAMPF, KEINE, () -> HelferState.autoTotem, v -> HelferState.autoTotem = v,
					() -> Items.TOTEM_OF_UNDYING, "Legt immer ein Totem aus dem Inventar in die zweite Hand."),
			new Hack("kill_aura", "Kill-Aura", KAMPF, KEINE, () -> HelferState.killAura, v -> HelferState.killAura = v,
					() -> Items.NETHERITE_SWORD, "Haut automatisch Spieler und Monster in deiner Nähe (Spieler zuerst), solange du die Angriffstaste hältst (ab 0,5 s). Rechtsklick: ab wann, Reichweite, nur ein Ziel, wen sie haut, wie menschlich."),
			new Hack("trigger_bot", "Trigger-Bot", KAMPF, KEINE, () -> HelferState.triggerBot, v -> HelferState.triggerBot = v,
					() -> Items.CROSSBOW, "Haut automatisch, wenn dein Fadenkreuz auf einem Gegner ist."),
			new Hack("kritisch", "Kritische Treffer", KAMPF, KEINE, () -> HelferState.kritisch, v -> HelferState.kritisch = v,
					() -> Items.BLAZE_POWDER, "Jeder Schlag im Stehen wird ein kritischer Treffer (nicht beim Sprinten)."),
			new Hack("spieler_esp", "Spieler-ESP", KAMPF, KEINE, () -> HelferState.spielerEsp, v -> HelferState.spielerEsp = v,
					() -> Items.PLAYER_HEAD, "Andere Spieler leuchten durch Wände."),
			new Hack("kristall_aura", "Crystal-Aura", KAMPF, KEINE, () -> HelferState.kristallAura, v -> HelferState.kristallAura = v,
					() -> Items.END_CRYSTAL, "Setzt End-Kristalle (aus der Leiste) auf Obsidian/Bedrock neben Gegner und zerschlägt sie. Sucht die Stelle mit dem meisten Schaden und passt auf dein Leben auf (Rechtsklick)."),
			new Hack("mace_helfer", "Mace-Helfer", KAMPF, KEINE, () -> HelferState.maceHelfer, v -> HelferState.maceHelfer = v,
					() -> Items.MACE, "Fällst du mit dem Streitkolben in der Hand, dreht er deinen Blick leicht und weich zum Gegner unter dir "
							+ "und haut, sobald er im Fadenkreuz ist. Nur Gegner, die schon fast vor dir sind. Rechtsklick: Stärke, Auto-Schlag."),
			new Hack("mace_swap", "Mace-Swap", KAMPF, KEINE, () -> HelferState.maceSwap, v -> HelferState.maceSwap = v,
					() -> Items.MACE, "Schlägst du im Fallen zu, nimmt der Mod den Streitkolben aus der Leiste (mehr Schaden, je tiefer du fällst)."),
			new Hack("w_tap", "W-Tap", KAMPF, KEINE, () -> HelferState.wTap, v -> HelferState.wTap = v,
					() -> Items.IRON_BOOTS, "Nach jedem Treffer kurz Sprint aus und wieder an: Der nächste Schlag stößt den Gegner wieder weit weg."),
			new Hack("jump_reset", "Jump-Reset", KAMPF, KEINE, () -> HelferState.jumpReset, v -> HelferState.jumpReset = v,
					() -> Items.SLIME_BALL, "Wirst du getroffen, springst du im gleichen Moment: Du fliegst weniger weit weg."),
			new Hack("auto_clicker", "Auto-Clicker", KAMPF, KEINE, () -> HelferState.autoClicker, v -> HelferState.autoClicker = v,
					() -> Items.STONE_BUTTON, "Linke Maustaste halten: Der Mod haut jedes Mal, sobald dein Schlag aufgeladen ist."),
			new Hack("treffer_partikel", "Treffer-Partikel", KAMPF, KEINE, () -> HelferState.trefferPartikel, v -> HelferState.trefferPartikel = v,
					() -> Items.GLOWSTONE_DUST, "Bei jedem Treffer sprühen extra Funken."),
			new Hack("aim_assist", "Aim-Assist", KAMPF, KEINE, () -> HelferState.aimAssist, v -> HelferState.aimAssist = v,
					() -> Items.TARGET, "Zieht dein Fadenkreuz langsam auf den Gegner, der schon fast im Fadenkreuz ist."),

			new Hack("ziel_anzeige", "Ziel-Anzeige", AUSSEHEN, KEINE, HudMehr.ZIEL::an, v -> HudMehr.ZIEL.setzen(v ? 1 : 0),
					() -> Items.PLAYER_HEAD, "Karte vom Gegner: Bild, Name, Leben, Rüstung, Abstand und wer gewinnt."),
			new Hack("ruestung_anzeige", "Rüstungs-Anzeige", AUSSEHEN, KEINE, HudMehr.RUESTUNG::an, v -> HudMehr.RUESTUNG.setzen(v ? 1 : 0),
					() -> Items.NETHERITE_CHESTPLATE, "Deine Rüstung und das Item in der Hand mit Haltbarkeit."),
			new Hack("tasten_anzeige", "Tasten-Anzeige", AUSSEHEN, KEINE, HudMehr.TASTEN::an, v -> HudMehr.TASTEN.setzen(v ? 1 : 0),
					() -> Items.STONE_BUTTON, "Zeigt W A S D, Leertaste und Maus-Klicks pro Sekunde (CPS)."),
			new Hack("status_leiste", "Status-Leiste", AUSSEHEN, KEINE, HudMehr.LEISTE::an, v -> HudMehr.LEISTE.setzen(v ? 1 : 0),
					() -> Items.NAME_TAG, "Kleine Leiste mit FPS, Ping und deinem Tempo."),
			new Hack("musik", "Musik-Player", AUSSEHEN, KEINE, Musik::laeuft, Musik::schalten,
					() -> Items.JUKEBOX, "Spielt deine eigenen Lieder (mp3, ogg, wav) aus dem Musik-Ordner. Nur du hörst sie. Im Chat: !musik, !musik weiter, !musik <Name>."),
			new Hack("kein_nebel", "Kein Nebel", AUSSEHEN, KEINE, PvpOptik.KEIN_NEBEL::an, v -> PvpOptik.KEIN_NEBEL.setzen(v ? 1 : 0),
					() -> Items.GLASS, "Klare Sicht im Nether, unter Wasser und in Lava."),
			new Hack("kleine_offhand", "Kleine Offhand", AUSSEHEN, KEINE, PvpOptik.KLEINE_OFFHAND::an, v -> PvpOptik.KLEINE_OFFHAND.setzen(v ? 1 : 0),
					() -> Items.SHIELD, "Schild, Totem oder was du sonst in der zweiten Hand hast, ist kleiner und tiefer. Größe: Rechtsklick."),
			new Hack("low_fire", "Low Fire", AUSSEHEN, KEINE, PvpOptik.LOW_FIRE::an, v -> PvpOptik.LOW_FIRE.setzen(v ? 1 : 0),
					() -> Items.CAMPFIRE, "Brennst du, sind die Flammen nur unten im Bild und du siehst noch was. Höhe: Rechtsklick."),
			new Hack("keine_explosion", "Keine Explosion", AUSSEHEN, KEINE, PvpOptik.KEINE_EXPLOSION::an, v -> PvpOptik.KEINE_EXPLOSION.setzen(v ? 1 : 0),
					() -> Items.END_CRYSTAL, "Kein Rauch und kein Blitz bei Kristallen, Ankern, TNT und Creepern. Ton, Schaden und Rückstoß bleiben."),
			new Hack("kein_totem", "Kein Totem-Bild", AUSSEHEN, KEINE, PvpOptik.KEIN_TOTEM::an, v -> PvpOptik.KEIN_TOTEM.setzen(v ? 1 : 0),
					() -> Items.TOTEM_OF_UNDYING, "Rettet dich ein Totem, fliegt es nicht mehr groß durchs Bild."),
			new Hack("kein_wackeln", "Kein Wackeln", AUSSEHEN, KEINE, PvpOptik.KEIN_WACKELN::an, v -> PvpOptik.KEIN_WACKELN.setzen(v ? 1 : 0),
					() -> Items.BELL, "Das Bild kippt nicht mehr, wenn du getroffen wirst."),
			new Hack("sauber", "Sauberer Bildschirm", AUSSEHEN, KEINE, Einstellungen.SAUBER::an, v -> Einstellungen.SAUBER.setzen(v ? 1 : 0),
					() -> Items.GLASS, "Vom Client ist nichts zu sehen: keine Anzeigen, Markierungen und Meldungen, kein X-Ray. Der Hol-Bot und Hilfen ohne Anzeige "
							+ "laufen weiter. Geht auch mit !sauber. Nur dein Bild ändert sich, für den Server bleibt alles gleich.")
	);

	private Hacks() {
	}
}
