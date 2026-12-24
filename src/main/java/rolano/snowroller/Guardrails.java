package rolano.snowroller;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.file.FileConfiguration;

/** All calls are made from the server thread. No tokens or AI work run asynchronously. */
final class Guardrails {
    record Caps(int balls, int ballsEach, int visuals, int visualsEach, int inFlight,
                int spawnGap, int gatherColumns, int coverJobs, int coverColumns, int particles, int sounds) {
        static Caps read(FileConfiguration c) {
            return new Caps(n(c,"active-balls",80,1,160),n(c,"active-balls-per-player",3,1,12),
                n(c,"normal-visuals",96,0,192),n(c,"normal-visuals-per-player",5,0,16),
                n(c,"active-throws",24,1,64),n(c,"create-interval-ticks",8,1,100),
                n(c,"gather-columns-per-tick",24,1,48),n(c,"cover-queue",32,0,64),n(c,"cover-columns-per-tick",24,0,48),
                n(c,"particle-count-per-tick",420,0,960),n(c,"sounds-per-tick",24,0,64));
        }
        private static int n(FileConfiguration c,String path,int fallback,int low,int high) {
            return Compat.clamp(c.getInt("performance."+path,fallback),low,high);
        }
    }
    static final class Counts {
        private final Map<UUID,Integer> byOwner=new HashMap<>();
        private int total;
        boolean canReserve(UUID owner,int totalCap,int ownerCap) {
            return total<totalCap && byOwner.getOrDefault(owner,0)<ownerCap;
        }
        void add(UUID owner) { byOwner.merge(owner,1,Integer::sum); total++; }
        void remove(UUID owner) {
            Integer count=byOwner.get(owner);
            if(count==null) return;
            if(count==1) byOwner.remove(owner); else byOwner.put(owner,count-1);
            total--;
        }
        int total() { return total; }
        void clear() { byOwner.clear(); total=0; }
    }
    private int particles,sounds,gathers;
    void refill(Caps caps) { particles=caps.particles; sounds=caps.sounds; gathers=caps.gatherColumns; }
    int particles(int requested) {
        int granted=Compat.clamp(requested,0,particles);
        particles-=granted;
        return granted;
    }
    boolean gather() { if(gathers<=0) return false; gathers--; return true; }
    boolean sound() {
        if(sounds<=0) return false;
        sounds--; return true;
    }
}
