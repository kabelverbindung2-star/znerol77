package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.CraftPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.boat.AbstractChestBoat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * "!haus bewohner": einen Dorfbewohner aus dem nächsten Dorf nach Hause holen. Er setzt ihn in ein Boot, bindet das Boot an eine Leine
 * und zieht es heim. Über eine Stufe kommt ein Boot nicht: Dann baut er sich davor hoch, bis es an der Leine über der Kante hängt.
 * Zu Hause kommt ein Zaun darum und ein Block für den Beruf daneben, dann kann man dort handeln.
 */
final class Siedler {
	private Siedler() {
	}

	private static final int HOECHSTENS = 4;
	private static final int ZAEUNE = 16;
	private static final Predicate<ItemStack> BOOT = s -> s.is(ItemTags.BOATS) && !s.is(ItemTags.CHEST_BOATS);
	private static final Predicate<ItemStack> LEINE = s -> s.is(Items.LEAD);
	private static final Predicate<ItemStack> ZAUN = s -> s.is(ItemTags.WOODEN_FENCES);
	private static final Predicate<ItemStack> ARBEIT = s -> s.is(Items.FLETCHING_TABLE) || s.is(Items.COMPOSTER) || s.is(Items.LECTERN);
	/** So viele Monster-Runden hat er für die Fäden schon gemacht. */
	private static int fadenRunden;
	static boolean geschafft;
	private static boolean keinPlatz;

	static void neuerLauf() {
		fadenRunden = 0;
		geschafft = false;
	}

	private static List<int[]> staende(Haus.Merk m) {
		return m.staende == null ? List.of() : m.staende;
	}

	/** Darf hier (Platz mit Rand r) noch etwas Neues hin? */
	static boolean frei(Haus.Merk m, BlockPos b) {
		for (int[] s : staende(m)) {
			if (Math.abs(b.getX() - s[0]) <= 3 && Math.abs(b.getZ() - s[2]) <= 3) {
				return false;
			}
		}
		return true;
	}

	private static boolean imStand(Haus.Merk m, Entity e) {
		for (int[] s : staende(m)) {
			if (Math.abs(e.getX() - s[0] - 0.5) < 2.5 && Math.abs(e.getZ() - s[2] - 0.5) < 2.5 && Math.abs(e.getY() - s[1]) < 4) {
				return true;
			}
		}
		return false;
	}

	/** Was noch fehlt (Boot, Leine, Zaun, Arbeitsblock), dann das Holen selbst. */
	static void planen(Minecraft mc, LocalPlayer p, Haus.Merk m, List<Object[]> plan) {
		if (geschafft || staende(m).size() >= HOECHSTENS) {
			return;
		}
		ClientLevel level = (ClientLevel) p.level();
		keinPlatz = m.standZiel == null && Haus.wieseSuchen(level, m, 2, 52) == null;
		if (keinPlatz) {
			return;
		}
		if (Haus.hat(p, LEINE) == 0 && unterwegs(p) == null) {
			if (Haus.hat(p, s -> s.is(Items.STRING)) >= 5) {
				plan.add(new Object[] {"Leine", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.LEAD, 1)), "Leine")});
			} else if (fadenRunden++ < 6) {
				plan.add(new Object[] {"Fäden für eine Leine (Spinnen)", "monster 4"});
			}
			return;
		}
		int holz = Haus.hat(p, s -> s.is(ItemTags.LOGS)) * 4 + Haus.hat(p, s -> s.is(ItemTags.PLANKS));
		int zaeune = Math.max(0, ZAEUNE - Haus.hat(p, ZAUN));
		boolean arbeit = Werkbank.hat(p, ARBEIT), boot = Werkbank.hat(p, BOOT) || unterwegs(p) != null;
		int bretter = (zaeune + 2) / 3 * 5 + (arbeit ? 0 : 5) + (boot ? 0 : 5);
		if (bretter > 0) {
			Item art = Gehege.holz(p, bretter + 4);
			if (art == null) {
				plan.add(new Object[] {"Holz für den Händler-Platz", "holz " + Math.min(20, Math.max(4, (bretter + 4 - holz) / 4 + 4))});
				return;
			}
			String name = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(art).getPath().replace("_planks", "");
			List<CraftPlan.Wunsch> l = new ArrayList<>();
			if (!boot) {
				l.add(new CraftPlan.Wunsch(Gehege.ding(name.equals("bamboo") ? "bamboo_raft" : name.matches("crimson|warped") ? "oak_boat" : name + "_boat"), 1));
			}
			if (zaeune > 0) {
				Item zaun = Gehege.ding(name + "_fence");
				l.add(new CraftPlan.Wunsch(zaun, Haus.hat(p, s -> s.is(zaun)) + (zaeune + 2) / 3 * 3));
			}
			if (!arbeit) {
				l.add(new CraftPlan.Wunsch(Haus.hat(p, s -> s.is(Items.FLINT)) >= 2 ? Items.FLETCHING_TABLE : Items.COMPOSTER, 1));
			}
			plan.add(new Object[] {"Boot, Zaun und Arbeitsblock", (Runnable) () -> HolBot.herstellen(l, "Boot, Zaun und Arbeitsblock")});
			return;
		}
		if (Haus.hat(p, Werkbank::bauBlock) < 16) {
			plan.add(new Object[] {"Blöcke zum Hochbauen", "stein 24"});
			return;
		}
		if (!level.isBrightOutside() && unterwegs(p) == null) {
			plan.add(new Object[] {"Auf den Morgen warten", (Runnable) () -> HolBot.schrittStarten("Auf den Morgen warten", new Morgen())});
			return;
		}
		plan.add(new Object[] {"Dorfbewohner holen", (Runnable) () -> HolBot.schrittStarten("Dorfbewohner holen", new Holen())});
	}

	static String offen(LocalPlayer p) {
		if (geschafft) {
			return null;
		}
		if (keinPlatz) {
			return "Rund um das Haus ist kein freier, ebener Platz (5x5) für einen Dorfbewohner.";
		}
		return Haus.hat(p, LEINE) == 0 && Haus.hat(p, s -> s.is(Items.STRING)) < 5
				? "Mir fehlt eine Leine: Dafür brauche ich 5 Fäden (von Spinnen). Gib sie mir oder sag nachts !hol monster." : "Den Dorfbewohner habe ich nicht nach Hause bekommen.";
	}

	/** Ein Boot mit Dorfbewohner, das er schon an der Leine hat oder das in der Nähe steht (nach einer Pause geht es damit weiter). */
	private static AbstractBoat unterwegs(LocalPlayer p) {
		Haus.Merk m = Haus.merk(Minecraft.getInstance());
		return p.level().getEntitiesOfClass(AbstractBoat.class, p.getBoundingBox().inflate(48, 24, 48),
						b -> b.isAlive() && gast(b) != null && !imStand(m, b) && (b.getLeashHolder() == null || b.getLeashHolder() == p))
				.stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(p))).orElse(null);
	}

	private static Villager gast(AbstractBoat b) {
		for (Entity e : b.getPassengers()) {
			if (e instanceof Villager v) {
				return v;
			}
		}
		return null;
	}

	/** Im Haus warten, bis die Dorfbewohner aufstehen. */
	private static final class Morgen implements HolBot.Schritt {
		private int ticks;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (level.isBrightOutside() || ++ticks > 20 * 60 * 9) {
				return "Es ist hell, ich mache weiter.";
			}
			Haus.Merk m = Haus.merk(mc);
			if (!Haus.ort(m.mitte).closerThan(p.blockPosition(), 2.5)) {
				Haus.naehern(mc, p, Haus.ort(m.mitte).above(), 1);
			} else {
				HolBot.tastenLos(mc);
			}
			return null;
		}

		@Override
		public String was() {
			return "wartet auf den Morgen";
		}
	}

	private enum Teil {
		SUCHEN, BOOT, LEINE, ZIEHEN, FREI, HEBEN, HERUNTER, BINDEN, BAUEN, BERUF
	}

	private static final class Holen extends Durchspielen.Basis {
		private Teil teil = Teil.SUCHEN;
		private int zeit, warte, versuche, hebungen, still, ohneWeg, gebunden;
		private Villager wer;
		private AbstractBoat boot;
		private final Set<Integer> schlecht = new HashSet<>();
		private Dorf.Suchen dorf;
		private BlockPos ziel, boden, stand, arbeitsPlatz;
		private Vec3 zuletzt = Vec3.ZERO;
		private boolean amZiel, folgt, frei;
		/** Ein Stück über das Ziel hinaus: Die Leine ist sechs Blöcke lang, erst von dort zieht sie das Boot ganz heran. */
		private BlockPos dahinter;
		private double bestes = 1e9;
		private int ohneFortschritt;

		private void weiter(Teil t) {
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SIEDLER {} -> {} hebungen={}", teil, t, hebungen);
			}
			teil = t;
			zeit = 0;
			warte = 0;
			Reise.stopp();
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Haus.Merk m = Haus.merk(mc);
			ticks++;
			zeit++;
			if (ticks > 20 * 60 * 40) {
				return "!Das dauert zu lange mit dem Dorfbewohner.";
			}
			if (p.isPassenger()) { // aus Versehen selbst eingestiegen
				mc.options.keyShift.setDown(ticks % 10 < 5);
				return null;
			}
			if (ziel == null) {
				ziel = m.standZiel == null ? null : Haus.ort(m.standZiel);
				if (ziel == null && level.hasChunkAt(Haus.ort(m.mitte)) && Haus.ort(m.mitte).closerThan(p.blockPosition(), 48)) {
					ziel = Haus.wieseSuchen(level, m, 2, 52);
					if (ziel != null) {
						m.standZiel = new int[] {ziel.getX(), ziel.getY(), ziel.getZ()};
						Haus.speichern();
					}
				}
				if (ziel == null) {
					return "!Am Haus ist kein ebener Platz für den Dorfbewohner.";
				}
			}
			return switch (teil) {
				case SUCHEN -> suchen(mc, p, level, m);
				case BOOT -> setzen(mc, p, level);
				case LEINE -> anbinden(mc, p);
				case ZIEHEN -> ziehen(mc, p, level);
				case FREI -> frei(mc, p, level);
				case HEBEN -> heben(mc, p, level);
				case HERUNTER -> herunter(mc, p);
				case BINDEN -> losbinden(mc, p, m);
				case BAUEN -> bauen(mc, p, level, m);
				case BERUF -> beruf(mc, p);
			};
		}

		// ------------------------------------------------------------------ Den Dorfbewohner finden

		private boolean passt(Haus.Merk m, Villager v) {
			var b = v.getVillagerData().profession();
			return v.isAlive() && !v.isBaby() && !v.isSleeping() && !v.isPassenger() && !b.is(VillagerProfession.NITWIT) && !schlecht.contains(v.getId()) && !imStand(m, v);
		}

		private String suchen(Minecraft mc, LocalPlayer p, ClientLevel level, Haus.Merk m) {
			AbstractBoat da = unterwegs(p);
			if (da != null) {
				boot = da;
				weiter(Teil.LEINE);
				return null;
			}
			if (wer == null || !passt(m, wer)) {
				// Lieber einen ohne Beruf: der andere behält sonst seinen, wenn schon jemand mit ihm gehandelt hat
				wer = level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(72, 32, 72), v -> passt(m, v) && Gesehen.wesen(p, v, 600)).stream()
						.min(Comparator.comparingDouble(v -> v.distanceTo(p) + (v.getVillagerData().profession().is(VillagerProfession.NONE) ? 0 : 12))).orElse(null);
				folgt = false;
			}
			if (wer == null) {
				if (dorf != null) {
					String s = dorf.tick(mc, p, level);
					was = dorf.was();
					if (s == null) {
						return null;
					}
					dorf = null;
					if (s.startsWith("!")) {
						return s;
					}
					zeit = 0;
				}
				if (m.dorf == null) {
					dorf = new Dorf.Suchen();
					return null;
				}
				was = "geht zum Dorf";
				int r = Haus.naehern(mc, p, Haus.ort(m.dorf), 10);
				if (r < 0 || r == 0 && zeit < 20 * 60 * 8) {
					if (r < 0 && ++ohneWeg > 3) {
						return "!Ich komme nicht zum Dorf.";
					}
					return null;
				}
				if (++warte < 200) {
					HolBot.tastenLos(mc);
					return null; // die Bewohner kommen erst nach und nach heraus
				}
				m.dorf = null;
				Haus.speichern();
				return "!Im Dorf sehe ich keinen Dorfbewohner, der mitkommen kann.";
			}
			was = "geht zu einem Dorfbewohner";
			if (zeit > 20 * 90) {
				schlecht.add(wer.getId());
				wer = null;
				zeit = 0;
				Reise.stopp();
				return null;
			}
			if (wer.distanceTo(p) > 3 || !p.hasLineOfSight(wer)) {
				if (!Reise.unterwegs() || !folgt || p.tickCount % 60 == 0 && wer.distanceTo(p) > 6) {
					Reise.zu(wer.blockPosition(), 2.2);
					folgt = true;
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					schlecht.add(wer.getId());
					wer = null;
				}
				return null;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			// Auf ihn drauf geht kein Boot, aber ganz knapp daneben: Dann steigt er von selbst ein. Im Haus oder in der Tür ist kein Platz: warten
			Vec3 v = wer.position(), platz = null;
			for (Direction r : Direction.Plane.HORIZONTAL) {
				Vec3 c = v.add(r.getStepX() * 1.08, 0, r.getStepZ() * 1.08);
				AABB k = new AABB(c.x - 0.69, c.y + 0.01, c.z - 0.69, c.x + 0.69, c.y + 0.57, c.z + 0.69);
				BlockPos unter = BlockPos.containing(c.x, c.y - 0.1, c.z);
				if (wer.onGround() && level.noBlockCollision(null, k) && level.getBlockState(unter).isFaceSturdy(level, unter, Direction.UP)
						&& level.getEntities(null, k).isEmpty() && (platz == null || c.distanceToSqr(p.position()) < platz.distanceToSqr(p.position()))) {
					platz = c;
				}
			}
			if (platz == null) {
				if (wer.distanceTo(p) < 1.8) { // er steht selbst im Weg
					HolBot.gehe(mc, p, p.position().add(p.position().subtract(v).multiply(1, 0, 1).normalize().scale(2)), false);
				} else {
					Mensch.schauen(p, wer.getEyePosition(), 10F);
				}
				return null;
			}
			if (!HolBot.nimm(p, BOOT)) {
				return Werkbank.hat(p, BOOT) ? null : "!Mir fehlt das Boot.";
			}
			boolean gezielt = Mensch.schauen(p, platz, 25F);
			var treffer = Sicht.fadenkreuz(p);
			if (gezielt && --warte <= 0 && treffer != null && treffer.getLocation().distanceTo(platz) < 0.12) {
				var e = mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				p.swing(InteractionHand.MAIN_HAND);
				if (Boolean.getBoolean("holbot.debug")) {
					var h = Sicht.fadenkreuz(p);
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SIEDLER boot {} hand={} treffer={} wer={}", e, p.getMainHandItem(), h == null ? null : h.getLocation(), v);
				}
				warte = 12;
				if (++versuche > 12) {
					versuche = 0;
					schlecht.add(wer.getId());
					wer = null;
				} else {
					weiter(Teil.BOOT);
				}
			}
			return null;
		}

		private String setzen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			was = "setzt einen Dorfbewohner ins Boot";
			AbstractBoat b = level.getEntitiesOfClass(AbstractBoat.class, p.getBoundingBox().inflate(6), x -> x.isAlive() && !(x instanceof AbstractChestBoat)
					&& !x.isLeashed() && (x.getPassengers().isEmpty() || gast(x) != null)).stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
			if (b != null && gast(b) != null) {
				boot = b;
				versuche = 0;
				weiter(Teil.LEINE);
				return null;
			}
			if (b == null) {
				if (zeit > 15 && Griff.aufheben(mc, p, BOOT, 6)) {
					weiter(Teil.SUCHEN);
				}
				return null;
			}
			if (zeit > 60) { // er ist nicht eingestiegen: Boot wieder mitnehmen
				if (p.getEyePosition().distanceTo(b.getBoundingBox().getCenter()) > 2.8) {
					HolBot.gehe(mc, p, b.position(), false);
				} else {
					HolBot.tastenLos(mc);
					if (Mensch.schauen(p, b.getBoundingBox().getCenter(), 25F) && p.tickCount % 6 == 0) {
						mc.gameMode.attack(p, b);
						p.swing(InteractionHand.MAIN_HAND);
					}
				}
				return zeit > 20 * 20 ? "!Das Boot klemmt." : null;
			}
			HolBot.tastenLos(mc);
			return null;
		}

		// ------------------------------------------------------------------ Leine und Ziehen

		private String anbinden(Minecraft mc, LocalPlayer p) {
			was = "bindet das Boot an";
			if (boot == null || !boot.isAlive() || gast(boot) == null) {
				boot = null;
				weiter(Teil.SUCHEN);
				return null;
			}
			if (boot.getLeashHolder() == p) {
				zuletzt = boot.position();
				still = 0;
				weiter(Teil.ZIEHEN);
				return null;
			}
			if (Haus.hat(p, LEINE) == 0) {
				if (Griff.aufheben(mc, p, LEINE, 16) && zeit > 40) {
					return "!Die Leine ist weg.";
				}
				return null;
			}
			if (zeit > 20 * 60 || gebunden > 25) {
				return "!Ich bekomme das Boot nicht an die Leine.";
			}
			if (p.getEyePosition().distanceTo(boot.getBoundingBox().getCenter()) > 2.8) {
				if (Haus.naehern(mc, p, boot.blockPosition(), 1.6) != 0) {
					HolBot.gehe(mc, p, boot.position(), p.horizontalCollision);
				}
				return null;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			if (HolBot.nimm(p, LEINE) && p.getMainHandItem().is(Items.LEAD) && Mensch.schauen(p, boot.getBoundingBox().getCenter(), 25F) && p.tickCount % 10 == 0) {
				mc.gameMode.interact(p, boot, new EntityHitResult(boot), InteractionHand.MAIN_HAND);
				p.swing(InteractionHand.MAIN_HAND);
				gebunden++;
			}
			return null;
		}

		private double weitWeg(Vec3 v) {
			return v.subtract(Vec3.atBottomCenterOf(ziel)).horizontalDistance();
		}

		private String ziehen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (Boolean.getBoolean("holbot.debug") && ticks % 10 == 0 || boot.getLeashHolder() != p) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SIEDZ {} p={} boot={} d={} dahinter={} reise={}", boot.getLeashHolder() == p, p.position(), boot.position(), boot.distanceTo(p), dahinter, Reise.unterwegs());
			}
			was = "zieht den Dorfbewohner nach Hause (" + (int) weitWeg(p.position()) + " m)";
			if (boot.isRemoved() || boot.getLeashHolder() != p) {
				boot = boot.isRemoved() ? null : boot;
				weiter(boot == null ? Teil.SUCHEN : Teil.LEINE);
				return null;
			}
			ohneGast = gast(boot) == null ? ohneGast + 1 : 0; // direkt nach dem Nachladen fehlt er kurz
			if (ohneGast > 60) {
				return "!Der Dorfbewohner ist ausgestiegen oder tot.";
			}
			if (weitWeg(boot.position()) < 1.9 && Math.abs(boot.getY() - ziel.getY() - 1) < 1.5) {
				weiter(Teil.BINDEN);
				return null;
			}
			double d = boot.distanceTo(p);
			still = boot.position().distanceTo(zuletzt) < 0.04 ? still + 1 : 0;
			zuletzt = boot.position();
			amZiel = dahinter == null ? weitWeg(p.position()) < 0.7 && Math.abs(p.getY() - ziel.getY() - 1) < 1.2
					: p.position().subtract(Vec3.atBottomCenterOf(dahinter)).horizontalDistance() < 1.1;
			if (dahinter != null && (weitWeg(p.position()) > 9 || p.getY() < ziel.getY() - 4)) {
				dahinter = null; // der Weg dorthin führt im Bogen oder unter der Erde: lieber direkt am Ziel hochziehen
				Reise.stopp();
				still = 0;
			}
			if (d > 7.6 || amZiel) {
				// Warten, bis es nachkommt; rührt es sich nicht mehr, hängt es an einer Stufe oder einem Baum
				if (Reise.unterwegs() && !p.onGround() && !p.isInWater()) {
					Reise.tick(mc, p);
					return null;
				}
				HolBot.tastenLos(mc);
				if (still > (amZiel ? 12 : 8) && p.onGround()) {
					double rest = weitWeg(boot.position());
					ohneFortschritt = rest < bestes - 1 ? 0 : ohneFortschritt + 1;
					bestes = Math.min(bestes, rest);
					if (ohneFortschritt > 6 || ++hebungen > 90) {
						return "!Mit dem Boot komme ich hier nicht weiter.";
					}
					if (amZiel && dahinter == null && rest < 9) {
						Vec3 r = Vec3.atBottomCenterOf(ziel).subtract(boot.position()).multiply(1, 0, 1).normalize().scale(5.6);
						BlockPos d1 = BlockPos.containing(ziel.getX() + 0.5 + r.x, ziel.getY(), ziel.getZ() + 0.5 + r.z);
						int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, d1.getX(), d1.getZ());
						if (Math.abs(y - ziel.getY() - 1) <= 4 && level.getFluidState(d1.atY(y - 1)).isEmpty()) {
							dahinter = d1.atY(y);
							hebungen--;
							return null;
						}
					}
					if (amZiel) {
						dahinter = null; // von hier hochziehen, danach wieder zum Ziel selbst
					}
					boden = p.blockPosition();
					turm.clear();
					weiter(ueberDemBoot(level).isEmpty() ? Teil.HEBEN : Teil.FREI);
				}
				return null;
			}
			if (!Reise.unterwegs()) {
				if (dahinter != null) {
					Reise.zu(dahinter, 1);
				} else {
					Reise.zu(ziel.above(), 0.4);
				}
				if (!frei) {
					Reise.nurLaufen(); // auf schmalen Brücken und in Gängen bleibt das Boot hängen
				}
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				if (dahinter != null) {
					dahinter = null;
					boden = p.blockPosition();
					turm.clear();
					weiter(Teil.HEBEN);
					return null;
				}
				frei = true;
				if (++ohneWeg > 5) {
					return "!Mit dem Boot finde ich keinen Weg nach Hause.";
				}
			}
			mc.options.keySprint.setDown(mc.options.keySprint.isDown() && d < 6.5);
			return null;
		}

		private final Set<BlockPos> bleibt = new HashSet<>();

		/** Blöcke direkt über dem Boot (Laub, eine Kante): Daran bleibt es beim Hochziehen hängen. */
		private List<BlockPos> ueberDemBoot(ClientLevel level) {
			List<BlockPos> l = new ArrayList<>();
			AABB k = boot.getBoundingBox();
			for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(k.minX + 0.02, k.maxY + 0.05, k.minZ + 0.02), BlockPos.containing(k.maxX - 0.02, k.minY + 2.6, k.maxZ - 0.02))) {
				BlockState s = level.getBlockState(b);
				if (!s.getCollisionShape(level, b).isEmpty() && s.getDestroySpeed(level, b) >= 0 && !Haus.gehoert(b) && !Dorf.gehoert(b) && !bleibt.contains(b)) {
					l.add(b.immutable());
				}
			}
			return l;
		}

		private BlockPos weg;
		/** Die Blöcke, die er zum Hochbauen gesetzt hat. */
		private final Set<BlockPos> turm = new HashSet<>();

		private String frei(Minecraft mc, LocalPlayer p, ClientLevel level) {
			was = "macht das Boot frei";
			List<BlockPos> l = ueberDemBoot(level);
			if (l.isEmpty() || zeit > 20 * 45) {
				still = 0;
				weiter(Teil.ZIEHEN);
				return null;
			}
			if (weg == null || !l.contains(weg)) {
				weg = l.stream().min(Comparator.comparingDouble(b -> b.distToCenterSqr(p.getEyePosition()))).get();
				warte = 0;
			}
			if (++warte > 20 * 12) {
				bleibt.add(weg);
				weg = null;
				Reise.stopp();
				return null;
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(weg)) > 3.8 || Reise.unterwegs()) {
				if (Haus.naehern(mc, p, weg, 2.4) < 0) {
					bleibt.add(weg);
				}
				return null;
			}
			if (Sicht.durch(mc, p, weg, 24F, b -> !Haus.gehoert(b)) == Sicht.NICHT_ZU_SEHEN) {
				bleibt.add(weg);
			}
			return null;
		}

		/** Auf der Stelle hochbauen: Die Leine zieht das Boot mit, es hängt etwa sechs Blöcke tiefer. */
		private String heben(Minecraft mc, LocalPlayer p, ClientLevel level) {
			was = "zieht das Boot hoch";
			if (boot.isRemoved() || boot.getLeashHolder() != p) {
				weiter(Teil.HERUNTER);
				return null;
			}
			int hoch = p.getBlockY() - boden.getY();
			for (int y = turm.size(); y < hoch; y++) {
				turm.add(boden.above(y));
			}
			boolean oben = boot.getY() > boden.getY() + 0.15 && boot.position().subtract(p.position()).horizontalDistance() < 2.6;
			if (oben) {
				HolBot.tastenLos(mc);
				if (++warte > 8 && p.onGround()) {
					weiter(Teil.HERUNTER);
				}
				return null;
			}
			if (hoch >= 9 || zeit > 20 * 40 || boot.distanceTo(p) > 10.8 && p.onGround()) { // bei 12 Blöcken reißt die Leine
				HolBot.tastenLos(mc);
				if (++warte > 25) {
					weiter(Teil.HERUNTER);
				}
				return null;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(boden.above(hoch < 7 ? 7 : 9), 0.3);
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				if (Reise.fehltBau) {
					return "!Mir fehlen Blöcke zum Hochbauen.";
				}
				weiter(Teil.HERUNTER);
			}
			return null;
		}

		private String herunter(Minecraft mc, LocalPlayer p) {
			was = "baut den Turm wieder ab";
			if (p.getBlockY() <= boden.getY() && p.onGround() || zeit > 20 * 30) {
				// Ist er daneben heruntergekommen, den Rest vom Turm noch wegräumen
				BlockPos rest = null;
				for (int y = 8; y >= 0 && zeit < 20 * 45; y--) {
					BlockPos b = boden.above(y);
					if (turm.contains(b) && !p.level().getBlockState(b).isAir() && p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) < 4.4) {
						rest = b;
						break;
					}
				}
				if (rest != null) {
					Reise.stopp();
					if (Sicht.durch(mc, p, rest, 24F, turm::contains) == Sicht.NICHT_ZU_SEHEN) {
						turm.remove(rest);
					}
					return null;
				}
				still = 0;
				weiter(Teil.ZIEHEN);
				return null;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(boden, 0.3);
			}
			Reise.tick(mc, p);
			return null;
		}

		// ------------------------------------------------------------------ Zu Hause: Zaun und Beruf

		private String losbinden(Minecraft mc, LocalPlayer p, Haus.Merk m) {
			was = "bindet das Boot los";
			if (boot.getLeashHolder() == null) {
				if (zeit > 10 && Griff.aufheben(mc, p, LEINE, 8) || zeit > 20 * 20) {
					stand = BlockPos.containing(boot.getX(), boot.getY() + 0.3, boot.getZ());
					weiter(Teil.BAUEN);
				}
				return null;
			}
			if (zeit > 20 * 40) {
				return "!Das Boot lässt sich nicht losbinden.";
			}
			if (p.getEyePosition().distanceTo(boot.getBoundingBox().getCenter()) > 2.8) {
				if (Haus.naehern(mc, p, boot.blockPosition(), 1.8) != 0) {
					HolBot.gehe(mc, p, boot.position(), false);
				}
				return null;
			}
			HolBot.tastenLos(mc);
			if (Mensch.schauen(p, boot.getBoundingBox().getCenter(), 25F) && p.tickCount % 12 == 0) {
				mc.gameMode.interact(p, boot, new EntityHitResult(boot), InteractionHand.MAIN_HAND);
				p.swing(InteractionHand.MAIN_HAND);
			}
			return null;
		}

		private final Map<BlockPos, Integer> fehler = new HashMap<>();
		private BlockPos dran;
		private int verrutscht, luecken;
		private boolean dort, geputzt;
		private int ohneGast;

		/** Höhe, auf der hier ein Block stehen kann (eine Stufe höher oder tiefer geht auch), oder null, wenn da schon etwas steht. */
		private static BlockPos aufBoden(ClientLevel level, BlockPos b) {
			for (int y = 1; y >= -2; y--) {
				BlockPos c = b.above(y);
				BlockState s = level.getBlockState(c);
				if (s.is(BlockTags.FENCES) || ARBEIT.test(new ItemStack(s.getBlock()))) {
					return null;
				}
				if (s.canBeReplaced() && level.getBlockState(c.below()).isFaceSturdy(level, c.below(), Direction.UP)) {
					return c;
				}
			}
			return null;
		}

		/** Laub rund um den Dorfbewohner weg: Sonst passt kein Zaun hin, und beim Handeln sieht man ihn nicht. */
		private boolean putzen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (zeit > 20 * 100) {
				return false;
			}
			if (weg == null || level.getBlockState(weg).isAir() || bleibt.contains(weg)) {
				weg = null;
				warte = 0;
				double nah = 1e9;
				for (BlockPos b : BlockPos.betweenClosed(stand.offset(-3, 0, -3), stand.offset(3, 3, 3))) {
					double d = b.distToCenterSqr(p.getEyePosition());
					if (d < nah && level.getBlockState(b).is(BlockTags.LEAVES) && !bleibt.contains(b)) {
						nah = d;
						weg = b.immutable();
					}
				}
				if (weg == null) {
					Reise.stopp();
					return false;
				}
			}
			was = "macht den Platz für den Dorfbewohner frei";
			if (++warte > 20 * 8) {
				bleibt.add(weg);
				Reise.stopp();
				return true;
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(weg)) > 4.2 || Reise.unterwegs()) {
				if (Haus.naehern(mc, p, weg, 3) < 0) {
					bleibt.add(weg);
				}
				return true;
			}
			if (Sicht.durch(mc, p, weg, 28F, b -> level.getBlockState(b).is(BlockTags.LEAVES)) == Sicht.NICHT_ZU_SEHEN) {
				bleibt.add(weg);
			}
			return true;
		}

		private String bauen(Minecraft mc, LocalPlayer p, ClientLevel level, Haus.Merk m) {
			was = "baut den Zaun um den Dorfbewohner";
			if (zeit > 20 * 60 * 6) {
				return "!Der Zaun um den Dorfbewohner klappt nicht.";
			}
			// Beim Vorbeilaufen angestoßen und weggerutscht: der Zaun kommt dorthin, wo das Boot jetzt steht
			if (boot.position().subtract(Vec3.atBottomCenterOf(stand)).horizontalDistance() > 1.3 && ++verrutscht < 4) {
				stand = BlockPos.containing(boot.getX(), boot.getY() + 0.3, boot.getZ());
				fehler.clear();
				dran = null;
				if (arbeitsPlatz != null && level.getBlockState(arbeitsPlatz).canBeReplaced()) {
					arbeitsPlatz = null;
				}
			}
			if (!geputzt && putzen(mc, p, level)) {
				return null;
			}
			if (!geputzt) {
				geputzt = true;
				weg = null;
			}
			if (arbeitsPlatz == null) {
				AABB k = boot.getBoundingBox();
				double best = 2;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					for (int w = 1; w <= 2; w++) {
						BlockPos b = aufBoden(level, stand.relative(d, w));
						if (b != null && !k.intersects(new AABB(b))) {
							double weit = Vec3.atCenterOf(b).distanceTo(boot.position());
							if (weit < best) {
								best = weit;
								arbeitsPlatz = b;
							}
							break;
						}
					}
				}
				if (arbeitsPlatz == null) {
					arbeitsPlatz = stand; // kein Platz: dann ohne
				}
			}
			if (dran == null) {
				double nah = 1e9;
				List<BlockPos> l = new ArrayList<>();
				if (!arbeitsPlatz.equals(stand) && level.getBlockState(arbeitsPlatz).canBeReplaced() && fehler.getOrDefault(arbeitsPlatz, 0) < 3) {
					l.add(arbeitsPlatz);
				} else {
					for (int x = -2; x <= 2; x++) {
						for (int z = -2; z <= 2; z++) {
							BlockPos b = Math.max(Math.abs(x), Math.abs(z)) == 2 ? aufBoden(level, stand.offset(x, 0, z)) : null;
							if (b != null) {
								l.add(b);
							}
						}
					}
				}
				for (BlockPos b : l) {
					double d = b.distToCenterSqr(p.position());
					if (d < nah && fehler.getOrDefault(b, 0) < 4) {
						nah = d;
						dran = b;
					}
				}
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SIEDB dran={} platz={} stand={} offen={} fehler={}", dran, arbeitsPlatz, stand, l.size(), fehler);
				}
				if (dran == null) {
					luecken = l.size(); // im Boot bleibt er auch so sitzen, der Zaun hält nur Zombies fern
					if (m.staende == null) {
						m.staende = new ArrayList<>();
					}
					m.staende.add(new int[] {stand.getX(), stand.getY(), stand.getZ()});
					m.standZiel = null;
					Haus.speichern();
					Haus.kastenSetzen(m);
					weiter(Teil.BERUF);
					return null;
				}
				warte = 0;
				dort = false;
			}
			boolean arbeit = dran.equals(arbeitsPlatz);
			// Immer von außen, sonst baut er sich selbst mit ein
			int dx = dran.getX() - stand.getX(), dz = dran.getZ() - stand.getZ();
			BlockPos von = stand.offset(arbeit ? Integer.signum(dx) * 3 : Math.abs(dx) == 2 ? Integer.signum(dx) * 3 : dx, 0,
					arbeit ? Integer.signum(dz) * 3 : Math.abs(dz) == 2 ? Integer.signum(dz) * 3 : dz);
			int mal = fehler.getOrDefault(dran, 0);
			if (mal > 0) { // von da ging es nicht: von schräg, von der anderen Seite oder von nebenan probieren
				boolean anX = Math.abs(dx) == 2;
				int seite = mal == 1 ? 2 : mal == 2 ? -2 : 0;
				von = mal == 3 ? dran.offset(Integer.signum(dx) * 2, 0, Integer.signum(dz) * 2) : von.offset(anX ? 0 : seite, 0, anX ? seite : 0);
			}
			boolean draussen = Math.max(Math.abs(p.getX() - stand.getX() - 0.5), Math.abs(p.getZ() - stand.getZ() - 0.5)) > 2.75;
			if (!draussen || p.getEyePosition().distanceTo(Vec3.atCenterOf(dran)) > 3.8
					|| mal > 0 && !dort && p.position().subtract(Vec3.atBottomCenterOf(von)).horizontalDistance() > 1.1) {
				if (Haus.naehern(mc, p, von, draussen ? 0.9 : 0.3) < 0 || ++warte > 20 * 12) {
					fehler.merge(dran, 1, Integer::sum);
					dran = null;
				}
				return null;
			}
			Reise.stopp();
			dort = true;
			int r = Griff.setzen(mc, p, dran, arbeit ? ARBEIT : ZAUN);
			if (r == Griff.FEHLT) {
				return arbeit ? "!Mir fehlt der Arbeitsblock." : "!Mir fehlen Zäune.";
			}
			if (r == Griff.GEHT_NICHT) {
				fehler.merge(dran, 1, Integer::sum);
				dran = null;
			} else if (!level.getBlockState(dran).canBeReplaced()) {
				dran = null;
			}
			return null;
		}

		private String beruf(Minecraft mc, LocalPlayer p) {
			was = "wartet, bis der Dorfbewohner einen Beruf hat";
			HolBot.tastenLos(mc);
			Villager v = boot.isRemoved() ? null : gast(boot);
			geschafft = true;
			if (v == null) {
				return "!Der Dorfbewohner ist weg.";
			}
			boolean hat = !v.getVillagerData().profession().is(VillagerProfession.NONE);
			if (!hat && zeit < 20 * 40) {
				return null;
			}
			return "Der Dorfbewohner wohnt jetzt bei uns" + (hat ? " und hat einen Beruf. Mit !hol handeln handle ich mit ihm." : ". Einen Beruf hat er noch nicht, tagsüber sucht er sich einen am Block daneben.")
					+ (luecken > 0 ? " Der Zaun hat noch " + luecken + (luecken == 1 ? " Lücke" : " Lücken") + ", da kam ich nicht hin." : "");
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			Reise.stopp();
			folgt = false;
			if (teil == Teil.HEBEN) {
				teil = Teil.HERUNTER;
			}
		}
	}
}
