package qa;
import java.lang.reflect.*;import java.nio.file.*;import java.util.*;
import org.bukkit.*;import org.bukkit.block.BlockFace;import org.bukkit.block.data.type.Snow;
import org.bukkit.entity.*;import org.bukkit.event.*;import org.bukkit.event.block.Action;import org.bukkit.event.player.*;
import org.bukkit.inventory.*;import org.bukkit.plugin.java.JavaPlugin;import org.bukkit.util.Vector;

public final class VisualQA extends JavaPlugin {
    private JavaPlugin plugin;private World w;private Player actor,viewer;private Map<UUID,Object> balls;
    private Object root,mid,top;private boolean started;private static final double Y=100;
    @Override public void onEnable(){plugin=(JavaPlugin)Bukkit.getPluginManager().getPlugin("Snowball");
        Bukkit.getScheduler().runTaskTimer(this,()->{if(started)return;actor=Bukkit.getPlayerExact("SnowActor");viewer=Bukkit.getPlayerExact("SnowVisual");if(actor!=null&&viewer!=null){started=true;later(100,this::start);}},20,20);}
    void later(long n,Runnable r){Bukkit.getScheduler().runTaskLater(this,()->{try{r.run();}catch(Throwable e){getLogger().severe("VISUAL_FAIL "+e);e.printStackTrace();}},n);}
    static Object f(Object o,String n){try{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}catch(Exception e){throw new RuntimeException(e);}}
    static Location base(Object b){return (Location)f(b,"base");}
    static Interaction hit(Object b){return (Interaction)f(b,"hitbox");}
    static double size(Object b){return ((Number)f(b,"size")).doubleValue();}
    void tp(Player p,double x,double y,double z,float yaw,float pitch){p.teleport(new Location(w,x,y,z,yaw,pitch));p.setVelocity(new Vector());}
    void look(Player p,double x,double y,double z,double tx,double ty,double tz){
        double dx=tx-x,dz=tz-z,dy=ty-(y+p.getEyeHeight());tp(p,x,y,z,(float)Math.toDegrees(Math.atan2(-dx,dz)),(float)Math.toDegrees(Math.atan2(-dy,Math.hypot(dx,dz))));
    }
    void item(Material mat){actor.getInventory().setItemInMainHand(new ItemStack(mat,8));}
    void event(Event e){Bukkit.getPluginManager().callEvent(e);}
    Object create(int x,int z){
        Snow snow=(Snow)Material.SNOW.createBlockData();snow.setLayers(1);w.getBlockAt(x,100,z).setBlockData(snow,false);
        item(Material.SNOWBALL);tp(actor,x-2,100,z+.5f,-90,20);
        event(new PlayerInteractEvent(actor,Action.RIGHT_CLICK_BLOCK,actor.getInventory().getItemInMainHand(),w.getBlockAt(x,100,z),BlockFace.UP,EquipmentSlot.HAND));
        return balls.values().stream().min(Comparator.comparingDouble(b->base(b).distanceSquared(new Location(w,x+.5,100,z+.5)))).orElseThrow();
    }
    void pickup(Object b){item(Material.AIR);Location l=base(b);tp(actor,l.getX()-2.1,100,l.getZ(),-90,0);event(new PlayerInteractEntityEvent(actor,hit(b),EquipmentSlot.HAND));}
    void stack(Object b,Object support,Runnable after){pickup(b);later(3,()->{Location l=base(support);tp(actor,l.getX()-2.1,100,l.getZ(),-90,0);event(new PlayerInteractEntityEvent(actor,hit(support),EquipmentSlot.HAND));if(f(b,"below")!=support)throw new AssertionError("stack");later(3,after);});}
    void decorate(Object b,Material mat,double y,double z,float pitch){
        Location l=base(b);tp(actor,l.getX()-2.0,100,l.getZ()+z,-90,pitch);item(mat);
        event(new PlayerInteractAtEntityEvent(actor,hit(b),new Vector(-size(b)/2,y,z),EquipmentSlot.HAND));
    }
    void mark(String phase){try{Files.writeString(Path.of("visual-phase.txt"),phase);getLogger().info("VISUAL "+phase);}catch(Exception e){throw new RuntimeException(e);}}
    @SuppressWarnings("unchecked") void start(){
        w=actor.getWorld();w.setTime(6000);w.setStorm(false);w.setGameRule(GameRule.DO_MOB_SPAWNING,false);
        for(int x=-12;x<=15;x++)for(int z=-10;z<=10;z++){w.getBlockAt(x,99,z).setType(Material.SNOW_BLOCK,false);for(int y=100;y<=106;y++)w.getBlockAt(x,y,z).setType(Material.AIR,false);}
        actor.setGameMode(GameMode.CREATIVE);viewer.setGameMode(GameMode.SPECTATOR);
        Player target=Bukkit.getPlayerExact("SnowTarget");if(target!=null)tp(target,15,100,10,0,0);
        plugin.getConfig().set("rolling.initial-size",1.4);plugin.getConfig().set("throw.speed",.55);plugin.saveConfig();Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"snowball reload");
        balls=(Map<UUID,Object>)f(plugin,"balls");
        root=create(0,0);look(viewer,-4.5,100.3,2.4,.5,100.55,.5);tp(actor,7,100,5,0,0);
        later(70,()->{mark("01-ground");later(45,this::buildMiddle);});
    }
    void setStartSize(double size){
        try {
            // QA scene only: choose three different starting sizes, without clearing the earlier
            // cubes. The actual plugin creation/stack/decoration events still run normally.
            plugin.getConfig().set("rolling.initial-size",size);
            Class<?> type=Class.forName("rolano.snowroller.Options",true,plugin.getClass().getClassLoader());
            Method load=type.getDeclaredMethod("load",org.bukkit.configuration.file.FileConfiguration.class);load.setAccessible(true);
            Field options=plugin.getClass().getDeclaredField("o");options.setAccessible(true);options.set(plugin,load.invoke(null,plugin.getConfig()));
        }catch(Exception e){throw new RuntimeException(e);}
    }
    void buildMiddle(){
        setStartSize(1.05);mid=create(5,0);stack(mid,root,()->later(8,this::buildTop));
    }
    void buildTop(){
        setStartSize(.75);top=create(5,2);stack(top,mid,()->later(5,()->deco(0)));
    }
    void deco(int i){
        switch(i){
            case 0 -> decorate(top,Material.CARROT,size(top)*.44,0,0);
            case 1 -> decorate(top,Material.BLACKSTONE,size(top)*.70,-size(top)*.24,-20);
            case 2 -> decorate(top,Material.BLACKSTONE,size(top)*.70,size(top)*.24,-20);
            case 3 -> decorate(mid,Material.STICK,.48,-.3,-26);
            case 4 -> decorate(mid,Material.STICK,.48,.3,28);
            case 5 -> decorate(mid,Material.BLACKSTONE,.38,0,0);
            case 6 -> decorate(root,Material.BLACKSTONE,.58,0,0);
            default -> {tp(actor,9,100,8,0,0);look(viewer,-4.8,100.5,2.4,.5,101.6,.5);later(30,()->{mark("02-snowman");later(45,this::carry);});return;}
        }
        later(5,()->deco(i+1));
    }
    void carry(){
        pickup(top);later(4,()->{
            tp(actor,-3,100,3,155,0);look(viewer,-7,100.9,6,-3,101.8,3);
            later(10,()->{mark("03-carry");later(40,this::normal);});
        });
    }
    void normal(){
        // put the carried model down before a normal snowball. Slow projectile is only a QA camera aid.
        tp(actor,-3,100,3,-90,0);event(new PlayerInteractEvent(actor,Action.RIGHT_CLICK_BLOCK,actor.getInventory().getItemInMainHand(),w.getBlockAt(-1,99,3),BlockFace.UP,EquipmentSlot.HAND));
        tp(actor,-2,100,-3,-90,0);Snowball sb=actor.launchProjectile(Snowball.class,new Vector(.03,0,0));sb.setGravity(false);sb.teleport(new Location(w,-1.7,101.7,-3));sb.setVelocity(new Vector(.03,0,0));
        look(viewer,-4,100.5,-5,-.4,101.5,-3);
        later(14,()->{mark("04-normal");later(42,()->{sb.remove();flight();});});
    }
    void flight(){
        // Camera-only speed/gravity settings make the genuine rotating thrown model
        // observable for several frames. Default-speed impacts are tested in SnowQA.
        plugin.getConfig().set("throw.speed",.30);
        plugin.getConfig().set("throw.gravity",.01);
        setStartSize(.75);
        pickup(top);
        later(4,()->{
            tp(actor,-3,100,-3,-90,0);
            look(viewer,-3.0,100.8,-7,0,102.2,-3);
            event(new PlayerInteractEvent(actor,Action.LEFT_CLICK_AIR,actor.getInventory().getItemInMainHand(),null,BlockFace.SELF,EquipmentSlot.HAND));
            later(3,()->{mark("05-flight");later(50,()->mark("DONE"));});
        });
    }
}
