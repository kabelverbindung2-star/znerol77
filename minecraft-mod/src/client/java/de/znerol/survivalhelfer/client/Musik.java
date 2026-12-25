package de.znerol.survivalhelfer.client;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

import de.znerol.survivalhelfer.SurvivalHelfer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/**
 * Musik-Player: spielt eigene Lieder (mp3, ogg, wav) aus config/survivalhelfer/musik. Läuft in einem eigenen Thread neben dem Spiel,
 * auch im Hauptmenü und auf jedem Server. Niemand sonst hört etwas davon.
 */
final class Musik {
	static final Einstellungen.Zahl LAUT = new Einstellungen.Zahl("musik_laut", 0, 100, 40);
	static final Einstellungen.Zahl ZUFALL = new Einstellungen.Zahl("musik_zufall", 0, 1, 0);
	static final Einstellungen.Zahl KARTE = new Einstellungen.Zahl("musik_karte", 0, 1, 1);

	private static volatile Spieler spieler;
	private static Path lied;
	private static final List<Path> VORHER = new ArrayList<>();
	/** Geht nicht abzuspielen: bis zum Neustart auslassen. */
	private static final java.util.Set<Path> KAPUTT = new java.util.HashSet<>();
	private static int fehlerNacheinander;
	private static int takt;

	private Musik() {
	}

	// ------------------------------------------------------------------ Lieder

	static Path ordner() {
		Path p = FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer").resolve("musik");
		try {
			Files.createDirectories(p);
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte den Musik-Ordner nicht anlegen", e);
		}
		return p;
	}

	static void ordnerOeffnen() {
		Util.getPlatform().openPath(ordner());
	}

	private static List<Path> lieder() {
		try (Stream<Path> s = Files.walk(ordner(), 4)) {
			return s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(mp3|ogg|wav)") && Files.isRegularFile(p) && !KAPUTT.contains(p))
					.sorted(java.util.Comparator.comparing(p -> p.toString().toLowerCase(Locale.ROOT))).toList();
		} catch (IOException | java.io.UncheckedIOException e) {
			return List.of();
		}
	}

	private static String name(Path p) {
		return p.getFileName().toString().replaceFirst("\\.[a-zA-Z0-9]{3}$", "").replace('_', ' ');
	}

	// ------------------------------------------------------------------ Bedienen

	static boolean laeuft() {
		Spieler s = spieler;
		return s != null && !s.pause;
	}

	/** Die Kachel: an = weiter oder das erste Lied, aus = Pause. */
	static void schalten(boolean an) {
		Spieler s = spieler;
		if (s != null) {
			s.pause = !an;
		} else if (an) {
			naechstes(1);
		}
	}

	private static void spielen(Path p) {
		stopp();
		lied = p;
		Spieler s = new Spieler(p);
		spieler = s;
		s.setDaemon(true);
		s.start();
	}

	static void stopp() {
		Spieler s = spieler;
		spieler = null;
		if (s != null) {
			s.aus = true;
			s.interrupt();
		}
	}

	/** Nächstes (1) oder voriges (-1) Lied. */
	static void naechstes(int richtung) {
		List<Path> l = lieder();
		if (l.isEmpty()) {
			stopp();
			sagen("Noch keine Lieder da. Leg mp3-, ogg- oder wav-Dateien in den Musik-Ordner (!musik ordner).", ChatFormatting.YELLOW);
			return;
		}
		int i = lied == null ? -1 : l.indexOf(lied);
		Path neu;
		if (richtung < 0 && !VORHER.isEmpty()) {
			neu = VORHER.removeLast();
		} else if (richtung > 0 && ZUFALL.an() && l.size() > 1) {
			do {
				neu = l.get(ThreadLocalRandom.current().nextInt(l.size()));
			} while (neu.equals(lied));
		} else {
			neu = l.get(i < 0 ? 0 : Math.floorMod(i + richtung, l.size()));
		}
		if (richtung > 0 && lied != null) {
			VORHER.add(lied);
			if (VORHER.size() > 50) {
				VORHER.removeFirst();
			}
		}
		spielen(neu);
	}

	private static void sagen(String text, ChatFormatting farbe) {
		Skripte.nachricht(Component.literal("[Musik] " + text).withStyle(farbe));
	}

	/** "!musik …". Gibt false zurück, wenn es ein Musik-Befehl war (dann geht er nicht in den Chat). */
	static boolean chat(String nachricht) {
		String n = nachricht.strip();
		if (!n.toLowerCase(Locale.ROOT).matches("!(musik|music|lied)( .*)?")) {
			return true;
		}
		int leer = n.indexOf(' ');
		String was = leer < 0 ? "" : n.substring(leer + 1).strip();
		switch (was.toLowerCase(Locale.ROOT)) {
			case "", "play", "an", "start" -> {
				if (was.isEmpty() && laeuft()) {
					schalten(false);
					sagen("Pause.", ChatFormatting.GRAY);
				} else {
					schalten(true);
				}
			}
			case "pause", "aus", "stopp", "stop" -> {
				if (was.startsWith("sto")) {
					stopp();
				} else {
					schalten(false);
				}
				sagen("Musik ist aus. Weiter mit !musik", ChatFormatting.GRAY);
			}
			case "weiter", "nächstes", "naechstes", "next", "skip" -> naechstes(1);
			case "zurück", "zurueck", "voriges", "back" -> naechstes(-1);
			case "lauter" -> laut(LAUT.wert() + 10);
			case "leiser" -> laut(LAUT.wert() - 10);
			case "zufall", "shuffle" -> {
				ZUFALL.setzen(ZUFALL.an() ? 0 : 1);
				sagen("Zufall ist " + (ZUFALL.an() ? "an." : "aus."), ChatFormatting.GRAY);
			}
			case "ordner" -> ordnerOeffnen();
			case "liste" -> liste();
			case "hilfe", "help" -> sagen("!musik (an/Pause) · !musik <Name> · weiter · zurück · lauter · leiser · <0-100> · zufall · liste · ordner · stopp", ChatFormatting.GRAY);
			default -> {
				if (was.matches("\\d{1,3} ?%?")) {
					laut(Integer.parseInt(was.replaceAll("\\D", "")));
					break;
				}
				Path p = suchen(was);
				if (p == null) {
					sagen("Kein Lied mit „" + was + "“ gefunden. Alle: !musik liste", ChatFormatting.YELLOW);
				} else {
					if (lied != null) {
						VORHER.add(lied);
					}
					spielen(p);
				}
			}
		}
		return false;
	}

	private static void laut(int w) {
		LAUT.setzen(Math.clamp(w, 0, 100));
		sagen("Lautstärke " + LAUT.wert() + " %", ChatFormatting.GRAY);
	}

	private static void liste() {
		List<Path> l = lieder();
		if (l.isEmpty()) {
			naechstes(1);
			return;
		}
		StringBuilder s = new StringBuilder(l.size() + (l.size() == 1 ? " Lied: " : " Lieder: "));
		for (int i = 0; i < Math.min(25, l.size()); i++) {
			s.append(i > 0 ? " · " : "").append(name(l.get(i)));
		}
		sagen(s + (l.size() > 25 ? " …" : ""), ChatFormatting.GRAY);
	}

	/** Alle Wörter müssen im Namen vorkommen. */
	private static Path suchen(String was) {
		String[] w = was.toLowerCase(Locale.ROOT).split("\\s+");
		return lieder().stream().filter(p -> {
			String n = name(p).toLowerCase(Locale.ROOT);
			return java.util.Arrays.stream(w).allMatch(n::contains);
		}).findFirst().orElse(null);
	}

	// ------------------------------------------------------------------ Jeder Tick

	static void tick(Minecraft mc) {
		Spieler s = spieler;
		if (s == null) {
			return;
		}
		if (s.fertig) {
			spieler = null;
			if (s.fehler != null) {
				SurvivalHelfer.LOGGER.warn("Musik: {} geht nicht: {}", s.datei, s.fehler);
				sagen("„" + name(s.datei) + "“ geht nicht: " + s.fehler, ChatFormatting.RED);
				if (!s.tonFehlt) {
					KAPUTT.add(s.datei);
				}
				if (++fehlerNacheinander >= 3 || s.tonFehlt) {
					fehlerNacheinander = 0;
					return;
				}
			} else {
				fehlerNacheinander = 0;
			}
			naechstes(1);
			return;
		}
		if (!s.pause && ++takt % 40 == 0) {
			mc.getMusicManager().stopPlaying(); // nicht zwei Lieder auf einmal
		}
	}

	// ------------------------------------------------------------------ Anzeige

	static int[] groesse() {
		return new int[] {140, 30};
	}

	private static String zeit(double sekunden) {
		int s = (int) sekunden;
		return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
	}

	static void malen(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int x, int y, boolean beispiel) {
		Spieler s = spieler;
		if (s == null && !beispiel) {
			return;
		}
		HudMehr.grund(g, x, y, 140, 30);
		String titel = s == null ? "Dein Lied" : name(s.datei);
		double jetzt = s == null ? 42 : s.sekunden, ganz = s == null ? 180 : s.laenge;
		// Wellen, solange es spielt
		for (int i = 0; i < 3; i++) {
			float h = s == null || !s.pause ? 3 + 5 * (float) Math.abs(Math.sin(System.currentTimeMillis() / 260.0 + i * 1.3)) : 2;
			Stil.rund(g, x + 8 + i * 4, y + 15 - h / 2, x + 10 + i * 4, y + 15 + h / 2, 1, HelferMenu.AKZENT);
		}
		String z = ganz > 0 ? zeit(jetzt) + " / " + zeit(ganz) : zeit(jetzt);
		Stil.text(g, Stil.kurz(titel, 108, 8.5F, true), x + 24, y + 5, 8.5F, true, HelferMenu.TEXT);
		Stil.text(g, s != null && s.pause ? "Pause" : z, x + 24, y + 15, 7F, false, HelferMenu.GRAU_HELL);
		Stil.rund(g, x + 24, y + 25, x + 132, y + 26.5F, 0.7F, 0x30FFFFFF);
		if (ganz > 0) {
			Stil.rund(g, x + 24, y + 25, x + 24 + 108 * (float) Math.clamp(jetzt / ganz, 0.01, 1), y + 26.5F, 0.7F, HelferMenu.AKZENT);
		}
	}

	static boolean zeigen() {
		return KARTE.an() && spieler != null;
	}

	/** Für die Kachel. */
	static String kurz() {
		Spieler s = spieler;
		return s == null ? "Nichts" : name(s.datei);
	}

	// ------------------------------------------------------------------ Abspielen

	/** Liefert 16-Bit-Töne. */
	private interface Quelle extends AutoCloseable {
		AudioFormat format();

		/** Die nächsten Töne oder null am Ende. */
		short[] lesen() throws Exception;

		/** Länge in Sekunden, 0 = unbekannt. */
		double laenge();

		@Override
		void close() throws IOException;
	}

	private static AudioFormat format(float rate, int kanaele) {
		return new AudioFormat(rate, 16, kanaele, true, false);
	}

	private static Quelle oeffnen(Path p) throws Exception {
		String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
		return n.endsWith(".mp3") ? new Mp3(p) : n.endsWith(".ogg") ? new Ogg(p) : new Wav(p);
	}

	private static final class Mp3 implements Quelle {
		private final InputStream in;
		private final javazoom.jl.decoder.Bitstream strom;
		private final javazoom.jl.decoder.Decoder decoder = new javazoom.jl.decoder.Decoder();
		private final AudioFormat format;
		private final double laenge;
		private short[] erste;

		Mp3(Path p) throws Exception {
			in = new BufferedInputStream(Files.newInputStream(p), 1 << 16);
			strom = new javazoom.jl.decoder.Bitstream(in);
			try {
				var kopf = strom.readFrame();
				if (kopf == null) {
					throw new IOException("keine mp3-Daten gefunden");
				}
				laenge = kopf.total_ms((int) Math.min(Integer.MAX_VALUE, Files.size(p))) / 1000.0;
				var ton = (javazoom.jl.decoder.SampleBuffer) decoder.decodeFrame(kopf, strom);
				format = Musik.format(ton.getSampleFrequency(), ton.getChannelCount());
				erste = java.util.Arrays.copyOf(ton.getBuffer(), ton.getBufferLength());
				strom.closeFrame();
			} catch (Exception e) {
				in.close();
				throw e;
			}
		}

		@Override
		public AudioFormat format() {
			return format;
		}

		@Override
		public short[] lesen() throws Exception {
			if (erste != null) {
				short[] e = erste;
				erste = null;
				return e;
			}
			for (int versuch = 0; ; versuch++) {
				var kopf = strom.readFrame();
				if (kopf == null) {
					return null;
				}
				try {
					var ton = (javazoom.jl.decoder.SampleBuffer) decoder.decodeFrame(kopf, strom);
					return java.util.Arrays.copyOf(ton.getBuffer(), ton.getBufferLength());
				} catch (javazoom.jl.decoder.JavaLayerException | ArrayIndexOutOfBoundsException e) {
					if (versuch > 20) {
						throw e; // einzelne kaputte Stücke überspringen, aber nicht endlos
					}
				} finally {
					strom.closeFrame();
				}
			}
		}

		@Override
		public double laenge() {
			return laenge;
		}

		@Override
		public void close() throws IOException {
			in.close();
		}
	}

	private static final class Ogg implements Quelle {
		private final JOrbisAudioStream strom;
		private short[] puffer = new short[8192];
		private int voll;

		Ogg(Path p) throws IOException {
			InputStream in = new BufferedInputStream(Files.newInputStream(p), 1 << 16);
			try {
				strom = new JOrbisAudioStream(in);
			} catch (IOException | RuntimeException e) {
				in.close();
				throw e;
			}
		}

		@Override
		public AudioFormat format() {
			return Musik.format(strom.getFormat().getSampleRate(), strom.getFormat().getChannels());
		}

		@Override
		public short[] lesen() throws IOException {
			voll = 0;
			boolean mehr = true;
			while (voll < 2048 && mehr) {
				mehr = strom.readChunk(f -> {
					if (voll == puffer.length) {
						puffer = java.util.Arrays.copyOf(puffer, voll * 2);
					}
					puffer[voll++] = (short) Math.clamp((long) (f * 32767F), -32768, 32767);
				});
			}
			return voll == 0 && !mehr ? null : java.util.Arrays.copyOf(puffer, voll);
		}

		@Override
		public double laenge() {
			return 0;
		}

		@Override
		public void close() throws IOException {
			strom.close();
		}
	}

	private static final class Wav implements Quelle {
		private final AudioInputStream strom;

		Wav(Path p) throws Exception {
			AudioInputStream roh = AudioSystem.getAudioInputStream(p.toFile());
			AudioFormat f = roh.getFormat();
			strom = AudioSystem.getAudioInputStream(Musik.format(f.getSampleRate(), Math.min(2, f.getChannels())), roh);
		}

		@Override
		public AudioFormat format() {
			return strom.getFormat();
		}

		@Override
		public short[] lesen() throws IOException {
			byte[] b = new byte[4096];
			int n = strom.readNBytes(b, 0, b.length);
			if (n < 2) {
				return null;
			}
			short[] s = new short[n / 2];
			for (int i = 0; i < s.length; i++) {
				s[i] = (short) (b[2 * i] & 0xFF | b[2 * i + 1] << 8);
			}
			return s;
		}

		@Override
		public double laenge() {
			return strom.getFrameLength() > 0 ? strom.getFrameLength() / strom.getFormat().getFrameRate() : 0;
		}

		@Override
		public void close() throws IOException {
			strom.close();
		}
	}

	private static final class Spieler extends Thread {
		final Path datei;
		volatile boolean pause, aus, fertig, tonFehlt;
		volatile String fehler;
		volatile double sekunden, laenge;

		Spieler(Path datei) {
			super("Saskia-Musik");
			this.datei = datei;
		}

		@Override
		public void run() {
			try (Quelle q = oeffnen(datei)) {
				laenge = q.laenge();
				AudioFormat f = q.format();
				SourceDataLine line;
				try {
					line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, f));
					line.open(f, (int) (f.getFrameRate() * f.getFrameSize() / 4)); // eine Viertelsekunde voraus: Pause und Lautstärke wirken sofort
				} catch (Exception e) {
					tonFehlt = true;
					throw new IOException("kein Lautsprecher gefunden (" + e.getMessage() + ")");
				}
				try (line) {
					line.start();
					abspielen(q, line, f);
				}
			} catch (Throwable e) {
				if (!aus) {
					fehler = e.getMessage() == null ? e.toString() : e.getMessage();
				}
			} finally {
				fertig = true;
			}
		}

		private void abspielen(Quelle q, SourceDataLine line, AudioFormat f) throws Exception {
			short[] s;
			while (!aus && (s = q.lesen()) != null) {
				while (pause && !aus) {
					if (line.isRunning()) {
						line.stop();
					}
					Thread.sleep(40);
				}
				if (!line.isRunning()) {
					line.start();
				}
				// Das Ohr hört nicht gleichmäßig: mit dem Quadrat fühlt sich der Regler richtig an
				float laut = LAUT.wert() / 100F;
				laut *= laut;
				byte[] b = new byte[s.length * 2];
				for (int i = 0; i < s.length; i++) {
					int w = (int) (s[i] * laut);
					b[2 * i] = (byte) w;
					b[2 * i + 1] = (byte) (w >> 8);
				}
				line.write(b, 0, b.length - b.length % f.getFrameSize());
				sekunden = line.getMicrosecondPosition() / 1e6;
			}
			if (!aus) {
				line.drain();
			} else {
				line.flush();
			}
		}
	}
}
