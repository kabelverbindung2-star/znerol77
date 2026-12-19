package de.znerol.survivalhelfer;

import java.util.UUID;

/**
 * Welche Hacks gerade an sind. Der Client schaltet sie um, der eingebaute
 * Server deiner eigenen Welt liest sie. Alles startet ausgeschaltet.
 */
public final class HelferState {
	public static volatile boolean xray;
	public static volatile boolean fullbright;
	public static volatile boolean fly;
	public static volatile boolean noFall;
	public static volatile boolean autoSprint;
	public static volatile boolean infoAnzeige;

	/** Der Spieler, dem die Welt gehört. Nur er bekommt die Hacks. */
	public static volatile UUID host;

	private HelferState() {
	}

	public static void allesAus() {
		xray = false;
		fullbright = false;
		fly = false;
		noFall = false;
		autoSprint = false;
		infoAnzeige = false;
	}

	public static boolean irgendwasAn() {
		return xray || fullbright || fly || noFall || autoSprint || infoAnzeige;
	}
}
