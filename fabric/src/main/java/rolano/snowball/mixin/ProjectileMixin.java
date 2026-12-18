package rolano.snowball.mixin;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rolano.snowball.SnowballMod;
@Mixin(Projectile.class)
abstract class ProjectileMixin {
    @Inject(method="onHit",at=@At("HEAD"),cancellable=true)
    private void snowball$onHit(HitResult result,CallbackInfo ci) {
        if(SnowballMod.projectileHit((Projectile)(Object)this,result)) ci.cancel();
    }
}
