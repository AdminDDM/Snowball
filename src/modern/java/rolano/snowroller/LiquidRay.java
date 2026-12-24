package rolano.snowroller;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Location;
import org.bukkit.craftbukkit.CraftWorld;

final class LiquidRay {
    private LiquidRay() {}
    private record Segment(ServerLevel world,Vec3 from,Vec3 to) {}

    /** Caller checks that all crossed chunks are loaded. Only water/lava shapes stop this ray. */
    static double distance(Location from,Location to) {
        ServerLevel level=((CraftWorld)from.getWorld()).getHandle();
        Vec3 start=new Vec3(from.getX(),from.getY(),from.getZ());
        Vec3 finish=new Vec3(to.getX(),to.getY(),to.getZ());
        if(start.distanceToSqr(finish)<1e-14) return Double.POSITIVE_INFINITY;
        Vec3 hit=BlockGetter.traverseBlocks(start,finish,new Segment(level,start,finish),LiquidRay::at,segment->null);
        return hit==null?Double.POSITIVE_INFINITY:hit.distanceTo(start);
    }

    private static Vec3 at(Segment ray,BlockPos pos) {
        var fluid=ray.world.getFluidState(pos);
        if(!fluid.is(FluidTags.WATER) && !fluid.is(FluidTags.LAVA)) return null;
        var hit=fluid.getShape(ray.world,pos).clip(ray.from,ray.to,pos);
        return hit==null?null:hit.getLocation();
    }
}
