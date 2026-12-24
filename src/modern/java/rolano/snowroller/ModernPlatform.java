package rolano.snowroller;

import org.bukkit.Location;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

final class ModernPlatform implements Platform {
    @Override public Interaction spawnCollider(Location position,float width) { return ProjectileCollider.spawn(position,width); }
    @Override public double liquidDistance(Location from,Location to) { return LiquidRay.distance(from,to); }
    @Override public EntityDamageByEntityEvent probe(Player actor,Entity target,Entity direct) {
        DamageSource source=DamageSource.builder(DamageType.THROWN)
            .withCausingEntity(actor).withDirectEntity(direct).build();
        return new EntityDamageByEntityEvent(direct instanceof Projectile?direct:actor,target,
            EntityDamageEvent.DamageCause.PROJECTILE,source,0);
    }
    @Override public void setupDisplay(Display display) { display.setTeleportDuration(1); }
}
