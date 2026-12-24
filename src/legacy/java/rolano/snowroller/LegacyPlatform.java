package rolano.snowroller;

import net.minecraft.core.BlockPosition;
import net.minecraft.server.level.WorldServer;
import net.minecraft.tags.TagsFluid;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.IBlockAccess;
import net.minecraft.world.phys.Vec3D;
import org.bukkit.Location;
import org.bukkit.craftbukkit.v1_20_R1.CraftWorld;
import org.bukkit.entity.*;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

/** Paper 1.20.1's Spigot-mapped runtime. The names come from its own reobf mapping. */
final class LegacyPlatform implements Platform {
    private static final class Collider extends net.minecraft.world.entity.Interaction {
        Collider(WorldServer level) { super(EntityTypes.ab,level); }
        @Override public boolean bn() { return p() && bs(); } // canBeHitByProjectile, getResponse, isAlive
    }

    @Override public Interaction spawnCollider(Location pos,float width) {
        WorldServer level=((CraftWorld)pos.getWorld()).getHandle();
        Collider hit=new Collider(level);
        hit.e(pos.getX(),pos.getY(),pos.getZ()); // setPos
        hit.a(width); // setWidth
        hit.s(width); // setHeight
        hit.a(true); // setResponse
        Interaction wrapper=(Interaction)hit.getBukkitEntity();
        wrapper.setPersistent(false);
        return level.addFreshEntity(hit,CreatureSpawnEvent.SpawnReason.CUSTOM)?wrapper:null;
    }

    private record Segment(WorldServer world,Vec3D from,Vec3D to) {}
    @Override public double liquidDistance(Location from,Location to) {
        WorldServer level=((CraftWorld)from.getWorld()).getHandle();
        Vec3D start=new Vec3D(from.getX(),from.getY(),from.getZ());
        Vec3D finish=new Vec3D(to.getX(),to.getY(),to.getZ());
        if(start.g(finish)<1e-14) return Double.POSITIVE_INFINITY; // distanceToSqr
        Vec3D hit=IBlockAccess.a(start,finish,new Segment(level,start,finish),LegacyPlatform::at,segment->null);
        return hit==null?Double.POSITIVE_INFINITY:hit.f(start); // distanceTo
    }
    private static Vec3D at(Segment ray,BlockPosition pos) {
        var fluid=ray.world.b_(pos); // getFluidState
        if(!fluid.a(TagsFluid.a) && !fluid.a(TagsFluid.b)) return null;
        var hit=fluid.d(ray.world,pos).a(ray.from,ray.to,pos); // getShape, clip
        return hit==null?null:hit.e(); // getLocation
    }
    @Override public EntityDamageByEntityEvent probe(Player actor,Entity target,Entity direct) {
        // DamageSource is not part of the 1.20.1 Bukkit API.
        return new EntityDamageByEntityEvent(direct instanceof Projectile?direct:actor,target,
            EntityDamageEvent.DamageCause.PROJECTILE,0);
    }
    @Override public void setupDisplay(Display display) {
        // 1.20.1 has no teleport-duration field. The common transformation interpolation
        // is still set to one tick, and position updates use native entity teleportation.
    }
}
