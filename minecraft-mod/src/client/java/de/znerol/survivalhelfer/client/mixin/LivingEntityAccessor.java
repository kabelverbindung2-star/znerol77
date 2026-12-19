package de.znerol.survivalhelfer.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Sprung ohne Pause: erlaubt, die Wartezeit zwischen zwei Sprüngen auf 0 zu setzen. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Accessor("noJumpDelay")
	void survivalhelfer$setNoJumpDelay(int ticks);
}
