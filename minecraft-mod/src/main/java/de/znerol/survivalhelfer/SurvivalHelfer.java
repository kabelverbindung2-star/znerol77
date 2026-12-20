package de.znerol.survivalhelfer;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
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
		// Beim Start einmal aufräumen: Falls die Welt beim letzten Mal mit Fliegen oder Hell
		// verlassen wurde (z. B. nach einem Absturz), ist das noch im Spieler gespeichert.
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			flyGesetzt = !server.isDedicatedServer();
			hellGesetzt = !server.isDedicatedServer();
		});
		// Beim Verlassen der Welt alles zurücksetzen, damit nichts davon gespeichert wird.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			// Lesepult vom Auto-Bibliothekar auf jeden Fall wieder hinstellen
			AutoBibliothekar.stoppen(server, null);
			if (!server.isDedicatedServer() && HelferState.host != null) {
				ServerPlayer player = server.getPlayerList().getPlayer(HelferState.host);
				if (player != null) {
					flugZuruecksetzen(player);
					eigeneNachtsichtEntfernen(player);
				}
			}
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

		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (HelferState.abbau3x3 && !imFlaechenAbbau
					&& player instanceof ServerPlayer serverPlayer
					&& serverPlayer.getUUID().equals(HelferState.host)) {
				flaecheAbbauen(serverPlayer, pos);
			}
		});

		LOGGER.info("Survival-Helfer geladen");
	}

	private static boolean imFlaechenAbbau;

	/**
	 * 3x3-Abbau: baut die 8 Blöcke um den abgebauten Block mit ab, quer zur Blickrichtung.
	 * Nur Blöcke, für die dein Werkzeug passt (Spitzhacke: Stein und Erze, Schaufel: Erde ...).
	 * Truhen, Öfen und andere Blöcke mit Inhalt werden nie mit abgebaut.
	 */
	private static void flaecheAbbauen(ServerPlayer player, BlockPos mitte) {
		float pitch = player.getXRot();
		Direction.Axis achse;
		if (pitch > 50 || pitch < -50) {
			achse = Direction.Axis.Y;
		} else {
			achse = player.getDirection().getAxis();
		}

		imFlaechenAbbau = true;
		try {
			for (int a = -1; a <= 1; a++) {
				for (int b = -1; b <= 1; b++) {
					if (a == 0 && b == 0) {
						continue;
					}
					BlockPos pos = switch (achse) {
						case Y -> mitte.offset(a, 0, b);
						case Z -> mitte.offset(a, b, 0);
						case X -> mitte.offset(0, a, b);
					};
					ItemStack werkzeug = player.getMainHandItem();
					if (werkzeug.isEmpty()) {
						return;
					}
					BlockState state = player.level().getBlockState(pos);
					if (state.isAir()
							|| player.level().getBlockEntity(pos) != null
							|| state.getDestroySpeed(player.level(), pos) < 0
							|| werkzeug.getDestroySpeed(state) <= 1.0F
							|| !player.hasCorrectToolForDrops(state)) {
						continue;
					}
					player.gameMode.destroyBlock(pos);
				}
			}
		} finally {
			imFlaechenAbbau = false;
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.isDedicatedServer()) {
			return;
		}
		AutoBibliothekar.tick(server);
		if (HelferState.host == null) {
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(HelferState.host);
		if (player == null) {
			return;
		}

		// Fliegen
		Abilities abilities = player.getAbilities();
		if (HelferState.fly) {
			if (!abilities.mayfly) {
				abilities.mayfly = true;
				player.onUpdateAbilities();
			}
			flyGesetzt = true;
		} else if (flyGesetzt) {
			flugZuruecksetzen(player);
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
			eigeneNachtsichtEntfernen(player);
			hellGesetzt = false;
		}
	}

	private static void flugZuruecksetzen(ServerPlayer player) {
		Abilities abilities = player.getAbilities();
		if (!player.isCreative() && !player.isSpectator() && abilities.mayfly) {
			abilities.mayfly = false;
			abilities.flying = false;
			player.onUpdateAbilities();
		}
	}

	/** Nur unsere eigene Nachtsicht (unendlich, ohne Partikel, ohne Symbol) entfernen, nicht die von einem Trank. */
	private static void eigeneNachtsichtEntfernen(ServerPlayer player) {
		MobEffectInstance nachtsicht = player.getEffect(MobEffects.NIGHT_VISION);
		if (nachtsicht != null && nachtsicht.isInfiniteDuration() && !nachtsicht.isVisible() && !nachtsicht.showIcon()) {
			player.removeEffect(MobEffects.NIGHT_VISION);
		}
	}
}
