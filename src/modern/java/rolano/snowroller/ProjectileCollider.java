package rolano.snowroller;

import net.minecraft.server.level.ServerLevel;
import org.bukkit.craftbukkit.entity.CraftEntityType;
import org.bukkit.Location;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.entity.CreatureSpawnEvent;

/** Paper 26.2 interaction entity with native projectile collision while grounded. */
final class ProjectileCollider extends net.minecraft.world.entity.Interaction {
    private ProjectileCollider(ServerLevel level) { super(CraftEntityType.bukkitToMinecraft(org.bukkit.entity.EntityType.INTERACTION),level); }

    @Override public boolean canBeHitByProjectile() {
        return getResponse() && isAlive();
    }

    static org.bukkit.entity.Interaction spawn(Location pos,float width) {
        ServerLevel level=((CraftWorld)pos.getWorld()).getHandle();
        ProjectileCollider hit=new ProjectileCollider(level);
        hit.setPos(pos.getX(),pos.getY(),pos.getZ());
        hit.setWidth(width);
        hit.setHeight(width);
        hit.setResponse(true);
        org.bukkit.entity.Interaction wrapper=(org.bukkit.entity.Interaction)hit.getBukkitEntity();
        wrapper.setPersistent(false);
        return level.addFreshEntity(hit,CreatureSpawnEvent.SpawnReason.CUSTOM)?wrapper:null;
    }
}
