package rolano.snowroller;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/** Isolates server internals and APIs that were added after 1.20.1. */
interface Platform {
    Interaction spawnCollider(Location position,float width);
    double liquidDistance(Location from,Location to);
    EntityDamageByEntityEvent probe(Player actor,Entity target,Entity direct);
    void setupDisplay(Display display);

    static Platform load() {
        String version=Bukkit.getMinecraftVersion();
        String implementation=version.equals("1.20.1")?"LegacyPlatform":"ModernPlatform";
        try {
            return (Platform)Class.forName("rolano.snowroller."+implementation)
                .getDeclaredConstructor().newInstance();
        } catch(ReflectiveOperationException e) {
            throw new IllegalStateException("Snowball cannot initialize its native bridge for "+version,e);
        }
    }
}
