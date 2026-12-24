package rolano.snowroller;

import org.bukkit.Particle;
import org.bukkit.potion.PotionEffectType;

/** Java 17 and Bukkit registry-name compatibility. Resolve constants only once. */
final class Compat {
    private Compat() {}
    static final Particle BLOCK_PARTICLE=constant(Particle.class,"BLOCK","BLOCK_CRACK");
    static final PotionEffectType SLOWNESS=constant(PotionEffectType.class,"SLOWNESS","SLOW");
    private static <T> T constant(Class<T> type,String... names) {
        for(String name:names) try { return type.cast(type.getField(name).get(null)); }
        catch(ReflectiveOperationException ignored) {}
        throw new IllegalStateException("Missing compatible Bukkit constant for "+type.getName());
    }
    static int clamp(int value,int min,int max) { return Math.max(min,Math.min(max,value)); }
    static float clamp(float value,float min,float max) { return Math.max(min,Math.min(max,value)); }
    static double clamp(double value,double min,double max) { return Math.max(min,Math.min(max,value)); }
}
