package rolano.snowroller;

import java.util.Set;
import org.bukkit.configuration.file.FileConfiguration;

record Options(boolean enabled, Set<String> worlds, boolean normal, double normalSize, double knock, double lift,
               boolean rolling, boolean consumeItem, double start, double max, double growth, boolean consumeLayers,
               int layers, double wideAt, double reach, double push, double nudge, int limit, int idle,
               double carryHeight, double speed, double gravity, int flight, int slow, int minSlow, int maxSlow,
               double bigKnock, double bigLift, double maxKnockMultiplier, double damage, boolean players, boolean mobs, boolean respectPvp,
               boolean particles, int count, int extra, boolean sounds, float volume,
               boolean snowCover, double coverMinSize, double coverRadius, int coverLayers, int centerLayers,
               boolean thickenExisting, boolean breakOnHit, boolean putDown, boolean stack, int stackLimit, boolean breakOnProjectile, boolean breakOnLiquid,
               boolean decorate, int decoPerBall, int decoDisplays) {
    static Options load(FileConfiguration c) {
        double start = d(c,"rolling.initial-size",.38,.22,1.9);
        int min = i(c,"throw.min-slowness-level",1,1,6);
        int edge=i(c,"snow-cover.layers",1,1,8);
        return new Options(c.getBoolean("enabled"),Set.copyOf(c.getStringList("worlds")),
                c.getBoolean("normal.enabled"),d(c,"normal.size",.26,.08,1.4),
                d(c,"normal.knockback-horizontal",.69,0,2.4), d(c,"normal.knockback-up",.2,0,1.0),
                c.getBoolean("rolling.enabled"),c.getBoolean("rolling.consume-item"),start,
                d(c,"rolling.max-size",2.4,start,4.0),d(c,"rolling.growth-per-layer",.055,.005,.5),
                c.getBoolean("rolling.consume-snow-layers"),i(c,"rolling.layers-per-block",1,1,8),
                d(c,"rolling.wide-at-size",1.08,.5,4),d(c,"rolling.push-extra-range",.06,0,.7),
                d(c,"rolling.push-speed",.14,.02,.30),d(c,"rolling.player-nudge",.07,0,.25),
                i(c,"rolling.max-active-per-world",80,1,240),20*i(c,"rolling.despawn-seconds",300,10,3600),
                d(c,"carry.height",.24,0,1),d(c,"throw.speed",1.12,.25,2.4),d(c,"throw.gravity",.057,.01,.18),
                20*i(c,"throw.lifetime-seconds",12,2,30),20*i(c,"throw.slowness-seconds",3,1,30),min,
                i(c,"throw.max-slowness-level",5,min,6),d(c,"throw.knockback-horizontal",.34,0,2),
                d(c,"throw.knockback-up",.12,0,1),d(c,"throw.max-knockback-multiplier",3.2,1,6),
                d(c,"throw.damage",1,0,40),c.getBoolean("throw.affect-players"),c.getBoolean("throw.affect-mobs"),
                c.getBoolean("throw.respect-world-pvp"),c.getBoolean("effects.particles"),
                i(c,"effects.base-count",26,0,100),i(c,"effects.extra-count-per-block",28,0,75),
                c.getBoolean("effects.sounds"),(float)d(c,"effects.sound-volume",.78,0,2),
                c.getBoolean("snow-cover.enabled"),d(c,"snow-cover.min-size",.9,.22,4),
                d(c,"snow-cover.radius",2,0,6),edge,i(c,"snow-cover.center-layers",3,edge,8),
                c.getBoolean("snow-cover.thicken-existing",true),c.getBoolean("rolling.break-on-hit",true),c.getBoolean("carry.put-down",true),
                c.getBoolean("stacking.enabled",true),i(c,"stacking.max-height",3,2,8),c.getBoolean("rolling.break-on-projectile",true),
                c.getBoolean("throw.break-on-liquid",true),
                c.getBoolean("decorations.enabled",true),i(c,"decorations.max-per-ball",12,0,32),
                i(c,"decorations.max-displays",192,0,512));
    }
    boolean in(String world) { return enabled && (worlds.isEmpty() || worlds.contains(world)); }
    int level(double diameter) {
        return minSlow + (int)Math.round((maxSlow-minSlow)*progress(diameter));
    }
    double knockMultiplier(double diameter) { return 1+(maxKnockMultiplier-1)*progress(diameter); }
    private double progress(double diameter) {
        return Compat.clamp((diameter-start)/Math.max(.001,max-start),0,1);
    }
    private static double d(FileConfiguration c,String path,double f,double low,double high) {
        double v=c.getDouble(path,f);
        return Compat.clamp(Double.isFinite(v)?v:f,low,high);
    }
    private static int i(FileConfiguration c,String path,int f,int low,int high) {
        return Compat.clamp(c.getInt(path,f),low,high);
    }
}
