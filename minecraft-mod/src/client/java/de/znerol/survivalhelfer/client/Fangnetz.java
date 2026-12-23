package de.znerol.survivalhelfer.client;

import java.util.HashMap;
import java.util.Map;

import de.znerol.survivalhelfer.SurvivalHelfer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Fängt Fehler in einzelnen Funktionen ab: Dann fällt nur diese eine kurz aus, statt dass das ganze Spiel abstürzt. */
final class Fangnetz {
	private static final Map<String, Integer> FEHLER = new HashMap<>();
	private static final Map<String, Long> ZULETZT = new HashMap<>();

	private Fangnetz() {
	}

	static void sicher(String name, Runnable r) {
		sicher(name, r, null);
	}

	/** {@code danach} räumt nach einem Fehler auf (z. B. Bot anhalten, Tasten loslassen). */
	static void sicher(String name, Runnable r, Runnable danach) {
		try {
			r.run();
		} catch (RuntimeException | LinkageError | StackOverflowError e) {
			gefangen(name, e);
			if (danach != null) {
				try {
					danach.run();
				} catch (RuntimeException | LinkageError e2) {
					SurvivalHelfer.LOGGER.error("Aufräumen nach einem Fehler in {} ging nicht", name, e2);
				}
			}
		}
	}

	static int fehler(String name) {
		return FEHLER.getOrDefault(name, 0);
	}

	private static void gefangen(String name, Throwable e) {
		int n = FEHLER.merge(name, 1, Integer::sum);
		long jetzt = System.currentTimeMillis();
		if (jetzt - ZULETZT.getOrDefault(name, 0L) < 10_000) {
			return; // nicht jedes Bild dasselbe schreiben
		}
		ZULETZT.put(name, jetzt);
		SurvivalHelfer.LOGGER.error("Fehler in {} (Nr. {}), das Spiel läuft weiter", name, n, e);
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && n <= 3) {
			mc.player.sendSystemMessage(Component.literal("[Saskia] Fehler in \"" + name + "\" (" + e.getClass().getSimpleName()
					+ "). Das Spiel läuft weiter, Genaueres steht im Log.").withStyle(ChatFormatting.YELLOW));
		}
	}

	static ClientTickEvents.EndTick ende(String name, ClientTickEvents.EndTick t) {
		return mc -> sicher(name, () -> t.onEndTick(mc));
	}

	static ClientTickEvents.StartTick anfang(String name, ClientTickEvents.StartTick t) {
		return mc -> sicher(name, () -> t.onStartTick(mc));
	}
}
