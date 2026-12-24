package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import de.znerol.survivalhelfer.client.PvpOptik;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keine Explosionen: Rauch und Blitz weglassen. Ton, Schaden und Rückstoß bleiben. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@WrapWithCondition(method = "handleExplosion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
	private boolean survivalhelfer$keinBlitz(ClientLevel welt, ParticleOptions art, double x, double y, double z, double dx, double dy, double dz,
			@Local(argsOnly = true) ClientboundExplodePacket paket) {
		return !PvpOptik.ohneExplosion(paket.radius());
	}

	@WrapWithCondition(method = "handleExplosion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;trackExplosionEffects(Lnet/minecraft/world/phys/Vec3;FILnet/minecraft/util/random/WeightedList;)V"))
	private boolean survivalhelfer$keinRauch(ClientLevel welt, Vec3 mitte, float radius, int bloecke, WeightedList<ExplosionParticleInfo> teilchen) {
		return !PvpOptik.ohneExplosion(radius);
	}

	/** Kein Rückstoß: Der Stoß vom Treffer kommt nur zum Teil oder gar nicht an. */
	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "handleSetEntityMotion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
	private void survivalhelfer$stoss(net.minecraft.world.entity.Entity wer, Vec3 stoss,
			com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
		double f = wer == net.minecraft.client.Minecraft.getInstance().player ? de.znerol.survivalhelfer.client.Bewegung.stoss() : 1;
		original.call(wer, f == 1 ? stoss : wer.getDeltaMovement().lerp(stoss, f));
	}

	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "handleExplosion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;playerKnockback()Ljava/util/Optional;"))
	private java.util.Optional<Vec3> survivalhelfer$druck(java.util.Optional<Vec3> original) {
		double f = de.znerol.survivalhelfer.client.Bewegung.stoss();
		return f == 1 ? original : original.map(v -> v.scale(f));
	}
}
