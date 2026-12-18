package rolano.snowball.mixin;
import net.minecraft.world.entity.Interaction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(Interaction.class)
public interface InteractionAccess {
    @Invoker("setWidth") void snowball$width(float value);
    @Invoker("setHeight") void snowball$height(float value);
    @Invoker("setResponse") void snowball$response(boolean value);
}
