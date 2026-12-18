package rolano.snowball.mixin;
import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(Display.class)
public interface DisplayAccess {
    @Invoker("setTransformation") void snowball$transform(Transformation value);
    @Invoker("setTransformationInterpolationDelay") void snowball$delay(int value);
    @Invoker("setTransformationInterpolationDuration") void snowball$interpolate(int value);
    @Invoker("setPosRotInterpolationDuration") void snowball$teleport(int value);
    @Invoker("setWidth") void snowball$width(float value);
    @Invoker("setHeight") void snowball$height(float value);
}
