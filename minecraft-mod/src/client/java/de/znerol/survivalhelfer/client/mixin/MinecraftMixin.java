package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mob-ESP und Item-ESP: Mobs und Items leuchten mit einem Umriss, den man durch Wände sieht. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$leuchten(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		Minecraft mc = (Minecraft) (Object) this;
		if (mc.getSingleplayerServer() == null || entity == mc.player) {
			return;
		}
		if (HelferState.mobEsp && entity instanceof LivingEntity && !(entity instanceof ArmorStand)) {
			cir.setReturnValue(true);
		} else if (HelferState.itemEsp && entity instanceof ItemEntity) {
			cir.setReturnValue(true);
		}
	}
}
