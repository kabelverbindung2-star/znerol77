package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Kampf-Steuerung des Hol-Bots (seit 1.22.0), für Monster und Spieler.
 *
 * Kämpft wie ein guter Spieler: beste Waffe, kreisen (strafen), kritische Treffer aus dem Sprung, W-Tap gegen
 * Spieler, Jump-Reset bei Treffern, Schild gegen Pfeile und Creeper, Goldapfel und Totem bei wenig Leben, Bogen
 * für Ziele weiter weg. Damit es menschlich aussieht: Reaktionszeit beim Zielwechsel, Maus mit Überdrehen und
 * Zittern, nicht immer genau auf den Kopf, Klicks nicht immer im gleichen Takt, ab und zu ein Fehlschlag.
 */
final class BotKampf {
	private BotKampf() {
	}

	private static Entity altesZiel;
	private static int reaktion;
	private static Vec3 koerperPunkt = Vec3.ZERO;
	private static int punktWechsel;
	private static boolean links;
	private static int seiteWechsel;
	private static int klickWarten = -1;
	private static int wTap;
	private static int kritWarten;
	private static int alteVerletzung;
	private static int totemPause;
	private static int schildFrei;
	private static boolean benutzt;
	private static boolean gesperrt;
	private static boolean isst;
	private static boolean spannt;
	private static int aepfelVorher;
	/** Spieler, der uns zuletzt geschlagen hat (für "zurückschlagen"), und bis wann. */
	private static Player angreifer;
	private static int angreiferZeit;

	/** Einmal pro Tick vom Hol-Bot aufgerufen: Tasten loslassen, wenn seit einem Tick nicht mehr gekämpft wird. */
	static void aufraeumen(Minecraft mc) {
		if (!benutzt && gesperrt) {
			loslassen(mc);
		}
		benutzt = false;
	}

	static void loslassen(Minecraft mc) {
		gesperrt = false;
		isst = false;
		spannt = false;
		altesZiel = null;
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		mc.options.keyDown.setDown(false);
		mc.options.keyUse.setDown(false);
	}

	/** Merkt sich, welcher Spieler uns gerade geschlagen hat (der nächste, der gerade zuschlägt). */
	static Player angreifer(LocalPlayer p) {
		if (p.hurtTime > 0 && p.hurtTime >= 9) {
			Player bester = null;
			for (Player s : p.level().players()) {
				if (s != p && s.isAlive() && s.swinging && s.distanceTo(p) < 5 && !s.isCreative() && !s.isSpectator()
						&& !Ziele.verbuendet(p, s) && (bester == null || s.distanceTo(p) < bester.distanceTo(p))) {
					bester = s;
				}
			}
			if (bester != null) {
				angreifer = bester;
				angreiferZeit = 20 * 20;
			}
		}
		if (angreiferZeit > 0) {
			angreiferZeit--;
		}
		if (angreifer != null && (angreiferZeit <= 0 || !angreifer.isAlive() || angreifer.isRemoved() || angreifer.distanceTo(p) > 24)) {
			angreifer = null;
		}
		return angreifer;
	}

	static Entity ziel() {
		return altesZiel;
	}

	private static int letzterSchlag;

	/** Ticks seit dem letzten eigenen Schlag. */
	static int ohneSchlag(LocalPlayer p) {
		return p.tickCount < letzterSchlag ? 9999 : p.tickCount - letzterSchlag;
	}

	/**
	 * Die Stelle am Körper, die er wirklich sieht und erreicht: nächster Punkt, Mitte, Kopf, Füße. null = keine.
	 * Sonst schlüge er nicht nach einem Monster, das am Rand vom Loch steht und nur die Füße zeigt.
	 */
	static Vec3 trefferPunkt(LocalPlayer p, Entity e, double weit) {
		var b = e.getBoundingBox();
		Vec3 auge = p.getEyePosition();
		if (b.distanceToSqr(auge) > weit * weit) {
			return null;
		}
		Vec3 m = b.getCenter();
		double nx = Mth.clamp(auge.x, b.minX + 0.08, b.maxX - 0.08), nz = Mth.clamp(auge.z, b.minZ + 0.08, b.maxZ - 0.08);
		double ny = Mth.clamp(auge.y - 0.1, b.minY + 0.08, b.maxY - 0.08);
		for (Vec3 v : new Vec3[] {new Vec3(m.x, ny, m.z), new Vec3(nx, ny, nz), m, new Vec3(nx, b.minY + 0.08, nz), new Vec3(nx, b.maxY - 0.08, nz),
				new Vec3(m.x, b.minY + 0.08, m.z)}) {
			if (v.distanceTo(auge) <= weit + 0.3 && p.level().clip(new net.minecraft.world.level.ClipContext(auge, v,
					net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
				return v;
			}
		}
		return null;
	}

	/** Zeigt der Blick gerade auf den Gegner (mit etwas Spielraum) und reicht der Arm? */
	private static boolean imBlick(LocalPlayer p, Entity e, double spiel) {
		Vec3 auge = p.getEyePosition();
		var b = e.getBoundingBox().inflate(spiel);
		return b.contains(auge) || b.clip(auge, auge.add(p.getViewVector(1F).scale(p.entityInteractionRange() + spiel))).isPresent();
	}

	private static boolean aura(Entity ziel) {
		return Einstellungen.BOT_AURA.an();
	}

	/** Wie die Kill-Aura: von allen Monstern in Reichweite das, das sich jetzt am meisten lohnt (angeschlagen, nah am Blick). */
	private static Entity bestesInReichweite(LocalPlayer p, Entity ziel) {
		Entity bestes = null;
		double wert = 1e9;
		Vec3 blick = p.getViewVector(1F);
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(4), x -> x instanceof net.minecraft.world.entity.monster.Enemy && x.isAlive())) {
			if (e != ziel && !HolBot.angreifbar(e)) {
				continue;
			}
			Vec3 v = trefferPunkt(p, e, p.entityInteractionRange() - 0.1);
			if (v == null) {
				continue;
			}
			double w = Math.toDegrees(Math.acos(Mth.clamp(v.subtract(p.getEyePosition()).normalize().dot(blick), -1, 1))) / 30;
			w += e instanceof LivingEntity l ? Math.min(20, l.getHealth()) / 8 + (l.hurtTime > 2 ? 2 : 0) : 0;
			w -= (e == altesZiel ? 1 : 0) + (e instanceof Creeper c && c.getSwelling(1F) > 0.05F ? 4 : 0);
			if (w < wert) {
				wert = w;
				bestes = e;
			}
		}
		return bestes;
	}

	private static int stossZeit;
	private static int stossPause;
	private static int stossWahl = -100, stossOhne = -100;
	private static int getroffenUm = -100;

	/**
	 * Nebenbei zuhauen und weiter: Schwimmt er oder läuft er weg und ein Monster ist ihm im Weg oder an ihm dran, stößt er es mit
	 * einem Schlag weg, ohne stehen zu bleiben. Läuft nach dem normalen Tick; die Tasten schieben ihn weiter in dieselbe Richtung.
	 */
	static boolean stoss(Minecraft mc, LocalPlayer p, float yawVorher, float pitchVorher) {
		boolean schwimmt = p.isInWater() && !p.onGround();
		if (stossPause > 0) {
			stossPause--;
		}
		if (benutzt || p.isUsingItem() || !schwimmt && !HolBot.flieht() || stossPause > 0 || Schutz.laeuft()) { // eingegraben: in Ruhe essen
			stossZeit = 0;
			return false;
		}
		if (p.hurtTime > 0 || getroffenUm > p.tickCount) {
			getroffenUm = p.tickCount;
		}
		if (!schwimmt && mc.gameMode.isDestroying() && p.tickCount - getroffenUm > 40) {
			stossZeit = 0;
			return false; // hinter der Mauer kommt keiner an ihn heran: in Ruhe weitergraben, jeder Schlag würde den Block neu anfangen lassen
		}
		float weg = Pfeile.tasten(mc, p);
		Entity ziel = null;
		Vec3 punkt = null;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(5), x -> x instanceof net.minecraft.world.entity.monster.Enemy && x.isAlive())) {
			if (!HolBot.angreifbar(e) && !(e instanceof net.minecraft.world.entity.monster.zombie.Drowned)) {
				continue;
			}
			if (!p.hasLineOfSight(e)) {
				continue; // eine Wand dazwischen
			}
			int ruht = stossOhne - p.tickCount;
			if (stossZeit == 0 && (ruht <= 0 || ruht > 100) && Werkbank.leisteMit(p, x -> staerke(x) > 0) >= 0) {
				int vorher = p.getInventory().getSelectedSlot();
				waffeNehmen(p, e); // schon beim Näherkommen, sonst ist der Schlag nicht geladen
				if (vorher != p.getInventory().getSelectedSlot()) {
					if (Math.abs(p.tickCount - stossWahl) < 12) {
						// Er braucht gerade sein Werkzeug oder einen Block: nicht in jedem Tick hin- und herwechseln, dann eben damit wegstoßen
						stossOhne = p.tickCount + 40;
						p.getInventory().setSelectedSlot(vorher);
					}
					stossWahl = p.tickCount;
				}
			}
			Vec3 v = trefferPunkt(p, e, p.entityInteractionRange() - 0.1);
			if (v == null || ziel != null && e.distanceTo(p) > ziel.distanceTo(p)) {
				continue;
			}
			if (!schwimmt && !Float.isNaN(weg) && v.subtract(p.getEyePosition()).multiply(1, 0, 1).normalize().dot(Vec3.directionFromRotation(0, weg)) < 0.1) {
				continue; // hinter ihm: weiterrennen ist besser als umdrehen
			}
			ziel = e;
			punkt = v;
		}
		if (ziel == null || p.getAttackStrengthScale(0.5F) < (stossZeit > 0 ? 0.7F : 0.85F)) {
			stossZeit = 0;
			return false;
		}
		if (++stossZeit > 12) {
			stossZeit = 0;
			stossPause = 20;
			return false;
		}
		p.setYRot(yawVorher);
		p.setXRot(pitchVorher);
		Mensch.schauen(p, punkt, 45F);
		Pfeile.druecken(mc, p, weg);
		if (imBlick(p, ziel, 0.05) && p.getAttackStrengthScale(0.5F) > 0.9F) {
			mc.gameMode.attack(p, ziel);
			Endermen.geschlagen(p);
			p.swing(InteractionHand.MAIN_HAND);
			letzterSchlag = p.tickCount;
			stossZeit = 0;
			stossPause = 4;
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("STOSS {} d={}", ziel.getType().toShortString(), String.format("%.1f", ziel.distanceTo(p)));
			}
		}
		return true;
	}

	private static int tickUm = -1;

	/** Hat er in diesem Tick gekämpft? (Dann passt der Weg, der noch auf ihn wartet, nicht auf seine Schritte auf.) */
	static boolean gerade(LocalPlayer p) {
		return tickUm == p.tickCount;
	}

	/** Ein Tick Kampf gegen {@code ziel}. */
	static void tick(Minecraft mc, LocalPlayer p, Entity ziel) {
		benutzt = true;
		tickUm = p.tickCount;
		gesperrt = true;
		boolean aura = aura(ziel);
		if (aura && ziel instanceof net.minecraft.world.entity.monster.Enemy) {
			Entity n = bestesInReichweite(p, ziel);
			ziel = n != null ? n : ziel;
		}
		double d = p.distanceTo(ziel);
		if (Boolean.getBoolean("holbot.debug") && p.tickCount % 5 == 0) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("KAMPF {} id={} zhp={} reakt={} d={} dy={} schild={} blockt={} taste={} ladung={} brennt={} hieb={} hp={} hand={}", ziel.getType().toShortString(), ziel.getId(), ziel instanceof LivingEntity zl ? zl.getHealth() : 0, reaktion, String.format("%.1f", d),
					String.format("%.1f", ziel.getY() - p.getEyeY()), p.isUsingItem(), p.isBlocking(), mc.options.keyUse.isDown(), String.format("%.2f", p.getAttackStrengthScale(0.5F)), ziel.isOnFire(), p.tickCount - hieb, p.getHealth(), p.getMainHandItem().getItem());
		}
		boolean spieler = ziel instanceof Player;

		// Neues Ziel: kurz "reagieren", wie ein Mensch, der erst hinschauen muss
		if (ziel != altesZiel) {
			altesZiel = ziel;
			reaktion = ziel instanceof net.minecraft.world.entity.monster.Blaze && ohneSchlag(p) < 60 ? Mensch.ticks(0, 2) : d < 7 ? Mensch.ticks(1, 3) : Mensch.ticks(3, 7); // mitten im Getümmel ist er schon wach
			if (aura && ohneSchlag(p) < 60) {
				reaktion = 0;
			}
			klickWarten = -1;
			neuerKoerperPunkt(ziel);
		}
		if (--punktWechsel <= 0) {
			neuerKoerperPunkt(ziel);
		}

		// Jump-Reset: im Moment des Treffers springen, dann fliegt man weniger weit weg
		boolean getroffen = p.hurtTime > alteVerletzung;
		alteVerletzung = p.hurtTime;
		if (getroffen && p.onGround() && Mensch.chance(0.8) && !Lage.gefangen(p)) {
			p.jumpFromGround();
		}

		totem(mc, p);

		// Wenig Leben: Goldapfel essen und dabei zurückweichen
		if (essen(mc, p, ziel)) {
			return;
		}

		boolean monster = nahkaempfer(ziel);
		Vec3 punkt = ziel.position().add(koerperPunkt).add(ziel.getDeltaMovement().scale(2));
		if (monster) {
			// Von oben auf den nächsten Punkt der Hitbox: so reicht der Arm am weitesten
			var b = ziel.getBoundingBox();
			Vec3 auge = p.getEyePosition();
			punkt = new Vec3(ziel.getX() + koerperPunkt.x, Mth.clamp(auge.y - 0.1, b.minY + 0.1, b.maxY - 0.1), ziel.getZ() + koerperPunkt.z);
		}
		Vec3 sichtbar = trefferPunkt(p, ziel, p.entityInteractionRange() - 0.05);
		if (sichtbar != null && (monster || aura)) {
			punkt = sichtbar; // nur dahin zielen, wo er auch durchkommt
		}
		if (reaktion > 0) {
			reaktion--;
			if (d < 7) {
				waffeNehmen(p, ziel); // schon beim Hinschauen, sonst steht er mit Erde in der Hand da und der erste Schlag ist nicht geladen
			}
			Mensch.schauen(p, punkt, d < 7 ? 20F : 6F);
			return;
		}

		// Weit weg und Bogen da: schießen
		if (bogen(mc, p, ziel, d)) {
			return;
		}
		if (spannt) {
			spannt = false;
			mc.options.keyUse.setDown(false);
		}
		// Fliegt zu hoch zum Schlagen (Lohe): Schild hoch und warten, bis es herunterkommt. Nicht ohne Schild vor einem Skelett, das oben steht:
		// das kommt nicht herunter, es schießt nur
		// Kommt der Arm doch hin (es steht oben an der Kante), wird zugeschlagen und nicht mit Schild gewartet
		if (ziel.getY() - p.getEyeY() > 1.6 && d > p.entityInteractionRange() && sichtbar == null
				&& (p.getOffhandItem().is(Items.SHIELD) || !HolBot.schiesst(ziel) || ziel instanceof net.minecraft.world.entity.monster.Blaze)) {
			waffeNehmen(p, ziel);
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
			mc.options.keyJump.setDown(false);
			Mensch.schauen(p, punkt, 14F);
			mc.options.keyUse.setDown(p.getOffhandItem().is(Items.SHIELD) && !HolBot.handBenutzbar(p)); // mit Erde in der Hand setzte er nur einen Block
			schildFrei = 2;
			return;
		}

		waffeNehmen(p, ziel);
		float tempo = (float) Mth.clamp(Mensch.zufall(14, 26) + d * 1.5 + (aura ? 24 : monster ? 10 : 0), 14, aura ? 60 : 45);
		boolean drauf = Mensch.schauen(p, punkt, tempo);

		// Schild gegen gespannte Bögen, explodierende Creeper und Spieler, während wir noch nicht schlagen können
		boolean bereit = p.getAttackStrengthScale(0.5F) >= 0.92F;
		boolean schild = p.getOffhandItem().is(Items.SHIELD) && blockenSinnvoll(p, ziel, d, bereit);
		boolean ender = EnderDuell.imTakt(ziel);
		if (ender) {
			// Im Takt: Er schlägt einmal pro Sekunde. Den Schlag mit dem Schild abfangen, dann ist Zeit für ein bis zwei eigene
			takt((LivingEntity) ziel, p);
			schild = p.getOffhandItem().is(Items.SHIELD) && (!(ziel instanceof net.minecraft.world.entity.monster.EnderMan em) || Endermen.boese(em)) && d < 14
					&& (d > 3.6 || p.tickCount - hieb > 8);
			if (schild && d < 3.6 && p.tickCount - schildSeit > 50) {
				schild = false; // er schlägt gerade gar nicht zu
			}
		}
		if (!schild || d >= 3.6) {
			schildSeit = p.tickCount;
		}
		if (schild) {
			mc.options.keyUse.setDown(true);
			schildFrei = 2;
		} else if (schildFrei > 0) {
			mc.options.keyUse.setDown(false);
			schildFrei--;
		}

		// Witherskelette treffen nur aus der Nähe, er selbst kommt weiter: zuschlagen und wieder einen Schritt zurück
		if (monster || ziel instanceof net.minecraft.world.entity.monster.skeleton.WitherSkeleton) {
			aufAbstand(mc, p, ziel, d);
		} else {
			bewegen(mc, p, ziel, d, spieler);
		}

		// Schlagen
		boolean imFadenkreuz = mc.hitResult instanceof EntityHitResult eh && eh.getEntity() == ziel;
		double arm = Math.sqrt(ziel.getBoundingBox().distanceToSqr(p.getEyePosition())); // vom Auge bis zur Hitbox, so misst auch das Spiel
		boolean trifft = (imFadenkreuz || drauf) && (monster || aura ? arm <= p.entityInteractionRange() - 0.05 : d <= p.entityInteractionRange()) && sichtbar != null;
		trifft &= !aura || imFadenkreuz || imBlick(p, ziel, 0.1);
		if (!bereit || !trifft || schild || schildFrei > 0) {
			if (!bereit) {
				klickWarten = -1;
			}
			kritWarten = 0;
			return;
		}
		if (klickWarten < 0) {
			klickWarten = aura ? 0 : monster || ender ? Mensch.ticks(0, 1) : Mensch.ticks(0, 3); // nicht jeder Klick im gleichen Takt
		}
		if (klickWarten-- > 0) {
			return;
		}
		// Kritischer Treffer: springen und im Fallen schlagen. Gegen Spieler manchmal lieber Sprint-Schlag (Rückstoß).
		boolean kopfFrei = p.level().getBlockState(p.blockPosition().above(2)).getCollisionShape(p.level(), p.blockPosition().above(2)).isEmpty();
		// Neben Friedlichen mit dem Schwert nur im Fallen schlagen: dann gibt es keinen Rundumschlag
		boolean daneben = p.getMainHandItem().is(ItemTags.SWORDS) && friedlichNeben(p, ziel, 1.7);
		if (daneben && !kopfFrei) {
			return;
		}
		boolean tiefer = ziel.getY() < p.getY() - 0.8; // steht es weiter unten, kommt er beim Hochspringen nicht mehr hin: gleich zuschlagen
		boolean krit = daneben || kopfFrei && !tiefer && !monster && !ender && !(aura && p.onGround() && Lage.gefangen(p)) && !(ziel instanceof net.minecraft.world.entity.monster.Blaze) && !p.isInWater() && !p.onClimbable() && (!spieler || Mensch.chance(0.6));
		if (krit && p.onGround() && kritWarten++ < 10) {
			mc.options.keyJump.setDown(true);
			return;
		}
		if (krit && !p.onGround() && p.getDeltaMovement().y > -0.05 && kritWarten++ < 14) {
			return; // noch im Hochsprung: auf das Fallen warten
		}
		mc.options.keyJump.setDown(false);
		kritWarten = 0;
		klickWarten = -1;
		if (!monster && !ender && !aura && Mensch.chance(0.04)) {
			p.swing(InteractionHand.MAIN_HAND); // auch ein guter Spieler verfehlt mal
			return;
		}
		if (ziel instanceof Player) {
			BasenSuche.kampf();
		}
		mc.gameMode.attack(p, ziel);
		Endermen.geschlagen(p);
		letzterSchlag = p.tickCount;
		schlagZaehlen(p, ziel);
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHLAG id={} zhp={} d={} hurt={} ladung={} hand={}", ziel.getId(), ziel instanceof LivingEntity zl ? zl.getHealth() : 0, String.format("%.1f", d), ziel instanceof LivingEntity zl2 ? zl2.hurtTime : 0, p.getAttackStrengthScale(0.5F), p.getMainHandItem().getItem());
		}
		p.swing(InteractionHand.MAIN_HAND);
		if (p.isSprinting() && spieler) {
			wTap = Mensch.ticks(2, 4); // W-Tap: kurz loslassen, damit der nächste Schlag wieder Rückstoß hat
		}
		if (Mensch.chance(0.15)) {
			links = !links; // ab und zu die Seite wechseln
		}
	}

	private static int duellId = -1, duellSchlaege, duellZeit;

	private static void schlagZaehlen(LocalPlayer p, Entity ziel) {
		duellSchlaege = ziel.getId() == duellId && p.tickCount - duellZeit < 20 * 12 && p.tickCount >= duellZeit ? duellSchlaege + 1 : 1;
		duellId = ziel.getId();
		duellZeit = p.tickCount;
	}

	/** Wie oft hat er dieses Monster in den letzten Sekunden schon selbst getroffen? */
	static int schlaegeAuf(LocalPlayer p, Entity e) {
		return e.getId() == duellId && p.tickCount >= duellZeit && p.tickCount - duellZeit < 20 * 8 ? duellSchlaege : 0;
	}

	/** Von einem Turm aus zuschlagen: stehen bleiben, auf den Kopf zielen. */
	static void vonOben(Minecraft mc, LocalPlayer p, Entity ziel, net.minecraft.core.BlockPos turm) {
		waffeNehmen(p, ziel);
		var b = ziel.getBoundingBox();
		Vec3 auge = p.getEyePosition();
		Vec3 punkt = new Vec3(Mth.clamp(auge.x, b.minX + 0.1, b.maxX - 0.1), b.maxY - 0.12, Mth.clamp(auge.z, b.minZ + 0.1, b.maxZ - 0.1));
		boolean drauf = Mensch.schauen(p, punkt, 18F);
		// Aus der Mitte verdeckt der eigene Turm die, die direkt daneben stehen: geduckt an den Rand, aber nur zum Zuschlagen
		// (geduckt kann man sich etwas über die Kante lehnen, ohne zu fallen: sonst verdeckt der Block den, der ganz dicht am Turm steht)
		// und nur, wenn sie unten nicht an ihn herankommen (bei zwei Blöcken reicht ihnen dafür ein Sprung)
		Vec3 mitte = Vec3.atBottomCenterOf(turm), hin = new Vec3(ziel.getX() - mitte.x, 0, ziel.getZ() - mitte.z);
		if (p.onGround() && p.isShiftKeyDown() && hin.length() > 0.3 && hin.length() < 2.4 && p.getY() - ziel.getY() > 2.7 && auge.y - b.maxY < p.entityInteractionRange() - 0.1) {
			double k = p.getAttackStrengthScale(0.5F) > 0.6F ? 0.56 / Math.max(Math.abs(hin.x), Math.abs(hin.z)) : 0;
			Mensch.halten(mc, p, new Vec3(mitte.x + hin.x * k, p.getY(), mitte.z + hin.z * k));
		}
		boolean frei = p.level().clip(new net.minecraft.world.level.ClipContext(auge, punkt, net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
		if (p.getAttackStrengthScale(0.5F) < 0.95F || auge.distanceTo(punkt) > p.entityInteractionRange() || !drauf || !frei) {
			klickWarten = -1;
			return;
		}
		if (klickWarten < 0) {
			klickWarten = Mensch.ticks(0, 3);
		}
		if (klickWarten-- > 0) {
			return;
		}
		klickWarten = -1;
		mc.gameMode.attack(p, ziel);
		Endermen.geschlagen(p);
		letzterSchlag = p.tickCount;
		schlagZaehlen(p, ziel);
		p.swing(InteractionHand.MAIN_HAND);
	}

	private static void neuerKoerperPunkt(Entity ziel) {
		// Endermen auf Bauch und Beine: Schaut man ihnen aus der Nähe in die Augen, teleportieren sie sich weg
		boolean lang = ziel instanceof net.minecraft.world.entity.monster.EnderMan;
		koerperPunkt = new Vec3(Mensch.zufall(-0.15, 0.15), ziel.getBbHeight() * (lang ? Mensch.zufall(0.3, 0.52) : Mensch.zufall(0.5, 0.88)), Mensch.zufall(-0.15, 0.15));
		punktWechsel = Mensch.ticks(60, 120);
	}

	/** Monster, die an einen heranlaufen: zuschlagen, sobald der Arm reicht, dann zurückweichen, bis der nächste Schlag geht. */
	private static boolean nahkaempfer(Entity e) {
		return e instanceof net.minecraft.world.entity.monster.Enemy && !(e instanceof net.minecraft.world.entity.monster.Blaze)
				&& !(e instanceof net.minecraft.world.entity.monster.RangedAttackMob) && !(e instanceof net.minecraft.world.entity.monster.EnderMan)
				&& !(e instanceof net.minecraft.world.entity.monster.Ghast) && !(e instanceof net.minecraft.world.entity.monster.Phantom);
	}

	private static int seitlich;
	private static int hieb = -100, hiebVon = -1, schildSeit;
	private static boolean schwang;

	/** Merkt sich, wann dieses Monster zuletzt ausgeholt hat (die Armbewegung sieht man). */
	private static void takt(LivingEntity e, LocalPlayer p) {
		if (hiebVon != e.getId() || hieb > p.tickCount) {
			hiebVon = e.getId();
			hieb = -100;
			schwang = false;
		}
		if (e.swinging && (!schwang || e.swingTime <= 0)) {
			hieb = p.tickCount;
		}
		schwang = e.swinging;
		if (p.hurtTime > 0 && p.hurtTime == p.hurtDuration && e.distanceTo(p) < 4) {
			hieb = p.tickCount; // gerade getroffen worden: ab jetzt wieder eine Sekunde bis zum nächsten
		}
	}

	/** Kommt es näher? (für wen, wann zuletzt geschaut, Abstand da, wie sicher, wie lange er schon darauf wartet) */
	private static int nahtVon = -1, nahtUm, naht, wartet;
	private static double nahtArm;

	private static void aufAbstand(Minecraft mc, LocalPlayer p, Entity ziel, double d) {
		double arm = Math.sqrt(ziel.getBoundingBox().distanceToSqr(p.getEyePosition()));
		float ladung = p.getAttackStrengthScale(0.5F);
		float rest = (1 - ladung) * p.getCurrentItemAttackStrengthDelay(); // Ticks bis zum nächsten vollen Schlag
		boolean creeper = ziel instanceof Creeper;
		boolean zuendet = ziel instanceof Creeper c && c.getSwelling(1F) > 0.05F;
		Vec3 hin = new Vec3(ziel.getX() - p.getX(), 0, ziel.getZ() - p.getZ());
		hin = hin.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, p.getYRot()) : hin.normalize();
		boolean vor = arm > 2.9 && rest < 5 || arm > 4.2 && !zuendet;
		boolean zurueck = zuendet || arm < 3.6 && rest > 3 || creeper && d < 3.05;
		// Läuft es gerade von selbst heran, bleibt er stehen und schlägt zu, sobald der Arm reicht. Wer ihm entgegenrennt, steht im
		// nächsten Moment in seiner Reichweite und bekommt den ersten Schlag ab
		boolean gleiches = nahtVon == ziel.getId() && p.tickCount - nahtUm <= 2;
		naht = gleiches && nahtArm - arm > 0.03 ? Math.min(6, naht + 2) : Math.max(0, naht - 1);
		wartet = gleiches && naht > 0 && arm < 5.5 ? wartet + 1 : gleiches && arm < 5.5 ? Math.max(0, wartet - 2) : 0;
		if (p.tickCount >= letzterSchlag && p.tickCount - letzterSchlag < 3) {
			wartet = 0; // eben getroffen: Das Warten hat sich gelohnt. Sonst rennt er in einem langen Kampf irgendwann doch hinein
		}
		nahtVon = ziel.getId();
		nahtUm = p.tickCount;
		nahtArm = arm;
		if (vor && !creeper && nahkaempfer(ziel) && wartet < (p.getHealth() <= 8 ? 100 : 40) // mit wenig Leben hat er mehr Geduld
				&& (naht > 0 && arm < 5.5 || Math.abs(p.tickCount - letzterSchlag) < 14)) { // eben weggestoßen: es kommt gleich wieder
			vor = false;
		}
		if (zuendet) {
			vor = false;
		}
		boolean gruppe = false;
		// Eine ganze Gruppe: nicht hineinlaufen, sie kommt von selbst. Im engen Gang stehen bleiben, da kann immer nur einer heran
		if (!creeper && p.level().getEntities(p, p.getBoundingBox().inflate(8, 3, 8), x -> x.isAlive() && nahkaempfer(x)).size() >= 3) {
			if (Mauer.eng(p)) {
				vor = false;
				zurueck = arm < 1.6 && rest > 3;
			} else {
				// Im Takt: zurück, bis der Schlag geladen ist, dann stehen und zuhauen. Ohne Sprint gibt es den Rundumschlag, der alle wegstößt
				double engste = arm;
				for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(4), x -> x.isAlive() && nahkaempfer(x))) {
					engste = Math.min(engste, Math.sqrt(e.getBoundingBox().distanceToSqr(p.getEyePosition())));
				}
				zurueck = engste < 3.2 && rest > 3 || engste < 1.4;
				vor = !zurueck && arm > 2.9 && rest < 3;
				gruppe = true;
			}
		}
		// Zweiter Gegner von der Seite: von ihm weg
		boolean l = false, r = false;
		Vec3 rechts = new Vec3(-hin.z, 0, hin.x);
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(4.5), x -> x != ziel && x.isAlive() && x instanceof net.minecraft.world.entity.monster.Enemy)) {
			double s = (e.getX() - p.getX()) * rechts.x + (e.getZ() - p.getZ()) * rechts.z;
			l |= s > 0.5;
			r |= s < -0.5;
		}
		if (l && r) {
			l = r = false;
			zurueck |= !vor;
		}
		if (vor && HolBot.abgrund(p, hin, sprungTiefe(p, ziel, d))) {
			vor = false;
			if (anDerKante(p, ziel)) {
				zurueck = true;
			}
		}
		if (zurueck && (HolBot.abgrund(p, hin.scale(-1), 3) || wand(p, hin.scale(-1)))) {
			// Hinten geht es nicht weiter: zur Seite weg
			zurueck = false;
			if (seitlich <= 0) {
				seitlich = 20;
				links = !wand(p, rechts.scale(-1)) && !HolBot.abgrund(p, rechts.scale(-1), 3) && (wand(p, rechts) || Mensch.chance(0.5));
			}
		}
		if (seitlich > 0) {
			seitlich--;
			l |= links;
			r |= !links;
		}
		if (l && (HolBot.abgrund(p, rechts.scale(-1), 3))) {
			l = false;
		}
		if (r && HolBot.abgrund(p, rechts, 3)) {
			r = false;
		}
		mc.options.keyUp.setDown(vor);
		mc.options.keyDown.setDown(zurueck && !vor);
		if (!Schutz.ausweichen(mc, p)) {
			mc.options.keyLeft.setDown(l && !r);
			mc.options.keyRight.setDown(r && !l);
		}
		mc.options.keySprint.setDown(vor && !gruppe && p.getFoodData().getFoodLevel() > 6);
		mc.options.keyJump.setDown(p.isInWater() || p.onGround() && p.horizontalCollision && (vor || zurueck) && Lage.stufeVor(p, vor ? hin : hin.scale(-1)));
		Rand.weg(mc, p, ziel, d);
	}

	private static boolean wand(LocalPlayer p, Vec3 d) {
		var level = p.level();
		net.minecraft.core.BlockPos b = net.minecraft.core.BlockPos.containing(p.getX() + d.x * 0.9, p.getY() + 1.1, p.getZ() + d.z * 0.9);
		return !level.getBlockState(b).getCollisionShape(level, b).isEmpty();
	}

	private static int kante, kanteUm;

	/** So viele Blöcke springt er im Kampf hinunter: einem Schützen direkt unter ihm auf den Kopf, solange er genug Leben hat. */
	private static int sprungTiefe(LocalPlayer p, Entity ziel, double d) {
		// Zombie, Spinne und Co. kommen von selbst herauf: ohne gute Rüstung oben stehen bleiben und von dort zuhauen, nicht Stufe für Stufe
		// in die Gruppe hinunterspringen
		if (ziel instanceof net.minecraft.world.entity.monster.Enemy && !HolBot.schiesst(ziel) && p.getArmorValue() < 12 && !HolBot.jagtMonster()
				&& p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && !Lage.gefangen(p)) {
			return 2; // eine Stufe
		}
		if (HolBot.ueberGrube(p)) {
			return 2; // da unten warten mehrere: höchstens eine Stufe
		}
		if (ziel.getY() > p.getY() - 2.5 || d > 9 || p.getHealth() < 9) {
			return 4;
		}
		int viele = p.level().getEntities(ziel, ziel.getBoundingBox().inflate(6), x -> x instanceof net.minecraft.world.entity.monster.Enemy && x.isAlive()).size();
		return viele > 2 ? 4 : 5;
	}

	/** Er steht oben an der Kante, kommt nicht hinunter und wird beschossen: nach einer halben Sekunde zurück, außer Sicht. */
	private static boolean anDerKante(LocalPlayer p, Entity ziel) {
		if (!(ziel instanceof net.minecraft.world.entity.monster.RangedAttackMob) || ziel.getY() > p.getY() - 1.5) {
			return false;
		}
		kante = p.tickCount - kanteUm > 40 || p.tickCount < kanteUm ? 0 : kante + 1;
		kanteUm = p.tickCount;
		return kante > 10;
	}

	/** Laufen: hin, um das Ziel kreisen, bei Spielern auf Abstand bleiben, vor Creepern zurück. */
	private static void bewegen(Minecraft mc, LocalPlayer p, Entity ziel, double d, boolean spieler) {
		boolean creeperGefahr = ziel instanceof Creeper c && c.getSwelling(1F) > 0.1F;
		if (--seiteWechsel <= 0) {
			links = Mensch.chance(0.5);
			seiteWechsel = Mensch.ticks(25, 50);
		}
		boolean nah = d < 3.4;
		boolean vor = !creeperGefahr && d > (spieler ? 2.7 : 2.2);
		boolean zurueck = creeperGefahr || (spieler && d < 1.6);
		if (wTap > 0) {
			wTap--;
			vor = false;
		}
		if (ziel instanceof net.minecraft.world.entity.monster.Blaze) {
			// Lohen schlagen nur unter zwei Blöcken Abstand zu, er kommt drei weit: genau dazwischen bleiben
			double engste = d;
			for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(3), x -> x instanceof net.minecraft.world.entity.monster.Blaze && x.isAlive())) {
				engste = Math.min(engste, e.distanceTo(p));
			}
			vor = d > 2.9 && engste > 2.4;
			zurueck = engste < 2.4;
		}
		// Nicht über eine Kante oder in Lava laufen, nur weil dahinter ein Gegner ist
		Vec3 hin = new Vec3(ziel.getX() - p.getX(), 0, ziel.getZ() - p.getZ());
		hin = hin.lengthSqr() < 1.0E-4 ? Vec3.ZERO : hin.normalize();
		boolean lohe = ziel instanceof net.minecraft.world.entity.monster.Blaze; // höchstens so tief, dass es nicht wehtut
		if (vor && HolBot.abgrund(p, hin, lohe ? 3 : sprungTiefe(p, ziel, d))) {
			vor = false;
			if (anDerKante(p, ziel)) {
				zurueck = true;
			}
		}
		if (zurueck && HolBot.abgrund(p, hin.scale(-1), lohe ? 3 : 4)) {
			zurueck = false;
		}
		mc.options.keyUp.setDown(vor);
		mc.options.keyDown.setDown(zurueck);
		// Kreisen nur in der Nähe; weiter weg im Zickzack, wenn das Ziel schießen kann
		boolean schiesst = ziel instanceof LivingEntity l && l.isUsingItem();
		boolean kreisen = ((nah && spieler) || (schiesst && d < 16)) && !p.isInWater(); // gegen Monster einfach gerade drauf
		if (!Schutz.ausweichen(mc, p)) { // Pfeil kommt: ausweichen geht vor
			mc.options.keyLeft.setDown(kreisen && links);
			mc.options.keyRight.setDown(kreisen && !links);
		}
		mc.options.keySprint.setDown(vor && p.getFoodData().getFoodLevel() > 6 && (d > 3.2 || spieler) && wTap == 0);
		// Hindernis oder Wasser: springen
		if (p.isInWater() || (vor && p.horizontalCollision && p.onGround() && Lage.stufeVor(p, hin))) {
			mc.options.keyJump.setDown(true);
		} else if (kritWarten == 0) {
			mc.options.keyJump.setDown(false);
		}
		Rand.weg(mc, p, ziel, d);
	}

	private static boolean blockenSinnvoll(LocalPlayer p, Entity ziel, double d, boolean bereit) {
		if (ziel instanceof Creeper c) {
			return c.getSwelling(1F) > 0.3F && d < 5;
		}
		if (ziel instanceof net.minecraft.world.entity.monster.Blaze && ziel.isOnFire() && d > 3) {
			return true; // Lohe brennt = gleich kommen Feuerbälle
		}
		if (ziel instanceof net.minecraft.world.entity.monster.EnderMan em && Endermen.boese(em) && d < 14 && (d > 3 || !bereit)) {
			return true; // er teleportiert heran und schlägt sofort zu: Schild oben lassen, nur zum Schlagen senken
		}
		if (ziel instanceof LivingEntity l && l.isUsingItem() && d > 4) {
			return true; // spannt den Bogen
		}
		// Gegen Monster im Nahkampf: zwischen den eigenen Schlägen blocken (Schild hoch, bis der nächste Schlag geht)
		if (ziel instanceof net.minecraft.world.entity.monster.Enemy && d < 3.2 && !bereit && p.getAttackStrengthScale(0.5F) < 0.7F) {
			return true;
		}
		// Gegen Spieler: zwischen den eigenen Schlägen blocken, wenn er nah ist (nicht immer, sonst sieht es nach Bot aus)
		return ziel instanceof Player && d < 3.5 && !bereit && p.getAttackStrengthScale(0.5F) < 0.6F && Mensch.chance(0.7);
	}

	/**
	 * Steht jemand Friedliches (Zombie-Piglin, Piglin, ruhiger Enderman, Dorfbewohner, Golem, Spieler …) so nah am Ziel, dass ihn der
	 * Rundumschlag des Schwerts mit träfe? Dann würde gleich die ganze Gruppe wütend.
	 */
	private static boolean friedlichNeben(LocalPlayer p, Entity ziel, double weit) {
		return !p.level().getEntities(p, ziel.getBoundingBox().inflate(weit, 0.8, weit), x -> x != ziel && x.isAlive() && (
				x instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin z && !z.isAggressive()
				|| x instanceof net.minecraft.world.entity.monster.piglin.Piglin pi && !pi.isAggressive()
				|| x instanceof net.minecraft.world.entity.monster.EnderMan em && !Endermen.boese(em)
				|| x instanceof net.minecraft.world.entity.npc.Npc || x instanceof net.minecraft.world.entity.animal.golem.AbstractGolem
				|| x instanceof net.minecraft.world.entity.NeutralMob && !(x instanceof net.minecraft.world.entity.monster.Enemy) || x instanceof Player)).isEmpty();
	}

	/** So lange nimmt er lieber die Axt (die schlägt nur einen). */
	private static int axtBis = -1;

	/** Beste Nahkampfwaffe in die Hand: Axt gegen Schilde, Streitkolben im Fallen, sonst das stärkste Schwert. */
	static void waffe(LocalPlayer p, Entity ziel) {
		waffeNehmen(p, ziel);
	}

	static void waffeNehmen(LocalPlayer p, Entity ziel) {
		Inventory inv = p.getInventory();
		boolean blockt = ziel instanceof Player s && s.isBlocking();
		int bester = -1;
		int besteWertung = -1;
		if (axtBis > p.tickCount + 200) {
			axtBis = -1;
		}
		if (friedlichNeben(p, ziel, 3)) {
			axtBis = p.tickCount + 60;
		}
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			ItemStack s = inv.getItem(i);
			int w = staerke(s);
			if (s.is(ItemTags.AXES) && blockt) {
				w += 100;
			}
			if (s.is(ItemTags.AXES) && w >= 30 && p.tickCount < axtBis) {
				w += 60;
			}
			if (s.is(Items.MACE) && p.fallDistance > 1.5) {
				w += 200;
			}
			if (w > besteWertung) {
				besteWertung = w;
				bester = i;
			}
		}
		if (bester >= 0 && besteWertung > 0) {
			HolBot.waehle(p, bester);
		} else {
			Griff.schnellNehmen(Minecraft.getInstance(), p, x -> staerke(x) > 0); // die Waffe steckt im großen Inventar
		}
	}

	private static int staerke(ItemStack s) {
		boolean schwert = s.is(ItemTags.SWORDS);
		boolean axt = s.is(ItemTags.AXES);
		if (!schwert && !axt && !s.is(Items.MACE)) {
			return s.is(ItemTags.PICKAXES) ? 6 : s.is(ItemTags.SHOVELS) ? 5 : 0; // besser als mit der Faust
		}
		if (s.is(Items.MACE)) {
			return 40;
		}
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		int stufe = id.startsWith("netherite") ? 6 : id.startsWith("diamond") ? 5 : id.startsWith("iron") ? 4
				: id.startsWith("copper") || id.startsWith("stone") ? 3 : id.startsWith("golden") ? 2 : 1;
		return stufe * 10 + (schwert ? 5 : 3); // Schwert schlägt schneller, darum vorn
	}

	/** Totem in die zweite Hand, wenn das Leben knapp wird (und dort kein Schild-Kampf läuft). */
	private static void totem(Minecraft mc, LocalPlayer p) {
		if (totemPause > 0) {
			totemPause--;
			return;
		}
		if (p.getHealth() > 10 || p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || !p.containerMenu.getCarried().isEmpty()
				|| p.containerMenu != p.inventoryMenu || HolBot.behaelterOffen(mc)) {
			return;
		}
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, i < 9 ? 36 + i : i, 40, ContainerInput.SWAP, p);
				totemPause = Mensch.ticks(6, 12);
				return;
			}
		}
	}

	private static boolean goldapfel(ItemStack s) {
		return s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE);
	}

	/** Bei wenig Leben einen Goldapfel essen, dabei rückwärts weg und seitlich ausweichen. */
	private static boolean essen(Minecraft mc, LocalPlayer p, Entity ziel) {
		boolean noetig = p.getHealth() <= 9 && !p.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION)
				&& p.getAbsorptionAmount() <= 0;
		if (!isst && (!noetig || !Werkbank.hat(p, BotKampf::goldapfel))) {
			return false;
		}
		if (!isst) {
			if (!HolBot.nimm(p, BotKampf::goldapfel)) {
				return true; // erst in die Hand holen
			}
			isst = true;
			aepfelVorher = p.getMainHandItem().getCount();
		}
		// Nur EINEN essen: sobald einer weg ist, loslassen (sonst isst man mit gedrückter Taste gleich den nächsten)
		if (!goldapfel(p.getMainHandItem()) || p.getMainHandItem().getCount() < aepfelVorher) {
			isst = false;
			mc.options.keyUse.setDown(false);
			return false;
		}
		mc.options.keyUse.setDown(true);
		mc.options.keyUp.setDown(false);
		mc.options.keySprint.setDown(false);
		mc.options.keyDown.setDown(true);
		mc.options.keyLeft.setDown(links);
		mc.options.keyRight.setDown(!links);
		if (--seiteWechsel <= 0) {
			links = !links;
			seiteWechsel = Mensch.ticks(6, 14);
		}
		Mensch.schauen(p, ziel.position().add(0, ziel.getBbHeight() * 0.6, 0), 10F);
		return true;
	}

	/** Bogen für Ziele weiter weg: voll spannen, Fallen und Bewegung des Ziels einrechnen, loslassen. */
	private static boolean bogen(Minecraft mc, LocalPlayer p, Entity ziel, double d) {
		boolean sinnvoll = d > 9 && d < 45 && p.hasLineOfSight(ziel) && Werkbank.hat(p, s -> s.is(Items.BOW))
				&& (p.getAbilities().instabuild || Werkbank.hat(p, s -> s.is(ItemTags.ARROWS)));
		if (!sinnvoll) {
			return false;
		}
		if (spannt && !p.getMainHandItem().is(Items.BOW)) {
			spannt = false; // Bogen ist nicht mehr in der Hand (z. B. nach dem Essen)
			mc.options.keyUse.setDown(false);
		}
		if (!spannt) {
			if (!HolBot.nimm(p, s -> s.is(Items.BOW))) {
				return true;
			}
			spannt = true;
		}
		mc.options.keyUp.setDown(false);
		mc.options.keySprint.setDown(false);
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		mc.options.keyDown.setDown(false);
		// Wohin zielen: Flugzeit grob schätzen und dort hin, wo das Ziel dann ist
		double flug = d / 2.6;
		Vec3 hin = ziel.position().add(0, ziel.getBbHeight() * 0.55, 0).add(ziel.getDeltaMovement().multiply(flug, 0, flug));
		Vec3 diff = hin.subtract(p.getEyePosition());
		double x = diff.horizontalDistance();
		double y = diff.y;
		double v = 3.0 * Math.pow(0.99, flug / 2);
		double g = 0.05;
		double wurzel = v * v * v * v - g * (g * x * x + 2 * y * v * v);
		if (wurzel < 0) {
			return false; // zu weit: lieber hinlaufen
		}
		float pitch = (float) -Math.toDegrees(Math.atan((v * v - Math.sqrt(wurzel)) / (g * x)));
		float yaw = (float) Math.toDegrees(Math.atan2(-diff.x, diff.z));
		boolean drauf = Mensch.drehen(p, yaw + (float) Mensch.zufall(-0.6, 0.6), pitch, 12F);
		mc.options.keyUse.setDown(true);
		if (p.isUsingItem() && p.getTicksUsingItem() >= Mensch.ticks(21, 26) && drauf) {
			mc.options.keyUse.setDown(false); // Pfeil los
			spannt = false;
		}
		return true;
	}
}
