package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Kampf-Hacks: Shield-Breaker, Auto-Totem, Kill-Aura, Trigger-Bot, Kritische Treffer.
 * Nur in der eigenen Welt und auf Servern aus der Liste "Mod-Server" (Erlaubt.hier).
 */
public final class Kampf {
	/** Kill-Aura: festes Ziel ("Nur ein Ziel"), Reaktionszeit, Wartezeit nach dem Aufladen. */
	private static LivingEntity auraZiel;
	private static int auraReaktion;
	private static int auraWarten = -1;

	private static int slotVorher = -1;
	private static int zurueckIn;
	private static int totemPause;
	private static LivingEntity letztesZiel;
	private static int zielZeit;
	private static int wTap;
	private static int alteVerletzung;
	private static int kristallPause;

	/** Wen du zuletzt gehauen hast (für Ziel-ESP), 3 Sekunden lang. */
	public static LivingEntity ziel() {
		return zielZeit > 0 ? letztesZiel : null;
	}

	private Kampf() {
	}

	/** Arbeitet gerade der Hol-Bot? (für die Mixins) */
	public static boolean botArbeitet() {
		return HolBot.aktiv();
	}

	/** Am Anfang jedes Ticks. */
	/** Seit wann die Angriffstaste gehalten wird (0 = gar nicht). */
	private static long haltenSeit;

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p != null && HelferState.maceHelfer && !Erlaubt.hier(mc) && Einstellungen.MACE_STATUS.an() && !p.onGround()
				&& p.tickCount % 20 == 0 && p.getMainHandItem().is(net.minecraft.world.item.Items.MACE)) {
			p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Mace-Helfer: aus – dieser Server ist nicht freigegeben (Rechts-Shift)")
					.withStyle(net.minecraft.ChatFormatting.GOLD));
		}
		if (p == null || mc.gui.screen() != null || !mc.options.keyAttack.isDown()) {
			haltenSeit = 0;
		} else if (haltenSeit == 0) {
			haltenSeit = System.currentTimeMillis();
		}
		if (p == null || mc.gameMode == null || !Erlaubt.hier(mc) || p.isSpectator() || !p.isAlive()) {
			slotVorher = -1;
			return;
		}
		if (HelferState.autoTotem) {
			autoTotem(mc, p);
		}
		axtZurueck(p);
		if (zielZeit > 0) {
			zielZeit--;
		}
		// W-Tap: nach einem Treffer kurz aufhören zu sprinten und gleich wieder anfangen (mehr Rückstoß beim nächsten Schlag)
		if (wTap > 0) {
			wTap--;
			p.setSprinting(wTap == 0 && mc.options.keyUp.isDown());
		}
		// Jump-Reset: im Moment des Treffers springen, dann fliegst du weniger weit weg
		if (HelferState.jumpReset && p.hurtTime > alteVerletzung && p.onGround() && mc.gui.screen() == null) {
			p.jumpFromGround();
		}
		alteVerletzung = p.hurtTime;
		if (HelferState.kristallAura && mc.gui.screen() == null) {
			kristallAura(mc, p);
		}
		if (mc.gui.screen() != null || p.isUsingItem()) {
			return;
		}
		if (HelferState.maceHelfer) {
			MaceHelfer.tick(mc, p);
		}
		if (HelferState.aimAssist) {
			zielen(mc, p);
		}
		boolean bereit = p.getAttackStrengthScale(0.5F) >= 0.95F;
		if (HelferState.schildBrecher && mc.hitResult instanceof EntityHitResult t && t.getEntity() instanceof Player g && g.isBlocking()) {
			axtNehmen(p); // dein eigener Klick trifft dann mit der Axt
		}
		if (HelferState.killAura && auraDarf(mc)) {
			auraZielen(mc, p); // auch während der Schlag lädt: zum Gegner drehen
		}
		if (!bereit) {
			auraWarten = -1;
			return;
		}
		if (HelferState.killAura && auraDarf(mc) && killAura(mc, p)) {
			return;
		}
		if (HelferState.triggerBot && mc.hitResult instanceof EntityHitResult t && t.getEntity() instanceof LivingEntity e && Ziele.passt("trigger_bot", p, e)) {
			angreifen(mc, p, e);
			return;
		}
		// Auto-Clicker: Linke Maustaste halten = jedes Mal hauen, sobald der Schlag aufgeladen ist
		if (HelferState.autoClicker && mc.options.keyAttack.isDown() && mc.hitResult instanceof EntityHitResult t
				&& t.getEntity() instanceof LivingEntity e && e != p && e.isAlive()) {
			angreifen(mc, p, e);
		}
	}

	/** Spieler-ESP: andere Spieler leuchten durch Wände. */
	public static boolean spielerLeuchten(Minecraft mc, Entity e) {
		return HelferState.spielerEsp && e instanceof Player && e != mc.player && Erlaubt.hier(mc);
	}

	/** Wird direkt vor jedem Schlag aufgerufen (auch vor deinem eigenen Linksklick). */
	public static void vorAngriff(Minecraft mc, Entity ziel) {
		LocalPlayer p = mc.player;
		if (p == null || !Erlaubt.hier(mc) || !(ziel instanceof LivingEntity)) {
			return;
		}
		if (ziel instanceof net.minecraft.world.entity.player.Player) {
			BasenSuche.kampf(); // eigener Schlag gegen einen Spieler: 20 s Kampf-Sperre fürs Ausloggen
		}
		if (HelferState.schildBrecher && ziel instanceof Player g && g.isBlocking()) {
			axtNehmen(p);
		} else if (HelferState.maceSwap && p.fallDistance > 1.5) {
			nehmen(p, Items.MACE); // Streitkolben: je tiefer du fällst, desto mehr Schaden
		}
		letztesZiel = (LivingEntity) ziel;
		zielZeit = 60;
		if (HelferState.wTap && p.isSprinting()) {
			wTap = 2;
		}
		if (HelferState.trefferPartikel) {
			mc.particleEngine.createTrackingEmitter(ziel, ParticleTypes.CRIT, 12);
			mc.particleEngine.createTrackingEmitter(ziel, ParticleTypes.ENCHANTED_HIT, 8);
		}
		if ((HelferState.kritisch || HelferState.botVoll) && mc.getConnection() != null && p.onGround() && !p.isInWater() && !p.isInLava()
				&& !p.onClimbable() && !p.isPassenger() && !p.isFallFlying()) {
			// Kurz "in der Luft" melden: Der Server zählt den Schlag dann als kritischen Treffer
			double x = p.getX(), y = p.getY(), z = p.getZ();
			mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y + 0.0625, z, false, p.horizontalCollision));
			mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, p.horizontalCollision));
		}
	}

	private static void angreifen(Minecraft mc, LocalPlayer p, Entity ziel) {
		vorAngriff(mc, ziel);
		mc.gameMode.attack(p, ziel);
		p.swing(InteractionHand.MAIN_HAND);
	}

	/** Spieler (nicht im Kreativ-/Zuschauermodus) und Monster, die man sieht und erreicht. */
	private static boolean gegner(LocalPlayer p, LivingEntity e) {
		if (e == p || !e.isAlive() || e instanceof ArmorStand || e.isInvulnerable()) {
			return false;
		}
		if (e instanceof Player s) {
			return !s.isCreative() && !s.isSpectator() && !Ziele.verbuendet(p, s);
		}
		return e instanceof Enemy;
	}

	/** Einstellung "Erst beim Halten": die Aura arbeitet nur, solange du die Angriffstaste schon lange genug hältst. */
	private static boolean auraDarf(Minecraft mc) {
		if (Einstellungen.AURA_HALTEN.wert() > 0 && (haltenSeit == 0 || System.currentTimeMillis() - haltenSeit <= Einstellungen.AURA_HALTEN.wert() * 100L)) {
			auraZiel = null;
			return false;
		}
		return true;
	}

	private static double auraWeite() {
		return Einstellungen.AURA_WEITE.wert() / 10.0;
	}

	/** Passt der Gegner zur Einstellung "Ziele" und ist er erreichbar? */
	private static boolean auraPasst(LocalPlayer p, LivingEntity l) {
		if (!Ziele.passt("kill_aura", p, l) || !p.hasLineOfSight(l)) {
			return false;
		}
		// Abstand bis zur Hitbox (so misst auch der Server)
		Vec3 auge = p.getEyePosition();
		return l.getBoundingBox().distanceToSqr(auge) <= auraWeite() * auraWeite();
	}

	/** Wählt das Ziel (oder bleibt beim alten) und dreht sich je nach "Menschlich" hin. */
	private static void auraZielen(Minecraft mc, LocalPlayer p) {
		if (auraZiel != null && (!auraPasst(p, auraZiel) || Einstellungen.AURA_EIN_ZIEL.wert() == 0)) {
			auraZiel = null;
		}
		if (auraZiel == null) {
			auraZiel = naechstesZiel(mc, p);
			int m = Einstellungen.AURA_MENSCH.wert();
			auraReaktion = m <= 1 ? 0 : m == 2 ? Mensch.ticks(3, 7) : Mensch.ticks(5, 11);
		}
		if (auraZiel == null) {
			return;
		}
		if (auraReaktion > 0) {
			auraReaktion--;
			return;
		}
		int m = Einstellungen.AURA_MENSCH.wert();
		if (m > 0) {
			// Auf den Körper zielen (nicht genau auf die Mitte), etwas vor die Bewegung
			Vec3 punkt = auraZiel.position().add(0, auraZiel.getBbHeight() * 0.6, 0).add(auraZiel.getDeltaMovement().scale(m >= 2 ? 1.5 : 0));
			Mensch.schauen(p, punkt, m == 1 ? 25F : m == 2 ? 14F : 9F);
		}
	}

	/** Haut das Ziel, wenn alles passt. true = gehauen (oder bewusst gewartet). */
	private static boolean killAura(Minecraft mc, LocalPlayer p) {
		if (auraZiel == null || auraReaktion > 0) {
			return false;
		}
		int m = Einstellungen.AURA_MENSCH.wert();
		if (m >= 2) {
			// Nur hauen, wenn der Gegner ungefähr im Blick ist
			Vec3 zu = auraZiel.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
			if (zu.dot(p.getViewVector(1.0F)) < Math.cos(Math.toRadians(m == 2 ? 30 : 18))) {
				return true;
			}
			// Nicht genau im ersten Tick nach dem Aufladen hauen
			if (auraWarten < 0) {
				auraWarten = m == 2 ? Mensch.ticks(0, 3) : Mensch.ticks(1, 6);
			}
			if (auraWarten-- > 0) {
				return true;
			}
			if (Mensch.chance(m == 2 ? 0.05 : 0.09)) {
				p.swing(InteractionHand.MAIN_HAND); // daneben geschlagen
				p.resetAttackStrengthTicker();
				return true;
			}
		}
		angreifen(mc, p, auraZiel);
		auraWarten = -1;
		if (!auraZiel.isAlive() || Einstellungen.AURA_EIN_ZIEL.wert() == 0) {
			auraZiel = null;
		}
		return true;
	}

	private static LivingEntity naechstesZiel(Minecraft mc, LocalPlayer p) {
		LivingEntity bestes = null;
		double besteDist = Double.MAX_VALUE;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && auraPasst(p, l)) {
				double d = p.distanceToSqr(l);
				// Spieler zuerst, dann das nächste Monster
				if (l instanceof Player) {
					d -= 100;
				}
				if (d < besteDist) {
					besteDist = d;
					bestes = l;
				}
			}
		}
		return bestes;
	}

	/**
	 * Aim-Assist: Gegner bis 6 Blöcke, die schon fast im Fadenkreuz sind, sanft anvisieren. Stärke 1–5: wie weit
	 * neben dem Fadenkreuz er noch hilft (15–43 Grad) und wie schnell er dreht. Liegt der Gegner weiter daneben: nichts.
	 */
	private static void zielen(Minecraft mc, LocalPlayer p) {
		int s = Einstellungen.AIM_STAERKE.wert();
		Vec3 blick = p.getViewVector(1.0F);
		LivingEntity bestes = null;
		double besterWinkel = Math.cos(Math.toRadians(8 + s * 7));
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && Ziele.passt("aim_assist", p, l) && p.distanceToSqr(l) < 36 && p.hasLineOfSight(l)) {
				Vec3 zu = l.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
				double c = zu.dot(blick);
				if (c > besterWinkel) {
					besterWinkel = c;
					bestes = l;
				}
			}
		}
		if (bestes != null) {
			Mensch.schauen(p, bestes.getBoundingBox().getCenter(), 0.5F + s);
		}
	}

	// ---------------------------------------------------------------- Shield-Breaker

	private static void axtNehmen(LocalPlayer p) {
		nehmen(p, s -> s.is(ItemTags.AXES));
	}

	private static void nehmen(LocalPlayer p, net.minecraft.world.item.Item item) {
		nehmen(p, s -> s.is(item));
	}

	/** Nimmt das passende Item aus der Leiste; nach kurzer Zeit geht es zurück zum alten Platz. */
	private static void nehmen(LocalPlayer p, java.util.function.Predicate<ItemStack> passt) {
		Inventory inv = p.getInventory();
		if (passt.test(inv.getItem(inv.getSelectedSlot()))) {
			zurueckIn = 10;
			return;
		}
		for (int i = 0; i < 9; i++) {
			if (passt.test(inv.getItem(i))) {
				if (slotVorher < 0) {
					slotVorher = inv.getSelectedSlot();
				}
				inv.setSelectedSlot(i);
				zurueckIn = 10;
				return;
			}
		}
	}

	private static void axtZurueck(LocalPlayer p) {
		if (slotVorher < 0 || --zurueckIn > 0) {
			return;
		}
		p.getInventory().setSelectedSlot(slotVorher);
		slotVorher = -1;
	}

	// ---------------------------------------------------------------- Crystal-Aura

	/** Zerstört End-Kristalle nahe Gegnern und setzt neue auf Obsidian/Bedrock neben sie. */
	/** Crystal-Aura: so viele Herzen Schaden darf sie dir höchstens machen, und ob sie auch auf Monster geht. */
	public static final Einstellungen.Zahl KRISTALL_SELBST = new Einstellungen.Zahl("kristall_selbst", 1, 10, 6);
	public static final Einstellungen.Zahl KRISTALL_MONSTER = new Einstellungen.Zahl("kristall_monster", 0, 1, 0);

	private static boolean vertragen(LocalPlayer p, float schaden) {
		return schaden <= KRISTALL_SELBST.wert() * 2 && schaden + 2 < p.getHealth() + p.getAbsorptionAmount();
	}

	/** Ungefährer Schaden, den ein Kristall an dieser Stelle macht (wie im Spiel gerechnet, mit Rüstung und Schutz). */
	private static float schaden(Vec3 knall, LivingEntity e) {
		double weit = Math.sqrt(e.distanceToSqr(knall)) / 12;
		if (weit >= 1) {
			return 0;
		}
		double w = (1 - weit) * net.minecraft.world.level.ServerExplosion.getSeenPercent(knall, e);
		float d = (float) ((w * w + w) / 2 * 7 * 12 + 1);
		float ruestung = e.getArmorValue();
		float haerte = (float) e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS);
		float schutz = Math.max(ruestung / 5, Math.min(20, ruestung - 4 * d / (haerte + 8)));
		if (e instanceof Player) { // Mobs trifft es unabhängig von der Schwierigkeit
			d = switch (e.level().getDifficulty()) {
				case PEACEFUL -> 0;
				case EASY -> Math.min(d / 2 + 1, d);
				case HARD -> d * 1.5F;
				default -> d;
			};
		}
		d *= 1 - Math.min(20, schutz) / 25;
		int zauber = 0;
		for (var teil : net.minecraft.world.entity.EquipmentSlot.values()) {
			if (!teil.isArmor()) {
				continue;
			}
			for (var z : net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentsForCrafting(e.getItemBySlot(teil)).entrySet()) {
				String name = z.getKey().getRegisteredName();
				zauber += name.endsWith(":protection") ? z.getIntValue() : name.endsWith(":blast_protection") ? z.getIntValue() * 2 : 0;
			}
		}
		d *= 1 - Math.min(20, zauber) / 25F;
		var widerstand = e.getEffect(net.minecraft.world.effect.MobEffects.RESISTANCE);
		return widerstand == null ? d : d * Math.max(0, 1 - (widerstand.getAmplifier() + 1) * 0.2F);
	}

	private static void kristallAura(Minecraft mc, LocalPlayer p) {
		if (kristallPause > 0) {
			kristallPause--;
			return;
		}
		LivingEntity gegner = null;
		double best = 12 * 12;
		for (Player s : mc.level.players()) {
			if (s != p && gegner(p, s) && p.distanceToSqr(s) < best) {
				best = p.distanceToSqr(s);
				gegner = s;
			}
		}
		if (gegner == null && KRISTALL_MONSTER.an()) {
			best = 7 * 7;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e instanceof net.minecraft.world.entity.monster.Enemy && e instanceof LivingEntity l && l.isAlive() && p.distanceToSqr(l) < best) {
					best = p.distanceToSqr(l);
					gegner = l;
				}
			}
		}
		if (gegner == null) {
			return;
		}
		// 1. Kristalle in Reichweite zerschlagen
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof EndCrystal k && p.distanceToSqr(k) < 4.5 * 4.5 && k.distanceToSqr(gegner) < 6 * 6 && p.hasLineOfSight(k)
					&& vertragen(p, schaden(k.position(), p))) {
				mc.gameMode.attack(p, k);
				p.swing(InteractionHand.MAIN_HAND);
				kristallPause = 2;
				return;
			}
		}
		// 2. Neuen Kristall setzen
		int slot = -1;
		Inventory inv = p.getInventory();
		for (int i = 0; i < 9; i++) {
			if (inv.getItem(i).is(Items.END_CRYSTAL)) {
				slot = i;
				break;
			}
		}
		if (slot < 0) {
			return;
		}
		BlockPos bester = null;
		float meister = 4; // weniger lohnt sich nicht
		for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-4, -3, -4), p.blockPosition().offset(4, 2, 4))) {
			var b = mc.level.getBlockState(pos).getBlock();
			if ((b != Blocks.OBSIDIAN && b != Blocks.BEDROCK) || !mc.level.getBlockState(pos.above()).isAir()
					|| p.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > 4.5 * 4.5) {
				continue;
			}
			AABB platz = new AABB(pos.above()).expandTowards(0, 1, 0);
			if (!mc.level.getEntities((Entity) null, platz, e -> !(e instanceof EndCrystal)).isEmpty()) {
				continue;
			}
			Vec3 knall = Vec3.atBottomCenterOf(pos.above());
			if (knall.distanceToSqr(gegner.position()) > 6 * 6) {
				continue;
			}
			float d = schaden(knall, gegner);
			if (d > meister && vertragen(p, schaden(knall, p))) {
				meister = d;
				bester = pos.immutable();
			}
		}
		if (bester == null) {
			return;
		}
		int vorher = inv.getSelectedSlot();
		inv.setSelectedSlot(slot);
		mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(bester).add(0, 0.5, 0), Direction.UP, bester, false));
		p.swing(InteractionHand.MAIN_HAND);
		inv.setSelectedSlot(vorher);
		kristallPause = 3;
	}

	// ---------------------------------------------------------------- Auto-Totem

	private static void autoTotem(Minecraft mc, LocalPlayer p) {
		if (totemPause > 0) {
			totemPause--;
			return;
		}
		if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || !p.containerMenu.getCarried().isEmpty()
				|| p.containerMenu != p.inventoryMenu) {
			return;
		}
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
				int slot = i < 9 ? 36 + i : i; // Platz im Inventar-Fenster
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, slot, 40, ContainerInput.SWAP, p);
				totemPause = 4;
				return;
			}
		}
	}
}
