package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Die letzten Schritte: mit Enderaugen das Stronghold finden, das Endportal füllen, den Enderdrachen besiegen. */
final class EndSchritte {
	private EndSchritte() {
	}

	/**
	 * Kein Land in der Nähe: hinuntertauchen, drei Blöcke in den Meeresboden graben und das Loch über dem Kopf zumachen.
	 * Dann läuft das restliche Wasser ab, er bekommt Luft und kann von dort aus weitergraben.
	 */
	static final class Tauchschacht {
		private int stufe;
		private int ticks;
		private int bodenY;
		private BlockPos spalte;
		private int versuche;
		private Vec3 blick;

		Reise.Stand tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			if (spalte == null) {
				spalte = p.blockPosition();
			}
			Vec3 mitte = new Vec3(spalte.getX() + 0.5, p.getY(), spalte.getZ() + 0.5);
			boolean schief = mitte.subtract(p.position()).horizontalDistance() > 0.22;
			HolBot.tastenLos(mc);
			mc.options.keyJump.setDown(false);
			if (stufe == 0 && ticks > 20 * 40) {
				return Reise.Stand.KEIN_WEG; // zu schwach zum Tauchen und es heilt nicht
			}
			if (stufe > 0 && stufe < 3 && p.getHealth() < 9) {
				stufe = 9; // auftauchen, sonst ertrinkt er
			}
			switch (stufe) {
				case 0 -> { // oben Luft holen
					mc.options.keyJump.setDown(p.isUnderWater() || p.getAirSupply() < p.getMaxAirSupply());
					if (schief) {
						HolBot.gehe(mc, p, mitte, true);
					}
					if (p.getAirSupply() >= p.getMaxAirSupply() && (p.getHealth() >= 14 || ticks > 200 && p.getHealth() > 9) && ticks > 20) {
						stufe = 1;
						ticks = 0;
					}
				}
				case 1 -> { // sinken
					// Nach unten schauen und sprint-schwimmen: so taucht man viel schneller als mit Schleichen
					Vec3 d = mitte.subtract(p.position());
					float yaw = schief ? (float) Math.toDegrees(Math.atan2(-d.x, d.z)) : p.getYRot();
					Mensch.drehen(p, yaw, schief ? 74F : 87F, 26F);
					mc.options.keyUp.setDown(p.getXRot() > 55F);
					mc.options.keySprint.setDown(true);
					if (p.getAirSupply() < 110) {
						stufe = 9; // zu tief für einen Atemzug
						return Reise.Stand.LAEUFT;
					}
					BlockPos u = p.blockPosition().below();
					if (level.getFluidState(u).isEmpty() && !level.getBlockState(u).getCollisionShape(level, u).isEmpty() && p.getY() - u.getY() < 1.25) {
						bodenY = u.getY();
						stufe = 2;
						ticks = 0;
					} else if (ticks > 20 * 30) {
						return Reise.Stand.KEIN_WEG;
					}
				}
				case 2 -> { // drei Blöcke in den Boden
					mc.options.keyShift.setDown(true);
					if (schief) {
						HolBot.gehe(mc, p, mitte, false);
						mc.options.keyShift.setDown(true);
					}
					BlockPos u = p.blockPosition().below();
					if (p.getBlockY() <= bodenY - 2 && p.onGround()) {
						Sicht.loslassen(mc);
						stufe = 3;
						ticks = 0;
					} else if (!level.getBlockState(u).getCollisionShape(level, u).isEmpty()) {
						if (Sicht.abbauen(mc, p, u, 30F) == Sicht.NICHT_ZU_SEHEN && ticks > 200) {
							stufe = 9;
						}
					}
					if (ticks > 20 * 30) {
						stufe = 9;
					}
				}
				case 3 -> { // Deckel
					BlockPos deckel = p.blockPosition().above(2);
					if (!level.getBlockState(deckel).getCollisionShape(level, deckel).isEmpty()) {
						stufe = 4;
						ticks = 0;
						return Reise.Stand.LAEUFT;
					}
					int r = Griff.setzen(mc, p, deckel, Werkbank::bauBlock);
					if (r == Griff.FEHLT || ticks > 160) {
						stufe = 9;
					}
				}
				case 4 -> { // Wasser läuft ab, Luft holen
					if (!p.isUnderWater() && p.getAirSupply() > 250) {
						return Reise.Stand.DA;
					}
					if (ticks > 200) {
						stufe = 9;
					}
				}
				default -> { // auftauchen; beim nächsten Mal ein Stück daneben
					Sicht.loslassen(mc);
					BlockPos kopf = p.blockPosition().above(2);
					if (!level.getBlockState(kopf).getCollisionShape(level, kopf).isEmpty()) {
						Sicht.abbauen(mc, p, kopf, 30F);
					}
					mc.options.keyJump.setDown(true);
					if (!p.isUnderWater()) {
						if (++versuche > 4) {
							return Reise.Stand.KEIN_WEG;
						}
						spalte = spalte.offset(versuche * 3, 0, 0);
						stufe = 0;
						ticks = 0;
					}
				}
			}
			return Reise.Stand.LAEUFT;
		}
	}

	/**
	 * Zu einem Ort tief unter der Erde: erst oben in die Nähe, bei Wasser darüber an das nächste Ufer, dort hinuntergraben
	 * und unten waagrecht hin. So läuft unterwegs kein Meer in den Gang.
	 */
	static final class Abstieg {
		private BlockPos ufer;
		private Tauchschacht tauchen;
		private boolean unten;
		private int hin;
		private int stufe;
		private int fehler;

		boolean taucht() {
			return tauchen != null;
		}

		/** Ein Tick; true = eine Etappe ging schief (darf man ein paar Mal probieren). */
		boolean tick(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos ziel) {
			double weit = Math.hypot(ziel.getX() - p.getX(), ziel.getZ() - p.getZ());
			boolean tief = p.getY() - ziel.getY() > 14;
			if (tauchen != null) {
				Reise.stopp();
				Reise.Stand s = tauchen.tick(mc, p, level);
				if (s == Reise.Stand.LAEUFT) {
					return false;
				}
				tauchen = null;
				mc.options.keyShift.setDown(false);
				unten = s == Reise.Stand.DA;
				return !unten;
			}
			if (stufe == 2 && !unten && tief && p.isInWater()) {
				Reise.stopp(); // hier ist doch Wasser: so liefe der Schacht voll. Neu überlegen (Ufer oder abdichten)
				stufe = 0;
				ufer = null;
				hin = 3;
			}
			if (!Reise.unterwegs()) {
				if (!tief) {
					stufe = 3;
					Reise.zu(ziel, 5);
				} else if (weit > 150) {
					stufe = 0;
					Reise.zuXZ(ziel.getX(), ziel.getZ(), 90);
				} else {
					if (ufer == null && !unten && stufe != 2) {
						ufer = land(level, ziel, p.blockPosition(), fehler);
						if (ufer != null && fehler == 0 && Math.hypot(ufer.getX() - ziel.getX(), ufer.getZ() - ziel.getZ()) > 60) {
							ufer = null; // weit weg: lieber genau darüber tauchen, als sich ewig unter dem Meer durchzugraben
						}
					}
					if (ufer != null && Math.hypot(ufer.getX() - p.getX(), ufer.getZ() - p.getZ()) > 2.5 && stufe != 2) {
						stufe = 1;
						Reise.zu(ufer, 1.5);
					} else if (ufer == null && !unten && p.isInWater()) {
						if (weit > 24 && Reise.rest().isEmpty() && hin < 3) {
							hin++;
							Reise.zuXZ(ziel.getX(), ziel.getZ(), 20); // erst genau darüber schwimmen
						} else {
							tauchen = new Tauchschacht();
							return false;
						}
					} else {
						stufe = 2;
						// Schräg in Richtung Ziel hinunter ist kürzer als senkrecht und dann waagrecht
						Reise.zu(new BlockPos(p.getBlockX(), Math.max(ziel.getY() + 4, p.getBlockY() - 24), p.getBlockZ()), 3);
					}
				}
			}
			Reise.Stand s = Reise.tick(mc, p);
			if (s == Reise.Stand.KEIN_WEG) {
				fehler++;
				ufer = null;
				unten = false;
				hin = 0;
				stufe = 0;
				return true;
			}
			return false;
		}

		/** Wohin das Boot fahren soll: zum Ufer, an dem er hinuntergräbt, sonst zum Ziel. null = er gräbt schon, kein Boot. */
		int[] bootZiel(int[] ziel) {
			return stufe == 2 ? null : stufe == 1 && ufer != null ? new int[] {ufer.getX(), ufer.getY(), ufer.getZ()} : ziel;
		}

		/** Der nächste trockene Platz zum Ziel; {@code auslassen}: so viele Versuche gingen schon schief, dann weiter weg suchen. */
		static BlockPos land(ClientLevel level, BlockPos ziel, BlockPos ich, int auslassen) {
			BlockPos beste = null;
			double best = 1e18;
			for (int x = ziel.getX() - 220; x <= ziel.getX() + 220; x += 4) {
				for (int z = ziel.getZ() - 220; z <= ziel.getZ() + 220; z += 4) {
					if (!level.hasChunk(x >> 4, z >> 4)) {
						continue;
					}
					int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
					BlockPos b = new BlockPos(x, y, z);
					if (!level.getFluidState(b.below()).isEmpty() || !level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)) {
						continue;
					}
					double k = Math.hypot(x - ziel.getX(), z - ziel.getZ()) + 0.4 * Math.hypot(x - ich.getX(), z - ich.getZ());
					if (k < best && (auslassen == 0 || Math.floorMod(x * 31 + z * 17, auslassen + 1) == 0)) {
						// Rundherum auch Land, sonst läuft beim Graben Wasser hinein
						boolean trocken = true;
						for (Direction d : Direction.Plane.HORIZONTAL) {
							BlockPos n = b.relative(d, 5);
							int ny = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, n.getX(), n.getZ());
							trocken &= level.getFluidState(new BlockPos(n.getX(), ny - 1, n.getZ())).isEmpty();
						}
						if (trocken) {
							best = k;
							beste = b;
						}
					}
				}
			}
			return beste;
		}
	}

	/**
	 * Augen werfen und die Flugrichtung merken. Zwei Würfe von verschiedenen Stellen ergeben den Kreuzungspunkt; dort
	 * sucht er in der geladenen Welt den Portalrahmen, gräbt sich hin, setzt die Augen ein und springt hinein.
	 */
	/** Mitten im Wasser: erst einmal ans Ufer, im Wasser kann er weder craften noch graben. */
	static final class AnLand extends Durchspielen.Basis {
		private BlockPos ufer;
		private int fehler;
		private Vec3 waechter;

		@Override
		public boolean vorrang(Minecraft mc, LocalPlayer p) {
			return ufer != null && waechter == null && Boot.reise(mc, p, ufer.getX(), ufer.getZ());
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			was = "geht an Land";
			if (!p.isInWater() && p.onGround() && level.getFluidState(p.blockPosition().below()).isEmpty()) {
				return "";
			}
			if (fehler > 5 || ticks > 20 * 60 * 6) {
				return "!Ich komme hier nicht an Land.";
			}
			// Wächter (Ozeanmonument): sofort in die andere Richtung
			if (ticks % 10 == 0) {
				for (Entity e : level.entitiesForRendering()) {
					if (e instanceof net.minecraft.world.entity.monster.Guardian && e.distanceTo(p) < 45 && waechter == null) {
						waechter = e.position();
						Reise.stopp();
					}
				}
			}
			if (waechter != null) {
				Vec3 r = p.position().subtract(waechter).multiply(1, 0, 1);
				if (r.length() < 90) {
					was = "macht einen Bogen um das Ozeanmonument";
					if (!Reise.unterwegs()) {
						r = r.lengthSqr() < 1 ? new Vec3(1, 0, 0) : r.normalize();
						Reise.zuXZ((int) (waechter.x + r.x * 110), (int) (waechter.z + r.z * 110), 12);
					}
					if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
						fehler++;
					}
					return null;
				}
			}
			if (!Reise.unterwegs()) {
				ufer = Abstieg.land(level, p.blockPosition(), p.blockPosition(), fehler);
				if (ufer == null) {
					return weiterziehen(mc, p, 160) ? null : "!Ich sehe kein Land.";
				}
				Reise.zu(ufer, 1.5);
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				fehler++;
			}
			return null;
		}
	}

	static final class Endportal extends Durchspielen.Basis {
		/** Weite Strecken übers Meer mit dem Boot. */
		@Override
		public boolean vorrang(Minecraft mc, LocalPlayer p) {
			Durchspielen.Merk m = Durchspielen.merk(mc);
			int[] z = abstieg.bootZiel(m.endportal != null ? m.endportal : m.stronghold);
			if (z == null || !Boot.reise(mc, p, z[0], z[2])) {
				return false;
			}
			was = "fährt mit dem Boot zum Stronghold";
			return true;
		}

		private EyeOfEnder auge;
		private Vec3 wurfOrt;
		private Vec3 augeZuletzt;
		private int geworfen = -999;
		private boolean amZiel;
		private BlockPos rahmen;
		private int versuche;
		private int rein;
		private int seiten;
		private int runden;

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			geworfen = -999;
			auge = null;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			Durchspielen.Merk m = Durchspielen.merk(mc);
			if (level.dimension() == Level.END) {
				return "Ich bin im Ende!";
			}
			if (ticks > 20 * 60 * 60) {
				return "!Das Stronghold zu finden dauert zu lange.";
			}
			// Kennt er das Portal schon?
			if (m.endportal != null) {
				return portal(mc, p, level, m);
			}
			List<BlockPos> l = nebenbei(p, 60, 1, s -> s.is(Blocks.END_PORTAL_FRAME), null);
			if (l != null && !l.isEmpty()) {
				m.endportal = Durchspielen.ort(l.get(0));
				Durchspielen.speichern();
				Reise.stopp();
				HolBot.melden("Das Endportal ist in der Nähe!", false);
				return null;
			}
			if (!Griff.aufheben(mc, p, s -> s.is(Items.ENDER_EYE), 20)) {
				was = "holt das Enderauge zurück";
				return null;
			}
			if (Durchspielen.hat(p, Items.ENDER_EYE) == 0 && geworfen < 0) {
				return "!Ich habe keine Enderaugen mehr.";
			}
			if (geworfen >= 0) {
				return fliegt(mc, p, level, m);
			}
			BlockPos hin = Durchspielen.ort(m.stronghold);
			if (hin != null) {
				double d = Math.hypot(hin.getX() - p.getX(), hin.getZ() - p.getZ());
				was = "geht zum Stronghold (" + (int) d + " m)";
				if (d > 24 && !amZiel) {
					if (!Reise.unterwegs()) {
						Reise.zuXZ(hin.getX(), hin.getZ(), 12);
						if (++versuche > 40) {
							return "!Ich komme nicht zum Stronghold.";
						}
					}
					Reise.tick(mc, p);
					return null;
				}
				// Da: hinuntergraben und die Gänge ablaufen, bis er das Portal sieht
				amZiel = true;
				if (suchen(mc, p, level, hin)) {
					return null;
				}
				tief = 0;
				suchZeit = 0;
				drinnen = false;
				trocken = false;
				tauchen = null;
				Erkunden.vergessen();
				m.wuerfe.clear();
				m.stronghold = null;
				Reise.stopp();
				if (++runden > 5) {
					return "!Hier ist kein Stronghold zu finden.";
				}
			}
			// Zum nächsten Wurf an eine andere Stelle gehen (nach dem ersten: schräg zur Richtung weiter)
			if (m.wuerfe.size() == 1) {
				double[] w = m.wuerfe.get(0);
				double d = Math.hypot(p.getX() - w[0], p.getZ() - w[1]);
				if (d < 220) {
					was = "läuft ein Stück für den zweiten Wurf (" + (int) d + "/220)";
					if (!Reise.unterwegs()) {
						double c = Math.cos(0.7), s = Math.sin(0.7); // 40 Grad schräg
						Reise.zuXZ((int) (w[0] + (w[2] * c - w[3] * s) * 235), (int) (w[1] + (w[2] * s + w[3] * c) * 235), 8);
						if (++versuche > 8) {
							m.wuerfe.clear();
						}
					}
					Reise.tick(mc, p);
					return null;
				}
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			was = "wirft ein Enderauge";
			if (!HolBot.nimm(p, s -> s.is(Items.ENDER_EYE)) || !p.onGround() && !p.isInWater()) {
				return null;
			}
			if (Mensch.drehen(p, p.getYRot(), -25F, 14F)) {
				mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				p.swing(InteractionHand.MAIN_HAND);
				geworfen = 0;
				wurfOrt = p.position();
				auge = null;
				augeZuletzt = null;
			}
			return null;
		}

		private static final int[] TIEFEN = {38, 26, 14, 2};
		private int suchZeit;
		private int tief;
		private int durchbruch;
		private BlockPos ecke;
		private boolean drinnen;
		private boolean trocken;
		private Abtauchen tauchen;

		private static boolean ziegel(net.minecraft.world.level.block.state.BlockState s) {
			return s.is(Blocks.STONE_BRICKS) || s.is(Blocks.MOSSY_STONE_BRICKS) || s.is(Blocks.CRACKED_STONE_BRICKS);
		}

		/** Das Portal im Stronghold suchen wie ein Spieler. false = hier ist nichts, neu werfen. */
		private boolean suchen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos hin) {
			if (++suchZeit > 20 * 60 * 25) {
				return false;
			}
			if (!drinnen) {
				was = "gräbt sich zum Stronghold hinunter";
				if (suchZeit % 40 == 1 && p.getY() < 60) {
					// Ziegel zu sehen? Dann dorthin
					List<BlockPos> z = Griff.sofort(p, 2, 1, EndSchritte.Endportal::ziegel, (w, b) -> b.getY() < 60);
					if (!z.isEmpty()) {
						drinnen = true;
						HolBot.melden("Ich sehe das Stronghold.", false);
						Reise.zu(z.get(0), 2.2);
						ecke = null;
					}
				}
				if (!drinnen && !trocken && tauchen == null && p.getY() > 45 && Abtauchen.meer(level, hin.getX(), hin.getZ())) {
					Reise.stopp();
					tauchen = new Abtauchen();
				}
				if (!drinnen && tauchen != null) {
					Boolean r = tauchen.tick(mc, p, level, hin);
					was = tauchen.was;
					if (r != null) {
						HolBot.tastenLos(mc);
						mc.options.keyShift.setDown(false);
						Reise.stopp();
						tauchen = null;
						trocken = true; // klappt es nicht, bleibt der lange Weg
					}
					return true;
				}
				if (!drinnen) {
					if (!Reise.unterwegs()) {
						if (tief >= TIEFEN.length) {
							return false;
						}
						Reise.zu(new BlockPos(hin.getX() + (tief % 2 == 0 ? 0 : 5), TIEFEN[tief++], hin.getZ()), 3);
					}
					Reise.tick(mc, p);
					return true;
				}
			}
			was = "sucht das Endportal im Stronghold";
			Erkunden.umsehen(p);
			if (!Reise.unterwegs()) {
				ecke = Erkunden.naechster(p);
				if (ecke == null) {
					// Alles gesehen: durch die Wand in den nächsten Gang
					if (++durchbruch > 12) {
						return false;
					}
					double w = durchbruch * 2.4;
					Reise.zu(p.blockPosition().offset((int) (Math.cos(w) * 14), 0, (int) (Math.sin(w) * 14)), 3);
				} else {
					Reise.zu(ecke, 1.2);
					Reise.hoechstens(260);
					Reise.nurLaufen();
				}
			}
			Reise.Stand st = Reise.tick(mc, p);
			if (st != Reise.Stand.LAEUFT && ecke != null) {
				Erkunden.aufgeben(ecke);
				ecke = null;
			}
			return true;
		}

		/** Dem Auge hinterherschauen; ist es weg, die Richtung merken. */
		private String fliegt(Minecraft mc, LocalPlayer p, ClientLevel level, Durchspielen.Merk m) {
			geworfen++;
			HolBot.tastenLos(mc);
			was = "schaut dem Enderauge nach";
			if (auge == null) {
				auge = level.getEntitiesOfClass(EyeOfEnder.class, p.getBoundingBox().inflate(20)).stream()
						.min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
			}
			if (auge != null && auge.isAlive()) {
				augeZuletzt = auge.position();
				Mensch.schauen(p, augeZuletzt, 12F);
			}
			if (geworfen < 30 || auge != null && auge.isAlive() && geworfen < 140) {
				return null;
			}
			geworfen = -999;
			if (augeZuletzt == null) {
				return ++versuche > 5 ? "!Das Enderauge fliegt nirgends hin. Gibt es hier ein Stronghold?" : null;
			}
			Vec3 r = augeZuletzt.subtract(wurfOrt);
			double weit = r.horizontalDistance();
			if (weit < 10.5) {
				// Es blieb in der Nähe stehen: genau dort unten ist es
				m.stronghold = new int[] {Mth.floor(augeZuletzt.x), 30, Mth.floor(augeZuletzt.z)};
				Durchspielen.speichern();
				if (amZiel) {
					// Schon da und kein Rahmen geladen: in die Tiefe, dann laden sich die Teile rundum
					Reise.zu(new BlockPos(m.stronghold[0], 25, m.stronghold[2]), 10);
				}
				return null;
			}
			m.wuerfe.add(new double[] {wurfOrt.x, wurfOrt.z, r.x / weit, r.z / weit});
			if (m.wuerfe.size() >= 2) {
				double[] a = m.wuerfe.get(m.wuerfe.size() - 2), b = m.wuerfe.get(m.wuerfe.size() - 1);
				double kreuz = a[2] * b[3] - a[3] * b[2];
				double t = Math.abs(kreuz) < 0.01 ? -1 : ((b[0] - a[0]) * b[3] - (b[1] - a[1]) * b[2]) / kreuz;
				if (t < 0 || t > 6000) {
					// fast gleiche Richtung: einfach in Flugrichtung weiter und dann nochmal
					m.wuerfe.remove(0);
					Vec3 weiter = wurfOrt.add(r.scale(300 / weit));
					m.stronghold = new int[] {(int) weiter.x, 30, (int) weiter.z};
				} else {
					m.stronghold = new int[] {(int) (a[0] + a[2] * t), 30, (int) (a[1] + a[3] * t)};
					HolBot.melden("Zwei Würfe: Das Stronghold müsste bei " + m.stronghold[0] + " / " + m.stronghold[2] + " sein.", false);
				}
				amZiel = false;
			}
			Durchspielen.speichern();
			return null;
		}

		private final Abstieg abstieg = new Abstieg();

		private String portal(Minecraft mc, LocalPlayer p, ClientLevel level, Durchspielen.Merk m) {
			BlockPos da = Durchspielen.ort(m.endportal);
			double d = Math.sqrt(p.blockPosition().distSqr(da));
			if (d > 40) {
				was = "geht zum Endportal (" + (int) d + " m)";
				if (abstieg.tick(mc, p, level, da) && ++versuche > 12) {
					return "!Ich komme nicht zum Endportal.";
				}
				return null;
			}
			BlockPos offen = null;
			BlockPos portal = null;
			double bo = 1e9, bp = 1e9;
			int leer = 0;
			for (BlockPos b : BlockPos.betweenClosed(da.offset(-5, -1, -5), da.offset(5, 1, 5))) {
				var s = level.getBlockState(b);
				double k = b.distToCenterSqr(p.position());
				if (s.is(Blocks.END_PORTAL_FRAME) && !s.getValue(EndPortalFrameBlock.HAS_EYE)) {
					leer++;
					if (k < bo) {
						bo = k;
						offen = b.immutable();
					}
				} else if (s.is(Blocks.END_PORTAL) && k < bp) {
					bp = k;
					portal = b.immutable();
				}
			}
			if (portal != null) {
				was = "springt ins Endportal";
				if ((d < 9 ? ++rein : ++versuche / 40) > 20 * 90) {
					return "!Ich komme nicht ins Endportal.";
				}
				double w = Vec3.atBottomCenterOf(portal).subtract(p.position()).horizontalDistance();
				if (w < 2.4 && p.getY() > portal.getY() + (p.onGround() ? -0.2 : 0.5)) { // mitten im Sprung beim Hochbauen zählt nicht
					Reise.stopp();
					HolBot.springtHinein = p.tickCount; // sonst hält ihn der Kantenschutz über der Lava fest
					HolBot.gehe(mc, p, Vec3.atBottomCenterOf(portal), p.horizontalCollision);
					if (rein % 20 == 0 && Boolean.getBoolean("holbot.debug")) {
						de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("PORTALSPRUNG {} -> {} shift={}/{} up={} yaw={} boden={} v={} stoss={}", p.position(), portal, mc.options.keyShift.isDown(), p.isShiftKeyDown(),
								mc.options.keyUp.isDown(), p.getYRot(), p.onGround(), p.getDeltaMovement(), p.horizontalCollision);
					}
				} else {
					if (!Reise.unterwegs()) {
						// Klappt es von dieser Seite nicht, der Reihe nach die anderen Seiten probieren
						Direction seite = Direction.from2DDataValue(seiten & 3);
						Reise.zu(seiten == 0 ? portal.above() : da.relative(seite, 3).above(), 2.3);
					}
					if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG || d < 9 && rein % 160 == 159) {
						seiten++;
						Reise.stopp();
					}
				}
				return null;
			}
			if (offen == null) {
				return "!Der Portalrahmen ist nicht vollständig.";
			}
			if (d < 12 && m.leereRahmen != leer) {
				m.leereRahmen = leer;
				Durchspielen.speichern();
			}
			int augen = Durchspielen.hat(p, Items.ENDER_EYE);
			if (augen < leer) {
				return "!Mir fehlen noch " + (leer - augen) + " Enderaugen.";
			}
			was = "setzt Enderaugen ein (" + (12 - leer) + "/12)";
			if (rahmen == null || !rahmen.equals(offen) && !Reise.unterwegs()) {
				rahmen = offen;
				versuche = 0;
			}
			boolean nah = p.getEyePosition().distanceTo(Vec3.atCenterOf(rahmen)) < p.blockInteractionRange() - 0.3 && Sicht.sichtbar(level, p, rahmen);
			if (nah) {
				Reise.stopp();
				int r = Griff.klicken(mc, p, rahmen, null, s -> s.is(Items.ENDER_EYE));
				if (r == Griff.GEHT_NICHT && ++versuche > 5) {
					return "!Das Enderauge geht nicht in den Rahmen.";
				}
				return null;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(rahmen, 2.4);
				if (++versuche > 12) {
					return "!Ich komme nicht an den Portalrahmen heran.";
				}
			}
			Reise.tick(mc, p);
			return null;
		}
	}

	/**
	 * Der Kampf: zur Insel, die Endkristalle vom Boden aus abschießen, den Drachen im Flug mit dem Bogen treffen und mit
	 * dem Schwert zuschlagen, wenn er auf dem Brunnen sitzt. Dem Drachenatem weicht er aus, Endermen schaut er nicht an.
	 */
	static final class Drache extends Durchspielen.Basis {
		private Entity kristall;
		private int kristallSeit;
		private int standort;
		private boolean spannt;
		private boolean gesehen;
		private int weg;
		private final java.util.Set<Integer> spaeter = new java.util.HashSet<>();
		private int schuesse;
		private int pause;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			Durchspielen.Merk m = Durchspielen.merk(mc);
			if (level.dimension() != Level.END) {
				return m.gewonnen ? "GESCHAFFT! Der Enderdrache ist besiegt, das Spiel ist durchgespielt!" : "!Ich bin nicht mehr im Ende.";
			}
			EnderDragon drache = null;
			List<EndCrystal> kristalle = new ArrayList<>();
			for (Entity e : level.entitiesForRendering()) {
				if (e instanceof EnderDragon x) {
					drache = x;
				} else if (e instanceof EndCrystal c && c.isAlive()) {
					kristalle.add(c);
				}
			}
			if (drache != null && !drache.isDeadOrDying()) {
				gesehen = true;
			}
			// Gewonnen? Dann das Portal in der Mitte
			if (drache != null && drache.isDeadOrDying()) {
				spannenLos(mc);
				was = "hat den Enderdrachen besiegt!";
				if (!m.gewonnen) {
					m.gewonnen = true;
					Durchspielen.speichern();
					HolBot.melden("DER ENDERDRACHE IST BESIEGT!", true);
				}
				weg = 0;
				return wegVon(mc, p, new Vec3(0, p.getY(), 0), 12) ? null : null;
			}
			if (drache == null && (gesehen || m.gewonnen) && Math.hypot(p.getX(), p.getZ()) < 90) {
				BlockPos portal = null;
				for (BlockPos b : BlockPos.betweenClosed(-4, 40, -4, 4, 80, 4)) {
					if (level.getBlockState(b).is(Blocks.END_PORTAL) && (portal == null || b.distSqr(p.blockPosition()) < portal.distSqr(p.blockPosition()))) {
						portal = b.immutable();
					}
				}
				if (portal != null && m.gewonnen) {
					was = "geht durch das Portal nach Hause";
					double d = Vec3.atBottomCenterOf(portal).subtract(p.position()).horizontalDistance();
					if (d < 2.5 && Math.abs(p.getY() - portal.getY()) < 2.5) {
						Reise.stopp();
						HolBot.gehe(mc, p, Vec3.atBottomCenterOf(portal), p.horizontalCollision);
					} else {
						if (!Reise.unterwegs()) {
							Reise.zu(portal.above(), 2.4);
						}
						Reise.tick(mc, p);
					}
					return null;
				}
			}
			// Erst auf die Insel
			double mitte = Math.hypot(p.getX(), p.getZ());
			if (mitte > 72 || !Reise.unterwegs() && insel(level, p.getBlockX(), p.getBlockZ()) > p.getY() + 2) {
				was = "geht auf die Hauptinsel";
				if (!Reise.unterwegs()) {
					// Geradeaus Richtung Mitte, aber nie auf eine der Obsidian-Säulen
					double w = Math.atan2(p.getZ(), p.getX());
					BlockPos ziel = null;
					for (int n = 0; n < 40 && ziel == null; n++) {
						double a = w + (n % 2 == 0 ? 1 : -1) * (n / 2) * 0.12;
						int x = (int) (Math.cos(a) * 32), z = (int) (Math.sin(a) * 32), y = insel(level, x, z);
						if (y > 40 && level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) <= y) {
							ziel = new BlockPos(x, y, z);
						}
					}
					Reise.zu(ziel != null ? ziel : new BlockPos(20, Math.max(60, insel(level, 20, 0)), 0), 5);
				}
				Reise.tick(mc, p);
				return null;
			}
			boolean bogen = Werkbank.hat(p, s -> s.is(Items.BOW)) && Werkbank.hat(p, s -> s.is(ItemTags.ARROWS));
			boolean sitzt = drache != null && drache.getPhaseManager().getCurrentPhase().isSitting();
			if (sitzt && !(kaefig != null && p.getY() > insel(level, p.getBlockX(), p.getBlockZ()) + 4)) {
				spannenLos(mc);
				return nahkampf(mc, p, drache);
			}
			if (bogen) {
				String r = kristalle(mc, p, level, kristalle);
				if (r != null) {
					return r.isEmpty() ? null : r;
				}
			}
			if (drache == null) {
				spannenLos(mc);
				was = "sucht den Drachen";
				if (++weg > 20 * 12 && !gesehen && kristalle.isEmpty() && Math.hypot(p.getX(), p.getZ()) < 45
						&& BlockPos.betweenClosedStream(-4, 40, -4, 4, 80, 4).anyMatch(b -> level.getBlockState(b).is(Blocks.END_PORTAL))) {
					return "SCHLUSS! Der Enderdrache in dieser Welt ist schon besiegt: In der Mitte ist das Portal nach Hause offen.";
				}
				if (weg > 20 * 60) {
					return "!Ich sehe keinen Enderdrachen.";
				}
				zurMitte(mc, p, level, 24);
				return null;
			}
			weg = 0;
			// Fliegt er: Bogen, sonst in der Nähe des Brunnens warten
			var phase = drache.getPhaseManager().getCurrentPhase().getPhase();
			boolean landet = phase == EnderDragonPhase.LANDING || phase == EnderDragonPhase.LANDING_APPROACH;
			if (bogen && phase != EnderDragonPhase.LANDING && drache.distanceTo(p) < 55 && pfeile(p) > (kristalle.isEmpty() ? 0 : 12)) {
				was = "schießt auf den Drachen";
				Reise.stopp();
				HolBot.tastenLos(mc);
				schiessen(mc, p, drache.position().add(0, 1.6, 0), drache.position().subtract(drache.xo, drache.yo, drache.zo), 2.5F);
				return null;
			}
			spannenLos(mc);
			was = landet ? "wartet, bis der Drache landet" : "bleibt beim Brunnen";
			zurMitte(mc, p, level, landet ? 17 : 13);
			return null;
		}

		/** Weg vom Drachenatem: geht vor Essen und Kämpfen, der tötet sonst in Sekunden. */
		@Override
		public boolean vorrang(Minecraft mc, LocalPlayer p) {
			AreaEffectCloud wolke = p.level().getEntitiesOfClass(AreaEffectCloud.class, p.getBoundingBox().inflate(8, 4, 8)).stream()
					.filter(w -> w.position().subtract(p.position()).horizontalDistance() < w.getRadius() + 1.8)
					.min(Comparator.comparingDouble(w -> w.distanceToSqr(p))).orElse(null);
			if (wolke == null) {
				// Wütende Endermen: Wasser vor die Füße, von dort aus weiterkämpfen
				if (p.level().dimension() == Level.END && !p.isPassenger()) {
					int k = WasserKreis.tick(mc, p, (ClientLevel) p.level());
					if (k != WasserKreis.NEIN) {
						EnderDragon x = drache(p);
						if (k == WasserKreis.STEHT && x != null && !x.getPhaseManager().getCurrentPhase().isSitting() && x.distanceTo(p) < 55
								&& Werkbank.hat(p, s -> s.is(Items.BOW)) && pfeile(p) > 0) {
							was = "schießt aus seinem Wasser auf den Drachen";
							schiessen(mc, p, x.position().add(0, 1.6, 0), x.position().subtract(x.xo, x.yo, x.zo), 2.5F);
							return true;
						}
						spannenLos(mc);
						was = WasserKreis.was;
						return true;
					}
				}
				// Wenig Leben und der Drache ganz nah: erst weg von ihm, dann essen
				EnderDragon x = p.getHealth() < 11 ? drache(p) : null;
				if (x == null || x.head.distanceTo(p) > 11 && x.distanceTo(p) > 12) {
					return false;
				}
				spannenLos(mc);
				mc.options.keyUse.setDown(false);
				Reise.stopp();
				was = "bringt sich in Sicherheit";
				return wegVon(mc, p, x.position(), 22);
			}
			spannenLos(mc);
			mc.options.keyUse.setDown(false);
			mc.options.keyShift.setDown(false);
			Reise.stopp();
			was = "weicht dem Drachenatem aus";
			wegVon(mc, p, wolke.position(), wolke.getRadius() + 5);
			return true;
		}

		private static int pfeile(LocalPlayer p) {
			return Griff.zaehlen(p, s -> s.is(ItemTags.ARROWS));
		}

		private void spannenLos(Minecraft mc) {
			if (spannt) {
				spannt = false;
				mc.options.keyUse.setDown(false);
				// Bogen absetzen, ohne zu schießen: anderer Platz in der Leiste
				LocalPlayer p = mc.player;
				p.getInventory().setSelectedSlot((p.getInventory().getSelectedSlot() + 1) % 9);
			}
		}

		/** In einen Ring um den Brunnen gehen. */
		/** Höhe, auf der man auf dem Endstein steht; Säulen und Selbstgebautes zählen nicht (0 = keine Insel). */
		private static int insel(ClientLevel level, int x, int z) {
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
			for (int n = 0; n < 110 && m.getY() > 1; n++) {
				m.setY(m.getY() - 1);
				if (level.getBlockState(m).is(Blocks.END_STONE)) {
					return m.getY() + 1;
				}
			}
			return 0;
		}

		private void zurMitte(Minecraft mc, LocalPlayer p, ClientLevel level, int abstand) {
			double d = Math.hypot(p.getX(), p.getZ());
			if (Math.abs(d - abstand) < 4) {
				Reise.stopp();
				HolBot.tastenLos(mc);
				Mensch.schauen(p, new Vec3(0, p.getEyeY() - 1, 0), 6F);
				return;
			}
			if (!Reise.unterwegs()) {
				double w = Math.atan2(p.getZ(), p.getX());
				int x = (int) (Math.cos(w) * abstand), z = (int) (Math.sin(w) * abstand);
				Reise.zu(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), 3);
			}
			Reise.tick(mc, p);
		}

		private static boolean wegVon(Minecraft mc, LocalPlayer p, Vec3 von, double weit) {
			Vec3 r = new Vec3(p.getX() - von.x, 0, p.getZ() - von.z);
			if (r.length() > weit) {
				HolBot.tastenLos(mc);
				return true;
			}
			r = r.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : r.normalize();
			for (int g : new int[] {0, 35, -35, 70, -70, 110, -110}) {
				Vec3 x = r.yRot((float) Math.toRadians(g));
				if (HolBot.fluchtSicher(p, x)) {
					HolBot.gehe(mc, p, p.position().add(x.scale(4)), p.horizontalCollision);
					mc.options.keySprint.setDown(true);
					return true;
				}
			}
			HolBot.tastenLos(mc);
			return false;
		}

		/** null = keine Kristalle (mehr) zu schießen, "" = ist beschäftigt. */
		private String kristalle(Minecraft mc, LocalPlayer p, ClientLevel level, List<EndCrystal> da) {
			if (kristall != null && (!kristall.isAlive() || ticks - kristallSeit > 20 * 45)) {
				if (kristall.isAlive()) {
					spaeter.add(kristall.getId());
				} else {
					HolBot.melden("Kristall zerstört! Noch " + da.size() + ".", false);
				}
				kristall = null;
				spannenLos(mc);
			}
			if (kristall == null) {
				if (kaefig == null && p.getHealth() >= 13) {
					// Erst alle freien, dann die im Käfig
					kaefig = da.stream().anyMatch(c -> !spaeter.contains(c.getId()) && c.getY() > 66 && !gitter(level, c)) ? null
							: da.stream().filter(c -> !spaeter.contains(c.getId()) && c.getY() > 66 && gitter(level, c))
									.min(Comparator.comparingDouble(c -> c.distanceToSqr(p))).orElse(null);
					kaefigZeit = 0;
					kaefigHin = null;
				}
				if (kaefig != null) {
					if (kaefigAuf(mc, p, level)) {
						return "";
					}
					kaefig = null;
				}
				kristall = da.stream().filter(c -> !spaeter.contains(c.getId()) && c.getY() > 66 && !gitter(level, c))
						.min(Comparator.comparingDouble(c -> c.distanceToSqr(p))).orElse(null);
				kristallSeit = ticks;
				standort = 0;
				if (kristall != null && kristall.getId() == kaefigOffen && kaefigHin != null) {
					// Von der Seite schießen, an der er das Gitter weggenommen hat
					startWinkel = Math.atan2(kaefigHin.getZ() + 0.5 - kristall.getZ(), kaefigHin.getX() + 0.5 - kristall.getX());
				} else {
					startWinkel = Double.NaN;
				}
				schuesse = 0;
				if (kristall == null) {
					return null; // keiner mehr da: der Weg zum Brunnen läuft einfach weiter
				}
				Reise.stopp();
			}
			was = "schießt die Endkristalle ab (noch " + da.size() + ")";
			Vec3 ziel = kristall.position().add(0, 1, 0);
			double d = ziel.subtract(p.getEyePosition()).horizontalDistance();
			if (!Reise.unterwegs() && p.onGround() && d > 8 && d < 70 && schuesse < 7) {
				float[] w = bahn(level, p, ziel);
				if (w != null) {
					HolBot.tastenLos(mc);
					if (schiessen(mc, p, w, 0.6F)) {
						schuesse++;
						pause = 12;
					}
					return "";
				}
			}
			spannenLos(mc);
			if (!Reise.unterwegs()) {
				// Andere Stelle rund um die Säule, Abstand passend zur Höhe
				if (schuesse >= 7 || standort > 0) {
					schuesse = 0;
				}
				double hoehe = ziel.y - p.getY();
				double ab = Mth.clamp(hoehe * 1.1, 24, 42) - standort % 3 * 6;
				double w0 = (Double.isNaN(startWinkel) ? Math.atan2(p.getZ() - ziel.z, p.getX() - ziel.x) : startWinkel) + standort * (Double.isNaN(startWinkel) ? 0.9 : 0.1) * (standort % 2 == 0 ? 1 : -1);
				standort++;
				int x = (int) (ziel.x + Math.cos(w0) * ab), z = (int) (ziel.z + Math.sin(w0) * ab);
				if (Math.hypot(x, z) > 75 || level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) < 45) {
					return "";
				}
				if (standort > 9) {
					spaeter.add(kristall.getId());
					kristall = null;
					return "";
				}
				Reise.zu(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z), 3);
			}
			Reise.tick(mc, p);
			return "";
		}

		private Entity kaefig;
		private int kaefigZeit;
		private int kaefigOffen = -1;
		private BlockPos kaefigHin;
		private double startWinkel = Double.NaN;

		/** Steckt der Kristall noch ganz in seinem Eisenkäfig? */
		private boolean gitter(ClientLevel level, Entity c) {
			return c.getId() != kaefigOffen && BlockPos.betweenClosedStream(c.blockPosition().offset(-3, 0, -3), c.blockPosition().offset(3, 1, 3))
					.anyMatch(b -> level.getBlockState(b).is(Blocks.IRON_BARS));
		}

		/** Neben der Säule hochbauen und auf einer Seite das Gitter wegnehmen, damit ein Pfeil hineinpasst. false = fertig oder geht nicht. */
		private boolean kaefigAuf(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (!kaefig.isAlive()) {
				return false;
			}
			was = "baut sich zum Kristall im Käfig hoch";
			BlockPos c = kaefig.blockPosition();
			if (++kaefigZeit > 20 * 100) {
				spaeter.add(kaefig.getId());
				Reise.stopp();
				return false;
			}
			if (kaefigHin == null) {
				// Die Seite zur Inselmitte: da ist unten genug Platz zum Schießen
				Direction d = Math.abs(c.getX()) > Math.abs(c.getZ()) ? c.getX() > 0 ? Direction.WEST : Direction.EAST : c.getZ() > 0 ? Direction.NORTH : Direction.SOUTH;
				int weit = 3;
				while (weit < 6 && !level.getBlockState(c.relative(d, weit).below()).isAir()) {
					weit++;
				}
				kaefigHin = c.relative(d, weit);
				Reise.stopp();
			}
			List<BlockPos> stangen = new ArrayList<>();
			Direction d = Direction.getApproximateNearest(kaefigHin.getX() - c.getX(), 0, kaefigHin.getZ() - c.getZ());
			for (int seit = -1; seit <= 1; seit++) {
				for (int hoch = -1; hoch <= 2; hoch++) {
					for (int vor = 1; vor <= 3; vor++) {
						BlockPos b = c.relative(d, vor).relative(d.getClockWise(), seit).above(hoch);
						if (level.getBlockState(b).is(Blocks.IRON_BARS)) {
							stangen.add(b);
						}
					}
				}
			}
			if (stangen.isEmpty()) {
				kaefigOffen = kaefig.getId();
				Reise.stopp();
				Sicht.loslassen(mc);
				HolBot.melden("Der Käfig ist auf.", false);
				return false;
			}
			BlockPos s = stangen.stream().min(Comparator.comparingDouble(b -> b.distToCenterSqr(p.getEyePosition()))).orElseThrow();
			if (p.onGround() && p.getEyePosition().distanceTo(Vec3.atCenterOf(s)) < p.blockInteractionRange() - 0.4 && p.getY() > c.getY() - 3) {
				was = "bricht das Gitter um den Kristall auf";
				Reise.stopp();
				HolBot.tastenLos(mc);
				mc.options.keyShift.setDown(true);
				int r = Sicht.abbauen(mc, p, s, 24F);
				if (r == Sicht.IM_WEG && Sicht.imWeg != null && level.getBlockState(Sicht.imWeg).is(Blocks.IRON_BARS)) {
					Sicht.abbauen(mc, p, Sicht.imWeg, 24F);
				}
				return true;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(kaefigHin, 0.8);
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				spaeter.add(kaefig.getId());
				return false;
			}
			return true;
		}

		/** Fliegt ein Pfeil mit dieser Blickrichtung bis zum Ziel, ohne an der Säule hängen zu bleiben? */
		private static boolean freieBahn(ClientLevel level, LocalPlayer p, float[] w, Vec3 ziel) {
			if (w == null) {
				return false;
			}
			Vec3 pos = p.getEyePosition().add(0, -0.1, 0);
			Vec3 v = Vec3.directionFromRotation(w[1], w[0]).scale(3);
			for (int i = 0; i < 180; i++) {
				Vec3 n = pos.add(v);
				if (distanz(pos, n, ziel) < 1.0) {
					return true;
				}
				var h = level.clip(new ClipContext(pos, n, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				if (h.getType() == HitResult.Type.BLOCK) {
					return false;
				}
				pos = n;
				v = v.scale(0.99).add(0, -0.05, 0);
			}
			return false;
		}

		/** Erst der gerade Schuss, sonst im hohen Bogen von oben darauf. null = von hier geht es nicht. */
		private static float[] bahn(ClientLevel level, LocalPlayer p, Vec3 ziel) {
			for (boolean hoch : new boolean[] {false, true}) {
				float[] w = zielen(p.getEyePosition(), ziel, hoch);
				if (freieBahn(level, p, w, ziel)) {
					return w;
				}
			}
			return null;
		}

		private static double distanz(Vec3 a, Vec3 b, Vec3 x) {
			Vec3 ab = b.subtract(a);
			double t = Mth.clamp(x.subtract(a).dot(ab) / Math.max(1e-6, ab.lengthSqr()), 0, 1);
			return a.add(ab.scale(t)).distanceTo(x);
		}

		/** Blickrichtung {yaw, pitch} für einen voll gespannten Bogen, flach oder im hohen Bogen (null = zu weit). */
		static float[] zielen(Vec3 auge, Vec3 ziel, boolean hoch) {
			Vec3 d = ziel.subtract(auge.add(0, -0.1, 0));
			double x = d.horizontalDistance();
			float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
			double gerade = Math.toDegrees(Math.atan2(d.y, x));
			for (int k = 0; k < 720; k++) {
				double w = hoch ? 88 - k * 0.125 : gerade + k * 0.125;
				if (w > 88 || w < gerade) {
					break;
				}
				double px = 0, py = 0, vx = 3 * Math.cos(Math.toRadians(w)), vy = 3 * Math.sin(Math.toRadians(w));
				for (int i = 0; i < 200 && px < x; i++) {
					double nx = px + vx, ny = py + vy;
					if (nx >= x) {
						py += (ny - py) * (x - px) / (nx - px);
						px = x;
						break;
					}
					px = nx;
					py = ny;
					vx *= 0.99;
					vy = vy * 0.99 - 0.05;
				}
				if (px >= x && py >= d.y) {
					return new float[] {yaw, (float) -w};
				}
			}
			return null;
		}

		/** Spannt und schießt, sobald er drauf zielt. true = Pfeil ist weg. */
		private boolean schiessen(Minecraft mc, LocalPlayer p, Vec3 ziel, Vec3 tempo, float genau) {
			double flug = ziel.distanceTo(p.getEyePosition()) / 2.6;
			float[] w = zielen(p.getEyePosition(), ziel.add(tempo.scale(flug)), false);
			// Steht ein ruhiger Enderman in der Blickrichtung: lieber warten als ihn anstarren
			if (w == null || Mensch.ohneEnderman(p, w[0], w[1]) != w[1]) {
				spannenLos(mc);
				return false;
			}
			return schiessen(mc, p, w, genau);
		}

		private boolean schiessen(Minecraft mc, LocalPlayer p, float[] w, float genau) {
			if (pause > 0) {
				pause--;
				return false;
			}
			if (w == null || !HolBot.nimm(p, s -> s.is(Items.BOW))) {
				return false;
			}
			Mensch.drehen(p, w[0], w[1], 14F);
			// Das letzte Stück ganz ruhig genau ausrichten
			float dy = Mth.wrapDegrees(w[0] - p.getYRot()), dp = w[1] - p.getXRot();
			if (Math.abs(dy) < 3 && Math.abs(dp) < 3) {
				p.setYRot(p.getYRot() + dy * 0.35F);
				p.setXRot(p.getXRot() + dp * 0.35F);
			}
			mc.options.keyUse.setDown(true);
			spannt = true;
			boolean drauf = Math.abs(Mth.wrapDegrees(w[0] - p.getYRot())) < genau && Math.abs(w[1] - p.getXRot()) < genau;
			if (p.isUsingItem() && p.getTicksUsingItem() > 21 && drauf) {
				mc.options.keyUse.setDown(false);
				spannt = false;
				return true;
			}
			return false;
		}

		/** Gegen mehrere wütende Endermen (oder bei wenig Leben) hilft ein Turm, solange der Drache nicht in der Nähe ist. */
		boolean turmErlaubt(LocalPlayer p) {
			EnderDragon x = drache(p);
			long wuetend = p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.EnderMan.class, p.getBoundingBox().inflate(16),
					Endermen::boese).size();
			return wuetend >= (p.getHealth() < 12 ? 1 : 2) && !Werkbank.hat(p, s -> s.is(Items.WATER_BUCKET)) && (x == null || x.distanceTo(p) > (p.getHealth() < 12 ? 7 : 12));
		}

		private static EnderDragon drache(LocalPlayer p) {
			for (Entity e : ((ClientLevel) p.level()).entitiesForRendering()) {
				if (e instanceof EnderDragon x && !x.isDeadOrDying()) {
					return x;
				}
			}
			return null;
		}

		/**
		 * Er sitzt auf dem Brunnen: auf den Kopf schlagen (dort zählt der Schaden voll), aber nie näher als gut einen
		 * Block, sonst beißt er. Speit er Atem, ein Stück zurück und warten.
		 */
		private String nahkampf(Minecraft mc, LocalPlayer p, EnderDragon drache) {
			was = "schlägt auf den Drachen ein (" + (int) drache.getHealth() + "/200)";
			var phase = drache.getPhaseManager().getCurrentPhase().getPhase();
			var kopf = drache.head.getBoundingBox();
			Vec3 mitte = kopf.getCenter();
			Vec3 nah = naechsterPunkt(drache.head, p.getEyePosition());
			double d = p.getEyePosition().distanceTo(nah);
			// Abstand der Körper am Boden: unter 1 Block beißt er
			double dx = Math.max(0, Math.max(kopf.minX - p.getBoundingBox().maxX, p.getBoundingBox().minX - kopf.maxX));
			double dz = Math.max(0, Math.max(kopf.minZ - p.getBoundingBox().maxZ, p.getBoundingBox().minZ - kopf.maxZ));
			double luecke = Math.max(dx, dz);
			if (phase == EnderDragonPhase.SITTING_FLAMING) {
				was = "hält Abstand, der Drache speit";
				Reise.stopp();
				Vec3 weg = new Vec3(p.getX() - mitte.x, 0, p.getZ() - mitte.z);
				if (weg.length() < 9) {
					wegVon(mc, p, mitte, 9);
				} else {
					HolBot.tastenLos(mc);
					Mensch.schauen(p, mitte, 10F);
				}
				return null;
			}
			if (mitte.subtract(p.position()).horizontalDistance() > 6) {
				if (!Reise.unterwegs() || ticks % 50 == 0) {
					// Von vorne an den Kopf: Punkt zwischen Kopf und ihm, knapp vier Blöcke davor
					Vec3 r = new Vec3(mitte.x, 0, mitte.z);
					r = r.lengthSqr() < 0.5 ? new Vec3(1, 0, 0) : r.normalize();
					BlockPos b = BlockPos.containing(mitte.x + r.x * 3.5, p.getY(), mitte.z + r.z * 3.5);
					Reise.zu(new BlockPos(b.getX(), p.level().getHeight(Heightmap.Types.MOTION_BLOCKING, b.getX(), b.getZ()), b.getZ()), 1.8);
				}
				Reise.tick(mc, p);
				return null;
			}
			Reise.stopp();
			for (int i = 0; i < 9; i++) {
				if (p.getInventory().getItem(i).is(ItemTags.SWORDS)) {
					HolBot.waehle(p, i);
					break;
				}
			}
			HolBot.tastenLos(mc);
			Mensch.schauen(p, nah.lerp(mitte, 0.3), 26F);
			mc.options.keyJump.setDown(false);
			if (luecke < 1.25) {
				mc.options.keyDown.setDown(true);
			} else if (d > p.entityInteractionRange() - 0.25) {
				mc.options.keyUp.setDown(luecke > 1.6);
				mc.options.keyJump.setDown(p.onGround() && (p.horizontalCollision || luecke <= 1.6));
			}
			if (d <= p.entityInteractionRange() - 0.05 && p.getAttackStrengthScale(0.5F) >= 0.95F) {
				mc.gameMode.attack(p, drache.head);
				Endermen.geschlagen(p);
				p.swing(InteractionHand.MAIN_HAND);
			}
			return null;
		}

		private static Vec3 naechsterPunkt(Entity e, Vec3 von) {
			var b = e.getBoundingBox();
			return new Vec3(Mth.clamp(von.x, b.minX, b.maxX), Mth.clamp(von.y, b.minY, b.maxY), Mth.clamp(von.z, b.minZ, b.maxZ));
		}
	}
}
