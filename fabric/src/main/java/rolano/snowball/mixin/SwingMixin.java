package rolano.snowball.mixin;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rolano.snowball.SnowballMod;
@Mixin(ServerGamePacketListenerImpl.class)
abstract class SwingMixin {
    @Shadow public ServerPlayer player;
    @Inject(method="handleAnimate",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;swing(Lnet/minecraft/world/InteractionHand;)V"))
    private void snowball$onAirAttack(ServerboundSwingPacket packet,CallbackInfo ci) {
        SnowballMod.swing(player,packet.getHand());
    }
}
