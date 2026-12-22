package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Kleine Extras: Zoom mit Mausrad, Item-Namen mit Lichtstrahl, Todespunkt, Haltbarkeits-Warnung
 * und Spawn-Anzeige. Alles nur in der eigenen Welt.
 */
public final class Extras {
	private Extras() {
	}

	// ------------------------------------------------------------------ Zoom

	private static double zoomZiel = 4;
	private static double zoomJetzt = 1;
	private static long zoomZeit;
	private static long zoomAnzeigeBis;

	/** Mausrad beim Zoomen: rein oder raus. */
	public static void zoomScrollen(double schritte) {
		zoomZiel = Mth.clamp(zoomZiel * Math.pow(1.25, schritte), 1.5, 50);
		zoomAnzeigeBis = System.currentTimeMillis() + 1200;
	}

	/** Wie stark gerade gezoomt ist (1 = gar nicht). Weich, nicht ruckartig. Wird jedes Bild aufgerufen. */
	public static float zoomFaktor() {
		boolean an = SurvivalHelferClient.zoomt();
		if (!an && zoomJetzt < 1.01) {
			zoomZiel = 4; // beim nächsten Zoom wieder normal anfangen
		}
		long jetzt = System.nanoTime();
		double dt = Math.min(0.1, (jetzt - zoomZeit) / 1e9);
		zoomZeit = jetzt;
		double soll = an ? zoomZiel : 1;
		double log = Math.log(zoomJetzt);
		log += (Math.log(soll) - log) * (1 - Math.exp(-dt * 14));
		zoomJetzt = Math.exp(log);
		if (Math.abs(zoomJetzt - soll) < 0.002) {
			zoomJetzt = soll;
		}
		return (float) zoomJetzt;
	}

	/** Beim Zoomen dreht die Maus langsamer, damit man genau zielen kann. */
	public static double mausFaktor() {
		return 1.0 / Math.max(1.0, zoomJetzt);
	}

	// ------------------------------------------------------------------ Jeden Tick

	private static boolean warTot;
	private static int scanTicks;
	private static List<BlockPos> spawnStellen = List.of();
	private static List<Boolean> nurNachts = List.of();
	private static int gewarntBei = -1;
	private static net.minecraft.world.item.Item gewarntItem;

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || !Erlaubt.hier(mc)) {
			spawnStellen = List.of();
			warTot = false;
			return;
		}
		todespunkt(mc, p);
		haltbarkeit(p);
		if (HelferState.spawnAnzeige) {
			if (++scanTicks >= 10) {
				scanTicks = 0;
				spawnSuchen(mc.level, p);
			}
		} else {
			spawnStellen = List.of();
		}
	}

	// ------------------------------------------------------------------ Todespunkt

	private static void todespunkt(Minecraft mc, LocalPlayer p) {
		boolean tot = p.isDeadOrDying();
		if (tot && !warTot && HelferState.todespunkt) {
			// Alte Todespunkte aufräumen: nur die letzten 3 bleiben
			List<Waypoints.Punkt> alte = new ArrayList<>();
			for (Waypoints.Punkt w : Waypoints.alle()) {
				if (w.name.startsWith("Tod ")) {
					alte.add(w);
				}
			}
			while (alte.size() >= 3) {
				Waypoints.entfernen(alte.remove(0));
			}
			BlockPos b = p.blockPosition();
			String uhr = java.time.LocalTime.now().withNano(0).withSecond(0).toString();
			Waypoints.hinzufuegen("Tod " + uhr, b.getX(), b.getY(), b.getZ(), mc.level.dimension().identifier().toString());
			Skripte.nachricht(Component.literal("[Todespunkt] ").withStyle(ChatFormatting.RED)
					.append(Component.literal("Du bist bei " + b.getX() + " " + b.getY() + " " + b.getZ()
							+ " gestorben. Der Punkt ist als Waypoint „Tod " + uhr + "“ gespeichert.").withStyle(ChatFormatting.WHITE)));
		}
		warTot = tot;
	}

	// ------------------------------------------------------------------ Haltbarkeit

	private static void haltbarkeit(LocalPlayer p) {
		if (!HelferState.haltbarkeit) {
			return;
		}
		ItemStack s = p.getMainHandItem();
		if (s.isEmpty() || !s.isDamageableItem()) {
			return;
		}
		int max = s.getMaxDamage();
		int rest = max - s.getDamageValue();
		// Zwei Stufen: 10 % und fast kaputt
		int stufe = rest <= Math.max(3, max / 50) ? 2 : rest <= Math.max(10, max / 10) ? 1 : 0;
		if (stufe == 0) {
			if (s.getItem() == gewarntItem) {
				gewarntBei = -1;
			}
			return;
		}
		if (s.getItem() == gewarntItem && gewarntBei >= stufe) {
			return;
		}
		gewarntItem = s.getItem();
		gewarntBei = stufe;
		p.sendOverlayMessage(Component.literal((stufe == 2 ? "Gleich kaputt: " : "Fast kaputt: ")
				+ s.getHoverName().getString() + " (noch " + rest + ")").withStyle(ChatFormatting.RED));
		p.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.8F, stufe == 2 ? 0.6F : 1.0F);
	}

	// ------------------------------------------------------------------ Spawn-Anzeige

	/** Sucht Stellen um dich, an denen Monster entstehen können (Blocklicht 0, fester Boden). */
	private static void spawnSuchen(ClientLevel level, LocalPlayer p) {
		List<BlockPos> stellen = new ArrayList<>();
		List<Boolean> nacht = new ArrayList<>();
		BlockPos mitte = p.blockPosition();
		int r = 14;
		for (BlockPos pos : BlockPos.betweenClosed(mitte.offset(-r, -6, -r), mitte.offset(r, 6, r))) {
			BlockState hier = level.getBlockState(pos);
			if (!hier.getCollisionShape(level, pos).isEmpty() || !hier.getFluidState().isEmpty()) {
				continue;
			}
			BlockPos unten = pos.below();
			BlockState boden = level.getBlockState(unten);
			if (!boden.isFaceSturdy(level, unten, Direction.UP) || !boden.isValidSpawn(level, unten, EntityTypes.ZOMBIE)) {
				continue;
			}
			if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
					|| level.getBrightness(LightLayer.BLOCK, pos) > 0) {
				continue;
			}
			stellen.add(pos.immutable());
		}
		// Nur die nächsten 400, sonst wird es zu voll
		stellen.sort(Comparator.comparingDouble(b -> b.distSqr(mitte)));
		if (stellen.size() > 400) {
			stellen = new ArrayList<>(stellen.subList(0, 400));
		}
		for (BlockPos b : stellen) {
			nacht.add(level.getBrightness(LightLayer.SKY, b) > 7); // draußen: nur nachts
		}
		spawnStellen = stellen;
		nurNachts = nacht;
	}

	// ------------------------------------------------------------------ Zeichnen

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font, LocalPlayer p) {
		if (HelferState.spawnAnzeige) {
			for (int i = 0; i < spawnStellen.size(); i++) {
				BlockPos b = spawnStellen.get(i);
				int farbe = nurNachts.get(i) ? 0xFFFFDD33 : 0xFFFF3333;
				double y = b.getY() + 0.03;
				linie(g, mc, new Vec3(b.getX() + 0.2, y, b.getZ() + 0.2), new Vec3(b.getX() + 0.8, y, b.getZ() + 0.8), farbe);
				linie(g, mc, new Vec3(b.getX() + 0.8, y, b.getZ() + 0.2), new Vec3(b.getX() + 0.2, y, b.getZ() + 0.8), farbe);
			}
		}
		if (HelferState.itemEsp) {
			itemsZeichnen(g, mc, font, p);
		}
		if (System.currentTimeMillis() < zoomAnzeigeBis && SurvivalHelferClient.zoomt()) {
			String text = "Zoom " + (zoomZiel < 10 ? String.format(java.util.Locale.ROOT, "%.1f", zoomZiel) : String.valueOf((int) zoomZiel)) + "x";
			g.centeredText(font, text, g.guiWidth() / 2, g.guiHeight() / 2 + 14, 0xFFFFFFFF);
		}
	}

	/** Farbe nach Seltenheit: normal weiß, ungewöhnlich gelb, selten türkis, episch pink. */
	public static int seltenheitsFarbe(ItemStack s) {
		return switch (s.getRarity()) {
			case UNCOMMON -> 0xFFFF55;
			case RARE -> 0x55FFFF;
			case EPIC -> 0xFF55FF;
			default -> 0xFFFFFF;
		};
	}

	private static void itemsZeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font, LocalPlayer p) {
		boolean namen = Einstellungen.ITEM_NAMEN.an();
		boolean strahl = Einstellungen.ITEM_STRAHL.an();
		if (!namen && !strahl) {
			return;
		}
		int weite = Einstellungen.ITEM_WEITE.wert();
		List<ItemEntity> items = new ArrayList<>(mc.level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(weite),
				e -> e.isAlive() && e.distanceTo(p) <= weite));
		items.sort(Comparator.comparingDouble(e -> -e.distanceToSqr(p))); // weit weg zuerst, nahe obendrauf
		if (items.size() > 60) {
			items = items.subList(items.size() - 60, items.size());
		}
		// gleiche Items dicht beieinander (1,5 Blöcke) = eine Karte mit der Gesamtzahl
		List<ItemEntity> schon = new ArrayList<>();
		for (ItemEntity e : items) {
			ItemStack s = e.getItem();
			int farbe = 0xFF000000 | seltenheitsFarbe(s);
			Vec3 pos = e.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true));
			if (strahl) {
				strahl(g, mc, pos, farbe);
			}
			if (!namen) {
				continue;
			}
			boolean doppelt = false;
			for (ItemEntity a : schon) {
				if (a.getItem().is(s.getItem()) && a.distanceToSqr(e) < 1.5 * 1.5) {
					doppelt = true;
					break;
				}
			}
			if (doppelt) {
				continue;
			}
			schon.add(e);
			int anzahl = 0;
			for (ItemEntity a : items) {
				if (a.getItem().is(s.getItem()) && a.distanceToSqr(e) < 1.5 * 1.5) {
					anzahl += a.getItem().getCount();
				}
			}
			double[] b = HelferHud.projizieren(g, mc, pos.add(0, 0.5, 0));
			if (b != null) {
				int abstand = (int) Math.round(e.distanceTo(p));
				HelferHud.karte(g, font, (int) b[0], (int) b[1], farbe, s.getHoverName().getString() + (anzahl > 1 ? " ×" + anzahl : ""),
						abstand >= 3 ? abstand + " m" : null, s, -1, 0);
			}
		}
	}

	/** Leuchtender Strahl vom Item nach oben, oben immer durchsichtiger. */
	private static void strahl(GuiGraphicsExtractor g, Minecraft mc, Vec3 unten, int farbe) {
		double hoehe = 6;
		int stuecke = 24;
		double[] vorher = HelferHud.projizieren(g, mc, unten);
		for (int i = 1; i <= stuecke; i++) {
			double[] b = HelferHud.projizieren(g, mc, unten.add(0, hoehe * i / stuecke, 0));
			if (b != null && vorher != null) {
				int breite = Mth.clamp((int) Math.round(b[3] / b[2] * 0.12), 1, 10);
				int alpha = (int) (200 * (1 - (i - 1) / (double) stuecke));
				int f = (alpha << 24) | (farbe & 0xFFFFFF);
				int x = (int) Math.round((b[0] + vorher[0]) / 2);
				int y1 = (int) Math.round(Math.min(b[1], vorher[1]));
				int y2 = (int) Math.round(Math.max(b[1], vorher[1])) + 1;
				g.fill(x - breite / 2 - 1, y1, x + breite / 2 + 1, y2, f);
				if (breite >= 3) {
					// heller Kern in der Mitte
					g.fill(x - breite / 6, y1, x + breite / 6 + 1, y2, ((alpha * 3 / 4) << 24) | 0xFFFFFF);
				}
			}
			vorher = b;
		}
	}

	private static void linie(GuiGraphicsExtractor g, Minecraft mc, Vec3 a, Vec3 b, int farbe) {
		double[] pa = HelferHud.projizieren(g, mc, a);
		double[] pb = HelferHud.projizieren(g, mc, b);
		if (pa == null || pb == null || pa[2] > 20 || pa[2] < 1.2 || pb[2] < 1.2) {
			return;
		}
		int schritte = Math.max(2, (int) (Math.hypot(pb[0] - pa[0], pb[1] - pa[1]) / 2));
		for (int i = 0; i <= schritte; i++) {
			double t = i / (double) schritte;
			int x = (int) Math.round(pa[0] + (pb[0] - pa[0]) * t);
			int y = (int) Math.round(pa[1] + (pb[1] - pa[1]) * t);
			g.fill(x, y, x + 1, y + 1, farbe);
		}
	}
}
