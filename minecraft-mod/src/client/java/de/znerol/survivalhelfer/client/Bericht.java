package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Der Fehlerbericht vom Hol-Bot: Er schreibt mit, was er gemacht hat und was dabei schiefging. Verlässt du die Welt, geht ein Fenster damit
 * auf, und du kannst alles kopieren. Es wird nichts verschickt. Server-Adressen und Namen stehen nicht darin.
 */
final class Bericht {
	private static final DateTimeFormatter UHR = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final int MAX = 200;

	private static final class Zeile {
		String text;
		String zeit = LocalTime.now().format(UHR), zuletzt = zeit;
		int mal = 1;

		Zeile(String text) {
			this.text = text;
		}

		@Override
		public String toString() {
			return zeit + (mal > 1 ? "–" + zuletzt + " (" + mal + "x)" : "") + "  " + text;
		}
	}

	private static final List<Zeile> FEHLER = new ArrayList<>(), ABLAUF = new ArrayList<>();
	private static String art = "";
	private static boolean warDrin;

	private Bericht() {
	}

	private static void dazu(List<Zeile> l, String text) {
		for (int i = l.size() - 1; i >= Math.max(0, l.size() - (l == FEHLER ? 12 : 1)); i--) {
			if (l.get(i).text.equals(text)) {
				l.get(i).mal++;
				l.get(i).zuletzt = LocalTime.now().format(UHR);
				return;
			}
		}
		l.add(new Zeile(text));
		if (l.size() > MAX) {
			l.remove(0);
		}
	}

	private static String wo() {
		var p = Minecraft.getInstance().player;
		return p == null ? "" : " [" + ort(p.blockPosition()) + ", " + p.level().dimension().identifier().getPath() + ", " + (int) p.getHealth() + " Leben, " + p.getFoodData().getFoodLevel() + " Hunger]";
	}

	private static String ort(BlockPos b) {
		return b.getX() + "/" + b.getY() + "/" + b.getZ();
	}

	/** Etwas ging schief. */
	static void fehler(String schritt, String was) {
		dazu(FEHLER, (schritt == null || schritt.isEmpty() ? "" : schritt + ": ") + was + (was.contains("gestorben") ? wo() : ""));
		dazu(ABLAUF, "FEHLER " + (schritt == null ? "" : schritt) + " " + was + wo()); // über dazu: sonst wächst die Liste ohne Ende
	}

	/** An diese Stelle kam er nicht oder er blieb dort hängen. */
	static void stelle(String was, BlockPos b) {
		dazu(FEHLER, was + " (" + HolBot.wasMachtEr() + ")");
		dazu(ABLAUF, was + " bei " + ort(b));
	}

	/** Der nächste Schritt vom Plan. */
	static void schritt(String name) {
		dazu(ABLAUF, name + wo());
	}

	/** Du hast etwas geschrieben oder selbst übernommen. */
	static void du(String was) {
		dazu(ABLAUF, was);
	}

	static String text() {
		StringBuilder s = new StringBuilder("Hol-Bot Fehlerbericht, " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")));
		s.append("\nVersion ").append(FabricLoader.getInstance().getModContainer("survivalhelfer").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?"));
		s.append(", ").append(art).append(", Cheats: ").append(Stufen.NAMEN[Einstellungen.BOT_STUFE.wert()]);
		s.append(server(Minecraft.getInstance()));
		s.append(Zuschauen.kurz(FEHLER));
		s.append("\n\nWAS SCHIEFGING (").append(FEHLER.size()).append(")");
		if (FEHLER.isEmpty()) {
			s.append("\nNichts.");
		}
		FEHLER.forEach(z -> s.append('\n').append(z));
		s.append("\n\nABLAUF");
		ABLAUF.forEach(z -> s.append('\n').append(z));
		return s.toString();
	}

	/** Jeden Tick: Bist du aus der Welt gegangen, das Fenster zeigen. */
	static void tick(Minecraft mc) {
		if (!angemeldet) {
			angemeldet = true;
			ClientLifecycleEvents.CLIENT_STOPPING.register(m -> beimSchliessen());
		}
		if (mc.level != null && mc.player != null) {
			if (!warDrin) {
				warDrin = true;
				art = Erlaubt.eigeneWelt(mc) ? "eigene Welt" : "Server";
				FEHLER.clear();
				ABLAUF.clear();
				zurueck = versetzt = 0;
			}
			mitschreiben(mc);
			return;
		}
		Screen s = mc.gui.screen();
		if (!warDrin && s instanceof TitleScreen && !nachgesehen) {
			nachgesehen = true;
			vomLetztenMal(mc, s);
			return;
		}
		if (!warDrin || !(s instanceof TitleScreen || s instanceof JoinMultiplayerScreen || s instanceof SelectWorldScreen)) {
			return;
		}
		warDrin = false;
		if (FEHLER.isEmpty() || !Einstellungen.BOT_BERICHT.an()) {
			return;
		}
		String text = text();
		Path datei = FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-bericht.txt");
		try {
			Files.writeString(datei, text);
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Bericht: konnte nicht speichern", e);
		}
		mc.gui.setScreen(new Fenster(s, text));
	}

	private static boolean angemeldet, nachgesehen;

	// ------------------------------------------------------------------ Mitschreiben: wo die Zeit bleibt, und ob es am Server liegt

	private static net.minecraft.world.phys.Vec3 stehtBei, vorher;
	private static int stehtSeit, lebtSeit, letzterTick;
	private static Zeile stehtZeile;
	private static int zurueck, versetzt;

	/** Der Server hat einen abgebauten Block wieder hingesetzt (Schutz oder Verzögerung). */
	static void blockZurueck(BlockPos b) {
		zurueck++;
		dazu(ABLAUF, "Der Server hat einen Block wieder hingesetzt, ungefähr bei " + (b.getX() >> 3 << 3) + "/" + b.getY() + "/" + (b.getZ() >> 3 << 3));
	}

	/** Beim Stoppen: was er gerade gemacht hat. Sonst sieht man am Ende nicht, woran es lag. */
	static void zuletzt(String was) {
		dazu(ABLAUF, "Zuletzt: " + was + wo());
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("BERICHT {}", text().replace('\n', '|'));
		}
	}

	private static String blick(Minecraft mc) {
		var h = Sicht.fadenkreuz(mc.player);
		return h == null ? "nichts in Reichweite" : mc.level.getBlockState(h.getBlockPos()).getBlock().getName().getString();
	}

	private static void mitschreiben(Minecraft mc) {
		var p = mc.player;
		if (!HolBot.aktiv() || p.isDeadOrDying() || mc.isPaused()) {
			stehtBei = null;
			vorher = null;
			stehtZeile = null;
			lebtSeit = p.tickCount;
			return;
		}
		if (p.tickCount < letzterTick) { // neu gespawnt
			stehtBei = null;
			vorher = null;
			lebtSeit = p.tickCount;
		}
		letzterTick = p.tickCount;
		var hier = p.position();
		// So weit kommt man in einem Tick nicht: Der Server hat ihn woanders hingesetzt
		if (vorher != null && !p.isFallFlying() && !p.isPassenger() && hier.subtract(vorher).horizontalDistance() > 1.6) {
			versetzt++;
			dazu(ABLAUF, "Der Server hat mich plötzlich versetzt");
		}
		vorher = hier;
		if (stehtBei == null || stehtBei.distanceTo(hier) > 1.5) {
			stehtBei = hier;
			stehtSeit = p.tickCount;
			stehtZeile = null;
		}
		int s = (p.tickCount - stehtSeit) / 20;
		if (p.tickCount % 20 == 0 && s >= 20) {
			// Am Ofen, beim Crafting und nachts im Loch steht er mit Absicht: Dann sieht man das am Text
			String text = "Stand " + s + " s auf derselben Stelle: " + HolBot.wasMachtEr() + ", schaut auf: " + blick(mc);
			if (stehtZeile == null || !ABLAUF.contains(stehtZeile)) {
				stehtZeile = new Zeile("");
				ABLAUF.add(stehtZeile);
				if (ABLAUF.size() > MAX) {
					ABLAUF.remove(0);
				}
			}
			stehtZeile.text = text + wo();
			lebtSeit = p.tickCount;
		} else if (p.tickCount - lebtSeit >= 20 * 30) {
			lebtSeit = p.tickCount;
			dazu(ABLAUF, "… " + HolBot.wasMachtEr() + wo());
		}
	}

	private static String server(Minecraft mc) {
		var v = mc.getConnection();
		var i = v == null || mc.player == null ? null : v.getPlayerInfo(mc.player.getUUID());
		return (zurueck + versetzt == 0 ? "" : "\nServer: " + zurueck + "x einen Block wieder hingesetzt, " + versetzt + "x mich versetzt") + (i == null ? "" : "\nPing: " + i.getLatency() + " ms");
	}

	private static Path offen() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-bericht-offen.txt");
	}

	/** Du hast das ganze Spiel zugemacht, ohne die Welt zu verlassen: Dann gab es kein Fenster. Er zeigt es beim nächsten Start. */
	private static void beimSchliessen() {
		if (warDrin && !FEHLER.isEmpty() && Einstellungen.BOT_BERICHT.an()) {
			try {
				Files.writeString(offen(), text());
			} catch (IOException e) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Bericht: konnte nicht speichern", e);
			}
		}
	}

	private static void vomLetztenMal(Minecraft mc, Screen s) {
		try {
			if (Files.exists(offen())) {
				String text = Files.readString(offen());
				Files.delete(offen()); // nur einmal zeigen
				mc.gui.setScreen(new Fenster(s, text));
			}
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Bericht: konnte nicht laden", e);
		}
	}

	static void oeffnen(Minecraft mc) {
		mc.gui.setScreen(new Fenster(null, text()));
	}

	private static final class Fenster extends SaskiaScreen {
		private final Screen danach;
		private final String text;
		private List<String> zeilen = List.of();
		private double scroll;
		private int px, py, pb, ph;
		private long kopiert;

		Fenster(Screen danach, String text) {
			super(Component.literal("Fehlerbericht"));
			this.danach = danach;
			this.text = text;
		}

		@Override
		protected void aufbau() {
			pb = Math.min(this.width - 16, 720);
			ph = Math.min(this.height - 16, 460);
			px = (this.width - pb) / 2;
			py = (this.height - ph) / 2;
			int breit = pb / 5;
			List<String> l = new ArrayList<>();
			for (String z : text.split("\n")) {
				while (z.length() > breit) { // lange Zeilen umbrechen
					int i = z.lastIndexOf(' ', breit);
					i = i < breit / 2 ? breit : i;
					l.add(z.substring(0, i));
					z = "      " + z.substring(i).strip();
				}
				l.add(z);
			}
			zeilen = l;
		}

		private int unten() {
			return py + ph - 46;
		}

		private void knopf(GuiGraphicsExtractor g, int x, int b, String s, int mx, int my, boolean stark) {
			boolean drauf = mx >= x && mx < x + b && my >= unten() + 10 && my < unten() + 36;
			Stil.rund(g, x, unten() + 10, x + b, unten() + 36, 7, stark ? drauf ? 0xFF5B8CFF : 0xFF3F6FE0 : drauf ? 0x40FFFFFF : 0x24FFFFFF);
			Stil.mitte(g, s, x + b / 2F, unten() + 18, 9F, stark, 0xFFFFFFFF);
		}

		@Override
		protected void zeichne(GuiGraphicsExtractor g, int mx, int my, float delta) {
			super.zeichne(g, mx, my, delta);
			fenster(g, px, py, pb, ph);
			Stil.text(g, "Was der Hol-Bot falsch gemacht hat", px + 18, py + 14, 13F, true, 0xFFFFFFFF);
			Stil.text(g, "Drück auf Kopieren und schick es Claude. Es wird nichts von selbst verschickt.", px + 18, py + 32, 8F, false, 0xB0FFFFFF);
			int oben = py + 50;
			int zeile = 11, max = Math.max(0, zeilen.size() * zeile - (unten() - oben));
			scroll = Math.max(0, Math.min(max, scroll));
			g.enableScissor(px, oben, px + pb, unten());
			for (int i = 0; i < zeilen.size(); i++) {
				int y = oben + i * zeile - (int) scroll;
				if (y > oben - zeile && y < unten()) {
					String z = zeilen.get(i);
					Stil.text(g, z, px + 18, y, 7.5F, false, z.contains("FEHLER") ? 0xFFFF9C9C : z.startsWith("WAS ") || z.equals("ABLAUF") ? 0xFFFFDD55 : 0xE0FFFFFF);
				}
			}
			g.disableScissor();
			knopf(g, px + 18, 130, System.currentTimeMillis() - kopiert < 2500 ? "Kopiert!" : "Kopieren", mx, my, true);
			knopf(g, px + 158, 100, "Schließen", mx, my, false);
		}

		@Override
		protected boolean klick(MouseButtonEvent e, boolean doppelt) {
			if (e.y() >= unten() + 10 && e.y() < unten() + 36) {
				if (e.x() >= px + 18 && e.x() < px + 148) {
					this.minecraft.keyboardHandler.setClipboard(text);
					kopiert = System.currentTimeMillis();
					return true;
				}
				if (e.x() >= px + 158 && e.x() < px + 258) {
					onClose();
					return true;
				}
			}
			return super.klick(e, doppelt);
		}

		@Override
		protected boolean rad(double x, double y, double dx, double dy) {
			scroll -= dy * 33;
			return true;
		}

		@Override
		public void onClose() {
			this.minecraft.gui.setScreen(danach);
		}
	}
}
