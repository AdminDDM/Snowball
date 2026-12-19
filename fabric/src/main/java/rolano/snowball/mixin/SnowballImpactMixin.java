package rolano.snowball.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rolano.snowball.SnowballMod;

@Mixin(Snowball.class)
abstract class SnowballImpactMixin {
    @Unique private boolean snowball$hideVanillaBurst;

    @Inject(method="onHit",at=@At("HEAD"))
    private void snowball$beforeHit(HitResult hit,CallbackInfo ci) {
        // Snapshot before ProjectileMixin retires the display and restores the original stack.
        snowball$hideVanillaBurst=SnowballMod.hasSmallVisual((Snowball)(Object)this);
    }

    @Redirect(method="onHit",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/Level;broadcastEntityEvent(Lnet/minecraft/world/entity/Entity;B)V"))
    private void snowball$broadcastImpact(Level world,Entity projectile,byte event) {
        // Clients may still have the invisible air-model stack when event 3 arrives.
        // For rendered cubes the engine already sends its own snow particles.
        if(!snowball$hideVanillaBurst || event!=3) world.broadcastEntityEvent(projectile,event);
    }
}
