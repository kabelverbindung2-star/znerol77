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
}
