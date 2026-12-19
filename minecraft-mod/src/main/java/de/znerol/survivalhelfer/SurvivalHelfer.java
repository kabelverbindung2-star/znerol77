package de.znerol.survivalhelfer;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Abilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Der Teil, der im eingebauten Server deiner eigenen Welt läuft:
 * Fliegen, Helligkeit (Nachtsicht) und kein Fallschaden.
 * Auf einem echten (dedizierten) Server macht er absichtlich nichts.
 */
public class SurvivalHelfer implements ModInitializer {
	public static final String MOD_ID = "survivalhelfer";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static boolean flyGesetzt;
	private static boolean hellGesetzt;

	@Override
	public void onInitialize() {
		ServerTickEvents.END_SERVER_TICK.register(SurvivalHelfer::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			flyGesetzt = false;
			hellGesetzt = false;
		});

		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (HelferState.noFall
					&& source.is(DamageTypeTags.IS_FALL)
					&& entity instanceof ServerPlayer player
					&& player.getUUID().equals(HelferState.host)) {
				return false;
			}
			return true;
		});

		LOGGER.info("Survival-Helfer geladen");
	}

	private static void tick(MinecraftServer server) {
		if (server.isDedicatedServer() || HelferState.host == null) {
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(HelferState.host);
		if (player == null) {
			return;
		}

		// Fliegen
		Abilities abilities = player.getAbilities();
		boolean darfSowiesoFliegen = player.isCreative() || player.isSpectator();
		if (HelferState.fly) {
			if (!abilities.mayfly) {
				abilities.mayfly = true;
				player.onUpdateAbilities();
			}
			flyGesetzt = true;
		} else if (flyGesetzt) {
			if (!darfSowiesoFliegen) {
				abilities.mayfly = false;
				abilities.flying = false;
				player.onUpdateAbilities();
			}
			flyGesetzt = false;
		}

		// Helligkeit: unendliche Nachtsicht ohne Partikel und ohne Symbol.
		// X-Ray schaltet sie mit ein, damit man die Erze im Dunkeln sieht.
		boolean hellGewuenscht = HelferState.fullbright || HelferState.xray;
		MobEffectInstance nachtsicht = player.getEffect(MobEffects.NIGHT_VISION);
		if (hellGewuenscht) {
			if (nachtsicht == null) {
				player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,
						MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
			}
			hellGesetzt = true;
		} else if (hellGesetzt) {
			// Nur unsere eigene (unendliche) Nachtsicht entfernen, nicht die von einem Trank.
			if (nachtsicht != null && nachtsicht.isInfiniteDuration()) {
				player.removeEffect(MobEffects.NIGHT_VISION);
			}
			hellGesetzt = false;
		}
	}
}
