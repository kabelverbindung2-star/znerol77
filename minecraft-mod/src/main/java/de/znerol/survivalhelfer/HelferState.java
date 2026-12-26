package de.znerol.survivalhelfer;

import java.util.UUID;

/**
 * Welche Hacks gerade an sind. Der Client schaltet sie um, der eingebaute
 * Server deiner eigenen Welt liest die, die er braucht. Alles startet ausgeschaltet.
 */
public final class HelferState {
	// Sehen
	public static volatile boolean xray;
	public static volatile boolean fullbright;
	public static volatile boolean truhenEsp;
	public static volatile boolean baseEsp;
	public static volatile boolean grabSpuren;
	public static volatile boolean blockEsp;
	public static volatile boolean kuchen;
	public static volatile boolean mobEsp;
	public static volatile boolean itemEsp;
	public static volatile boolean mobRadar;
	public static volatile boolean mobWarnung;
	public static volatile boolean freecam;
	public static volatile boolean infoAnzeige;
	public static volatile boolean spawnAnzeige;

	// Bewegen
	public static volatile boolean fly;
	public static volatile boolean noFall;
	/** Der Hol-Bot arbeitet gerade auf Stufe "Voll Cheats". */
	public static volatile boolean botVoll;
	public static volatile boolean autoSprint;
	public static volatile boolean sprungOhnePause;

	// Abbauen und Überleben
	public static volatile boolean autoTool;
	public static volatile boolean abbau3x3;
	public static volatile boolean autoEssen;
	public static volatile boolean lebenWarnung;
	public static volatile boolean autoMlg;
	public static volatile boolean todespunkt;
	public static volatile boolean haltbarkeit;

	// Kampf
	public static volatile boolean schildBrecher;
	public static volatile boolean autoTotem;
	public static volatile boolean killAura;
	public static volatile boolean triggerBot;
	public static volatile boolean kritisch;
	public static volatile boolean spielerEsp;
	public static volatile boolean autoLaufen;
	public static volatile boolean jesus;
	public static volatile boolean spider;
	public static volatile boolean speed;
	public static volatile boolean elytraFly;
	public static volatile boolean bootFly;
	public static volatile boolean aimAssist;
	public static volatile boolean tracers;
	public static volatile boolean nametags;
	public static volatile boolean lochEsp;
	public static volatile boolean flugbahn;
	public static volatile boolean zielEsp;
	public static volatile boolean kristallAura;
	public static volatile boolean maceSwap;
	public static volatile boolean maceHelfer;
	public static volatile boolean wTap;
	public static volatile boolean jumpReset;
	public static volatile boolean autoClicker;
	public static volatile boolean trefferPartikel;
	public static volatile boolean fastUse;
	public static volatile boolean wetterMelder;
	public static volatile boolean autoSchleichen;
	public static volatile boolean scaffold;
	public static volatile boolean safeWalk;
	public static volatile boolean parkour;
	public static volatile boolean schnellKlettern;
	public static volatile boolean noSlow;
	public static volatile boolean invLaufen;
	public static volatile boolean keinRueckstoss;
	public static volatile boolean reichweite;
	public static volatile boolean autoRuestung;
	public static volatile boolean truhenLeerer;
	public static volatile boolean nachfuellen;
	public static volatile boolean autoAngeln;
	public static volatile boolean autoErnte;
	public static volatile boolean aderAbbau;
	public static volatile boolean ankerHelfer;
	/** Bleibt auch nach dem Rausfliegen an (sonst könnte es nie neu verbinden). */
	public static volatile boolean autoReconnect;

	/** Einstellungen, die der Client setzt: Flug-Tempo (1 = normal) und Abbau-Radius (1 = 3x3, 2 = 5x5). */
	public static volatile int flugTempo = 1;
	public static volatile int abbauRadius = 1;

	/** Der Spieler, dem die Welt gehört. Nur er bekommt die Hacks. */
	public static volatile UUID host;

	private HelferState() {
	}

	public static void allesAus() {
		xray = false;
		fullbright = false;
		truhenEsp = false;
		mobEsp = false;
		itemEsp = false;
		mobRadar = false;
		mobWarnung = false;
		freecam = false;
		infoAnzeige = false;
		fly = false;
		noFall = false;
		botVoll = false;
		autoSprint = false;
		sprungOhnePause = false;
		autoTool = false;
		abbau3x3 = false;
		autoEssen = false;
		lebenWarnung = false;
		autoMlg = false;
		spawnAnzeige = false;
		todespunkt = false;
		haltbarkeit = false;
		schildBrecher = false;
		autoTotem = false;
		killAura = false;
		triggerBot = false;
		kritisch = false;
		spielerEsp = false;
		autoLaufen = false;
		jesus = false;
		spider = false;
		speed = false;
		elytraFly = false;
		bootFly = false;
		aimAssist = false;
		tracers = false;
		nametags = false;
		lochEsp = false;
		flugbahn = false;
		zielEsp = false;
		kristallAura = false;
		maceSwap = false;
		maceHelfer = false;
		baseEsp = false;
		grabSpuren = false;
		blockEsp = false;
		kuchen = false;
		wTap = false;
		jumpReset = false;
		autoClicker = false;
		trefferPartikel = false;
		fastUse = false;
		wetterMelder = false;
		autoSchleichen = false;
		scaffold = false;
		safeWalk = false;
		parkour = false;
		schnellKlettern = false;
		noSlow = false;
		invLaufen = false;
		keinRueckstoss = false;
		reichweite = false;
		autoRuestung = false;
		truhenLeerer = false;
		nachfuellen = false;
		autoAngeln = false;
		autoErnte = false;
		aderAbbau = false;
		ankerHelfer = false;
	}

	public static boolean irgendwasAn() {
		return xray || fullbright || truhenEsp || mobEsp || itemEsp || mobRadar || mobWarnung || freecam || infoAnzeige
				|| fly || noFall || autoSprint || sprungOhnePause
				|| autoTool || abbau3x3 || autoEssen || lebenWarnung || autoMlg
				|| spawnAnzeige || todespunkt || haltbarkeit
				|| schildBrecher || autoTotem || killAura || triggerBot || kritisch || spielerEsp
				|| autoLaufen || jesus || spider || speed || elytraFly || bootFly || aimAssist
				|| tracers || nametags || lochEsp || flugbahn || zielEsp || kristallAura || maceSwap || maceHelfer || baseEsp || grabSpuren || blockEsp || kuchen || wTap || jumpReset || autoClicker || trefferPartikel || fastUse || wetterMelder || autoSchleichen
				|| scaffold || safeWalk || parkour || schnellKlettern || noSlow || invLaufen || keinRueckstoss || reichweite
				|| autoRuestung || truhenLeerer || nachfuellen || autoAngeln || autoErnte || aderAbbau || ankerHelfer;
	}
}
