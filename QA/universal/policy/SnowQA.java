package qa;

import java.lang.reflect.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Snow;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class SnowQA extends JavaPlugin implements Listener {
    private JavaPlugin plugin;
    private World w;
    private Player a,b;
    private Object big, small;
    private int checks=0, step;
    private String phase="";
    private boolean running,cancelProbe;
    private int colliderSnowHits,colliderArrowHits,playerSnowHits;
    private Vector lastVelocity;
    private Map<UUID,Object> balls;
    private Object lastProjectile;
    private final Map<String,Integer> counters=new HashMap<>();
    @Override public void onEnable(){
        plugin=(JavaPlugin)Bukkit.getPluginManager().getPlugin("Snowball");
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskTimer(this,()->{
            if(running)return;
            Player p=Bukkit.getPlayerExact("SnowActor"),q=Bukkit.getPlayerExact("SnowTarget");
            if(p!=null&&q!=null){running=true;a=p;b=q;later(40,this::start);}
        },20,20);
    }
    private void later(long ticks,Runnable task){Bukkit.getScheduler().runTaskLater(this,()->{try{task.run();}catch(Throwable e){getLogger().severe("QA_FAIL phase="+phase+" "+e);e.printStackTrace();}},ticks);}
    private static Object field(Object o,String n){
        try{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}catch(Exception e){throw new RuntimeException(e);}
    }
    private static Interaction hit(Object ball){return (Interaction)field(ball,"hitbox");}
    private static BlockDisplay model(Object ball){return (BlockDisplay)field(ball,"display");}
    private static Location base(Object ball){return (Location)field(ball,"base");}
    private static double size(Object ball){return ((Number)field(ball,"size")).doubleValue();}
    private static String mode(Object ball){return field(ball,"mode").toString();}
    @SuppressWarnings("unchecked")
    private List<Object> decorations(Object ball){Object x=field(ball,"decorations");return x==null?List.of():(List<Object>)x;}
    private void ok(boolean v,String msg){if(!v)throw new AssertionError(msg);checks++;getLogger().info("QA_PASS "+checks+" "+msg);}
    private Location at(double x,double y,double z,float yaw,float pitch){return new Location(w,x,y,z,yaw,pitch);}
    private void tp(Player p,double x,double y,double z,float yaw,float pitch){p.teleport(at(x,y,z,yaw,pitch));p.setVelocity(new Vector());}
    private void snow(int x,int z,int layers){
        Block block=w.getBlockAt(x,100,z);Snow d=(Snow)Material.SNOW.createBlockData();d.setLayers(layers);block.setBlockData(d,false);
    }
    private void item(Player p,Material type,int n){p.getInventory().setItemInMainHand(new ItemStack(type,n));}
    private void event(Event e){Bukkit.getPluginManager().callEvent(e);}
    private void create(Player p,int x,int z){
        item(p,Material.SNOWBALL,8);tp(p,x-1,100,z+.5f,-90,20);
        event(new PlayerInteractEvent(p,Action.RIGHT_CLICK_BLOCK,p.getInventory().getItemInMainHand(),w.getBlockAt(x,100,z),BlockFace.UP,EquipmentSlot.HAND));
    }
    private void pickup(Player p,Object ball){
        item(p,Material.AIR,1);
        Location l=base(ball);tp(p,l.getX()-1.6,100,l.getZ(),-90,0);
        event(new PlayerInteractEntityEvent(p,hit(ball),EquipmentSlot.HAND));
    }
    private void decorate(Player p,Object ball,Material material,double z,float pitch){
        Location l=base(ball);tp(p,l.getX()-1.5,100,l.getZ()+z,-90,pitch);item(p,material,3);
        event(new PlayerInteractAtEntityEvent(p,hit(ball),new Vector(-size(ball)/2,size(ball)*.5,z),EquipmentSlot.HAND));
    }
    private void clearPlugin(double newSize,double damage){
        plugin.getConfig().set("rolling.initial-size",newSize);
        plugin.getConfig().set("throw.damage",damage);
        plugin.saveConfig();Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"snowball reload");
    }
    @SuppressWarnings("unchecked")
    private void start(){
        phase="create";w=a.getWorld();w.setPVP(true);w.setTime(6000);w.setStorm(false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING,false);w.setGameRule(GameRule.NATURAL_REGENERATION,false);
        for(int x=-12;x<=18;x++)for(int z=-7;z<=7;z++){
            w.getBlockAt(x,99,z).setType(Material.STONE,false);
            for(int y=100;y<=106;y++)w.getBlockAt(x,y,z).setType(Material.AIR,false);
        }
        for(int x=0;x<=8;x++)for(int z=-1;z<=1;z++)snow(x,z,1);
        a.setGameMode(GameMode.SURVIVAL);b.setGameMode(GameMode.SURVIVAL);
        a.setInvulnerable(false);b.setInvulnerable(false);b.setHealth(20);a.setHealth(20);
        tp(b,14.5,100,5.5,180,0);
        balls=(Map<UUID,Object>)field(plugin,"balls");
        clearPlugin(.38,1.0);create(a,0,0);
        ok(balls.size()==1,"right-click creates one ball");
        big=balls.values().iterator().next();
        ok(a.getInventory().getItemInMainHand().getAmount()==7,"survival snowball consumed once");
        ok(Math.abs(size(big)-.38)<1e-6&&hit(big).isResponsive(),"initial responsive hitbox size");
        ok(Math.abs(model(big).getTransformation().getScale().x-.38)<.001f&&model(big).getBlock().getMaterial()==Material.SNOW_BLOCK,"snow BlockDisplay metadata");
        ok(!model(big).isPersistent()&&!hit(big).isPersistent(),"nonpersistent entities");
        later(2,()->roll(0));
    }
    private void roll(int n){
        phase="rolling";
        if(n==48){ok(size(big)>.43,"real rolling grows on snow");ok(w.getBlockAt(1,100,0).getType()==Material.AIR||w.getBlockAt(2,100,0).getType()==Material.AIR,"snow consumed while rolling");tp(a,-4,100,4,0,0);later(5,this::carry);return;}
        Location l=base(big);
        tp(a,l.getX()-(size(big)/2+.15),100,l.getZ(),-90,0);
        later(1,()->roll(n+1));
    }
    private void carry(){
        phase="carry";pickup(a,big);
        ok(mode(big).equals("CARRY")&&!hit(big).isResponsive(),"pickup disables native projectile collider");
        ok(base(big).getY()>a.getY()+a.getHeight(),"carry overhead");
        later(4,()->{
            phase="putdown";tp(a,3,100,3,-90,0);
            event(new PlayerInteractEvent(a,Action.RIGHT_CLICK_BLOCK,a.getInventory().getItemInMainHand(),w.getBlockAt(5,99,3),BlockFace.UP,EquipmentSlot.HAND));
            ok(mode(big).equals("GROUND")&&hit(big).isResponsive(),"putdown restores collider");
            ok(Math.abs(base(big).getY()-100)<.01,"ground height");
            later(4,this::decoration1);
        });
    }
    private void decoration1(){
        phase="decoration";decorate(a,big,Material.CARROT,0,0);
        ok(decorations(big).size()==1,"carrot placed");
        Display d=(Display)field(decorations(big).get(0),"model");
        ok(d instanceof ItemDisplay i&&i.getItemStack().getType()==Material.CARROT,"vanilla carrot display");
        ok(a.getInventory().getItemInMainHand().getAmount()==2,"carrot consumed");
        later(5,()->{
            decorate(a,big,Material.STICK,size(big)*.2f,-26);
            ok(decorations(big).size()==2,"stick placed with tilt");
            later(5,()->{
                decorate(a,big,Material.BLACKSTONE,-size(big)*.2f,15);
                ok(decorations(big).size()==3,"blackstone placed");
                Display pebble=(Display)field(decorations(big).get(2),"model");
                ok(pebble instanceof BlockDisplay q&&q.getBlock().getMaterial()==Material.BLACKSTONE,"blackstone block display");
                later(8,this::stack);
            });
        });
    }
    private void stack(){
        phase="stack"; snow(10,0,1);create(a,10,0);
        ok(balls.size()==2,"second ball created");
        small=balls.values().stream().filter(x->x!=big).findFirst().orElseThrow();
        pickup(a,small);ok(mode(small).equals("CARRY"),"second pickup");
        later(3,()->{
            Location l=base(big);tp(a,l.getX()-1.8,100,l.getZ(),-90,0);
            event(new PlayerInteractEntityEvent(a,hit(big),EquipmentSlot.HAND));
            ok(field(small,"below")==big&&field(big,"above")==small,"stack links");
            ok(Math.abs(base(small).getY()-base(big).getY()-size(big))<1e-5,"stack aligned on upper face");
            pickup(a,big);ok(mode(big).equals("GROUND"),"bottom cannot be lifted with upper ball");
            pickup(a,small);ok(mode(small).equals("CARRY")&&field(big,"above")==null,"top can be lifted");
            later(4,this::bigThrow);
        });
    }
    private void bigThrow(){
        phase="throw";tp(a,3.5,100,-.5f,-90,15);tp(b,7.0,100,-.5f,90,0);b.setHealth(20);b.setFoodLevel(0);b.setSaturation(0);
        event(new PlayerInteractEvent(a,Action.LEFT_CLICK_AIR,a.getInventory().getItemInMainHand(),null,BlockFace.SELF,EquipmentSlot.HAND));
        ok(mode(small).equals("FLIGHT"),"left click throws carried ball");
        later(12,()->{
            ok(!balls.containsValue(small),"thrown ball retired on player impact");
            getLogger().info("QA_DEBUG target-health="+b.getHealth()+" actor="+a.getLocation()+" target="+b.getLocation()+" velocity="+b.getVelocity());
            ok(b.getHealth()<20&&b.getHealth()>=18,"large ball deals configured damage");
            boolean slow=b.getActivePotionEffects().stream().anyMatch(x->x.getType().getKey().getKey().equals("slowness"));
            ok(slow,"large ball gives slowness");
            // verify ordinary native projectile hits ground cube, without destroying it
            phase="native-snowball";tp(b,14,100,5,0,0);
            Location l=base(big);tp(a,l.getX()-2.5,100,l.getZ(),-90,0);
            Snowball sb=a.launchProjectile(Snowball.class,new Vector(1.3,0,0));
            sb.teleport(l.clone().add(-2,size(big)*.5,0));sb.setVelocity(new Vector(1.3,0,0));
            ok(!sb.isVisibleByDefault(),"ordinary projectile hidden behind display");
            later(8,()->{
                ok(colliderSnowHits>0,"native snowball collided with custom interaction");
                ok(balls.containsValue(big)&&decorations(big).size()==3,"normal snowball does not break resting cube");
                ok(!sb.isValid(),"ordinary projectile removed by native hit");
                phase="arrow";Location k=base(big);
                Arrow arrow=a.launchProjectile(Arrow.class,new Vector(1.5,0,0));
                arrow.teleport(k.clone().add(-2,size(big)*.5,0));arrow.setVelocity(new Vector(1.5,0,0));
                later(8,()->{
                    ok(colliderArrowHits>0,"native arrow collided");
                    ok(!balls.containsValue(big),"arrow shatters resting cube");
                    ok(decorations(big).isEmpty(),"decorations retired with ball");
                    later(3,this::ordinaryPlayer);
                });
            });
        });
    }
    private void ordinaryPlayer(){
        phase="normal-player";
        tp(a,-2,100,-4,-90,0);tp(b,1,100,-4,90,0);
        b.setVelocity(new Vector());int prior=playerSnowHits;
        Snowball sb=a.launchProjectile(Snowball.class,new Vector(1.2,0,0));
        sb.teleport(at(-1.5,101,-4,-90,0));sb.setVelocity(new Vector(1.2,0,0));
        later(8,()->{
            ok(playerSnowHits>prior,"normal snowball native player impact");
            ok(lastVelocity!=null&&lastVelocity.getX()>.4&&lastVelocity.getY()>=.15,"normal player knockback impulse");
            ok(!sb.isValid(),"normal ball removed after player hit");
            later(5,this::liquids);
        });
    }
    private void liquids(){
        phase="liquids";Object platform=field(plugin,"platform");
        try{
            Method m=platform.getClass().getMethod("liquidDistance",Location.class,Location.class);m.setAccessible(true);
            for(Material mat:new Material[]{Material.WATER,Material.LAVA,Material.BUBBLE_COLUMN}){
                w.getBlockAt(0,103,5).setType(mat,false);
                double d=((Number)m.invoke(platform,at(-1.5,103.3,5.5,0,0),at(1.5,103.3,5.5,0,0))).doubleValue();
                ok(Double.isFinite(d)&&d>=1.45&&d<=1.55,"native fluid ray "+mat);
                w.getBlockAt(0,103,5).setType(Material.AIR,false);
            }
            double d=((Number)m.invoke(platform,at(-1.5,103.3,5.5,0,0),at(1.5,103.3,5.5,0,0))).doubleValue();
            ok(Double.isInfinite(d),"air does not stop liquid ray");
        }catch(Exception e){throw new RuntimeException(e);}
        later(2,this::cover);
    }
    private void cover(){
        phase="cover";clearPlugin(1.1,1.0);snow(0,1,1);create(a,0,1);
        big=balls.values().iterator().next();pickup(a,big);later(4,()->{
            tp(a,-2,100,-2,-90,8);tp(b,14,100,5,0,0);
            for(int y=100;y<=104;y++)for(int z=-3;z<=-1;z++)w.getBlockAt(2,y,z).setType(Material.STONE,false);
            event(new PlayerInteractEvent(a,Action.LEFT_CLICK_AIR,a.getInventory().getItemInMainHand(),null,BlockFace.SELF,EquipmentSlot.HAND));
            later(25,()->{
                ok(balls.isEmpty(),"large ball shatters on wall");
                int patches=0,thick=0;
                for(int x=-1;x<5;x++)for(int z=-5;z<=1;z++)for(int y=100;y<=105;y++)if(w.getBlockAt(x,y,z).getBlockData() instanceof Snow s){patches++;if(s.getLayers()>1)thick++;}
                ok(patches>1&&thick>0,"snow cover with center thickness");
                phase="cleanup";
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"snowball reload");
                ok(balls.isEmpty(),"reload clears balls");
                long residual=w.getEntities().stream().filter(e->e instanceof BlockDisplay||e instanceof ItemDisplay||e instanceof Interaction).count();
                ok(residual==0,"no orphan displays or hitboxes: "+residual);
                later(3,this::pvpDisabled);
            });
        });
    }
    private void fireNormal(Runnable after){
        tp(a,-2,100,-4,-90,0);tp(b,1,100,-4,90,0);b.setVelocity(new Vector());lastVelocity=null;
        Snowball sb=a.launchProjectile(Snowball.class,new Vector(1.2,0,0));
        sb.teleport(at(-1.5,101,-4,-90,0));sb.setVelocity(new Vector(1.2,0,0));
        later(8,after);
    }
    private void pvpDisabled(){
        phase="pvp-disabled";w.setPVP(false);
        fireNormal(()->{
            ok(lastVelocity!=null&&Math.abs(lastVelocity.getX())<.2,"PvP disabled: normal snowball no knockback");
            w.setPVP(true);cancelProbe=true;
            phase="protection-cancel";
            fireNormal(()->{
                ok(lastVelocity!=null&&Math.abs(lastVelocity.getX())<.2,"canceled projectile damage probe prevents knockback");
                cancelProbe=false;later(4,this::waterImpact);
            });
        });
    }
    private void waterImpact(){
        phase="water-impact";clearPlugin(1.1,1.0);tp(b,12,100,6,0,0);
        // Water wall spans the flight path of the cube. No fluid physics tick needed.
        for(int y=100;y<=104;y++)for(int z=3;z<=5;z++){w.getBlockAt(1,y,z).setType(Material.WATER,false);}
        snow(-2,4,1);create(a,-2,4);big=balls.values().iterator().next();pickup(a,big);
        later(4,()->{
            tp(a,-2.5,100,4.5,-90,0);
            event(new PlayerInteractEvent(a,Action.LEFT_CLICK_AIR,a.getInventory().getItemInMainHand(),null,BlockFace.SELF,EquipmentSlot.HAND));
            later(15,()->{
                ok(balls.isEmpty(),"actual thrown cube shatters in water");
                ok(w.getBlockAt(1,101,4).getType()==Material.WATER,"water not replaced by snow");
                int patches=0;for(int x=0;x<=3;x++)for(int z=3;z<=5;z++)for(int y=100;y<=104;y++)if(w.getBlockAt(x,y,z).getType()==Material.SNOW)patches++;
                ok(patches==0,"no snow coverage from liquid impact");
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"snowball reload");
                getLogger().info("QA_DONE checks="+checks+" version="+Bukkit.getMinecraftVersion());
            });
        });
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void protection(EntityDamageByEntityEvent e){if(cancelProbe&&e.getEntity()==b&&e.getCause()==EntityDamageEvent.DamageCause.PROJECTILE)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.MONITOR) public void damageEvent(EntityDamageByEntityEvent e){if(e.getEntity()==b)getLogger().info("QA_DAMAGE cause="+e.getCause()+" damage="+e.getDamage()+" cancelled="+e.isCancelled()+" by="+e.getDamager().getType());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void hitEvent(ProjectileHitEvent e){
        if(e.getHitEntity() instanceof Interaction){if(e.getEntity() instanceof Snowball)colliderSnowHits++;if(e.getEntity() instanceof Arrow)colliderArrowHits++;}
        if(e.getHitEntity()==b&&e.getEntity() instanceof Snowball){playerSnowHits++;lastVelocity=b.getVelocity().clone();}
    }
}
