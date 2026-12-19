package de.znerol.survivalhelfer.client;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import de.znerol.survivalhelfer.HelferState;
import org.lwjgl.glfw.GLFW;

/** Alle Hacks, die man an- und ausschalten kann. Das Menü und die Tasten nutzen diese Liste. */
public final class Hacks {
	public static final String SEHEN = "Sehen";
	public static final String BEWEGEN = "Bewegen";
	public static final String UEBERLEBEN = "Abbauen & Überleben";

	public record Hack(String id, String name, String kategorie, int standardTaste,
			BooleanSupplier an, Consumer<Boolean> setzen) {
		public boolean istAn() {
			return an.getAsBoolean();
		}
	}

	private static final int KEINE = GLFW.GLFW_KEY_UNKNOWN;

	public static final List<Hack> ALLE = List.of(
			new Hack("xray", "X-Ray", SEHEN, GLFW.GLFW_KEY_J, () -> HelferState.xray, v -> HelferState.xray = v),
			new Hack("hell", "Hell", SEHEN, GLFW.GLFW_KEY_H, () -> HelferState.fullbright, v -> HelferState.fullbright = v),
			new Hack("truhen_esp", "Truhen-ESP", SEHEN, KEINE, () -> HelferState.truhenEsp, v -> HelferState.truhenEsp = v),
			new Hack("mob_esp", "Mob-ESP", SEHEN, KEINE, () -> HelferState.mobEsp, v -> HelferState.mobEsp = v),
			new Hack("item_esp", "Item-ESP", SEHEN, KEINE, () -> HelferState.itemEsp, v -> HelferState.itemEsp = v),
			new Hack("freecam", "Freecam", SEHEN, KEINE, () -> HelferState.freecam, v -> HelferState.freecam = v),
			new Hack("info", "Koordinaten", SEHEN, GLFW.GLFW_KEY_K, () -> HelferState.infoAnzeige, v -> HelferState.infoAnzeige = v),

			new Hack("fliegen", "Fliegen", BEWEGEN, GLFW.GLFW_KEY_V, () -> HelferState.fly, v -> HelferState.fly = v),
			new Hack("kein_fallschaden", "Kein Fallschaden", BEWEGEN, GLFW.GLFW_KEY_M, () -> HelferState.noFall, v -> HelferState.noFall = v),
			new Hack("auto_sprint", "Auto-Sprint", BEWEGEN, GLFW.GLFW_KEY_N, () -> HelferState.autoSprint, v -> HelferState.autoSprint = v),
			new Hack("sprung_ohne_pause", "Sprung ohne Pause", BEWEGEN, KEINE, () -> HelferState.sprungOhnePause, v -> HelferState.sprungOhnePause = v),

			new Hack("auto_tool", "Auto-Werkzeug", UEBERLEBEN, KEINE, () -> HelferState.autoTool, v -> HelferState.autoTool = v),
			new Hack("abbau_3x3", "3x3-Abbau", UEBERLEBEN, KEINE, () -> HelferState.abbau3x3, v -> HelferState.abbau3x3 = v),
			new Hack("auto_essen", "Auto-Essen", UEBERLEBEN, KEINE, () -> HelferState.autoEssen, v -> HelferState.autoEssen = v),
			new Hack("leben_warnung", "Leben-Warnung", UEBERLEBEN, KEINE, () -> HelferState.lebenWarnung, v -> HelferState.lebenWarnung = v)
	);

	private Hacks() {
	}
}
