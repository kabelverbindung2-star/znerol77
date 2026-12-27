package de.znerol.survivalhelfer.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Freecam (neu seit 1.36.0): Nur die Kamera fliegt frei herum, auch durch Wände. Die Kamera hängt nicht mehr an einer
 * eigenen unsichtbaren Figur, sondern wird direkt gesetzt: kein Wackeln, Hotbar und Leben bleiben sichtbar, deine Figur
 * wird gezeichnet. Wirst du angegriffen, leuchtet der Rand und oben steht, wer dich haut.
 */
public final class Freecam {
	private static boolean aktiv;
	private static Vec3 pos = Vec3.ZERO;
	private static Vec3 posAlt = Vec3.ZERO;
	private static float yaw;
	private static float pitch;
	private static Vec3 tempoJetzt = Vec3.ZERO;
	private static CameraType vorherPerspektive;
	private static boolean smartCullVorher;
	private static int warnung;
	private static String angreifer = "";
	private static int letzteVerletzung;

	private Freecam() {
	}

	public static boolean aktiv() {
		return aktiv;
	}

	/** Kamera-Position für dieses Bild (weich zwischen zwei Ticks). */
	public static Vec3 position(float teil) {
		return posAlt.lerp(pos, teil);
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}

	/** Mausbewegung (wie beim Spieler). */
	public static void drehen(double dx, double dy) {
		yaw += (float) dx * 0.15F;
		pitch = Mth.clamp(pitch + (float) dy * 0.15F, -90F, 90F);
	}

	public static void starten(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || aktiv) {
			return;
		}
		aktiv = true;
		wer = p;
		neu = 0;
		pos = p.getEyePosition();
		posAlt = pos;
		yaw = p.getYRot();
		pitch = p.getXRot();
		tempoJetzt = Vec3.ZERO;
		figur = false;
		warnung = 0;
		letzteVerletzung = p.hurtTime;
		// Immer aus der Ich-Sicht (in F5 wären vorne/hinten und links/rechts vertauscht)
		vorherPerspektive = mc.options.getCameraType();
		mc.options.setCameraType(CameraType.FIRST_PERSON);
		// In Wänden nichts wegschneiden (sonst sieht man in Höhlen und durch Wände fast nichts)
		smartCullVorher = mc.smartCull;
		mc.smartCull = false;
	}

	public static void beenden(Minecraft mc) {
		if (!aktiv) {
			return;
		}
		aktiv = false;
		figur = false;
		wer = null;
		if (vorherPerspektive != null) {
			mc.options.setCameraType(vorherPerspektive);
			vorherPerspektive = null;
		}
		mc.smartCull = smartCullVorher;
		if (fenster != null && fenster == mc.gui.screen()) {
			mc.mouseHandler.releaseMouse(); // jetzt ist sein Fenster wieder zu sehen
		}
		fenster = null;
	}

	private static net.minecraft.client.gui.screens.Screen fenster;
	private static long selbstAuf;

	/** Du hast gerade selbst auf "Inventar" gedrückt: das willst du auch sehen. */
	public static void inventarTaste() {
		selbstAuf = System.currentTimeMillis();
		Minecraft mc = Minecraft.getInstance();
		if (verborgen(mc)) {
			mc.player.sendOverlayMessage(Component.literal("Dein Inventar geht auf, sobald der Bot mit seinem Fenster fertig ist"));
		}
	}

	private static boolean vonDir;

	/**
	 * Minecraft macht gerade ein Fenster auf, weil du eine Taste gedrückt hast. Der Druck kann schon länger her sein (solange der Bot sein
	 * Fenster offen hatte). Würde es versteckt, sähest du nichts und der Bot wartete ewig darauf, dass du es zumachst.
	 */
	public static void vonDir(boolean an) {
		vonDir = an;
	}

	/**
	 * Du steuerst nur die Kamera, der Bot die Figur: Klicks, Wegwerfen, Hand wechseln und Hotbar gehen dann nicht an die Figur. Sonst haut sie
	 * zu oder macht eine Kiste auf, die du gar nicht siehst.
	 */
	public static boolean nurKamera() {
		return aktiv && !figur && HolBot.aktiv();
	}

	/** Soll dieser Tastendruck nicht bei der Figur ankommen? */
	public static boolean schlucken(com.mojang.blaze3d.platform.InputConstants.Key taste) {
		if (!nurKamera()) {
			return false;
		}
		net.minecraft.client.Options o = Minecraft.getInstance().options;
		return java.util.stream.Stream.concat(java.util.stream.Stream.of(o.keyAttack, o.keyUse, o.keyPickItem, o.keyDrop, o.keySwapOffhand), java.util.Arrays.stream(o.keyHotbarSlots))
				.anyMatch(k -> net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(k).equals(taste));
	}

	/** Ein Fenster geht auf. Ist es vom Bot, während du in der Freecam bist? Dann bleibt es unsichtbar und die Maus bei der Kamera. */
	public static boolean verstecken(net.minecraft.client.gui.screens.Screen s) {
		fenster = aktiv && !figur && !vonDir && HolBot.aktiv() && s instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>
				&& System.currentTimeMillis() - selbstAuf > 700 ? s : null;
		return fenster != null;
	}

	/** Ist gerade nur ein verstecktes Fenster vom Bot offen? */
	public static boolean verborgen(Minecraft mc) {
		return aktiv && fenster != null && mc.gui.screen() == fenster;
	}

	/** Steuerst du gerade deine Figur, während die Kamera wie eine Drohne mitfliegt? */
	private static boolean figur;
	private static Vec3 figurAlt = Vec3.ZERO;

	public static boolean steuertFigur() {
		return aktiv && figur;
	}

	/** Taste: zwischen Kamera fliegen und Figur steuern wechseln. */
	public static void umschalten(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (!aktiv || p == null) {
			return;
		}
		if (verborgen(mc)) {
			p.closeContainer(); // du übernimmst die Figur: das unsichtbare Fenster vom Bot würde deine Tasten blockieren
		}
		figur = !figur;
		figurAlt = p.position();
		tempoJetzt = Vec3.ZERO;
		if (figur) {
			p.setYRot(yaw); // W läuft dahin, wohin du schaust
			p.setXRot(pitch);
		} else {
			figurLos(mc);
		}
		p.sendOverlayMessage(Component.literal(figur ? "Du steuerst deine Figur, die Kamera fliegt mit" : "Du steuerst die Kamera"));
	}

	private static void figurLos(Minecraft mc) {
		mc.options.keyAttack.setDown(false);
		mc.options.keyUse.setDown(false);
	}

	private static boolean vorAlt;
	private static boolean rueckAlt;
	private static long vorZeit;
	private static long rueckZeit;

	/** Doppelt W tippen = schneller, doppelt S = langsamer. Halten ändert nichts. */
	private static void tempoTippen(Minecraft mc) {
		boolean vor = HolBot.physisch(mc, mc.options.keyUp);
		boolean rueck = HolBot.physisch(mc, mc.options.keyDown);
		long jetzt = System.currentTimeMillis();
		if (vor && !vorAlt) {
			if (jetzt - vorZeit < 300) {
				tempoAendern(mc, 1);
				vorZeit = 0;
			} else {
				vorZeit = jetzt;
			}
		}
		if (rueck && !rueckAlt) {
			if (jetzt - rueckZeit < 300) {
				tempoAendern(mc, -1);
				rueckZeit = 0;
			} else {
				rueckZeit = jetzt;
			}
		}
		vorAlt = vor;
		rueckAlt = rueck;
	}

	private static void tempoAendern(Minecraft mc, int richtung) {
		int t = Einstellungen.FREECAM_TEMPO.wert();
		int schritt = Math.max(1, t / 3);
		Einstellungen.FREECAM_TEMPO.setzen(t + richtung * schritt);
		if (mc.player != null) {
			mc.player.sendOverlayMessage(Component.literal("Kamera-Tempo " + Einstellungen.FREECAM_TEMPO.wert()));
		}
	}

	/** Läuft der Hol-Bot, steuert er die Figur: dann zählen für die Kamera nur deine echten Tasten. */
	private static boolean taste(Minecraft mc, net.minecraft.client.KeyMapping k) {
		return HolBot.aktiv() ? HolBot.physisch(mc, k) : k.isDown();
	}

	/** Figur anhalten? Nur ohne Hol-Bot (mit Bot läuft die Figur weiter, und du schaust mit der Kamera zu). */
	public static boolean figurAnhalten() {
		return aktiv && !figur && !HolBot.aktiv();
	}

	/** Zu dieser Figur gehört die Kamera. Nach dem Tod und in einer anderen Dimension gibt es eine neue. */
	private static LocalPlayer wer;
	private static int neu;
	private static int vergessen;

	/** Jeden Tick: Kamera mit W/A/S/D, Leertaste (hoch) und Shift (runter) bewegen. */
	public static void tick(Minecraft mc) {
		if (!aktiv) {
			return;
		}
		posAlt = pos;
		if (!mc.options.getCameraType().isFirstPerson()) {
			mc.options.setCameraType(CameraType.FIRST_PERSON); // F5 in der Freecam: zurück
		}
		LocalPlayer p = mc.player;
		if (p != null) {
			if (p != wer) {
				wer = p;
				neu = 10; // kurz dranbleiben, bis der Server gesagt hat, wo die Figur steht
				letzteVerletzung = p.hurtTime;
			}
			angriffPruefen(mc, p);
			// Der Bot hat aufgehört und sein unsichtbares Fenster offen gelassen: zumachen, sonst gehen Chat und Inventar nicht mehr auf
			vergessen = verborgen(mc) && !HolBot.beschaeftigt() ? vergessen + 1 : 0;
			if (vergessen > 40) {
				vergessen = 0;
				p.closeContainer();
			}
		}
		if (mc.gui.screen() != null && !verborgen(mc)) {
			tempoJetzt = Vec3.ZERO;
			return;
		}
		if (neu > 0 && p != null) {
			// Neue Welt oder wiederbelebt: die Kamera hinge sonst an der alten Stelle fest, oft im Nichts
			neu--;
			pos = p.getEyePosition();
			posAlt = pos;
			figurAlt = p.position();
			tempoJetzt = Vec3.ZERO;
			return;
		}
		if (figur && p != null) {
			// Drohne: die Kamera behält ihren Abstand zur Figur
			pos = pos.add(p.position().subtract(figurAlt));
			figurAlt = p.position();
			return;
		}
		tempoTippen(mc);
		double vor = 0;
		double seite = 0;
		double hoch = 0;
		if (taste(mc, mc.options.keyUp)) vor += 1;
		if (taste(mc, mc.options.keyDown)) vor -= 1;
		if (taste(mc, mc.options.keyLeft)) seite += 1;
		if (taste(mc, mc.options.keyRight)) seite -= 1;
		if (taste(mc, mc.options.keyJump)) hoch += 1;
		if (taste(mc, mc.options.keyShift)) hoch -= 1;

		double grund = Einstellungen.FREECAM_TEMPO.wert() * 0.25;
		double tempo = taste(mc, mc.options.keySprint) ? grund * 3 : grund;
		// Richtung so, wie du gerade schaust (wie im Zuschauermodus)
		double rad = Math.toRadians(yaw);
		double sin = Math.sin(rad);
		double cos = Math.cos(rad);
		double laenge = Math.max(1, Math.sqrt(vor * vor + seite * seite));
		Vec3 ziel = new Vec3((-sin * vor + cos * seite) / laenge * tempo, hoch * tempo, (cos * vor + sin * seite) / laenge * tempo);
		tempoJetzt = tempoJetzt.scale(0.45).add(ziel.scale(0.55)); // weich anfahren und abbremsen
		if (tempoJetzt.lengthSqr() < 1.0E-4) {
			tempoJetzt = Vec3.ZERO;
		}
		pos = pos.add(tempoJetzt);
	}

	/** Getroffen? Dann 3 Sekunden warnen, mit dem nächsten Gegner als Namen. */
	private static void angriffPruefen(Minecraft mc, LocalPlayer p) {
		if (p.hurtTime > letzteVerletzung) {
			warnung = 60;
			Entity gegner = mc.level.getEntities(p, p.getBoundingBox().inflate(8),
					e -> e instanceof LivingEntity l && l.isAlive() && (e instanceof Enemy || e instanceof Player))
					.stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
			angreifer = gegner != null ? gegner.getName().getString() : "";
		}
		letzteVerletzung = p.hurtTime;
		if (warnung > 0) {
			warnung--;
		}
	}

	/** Warnung beim Angriff: leuchtender Rand und Text oben. */
	public static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (verborgen(mc)) {
			Stil.mitte(g, "Bot: " + fenster.getTitle().getString(), g.guiWidth() / 2F, g.guiHeight() - 58, 6.5F, false, 0x90FFFFFF);
		}
		if (!aktiv || warnung <= 0 || !Einstellungen.FREECAM_WARNUNG.an() || mc.player == null) {
			return;
		}
		int w = g.guiWidth();
		int h = g.guiHeight();
		float blink = 0.55F + 0.45F * (float) Math.sin(warnung * 0.5);
		int farbe = Einstellungen.FREECAM_FARBE.wert() == 0 ? 0x3399FF : 0xFF3333;
		for (int i = 0; i < 6; i++) {
			int c = (int) (blink * (170 - i * 26)) << 24 | farbe;
			g.fill(i, i, w - i, i + 1, c);
			g.fill(i, h - i - 1, w - i, h - i, c);
			g.fill(i, i, i + 1, h - i, c);
			g.fill(w - i - 1, i, w - i, h - i, c);
		}
		String text = angreifer.isEmpty() ? "Du wirst angegriffen!" : "Du wirst angegriffen: " + angreifer + "!";
		text += "  (" + (int) Math.ceil(mc.player.getHealth()) / 2.0 + " ♥)";
		Stil.meldung(g, text, null, w / 2F, 14, 0xFF000000 | farbe);
	}
}
