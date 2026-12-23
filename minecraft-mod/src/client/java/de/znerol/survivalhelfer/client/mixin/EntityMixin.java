package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Farben für Mob-ESP und Item-ESP: Monster rot, Spieler blau, andere Tiere grün, Items gelb.
 * Gilt nur für das, was du siehst (nur auf deinem Rechner, nicht im Server-Teil).
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
	@Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$farbe(CallbackInfoReturnable<Integer> cir) {
		Entity self = (Entity) (Object) this;
		int treffer = self.level().isClientSide() ? de.znerol.survivalhelfer.client.Flugbahn.leuchtet(self) : 0;
		if (treffer != 0) {
			cir.setReturnValue(treffer & 0xFFFFFF);
			return;
		}
		if (!self.level().isClientSide() || self.getTeam() != null) {
			return;
		}
		if (HelferState.mobEsp && self instanceof LivingEntity) {
			if (self instanceof Enemy) {
				cir.setReturnValue(0xFF5555);
			} else if (self instanceof Player) {
				cir.setReturnValue(0x55AAFF);
			} else {
				cir.setReturnValue(0x55FF55);
			}
		} else if (HelferState.itemEsp && self instanceof ItemEntity) {
			cir.setReturnValue(de.znerol.survivalhelfer.client.Extras.seltenheitsFarbe(((ItemEntity) self).getItem()));
		}
	}
}
