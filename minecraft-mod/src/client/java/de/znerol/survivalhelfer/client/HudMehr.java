package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

/** Weitere Anzeigen: Ziel-Karte, Rüstung, Tasten mit CPS, Status-Leiste. Alle lassen sich im HUD-Editor verschieben. */
public final class HudMehr {
	public static final Einstellungen.Zahl ZIEL = new Einstellungen.Zahl("ziel_anzeige", 0, 1, 0);
	public static final Einstellungen.Zahl RUESTUNG = new Einstellungen.Zahl("ruestung_anzeige", 0, 1, 0);
	public static final Einstellungen.Zahl TASTEN = new Einstellungen.Zahl("tasten_anzeige", 0, 1, 0);
	public static final Einstellungen.Zahl LEISTE = new Einstellungen.Zahl("status_leiste", 0, 1, 0);

	private static int grundFarbe() {
		return HelferMenu.ruhig() ? 0xE0171916 : 0xD80E0E13;
	}

	/** Eine Anzeige: Stelle in Promille vom Bild (0 links/oben, 1000 rechts/unten) und Größe. */
	record Teil(String name, Einstellungen.Zahl an, Einstellungen.Zahl x, Einstellungen.Zahl y, java.util.function.Supplier<int[]> groesse,
			Malen malen) {
		int[] kasten(int bildB, int bildH) {
			int[] g = groesse.get();
			int[] e = HelferHud.ecke(bildB, bildH, g, x.wert() / 1000F, y.wert() / 1000F);
			return new int[] {e[0], e[1], g[0], g[1]};
		}
	}

	interface Malen {
		void malen(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int x, int y, boolean beispiel);
	}

	private static Einstellungen.Zahl stelle(String name, int standard) {
		return new Einstellungen.Zahl("hud_" + name, 0, 1000, standard);
	}

	static final List<Teil> TEILE = List.of(
			new Teil("Ziel-Anzeige", ZIEL, stelle("ziel_x", 780), stelle("ziel_y", 620), () -> new int[] {132, 42}, HudMehr::ziel),
			new Teil("Rüstungs-Anzeige", RUESTUNG, stelle("ruestung_x", 1000), stelle("ruestung_y", 420), () -> new int[] {52, 5 * 17 + 6}, HudMehr::ruestung),
			new Teil("Tasten-Anzeige", TASTEN, stelle("tasten_x", 0), stelle("tasten_y", 300), () -> new int[] {62, 78}, HudMehr::tasten),
			new Teil("Status-Leiste", LEISTE, stelle("leiste_x", 500), stelle("leiste_y", 0), () -> new int[] {leisteBreite(), 16}, HudMehr::leiste),
			new Teil("Musik", Musik.KARTE, stelle("musik_x", 1000), stelle("musik_y", 850), Musik::groesse, Musik::malen));

	private HudMehr() {
	}

	static void zuruecksetzen() {
		for (Teil t : TEILE) {
			t.x().setzen(t.x().standard());
			t.y().setzen(t.y().standard());
		}
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, boolean ruhe) {
		for (Teil t : TEILE) {
			if (t.an().an() && !(ruhe && t.an() != RUESTUNG && t.an() != LEISTE && t.an() != Musik.KARTE) && (t.an() != Musik.KARTE || Musik.zeigen())) {
				int[] k = t.kasten(g.guiWidth(), g.guiHeight());
				t.malen().malen(g, mc, p, k[0], k[1], false);
			}
		}
		if (HelferState.scaffold) {
			int n = Geruest.uebrig(p);
			String s = n == 0 ? "Keine Blöcke" : n + (n == 1 ? " Block" : " Blöcke");
			float b = Stil.breite(s, 8.5F, true) + 14, x = g.guiWidth() / 2F, y = g.guiHeight() / 2F + 14;
			Stil.rund(g, x - b / 2, y, x + b / 2, y + 14, 5, grundFarbe());
			Stil.mitte(g, s, x, y + 3.6F, 8.5F, true, n == 0 ? 0xFFFF6B6B : n < 16 ? 0xFFFFC857 : HelferMenu.TEXT);
		}
	}

	static void grund(GuiGraphicsExtractor g, float x, float y, float b, float h) {
		if (HelferMenu.ruhig()) {
			Stil.rund(g, x, y, x + b, y + h, 8, grundFarbe());
			return;
		}
		Stil.schatten(g, x, y + 2, x + b, y + h + 2, 8, 0x70000000);
		Stil.rund(g, x, y, x + b, y + h, 6, grundFarbe());
		Stil.rahmen(g, x, y, x + b, y + h, 6, 0x38FFFFFF);
	}

	// ---------------------------------------------------------------- Ziel

	private static LivingEntity gegner;
	private static long gegnerBis;
	private static float balken = 1;
	private static long balkenZeit;

	private static void ziel(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int x, int y, boolean beispiel) {
		LivingEntity e = Kampf.ziel();
		if (e == null && mc.hitResult instanceof EntityHitResult t && t.getEntity() instanceof LivingEntity l
				&& !(l instanceof net.minecraft.world.entity.decoration.ArmorStand)) {
			e = l;
		}
		long jetzt = System.currentTimeMillis();
		if (e != null) {
			if (e != gegner) {
				balken = e.getHealth() / Math.max(1, e.getMaxHealth());
			}
			gegner = e;
			gegnerBis = jetzt + 1500;
		}
		boolean da = gegner != null && gegner.level() == mc.level && jetzt < gegnerBis && p.distanceTo(gegner) < 40;
		if (!da) {
			gegner = null;
			if (!beispiel) {
				return;
			}
		}
		LivingEntity z = da ? gegner : p;
		float b = 132, h = 42;
		grund(g, x, y, b, h);
		if (z instanceof AbstractClientPlayer s) {
			PlayerFaceExtractor.extractRenderState(g, s.getSkin(), x + 6, y + 6, 24);
		} else {
			Stil.rund(g, x + 6, y + 6, x + 30, y + 30, 5, 0xFF1B1B23);
			var ei = net.minecraft.world.item.SpawnEggItem.byId(z.getType());
			if (ei.isPresent()) {
				g.item(new ItemStack(ei.get()), x + 10, y + 10);
			}
		}
		Stil.text(g, Stil.kurz(z.getName().getString(), b - 42, 9F, true), x + 36, y + 7, 9F, true, HelferMenu.TEXT);
		float leben = z.getHealth() + z.getAbsorptionAmount();
		String zeile = String.format(Locale.GERMANY, "%.1f ♥  ·  %.1f m  ·  %d Rüst.", leben / 2, p.distanceTo(z), z.getArmorValue());
		Stil.text(g, Stil.kurz(zeile, b - 42, 7.5F, false), x + 36, y + 19, 7.5F, false, HelferMenu.GRAU_HELL);
		// Lebensbalken, der weich nachläuft
		float ist = Math.max(0, Math.min(1, z.getHealth() / Math.max(1, z.getMaxHealth())));
		float dt = Math.min(0.1F, (jetzt - balkenZeit) / 1000F);
		balkenZeit = jetzt;
		balken += (ist - balken) * Math.min(1, dt * 9);
		float x1 = x + 6, x2 = x + b - 6, by = y + h - 8;
		Stil.rund(g, x1, by, x2, by + 4, 2, 0xFF26262F);
		if (balken > 0.02F) {
			Stil.verlauf(g, x1, by, x1 + (x2 - x1) * balken, by + 4, 2, HelferMenu.AKZENT, HelferMenu.ruhig() ? HelferMenu.AKZENT : HelferMenu.AKZENT2);
		}
		float ich = p.getHealth() + p.getAbsorptionAmount();
		if (da && z instanceof net.minecraft.world.entity.player.Player) {
			String wer = Math.abs(ich - leben) < 1 ? "gleich" : ich > leben ? "du führst" : "Vorsicht";
			Stil.text(g, wer, x2 - Stil.breite(wer, 7F, true), by - 9, 7F, true, ich + 1 > leben ? 0xFF6EE7A0 : 0xFFFF7B7B);
		}
	}

	// ---------------------------------------------------------------- Rüstung

	private static final EquipmentSlot[] PLAETZE = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};

	private static void ruestung(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int x, int y, boolean beispiel) {
		List<ItemStack> da = new ArrayList<>();
		for (EquipmentSlot s : PLAETZE) {
			ItemStack i = p.getItemBySlot(s);
			if (!i.isEmpty()) {
				da.add(i);
			}
		}
		if (da.isEmpty() && !beispiel) {
			return;
		}
		// unten ausrichten, damit nichts springt, wenn ein Teil fehlt
		float h = Math.max(1, da.size()) * 17 + 6, oben = y + 5 * 17 + 6 - h;
		grund(g, x, oben, 52, h);
		float zy = oben + 3;
		for (ItemStack i : da) {
			g.item(i, x + 3, Math.round(zy + 0.5F));
			if (i.isDamageableItem()) {
				float t = 1 - (float) i.getDamageValue() / i.getMaxDamage();
				String s = Math.round(t * 100) + "%";
				Stil.text(g, s, x + 48 - Stil.breite(s, 8.5F, true), zy + 5, 8.5F, true, ampel(t));
			} else if (i.getCount() > 1) {
				String s = "×" + i.getCount();
				Stil.text(g, s, x + 48 - Stil.breite(s, 8.5F, true), zy + 5, 8.5F, true, HelferMenu.GRAU_HELL);
			}
			zy += 17;
		}
	}

	private static int ampel(float t) {
		return t > 0.5F ? Stil.mischen(0xFFFFD166, 0xFF6EE7A0, (t - 0.5F) * 2) : Stil.mischen(0xFFFF6B6B, 0xFFFFD166, t * 2);
	}

	// ---------------------------------------------------------------- Tasten

	private static final Deque<Long> LINKS = new ArrayDeque<>(), RECHTS = new ArrayDeque<>();

	/** Von der Maus: ein Klick (für CPS). */
	public static void geklickt(int knopf) {
		if (knopf < 2 && Minecraft.getInstance().gui.screen() == null) {
			(knopf == 0 ? LINKS : RECHTS).add(System.currentTimeMillis());
		}
	}

	private static int cps(Deque<Long> q) {
		while (!q.isEmpty() && System.currentTimeMillis() - q.peek() > 1000) {
			q.poll();
		}
		return q.size();
	}

	private static void tasten(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int x, int y, boolean beispiel) {
		var o = mc.options;
		taste(g, "vor", o.keyUp, null, x + 21, y, 20, 18);
		taste(g, "links", o.keyLeft, null, x, y + 20, 20, 18);
		taste(g, "zurueck", o.keyDown, null, x + 21, y + 20, 20, 18);
		taste(g, "rechts", o.keyRight, null, x + 42, y + 20, 20, 18);
		int l = cps(LINKS), r = cps(RECHTS);
		taste(g, "maus1", o.keyAttack, l > 0 ? l + " CPS" : "LMT", x, y + 40, 30.5F, 18);
		taste(g, "maus2", o.keyUse, r > 0 ? r + " CPS" : "RMT", x + 31.5F, y + 40, 30.5F, 18);
		taste(g, "sprung", o.keyJump, "", x, y + 60, 62, 12);
	}

	private static void taste(GuiGraphicsExtractor g, String id, KeyMapping k, String text, float x, float y, float b, float h) {
		float t = Stil.weich("hudtaste:" + id, k.isDown(), 0.08F);
		Stil.rund(g, x, y, x + b, y + h, HelferMenu.ruhig() ? 6 : 4, grundFarbe());
		if (t > 0) {
			Stil.verlauf(g, x, y, x + b, y + h, HelferMenu.ruhig() ? 6 : 4, Stil.deck(HelferMenu.AKZENT, 0.9F * t), Stil.deck(HelferMenu.ruhig() ? HelferMenu.AKZENT : HelferMenu.AKZENT2, 0.9F * t));
		}
		if (!HelferMenu.ruhig()) {
			Stil.rahmen(g, x, y, x + b, y + h, 4, 0x38FFFFFF);
		}
		if ("".equals(text)) {
			Stil.rund(g, x + b / 2 - 11, y + h / 2 - 1, x + b / 2 + 11, y + h / 2 + 1, 1, HelferMenu.GRAU_HELL);
			return;
		}
		String s = text != null ? text : k.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
		float gr = s.length() > 2 ? 7F : 9F;
		Stil.mitte(g, Stil.kurz(s, b - 3, gr, true), x + b / 2, y + h / 2 - gr * 0.38F, gr, true, Stil.mischen(HelferMenu.GRAU_HELL, HelferMenu.ruhig() ? 0xFF10120F : 0xFFFFFFFF, t));
	}

	// ---------------------------------------------------------------- Status-Leiste

	private static String[] status() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) {
			return new String[] {"0 FPS"};
		}
		List<String> l = new ArrayList<>();
		l.add(mc.getFps() + " FPS");
		if (mc.getSingleplayerServer() == null && mc.getConnection() != null) {
			var info = mc.getConnection().getPlayerInfo(p.getUUID());
			if (info != null) {
				l.add(info.getLatency() + " ms");
			}
		}
		l.add(String.format(Locale.GERMANY, "%.1f m/s", tempo));
		return l.toArray(new String[0]);
	}

	private static double tempo;

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p != null) {
			double t = Math.hypot(p.getX() - p.xo, p.getZ() - p.zo) * 20;
			tempo += (t - tempo) * 0.25;
			if (tempo < 0.05) {
				tempo = 0;
			}
		}
	}

	private static int leisteBreite() {
		float b = 18 + Stil.breite("Saskia", 8.5F, true);
		for (String s : status()) {
			b += 11 + Stil.breite(s, 8F, false);
		}
		return Math.round(b);
	}

	private static void leiste(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int x, int y, boolean beispiel) {
		float b = leisteBreite();
		grund(g, x, y, b, 16);
		if (HelferMenu.ruhig()) {
			Stil.rund(g, x + 5, y + 6, x + 9, y + 10, 2, HelferMenu.AKZENT);
		} else {
			Stil.verlauf(g, x + 6, y + 4, x + 9, y + 12, 1.5F, HelferMenu.AKZENT, HelferMenu.AKZENT2);
		}
		float tx = x + 12;
		Stil.text(g, "Saskia", tx, y + 4.6F, 8.5F, true, HelferMenu.TEXT);
		tx += Stil.breite("Saskia", 8.5F, true);
		for (String s : status()) {
			Stil.rund(g, tx + 5, y + 5, tx + 5.7F, y + 11, 0, 0x50FFFFFF);
			Stil.text(g, s, tx + 11, y + 4.8F, 8F, false, HelferMenu.GRAU_HELL);
			tx += 11 + Stil.breite(s, 8F, false);
		}
	}
}
