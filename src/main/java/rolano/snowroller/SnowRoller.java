package rolano.snowroller;

import java.io.IOException;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.type.Snow;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class SnowRoller extends JavaPlugin implements Listener {
    private enum Mode { GROUND, CARRY, FLIGHT }
    private static final class Ball {
        final BlockDisplay display;
        final Interaction hitbox;
        List<BallDecoration> decorations;
        Ball below, above; // A vertical, capped chain; only top can be picked up.
        UUID actor;
        final UUID creator;
        Mode mode = Mode.GROUND;
        boolean falling;
        Location base;
        Vector velocity = new Vector();
        final Quaternionf rotation = new Quaternionf();
        final Set<Block> gathered = new HashSet<>();
        double size;
        int age, lastCollect, pickupTick, groundTicks;
        Ball(Location base, double size, BlockDisplay display, Interaction hitbox, UUID actor) {
            this.base=base; this.size=size; this.display=display; this.hitbox=hitbox; this.actor=actor; this.creator=actor;
        }
    }
    private record Small(Snowball projectile, BlockDisplay display, UUID player, boolean visibility, int launchTick) {}
    private record Landing(double y, Block snow) {}
    private record Chunk(World world,int x,int z) {}
    private static final class Cover {
        final Location impact;
        final UUID owner;
        final Snow[] snow=new Snow[9];
        final double radius;
        final int edge,peak,originX,originZ;
        final int maxX,minZ,maxZ,maxY,minY,created;
        int x,z;
        Cover(Location at,UUID owner,Options o,int now) {
            impact=at; this.owner=owner; created=now; radius=o.coverRadius();
            x=(int)Math.floor(at.getX()-radius);
            maxX=(int)Math.floor(at.getX()+radius);
            z=minZ=(int)Math.floor(at.getZ()-radius);
            maxZ=(int)Math.floor(at.getZ()+radius);
            maxY=Math.min(at.getWorld().getMaxHeight()-1,at.getBlockY()+1);
            minY=Math.max(at.getWorld().getMinHeight()+1,at.getBlockY()-4);
            edge=o.coverLayers(); peak=o.centerLayers();
            originX=at.getBlockX(); originZ=at.getBlockZ();
        }
        Snow layers(double distanceSquared) {
            double ratio=Math.min(1,Math.sqrt(distanceSquared)/radius);
            int depth=x==originX && z==originZ?peak:edge+(int)Math.round((peak-edge)*(1-ratio));
            if(snow[depth]==null) {
                snow[depth]=(Snow)Material.SNOW.createBlockData();
                snow[depth].setLayers(depth);
            }
            return snow[depth];
        }
        boolean more() { return x<=maxX; }
        void advance() { if(++z>maxZ) { z=minZ; x++; } }
    }
    private final Map<UUID,Ball> balls=new LinkedHashMap<>();
    private final Map<UUID,Ball> held=new HashMap<>();
    private final Map<UUID,Small> vanilla=new HashMap<>();
    private final Guardrails guard=new Guardrails();
    private final Guardrails.Counts rollingCounts=new Guardrails.Counts();
    private final Guardrails.Counts visualCounts=new Guardrails.Counts();
    private final Map<UUID,Integer> lastCreate=new HashMap<>();
    private final Map<World,Integer> ballsByWorld=new HashMap<>();
    private final Map<Chunk,List<Player>> nearby=new HashMap<>();
    private final ArrayDeque<Cover> covering=new ArrayDeque<>();
    private Guardrails.Caps caps;
    private Options o;
    private Platform platform;
    private int flights, configEpoch;
    private LivingEntity damageTarget;
    private UUID damageActor;
    private boolean damageDenied;
    private EntityDamageByEntityEvent permissionProbe;
    private int clock, decorationDisplays;
    private record DecorClick(UUID target,int tick) {}
    private final Map<UUID,DecorClick> decorClicks=new HashMap<>();

    @Override public void onEnable() {
        try {
            if (LegacyConfig.importIfNeeded(getDataFolder().toPath()))
                getLogger().info("Imported SnowRoller settings; the original config is unchanged.");
        } catch (IOException e) {
            throw new IllegalStateException("Could not import the old SnowRoller config; it was not overwritten.", e);
        }
        platform=Platform.load();
        saveDefaultConfig();
        o=Options.load(getConfig());
        caps=Guardrails.Caps.read(getConfig()); guard.refill(caps);
        Bukkit.getPluginManager().registerEvents(this,this);
        // Paper versions before the shared HandlerList change dispatch precise
        // interaction packets through a separate list. Register exactly once.
        if(PlayerInteractAtEntityEvent.getHandlerList()!=PlayerInteractEntityEvent.getHandlerList())
            Bukkit.getPluginManager().registerEvent(PlayerInteractAtEntityEvent.class,this,
                EventPriority.HIGHEST,(listener,event)->pickup((PlayerInteractAtEntityEvent)event),this,true);
        Bukkit.getScheduler().runTaskTimer(this,this::tick,1L,1L);
    }
    @Override public void onDisable() { clear(); }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if(args.length!=1 || !args[0].equalsIgnoreCase("reload")) return false;
        reloadConfig();
        Options next=Options.load(getConfig());
        configEpoch++; clear();
        o=next; caps=Guardrails.Caps.read(getConfig()); guard.refill(caps);
        sender.sendMessage("Snowball reloaded; old snowballs cleared.");
        return true;
    }
    private void clear() {
        for(Ball b:List.copyOf(balls.values())) retire(b);
        for(Small s:vanilla.values()) {
            s.display.remove();
            if(s.projectile.isValid()) s.projectile.setVisibleByDefault(s.visibility());
        }
        vanilla.clear();
        rollingCounts.clear(); visualCounts.clear(); flights=0;
        ballsByWorld.clear(); covering.clear(); lastCreate.clear(); nearby.clear();
        decorClicks.clear(); decorationDisplays=0;
    }
    private boolean allowed(Player p) {
        return p.hasPermission("snowroller.use") && o.in(p.getWorld().getName()) && p.getGameMode()!=GameMode.SPECTATOR;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void interact(PlayerInteractEvent e) {
        Player p=e.getPlayer();
        if(e.getHand()!=EquipmentSlot.HAND || !allowed(p)) return;
        Ball carrying=held.get(p.getUniqueId());
        if(carrying!=null && (e.getAction()==Action.LEFT_CLICK_AIR || e.getAction()==Action.LEFT_CLICK_BLOCK)) {
            if(e.getAction()==Action.LEFT_CLICK_AIR || e.useInteractedBlock()!=Event.Result.DENY) {
                e.setCancelled(true); throwBall(p,carrying);
            }
            return;
        }
        Block block=e.getClickedBlock();
        if(carrying!=null && e.getAction()==Action.RIGHT_CLICK_BLOCK && block!=null && o.putDown()) {
            if(e.useInteractedBlock()!=Event.Result.DENY) {
                e.setCancelled(true); putDown(p,carrying,block);
            }
            return;
        }
        ItemStack item=e.getItem();
        if(!o.rolling() || carrying!=null || e.getAction()!=Action.RIGHT_CLICK_BLOCK || block==null
            || block.getType()!=Material.SNOW || item==null || item.getType()!=Material.SNOWBALL
            || e.useInteractedBlock()==Event.Result.DENY || e.useItemInHand()==Event.Result.DENY) return;
        World world=block.getWorld();
        Integer prev=lastCreate.get(p.getUniqueId());
        if(!room(world,p.getUniqueId()) || (prev!=null && clock-prev<caps.spawnGap()) || balls.values().stream().anyMatch(b->b.mode==Mode.GROUND && b.base.getWorld()==world
              && b.base.distanceSquared(block.getLocation().add(.5,0,.5))<.45*.45)) {
            e.setCancelled(true); return;
        }
        double x=block.getX()+.5,z=block.getZ()+.5;
        Landing floor=floor(world,x,block.getY()+.5,z);
        if(floor==null) return;
        Location pos=new Location(world,x,floor.y,z);
        if(!world.getWorldBorder().isInside(pos) || collides(pos,o.start())) return;
        Ball b=spawn(pos,p.getUniqueId());
        if(b==null) { e.setCancelled(true); return; }
        b.gathered.add(block);
        lastCreate.put(p.getUniqueId(),clock);
        if(o.consumeItem() && p.getGameMode()!=GameMode.CREATIVE) {
            ItemStack hand=p.getInventory().getItemInMainHand();
            hand.setAmount(hand.getAmount()-1);
            p.getInventory().setItemInMainHand(hand);
        }
        e.setCancelled(true);
        p.swingMainHand();
        sound(pos,Sound.BLOCK_SNOW_PLACE,1.08f);
    }
    private boolean room(World world,UUID owner) {
        return rollingCounts.canReserve(owner,caps.balls(),caps.ballsEach())
            && ballsByWorld.getOrDefault(world,0)<o.limit();
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pickup(PlayerInteractEntityEvent e) {
        Ball b=balls.get(e.getRightClicked().getUniqueId());
        if(b==null) return;
        Player p=e.getPlayer();
        Ball carrying=held.get(p.getUniqueId());
        ItemStack item=p.getInventory().getItemInMainHand();
        BallDecoration.Kind kind=decorationKind(item.getType());
        // New Paper versions share the same HandlerList. Route precise clicks
        // before generic pickup cancels them, independent of registration order.
        if(o.decorate() && kind!=null && carrying==null) {
            if(e instanceof PlayerInteractAtEntityEvent at && e.getHand()==EquipmentSlot.HAND) {
                decorateAt(at,b,p,item,kind);
            } else e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        if(e.getHand()!=EquipmentSlot.HAND || !allowed(p) || b.mode!=Mode.GROUND
            || p.getWorld()!=b.base.getWorld() || p.getEyeLocation().distanceSquared(b.base)>36) return;
        if(carrying!=null) {
            if(o.stack()) stackOn(p,carrying,b);
            return;
        }
        DecorClick recent=decorClicks.get(p.getUniqueId());
        if(recent!=null && clock-recent.tick()<=3 && b.hitbox.getUniqueId().equals(recent.target())) return;
        if(b.above!=null) return;
        detach(b);
        b.actor=p.getUniqueId(); b.mode=Mode.CARRY; b.pickupTick=clock;
        b.velocity.zero(); b.rotation.identity(); held.put(b.actor,b);
        shapeBall(b);
        move(b,carryPoint(p,b.size));
        p.swingMainHand();
        sound(b.base,Sound.BLOCK_SNOW_STEP,1.16f);
    }
    private void decorateAt(PlayerInteractAtEntityEvent e,Ball b,Player p,ItemStack item,BallDecoration.Kind kind) {
        e.setCancelled(true);
        if(!allowed(p) || b.mode!=Mode.GROUND || p.getWorld()!=b.base.getWorld()) return;
        DecorClick previous=decorClicks.get(p.getUniqueId());
        if(previous!=null && clock-previous.tick()<=3) return;
        Location eye=p.getEyeLocation();
        if(eye.distanceSquared(b.base)>36 || (b.decorations!=null && b.decorations.size()>=o.decoPerBall())
            || decorationDisplays>=o.decoDisplays()) return;

        // The packet is relative to the interaction entity. Project that ray onto the rendered cube,
        // transforming into its local coordinates first so a rolled/rotated cube has no floating marks.
        double half=b.size*.5;
        Vector clicked=e.getClickedPosition();
        if(!Double.isFinite(clicked.getX()) || !Double.isFinite(clicked.getY()) || !Double.isFinite(clicked.getZ())
            || Math.abs(clicked.getX())>half+.04 || Math.abs(clicked.getZ())>half+.04
            || clicked.getY()<-.04 || clicked.getY()>b.size+.04) return;
        Quaternionf inverse=new Quaternionf(b.rotation).conjugate();
        Vector3f rayStart=inverse.transform(new Vector3f(
            (float)(eye.getX()-b.base.getX()),(float)(eye.getY()-b.base.getY()-half),(float)(eye.getZ()-b.base.getZ())));
        Vector3f point=inverse.transform(new Vector3f((float)clicked.getX(),(float)(clicked.getY()-half),(float)clicked.getZ()));
        Vector start=new Vector(rayStart.x,rayStart.y,rayStart.z);
        Vector ray=new Vector(point.x,point.y,point.z).subtract(start);
        if(ray.lengthSquared()<1e-8) return;
        RayTraceResult hit=new BoundingBox(-half,-half,-half,half,half,half)
            .rayTrace(start,ray,ray.length()+Math.min(.6,b.size*.38));
        if(hit==null || hit.getHitBlockFace()==null) return;
        Vector impact=hit.getHitPosition().multiply(1/b.size);
        Vector face=hit.getHitBlockFace().getDirection();
        Vector3f anchor=new Vector3f((float)impact.getX(),(float)impact.getY(),(float)impact.getZ());
        Vector3f normal=new Vector3f((float)face.getX(),(float)face.getY(),(float)face.getZ());
        if(b.decorations!=null) for(BallDecoration old:b.decorations) {
            if(old.normal.equals(normal) && old.anchor.distanceSquared(anchor)<.0036f) return;
        }
        Vector3f up=null,forward=null;
        if(kind==BallDecoration.Kind.STICK) {
            double yaw=Math.toRadians(eye.getYaw());
            up=inverse.transform(new Vector3f(0,1,0));
            forward=inverse.transform(new Vector3f(-(float)Math.sin(yaw),0,(float)Math.cos(yaw)));
        }
        BallDecoration decor=new BallDecoration(anchor,normal,kind,
            kind==BallDecoration.Kind.BLACKSTONE?display(b.base,Material.BLACKSTONE):itemDisplay(b.base,item.getType()),
            up,forward,eye.getPitch());
        decor.update(b.size,b.rotation);
        if(b.decorations==null) b.decorations=new ArrayList<>();
        b.decorations.add(decor);
        decorationDisplays++;
        decorClicks.put(p.getUniqueId(),new DecorClick(b.hitbox.getUniqueId(),clock));
        b.age=0;
        if(p.getGameMode()!=GameMode.CREATIVE) {
            item.setAmount(item.getAmount()-1);
            p.getInventory().setItemInMainHand(item);
        }
        p.swingMainHand();
        sound(b.base,switch(kind) {
            case CARROT -> Sound.BLOCK_SNOW_STEP;
            case STICK -> Sound.BLOCK_WOOD_PLACE;
            case BLACKSTONE -> Sound.BLOCK_STONE_PLACE;
        },1.3f);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void clickHit(EntityDamageByEntityEvent e) {
        if(e==permissionProbe) return;
        Ball target=balls.get(e.getEntity().getUniqueId());
        if(target!=null) {
            e.setCancelled(true);
            if(!(e.getDamager() instanceof Player p) || !allowed(p) || p.getWorld()!=target.base.getWorld()) return;
            Ball carrying=held.get(p.getUniqueId());
            if(carrying!=null) { throwBall(p,carrying); return; }
            if(!o.breakOnHit() || target.mode!=Mode.GROUND || p.getEyeLocation().distanceSquared(target.base)>36) return;
            breakBall(target,p);
            return;
        }
        if(e.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK && e.getEntity()!=damageTarget
            && e.getDamager() instanceof Player p && held.containsKey(p.getUniqueId()) && allowed(p)) {
            e.setCancelled(true);
            throwBall(p,held.get(p.getUniqueId()));
        }
    }
    @EventHandler public void quit(PlayerQuitEvent e) {
        Player p=e.getPlayer();
        drop(p); lastCreate.remove(p.getUniqueId()); decorClicks.remove(p.getUniqueId());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e) {
        Location to=e.getTo();
        if(to!=null && (to.getWorld()!=e.getFrom().getWorld() || to.distanceSquared(e.getFrom())>64))
            drop(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void damageGate(EntityDamageByEntityEvent e) {
        if(e.getEntity()==damageTarget && e.getDamager().getUniqueId().equals(damageActor))
            damageDenied=e.isCancelled();
    }
    @EventHandler public void death(PlayerDeathEvent e) { drop(e.getEntity()); }
    @EventHandler public void travel(PlayerChangedWorldEvent e) { drop(e.getPlayer()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void launch(ProjectileLaunchEvent e) {
        if(!o.normal() || !(e.getEntity() instanceof Snowball sb) || !(sb.getShooter() instanceof Player p)
            || !allowed(p) || held.containsKey(p.getUniqueId()) || !visualCounts.canReserve(p.getUniqueId(),caps.visuals(),caps.visualsEach())) return;
        BlockDisplay display=display(sb.getLocation());
        shape(display,o.normalSize(),new Quaternionf(),true);
        boolean wasVisible=sb.isVisibleByDefault();
        sb.setVisibleByDefault(false);
        vanilla.put(sb.getUniqueId(),new Small(sb,display,p.getUniqueId(),wasVisible,clock));
        visualCounts.add(p.getUniqueId());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void projectileHit(ProjectileHitEvent e) {
        if(e.getHitEntity()==null) return;
        Ball b=balls.get(e.getHitEntity().getUniqueId());
        if(b==null || b.mode!=Mode.GROUND || !o.in(b.base.getWorld().getName())) return;
        // Vanilla snowballs hit the collider and poof normally. They never break the target.
        if(e.getEntity() instanceof Snowball || !o.breakOnProjectile()) return;
        Player shooter=e.getEntity().getShooter() instanceof Player p ? p : null;
        if(shooter!=null && (!allowed(shooter) || shooter.getWorld()!=b.base.getWorld())) return;
        breakBall(b,shooter);
    }
    private void breakBall(Ball b,Player player) {
        Location origin=b.base.clone();
        queueCover(origin,b.size,player);
        burst(origin.clone().add(0,b.size*.42,0),b.size);
        retire(b);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void vanillaHit(ProjectileHitEvent e) {
        Small s=vanilla.remove(e.getEntity().getUniqueId());
        if(s==null) return;
        s.display.remove(); visualCounts.remove(s.player());
        Player shooter=Bukkit.getPlayer(s.player());
        if(e.getHitEntity() instanceof Player p && shooter!=null && shooter.getWorld()==p.getWorld()
            && allowed(shooter) && canMove(p,s.player()) && impactAllowed(shooter,p,s.projectile))
            knock(p,s.projectile.getVelocity(),o.knock(),o.lift());
        burst(e.getEntity().getLocation(),o.normalSize());
    }
    private void drop(Player p) {
        Ball b=held.get(p.getUniqueId()); if(b!=null) retire(b);
    }
    private Location carryPoint(Player p,double size) {
        Location loc=p.getLocation();
        return new Location(loc.getWorld(),loc.getX(),loc.getY()+p.getHeight()+o.carryHeight(),loc.getZ());
    }
    private void putDown(Player p,Ball b,Block clicked) {
        if(b.mode!=Mode.CARRY || b.pickupTick==clock || p.getWorld()!=clicked.getWorld()) return;
        World world=clicked.getWorld();
        double x=clicked.getX()+.5,z=clicked.getZ()+.5;
        Landing hit=floor(world,x,clicked.getY()+.76,z);
        if(hit==null || hit.y<clicked.getY()-.1) return;
        Location pos=new Location(world,x,hit.y,z);
        double r=b.size*.5;
        if(!loaded(pos)||!world.getWorldBorder().isInside(pos)||collides(pos,b.size)
            || p.getBoundingBox().overlaps(new BoundingBox(x-r,hit.y,z-r,x+r,hit.y+b.size,z+r))) return;
        for(Ball other:balls.values()) {
            if(other==b || other.mode!=Mode.GROUND || other.base.getWorld()!=world) continue;
            double combined=(b.size+other.size)*.47;
            if(other.base.distanceSquared(pos)<combined*combined) return;
        }
        held.remove(p.getUniqueId(),b);
        b.mode=Mode.GROUND; b.falling=false; b.age=0; b.velocity.zero(); b.rotation.identity();
        shapeBall(b);
        move(b,pos);
        p.swingMainHand();
        sound(pos,Sound.BLOCK_SNOW_PLACE,.88f);
    }
    private static BoundingBox bounds(Location at,double size) {
        double r=size*.5,x=at.getX(),y=at.getY(),z=at.getZ();
        return new BoundingBox(x-r,y,z-r,x+r,y+size,z+r);
    }
    private void stackOn(Player p,Ball carrying,Ball support) {
        if(carrying.mode!=Mode.CARRY || carrying.pickupTick==clock || support.above!=null
            || support.base.getWorld()!=carrying.base.getWorld()
            || carrying.size>support.size+1e-6) return;
        Ball root=support;
        int depth=1;
        while(root.below!=null) { root=root.below; depth++; }
        if(depth>=o.stackLimit()) return;
        Landing floor=floor(root.base.getWorld(),root.base.getX(),root.base.getY()+.04,root.base.getZ());
        if(floor==null || Math.abs(floor.y-root.base.getY())>.065) return;
        Location pos=support.base.clone().add(0,support.size,0);
        World w=pos.getWorld();
        BoundingBox box=bounds(pos,carrying.size);
        if(box.getMaxY()>w.getMaxHeight() || !w.getWorldBorder().isInside(pos)
            || collides(pos,carrying.size,true) || box.overlaps(p.getBoundingBox())) return;
        for(Ball other:balls.values()) {
            if(other!=support && other.mode==Mode.GROUND && other.base.getWorld()==w
                && bounds(other.base,other.size).overlaps(box)) return;
        }
        if(depth==1 && collides(root.base,root.size,true)) return;
        held.remove(p.getUniqueId(),carrying);
        carrying.mode=Mode.GROUND;
        carrying.falling=false;
        carrying.age=0; carrying.velocity.zero(); carrying.rotation.identity();
        for(Ball part=support;part!=null;part=part.below) {
            part.age=0; part.velocity.zero();
        }
        if(depth==1) {
            root.rotation.identity();
            shapeBall(root);
        }
        support.above=carrying;
        carrying.below=support;
        shapeBall(carrying);
        move(carrying,pos);
        p.swingMainHand();
        sound(pos,Sound.BLOCK_SNOW_PLACE,1.04f);
    }
    private static void detach(Ball b) {
        if(b.below!=null) { b.below.above=null; b.below=null; }
    }
    private void throwBall(Player p,Ball b) {
        if(b.mode!=Mode.CARRY || b.pickupTick==clock || flights>=caps.inFlight()) return;
        held.remove(p.getUniqueId());
        b.mode=Mode.FLIGHT; b.age=0; b.rotation.identity(); flights++;
        shapeBall(b);
        Vector direction=p.getEyeLocation().getDirection().normalize();
        Location origin=carryPoint(p,b.size);
        move(b,origin);
        b.velocity=direction.multiply(o.speed());
        sound(origin,Sound.ENTITY_SNOWBALL_THROW,.84f);
    }
    private BlockDisplay display(Location loc) { return display(loc,Material.SNOW_BLOCK); }
    private BlockDisplay display(Location loc,Material material) {
        return loc.getWorld().spawn(loc,BlockDisplay.class,d->{
            d.setBlock(material.createBlockData());
            setupDisplay(d);
        });
    }
    private static BallDecoration.Kind decorationKind(Material material) {
        return switch(material) {
            case CARROT -> BallDecoration.Kind.CARROT;
            case STICK -> BallDecoration.Kind.STICK;
            case BLACKSTONE -> BallDecoration.Kind.BLACKSTONE;
            default -> null;
        };
    }
    private ItemDisplay itemDisplay(Location loc,Material material) {
        return loc.getWorld().spawn(loc,ItemDisplay.class,d->{
            d.setItemStack(new ItemStack(material));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            setupDisplay(d);
        });
    }
    private void setupDisplay(Display d) {
        d.setPersistent(false);
        platform.setupDisplay(d);
        d.setInterpolationDuration(1);
        d.setViewRange(1.0f);
        d.setDisplayWidth(5);
        d.setDisplayHeight(5);
    }
    private Ball spawn(Location pos,UUID actor) {
        BlockDisplay model=display(pos);
        try {
            Interaction hit=platform.spawnCollider(pos,(float)o.start());
            if(hit==null) { model.remove(); return null; }
            Ball b=new Ball(pos,o.start(),model,hit,actor);
            shape(model,b.size,b.rotation,false);
            balls.put(hit.getUniqueId(),b);
            rollingCounts.add(actor); ballsByWorld.merge(pos.getWorld(),1,Integer::sum);
            return b;
        } catch(RuntimeException failure) { model.remove(); throw failure; }
    }
    private void shape(BlockDisplay d,double diameter,Quaternionf rot,boolean center) {
        float s=(float)diameter;
        Vector3f corner=rot.transform(new Vector3f(-s*.5f,-s*.5f,-s*.5f));
        if(!center) corner.add(0,s*.5f,0);
        d.setTransformation(new Transformation(corner,new Quaternionf(rot),new Vector3f(s,s,s),new Quaternionf()));
        d.setInterpolationDelay(0);
    }
    private void shapeBall(Ball b) {
        shape(b.display,b.size,b.rotation,false);
        if(b.decorations!=null) for(BallDecoration decor:b.decorations) decor.update(b.size,b.rotation);
    }
    private void retire(Ball b) {
        if(!balls.remove(b.hitbox.getUniqueId(),b)) return;
        Ball above=b.above;
        detach(b);
        if(above!=null) retire(above);
        rollingCounts.remove(b.creator);
        ballsByWorld.computeIfPresent(b.base.getWorld(),(w,count)->count<=1?null:count-1);
        if(b.mode==Mode.FLIGHT) flights--;
        held.remove(b.actor,b);
        if(b.decorations!=null) {
            for(BallDecoration decor:b.decorations) {
                decor.model.remove();
                decorationDisplays--;
            }
            b.decorations=null;
        }
        b.display.remove(); b.hitbox.remove();
    }
    private void move(Ball b,Location next) {
        boolean changed=b.base.getWorld()!=next.getWorld() || b.base.distanceSquared(next)>1e-10;
        b.base=next;
        if(changed) {
            b.display.teleport(next);
            if(b.decorations!=null) for(BallDecoration decor:b.decorations) {
                if(decor.model.isValid()) decor.model.teleport(next);
            }
        }
        Location hit=next;
        if(b.mode!=Mode.GROUND) hit=next.clone().add(0,b.size*.5,0);
        if(changed || b.hitbox.isResponsive()!=(b.mode==Mode.GROUND)) {
            b.hitbox.teleport(hit);
            if(b.hitbox.isResponsive()!=(b.mode==Mode.GROUND)) b.hitbox.setResponsive(b.mode==Mode.GROUND);
        }
    }
    private void tick() {
        clock++; guard.refill(caps);
        nearby.clear();
        if(!ballsByWorld.isEmpty()) for(Player p:Bukkit.getOnlinePlayers()) {
            World w=p.getWorld();
            if(!ballsByWorld.containsKey(w) || !allowed(p) || p.isDead() || held.containsKey(p.getUniqueId())) continue;
            Location pl=p.getLocation();
            nearby.computeIfAbsent(new Chunk(w,pl.getBlockX()>>4,pl.getBlockZ()>>4),ignored->new ArrayList<>()).add(p);
        }
        for(Iterator<Small> it=vanilla.values().iterator();it.hasNext();) {
            Small s=it.next();
            if(!s.projectile.isValid() || !s.display.isValid() || clock-s.launchTick()>200 || !o.in(s.projectile.getWorld().getName())) {
                s.display.remove();
                if(s.projectile.isValid()) s.projectile.setVisibleByDefault(s.visibility());
                visualCounts.remove(s.player()); it.remove();
            } else {
                Location to=s.projectile.getLocation(); to.setYaw(0); to.setPitch(0);
                if(loaded(to) && s.display.getLocation().distanceSquared(to)>1e-10) s.display.teleport(to);
            }
        }
        for(Ball b:List.copyOf(balls.values())) {
            if(b.below!=null && (!b.below.hitbox.isValid() || !b.below.display.isValid())) {
                retire(b.below); continue;
            }
            if(!b.display.isValid() || !b.hitbox.isValid() || !loaded(b.base) || !o.in(b.base.getWorld().getName())) {
                retire(b); continue;
            }
            switch(b.mode) {
                case GROUND -> ground(b);
                case CARRY -> {
                    Player p=Bukkit.getPlayer(b.actor);
                    if(p==null || !allowed(p) || p.isDead() || p.getWorld()!=b.base.getWorld()) retire(b);
                    else move(b,carryPoint(p,b.size));
                }
                case FLIGHT -> flight(b);
            }
        }
        processCover();
    }
    private void ground(Ball b) {
        if(++b.age>o.idle() || ++b.groundTicks>o.idle()*3) { retire(b); return; }
        if(b.above!=null || b.below!=null) {
            // Fixed while stacked: do not walk, gather or pivot underneath another cube.
            if(((clock+b.hitbox.getEntityId())&7)==0) {
                if(collides(b.base,b.size,true)) { retire(b); return; }
                if(b.below==null) {
                    Landing floor=floor(b.base.getWorld(),b.base.getX(),b.base.getY()+.04,b.base.getZ());
                    if(floor==null || Math.abs(floor.y-b.base.getY())>.065) retire(b);
                }
            }
            return;
        }
        double r=b.size*.5, reach=r+.34+o.reach();
        Location pos=b.base; World w=pos.getWorld();
        Player pushing=null; double best=Double.POSITIVE_INFINITY;
        int left=(int)Math.floor(pos.getX()-reach)>>4,right=(int)Math.floor(pos.getX()+reach)>>4;
        int north=(int)Math.floor(pos.getZ()-reach)>>4,south=(int)Math.floor(pos.getZ()+reach)>>4;
        for(int cx=left;cx<=right;cx++) for(int cz=north;cz<=south;cz++)
        for(Player p:nearby.getOrDefault(new Chunk(w,cx,cz),List.of())) {
            if(!allowed(p) || p.isDead() || held.containsKey(p.getUniqueId())) continue;
            BoundingBox pb=p.getBoundingBox();
            if(pb.getMinY()>=pos.getY()+b.size || pb.getMaxY()<=pos.getY()+.02) continue;
            double dx=pos.getX()-p.getX(),dz=pos.getZ()-p.getZ(),d=dx*dx+dz*dz;
            if(d<best && d<=reach*reach) { pushing=p; best=d; }
        }
        if(pushing!=null) {
            Vector away=pos.toVector().subtract(pushing.getLocation().toVector()).setY(0);
            if(away.lengthSquared()<1e-5) away=pushing.getLocation().getDirection().setY(0);
            if(away.lengthSquared()<1e-5) away.setX(1);
            away.normalize();
            b.actor=pushing.getUniqueId(); b.age=0;
            b.velocity=away.clone().multiply(o.push()/Math.sqrt(Math.max(1,b.size)));
            if(o.nudge()>0 && best<Math.pow(r+.24,2)) {
                Vector v=pushing.getVelocity();
                double projection=v.dot(away);
                if(projection>-o.nudge()) pushing.setVelocity(v.subtract(away.clone().multiply(projection+o.nudge())));
            }
        } else b.velocity.multiply(.72);
        boolean moving=b.velocity.lengthSquared()>.00006;
        if(!moving && !b.falling && ((clock+b.hitbox.getEntityId())&7)!=0) return;
        Location next=pos.clone();
        if(moving) next.add(b.velocity);
        if(!loaded(next) || !w.getWorldBorder().isInside(next)) { b.velocity.zero(); return; }
        Landing support=floor(w,next.getX(),pos.getY()+.12,next.getZ());
        if(support!=null && support.y<=pos.getY()+.28) {
            b.falling=support.y<pos.getY()-.28;
            next.setY(Math.max(pos.getY()-.28,support.y));
        } else if(support==null) {
            b.falling=true;
            next.subtract(0,.23,0);
        } else {
            b.velocity.zero(); return;
        }
        if(next.getY()<w.getMinHeight()-1) { retire(b); return; }
        if(collides(next,b.size)) { b.velocity.zero(); return; }
        if(next.distanceSquared(pos)>1e-8) {
            if(moving) {
                Vector v=b.velocity.clone().normalize();
                b.rotation.premul(new Quaternionf().rotateAxis((float)(b.velocity.length()/r),(float)v.getZ(),0,(float)-v.getX()));
                shapeBall(b);
            }
            move(b,next);
        }
        if(moving && pushing!=null && b.size<o.max()-1e-6 && Math.floorMod(clock+b.hitbox.getEntityId(),3)==0 && clock-b.lastCollect>=3) {
            b.lastCollect=clock;
            gather(b,pushing);
        }
    }
    private void gather(Ball b,Player p) {
        if(b.velocity.lengthSquared()<1e-8) return;
        Location pos=b.base;
        Vector across=new Vector(-b.velocity.getZ(),0,b.velocity.getX()).normalize();
        Set<Block> cells=new LinkedHashSet<>();
        if(b.size>=o.wideAt()) {
            collectColumn(b,across.clone().multiply(b.size*.40),cells);
            collectColumn(b,across.multiply(-b.size*.40),cells);
            if(cells.size()<2) collectColumn(b,new Vector(),cells);
        } else collectColumn(b,new Vector(),cells);
        b.gathered.removeIf(block->Math.abs(block.getX()+.5-pos.getX())>2+b.size
             || Math.abs(block.getZ()+.5-pos.getZ())>2+b.size || Math.abs(block.getY()-pos.getY())>2);
        for(Block block:cells) {
            if(b.size>=o.max()-1e-6 || b.gathered.contains(block) || !(block.getBlockData() instanceof Snow data)) continue;
            int units=Math.min(data.getLayers(),Math.min(o.layers(),(int)Math.ceil((o.max()-b.size)/o.growth())));
            double grown=Math.min(o.max(),b.size+units*o.growth());
            if(collides(pos,grown)) continue;
            if(!this.guard.gather()) break;
            int epoch=configEpoch;
            BlockBreakEvent guard=new BlockBreakEvent(block,p);
            guard.setDropItems(false); guard.setExpToDrop(0);
            Bukkit.getPluginManager().callEvent(guard);
            if(configEpoch!=epoch || !balls.containsKey(b.hitbox.getUniqueId())) return;
            if(guard.isCancelled() || !data.equals(block.getBlockData())) continue;
            b.gathered.add(block);
            if(o.consumeLayers()) {
                if(units>=data.getLayers()) block.setType(Material.AIR,true);
                else { data.setLayers(data.getLayers()-units); block.setBlockData(data,true); }
            }
            b.size=grown;
            b.hitbox.setInteractionWidth((float)grown); b.hitbox.setInteractionHeight((float)grown);
            shapeBall(b);
            int granted=o.particles()?this.guard.particles(4):0;
            if(granted>0) block.getWorld().spawnParticle(Particle.SNOWFLAKE,block.getLocation().add(.5,.2,.5),granted,.22,.07,.22,.035);
        }
    }
    private void collectColumn(Ball b,Vector offset,Set<Block> result) {
        Location m=b.base.clone().add(offset);
        Landing floor=floor(m.getWorld(),m.getX(),m.getY()+.14,m.getZ());
        if(floor!=null && floor.snow!=null && Math.abs(floor.y-m.getY())<.4) result.add(floor.snow);
    }
    private void flight(Ball b) {
        if(++b.age>o.flight()) { retire(b); return; }
        Location from=b.base.clone().add(0,b.size*.5,0);
        Location end=from.clone().add(b.velocity);
        if(!spanLoaded(from,end) || !end.getWorld().getWorldBorder().isInside(end)) { retire(b); return; }
        double length=b.velocity.length(),radius=b.size*.46;
        if(length<1e-8) { b.velocity.setY(-o.gravity()); return; }
        World w=from.getWorld();
        Vector dir=b.velocity.clone().multiply(1/length);
        double obstacle=length+1;
        Location stop=null;
        boolean hitLiquid=false;
        Vector side=dir.clone().crossProduct(new Vector(0,1,0));
        if(side.lengthSquared()<1e-8) side.setX(1);
        side.normalize().multiply(radius*.8);
        Vector up=dir.clone().crossProduct(side);
        for(Vector offset:List.of(new Vector(),side,side.clone().multiply(-1),up,up.clone().multiply(-1))) {
            Location start=from.clone().add(offset);
            Location rayEnd=start.clone().add(b.velocity);
            if(!spanLoaded(start,rayEnd)) { retire(b); return; }
            RayTraceResult hit=w.rayTraceBlocks(start,dir,length,FluidCollisionMode.NEVER,true);
            if(hit!=null) {
                double dist=hit.getHitPosition().distance(start.toVector());
                if(dist<obstacle) { obstacle=dist; hitLiquid=false; stop=from.clone().add(dir.clone().multiply(dist)); }
            }
            if(o.breakOnLiquid()) {
                double dist=platform.liquidDistance(start,rayEnd);
                if(dist<=length && dist<obstacle) {
                    obstacle=dist; hitLiquid=true; stop=from.clone().add(dir.clone().multiply(dist));
                }
            }
        }
        BoundingBox area=BoundingBox.of(from,end).expand(radius+.002);
        if(!spanLoaded(new Location(w,area.getMinX(),area.getMinY(),area.getMinZ()),
            new Location(w,area.getMaxX(),area.getMaxY(),area.getMaxZ()))) { retire(b); return; }
        LivingEntity target=null;
        boolean hitSnowball=false;
        for(Entity e:w.getNearbyEntities(area,ent->(ent instanceof LivingEntity || ent instanceof Interaction)
            && !ent.getUniqueId().equals(b.actor))) {
            LivingEntity living=e instanceof LivingEntity l?l:null;
            if(living==null) {
                Ball other=balls.get(e.getUniqueId());
                if(other==null || other==b || other.mode!=Mode.GROUND) continue;
            } else if(living.isDead() || (living instanceof Player p && p.getGameMode()==GameMode.SPECTATOR)) continue;
            BoundingBox box=e.getBoundingBox().expand(radius);
            RayTraceResult hit=box.rayTrace(from.toVector(),dir,length);
            double dist=box.contains(from.toVector())?0:hit==null?Double.POSITIVE_INFINITY:hit.getHitPosition().distance(from.toVector());
            if(dist<obstacle && dist<=length) {
                obstacle=dist; target=living; hitSnowball=living==null; hitLiquid=false; stop=from.clone().add(dir.clone().multiply(dist));
            }
        }
        if(stop!=null) {
            Player thrower=Bukkit.getPlayer(b.actor);
            int epoch=configEpoch;
            if(target!=null && thrower!=null && thrower.getWorld()==w && allowed(thrower) && canMove(target,b.actor)) {
                Vector beforeDamage=target.getVelocity();
                if(o.damage()>0) {
                    damageTarget=target; damageActor=b.actor; damageDenied=false;
                    try { target.damage(o.damage(),thrower); }
                    finally { damageTarget=null; damageActor=null; }
                } else {
                    damageDenied=!impactAllowed(thrower,target,b.hitbox);
                }
                if(configEpoch!=epoch || !balls.containsKey(b.hitbox.getUniqueId())) return;
                if(!target.isDead() && !damageDenied) {
                    // Keep the plugin impulse independent of the vanilla impulse from damage.
                    if(o.damage()>0 && !target.getVelocity().equals(beforeDamage)) target.setVelocity(beforeDamage);
                    target.addPotionEffect(new PotionEffect(Compat.SLOWNESS,o.slow(),o.level(b.size)-1));
                    double multiplier=o.knockMultiplier(b.size);
                    knock(target,b.velocity,o.bigKnock()*multiplier,o.bigLift()*Math.sqrt(multiplier));
                }
            }
            if(!hitSnowball && !hitLiquid) queueCover(stop,b.size,thrower);
            burst(stop,b.size); retire(b); return;
        }
        if(end.getY()-b.size*.5<w.getMinHeight()-1) { retire(b); return; }
        b.rotation.premul(new Quaternionf().rotateX((float)Math.min(.55,length/(b.size*1.5))));
        shapeBall(b);
        move(b,end.subtract(0,b.size*.5,0));
        b.velocity.multiply(.992).subtract(new Vector(0,o.gravity(),0));
    }
    private void queueCover(Location impact,double size,Player player) {
        if(!o.snowCover() || o.coverRadius()<=0 || size<o.coverMinSize() || player==null
            || player.getWorld()!=impact.getWorld() || !allowed(player)
            || caps.coverColumns()==0 || covering.size()>=caps.coverJobs()) return;
        covering.addLast(new Cover(impact,player.getUniqueId(),o,clock));
    }
    private void processCover() {
        for(int n=0;n<caps.coverColumns()&&!covering.isEmpty();n++) {
            Cover job=covering.removeFirst();
            Player actor=Bukkit.getPlayer(job.owner);
            World world=job.impact.getWorld();
            if(actor==null || actor.getWorld()!=world || !allowed(actor) || clock-job.created>160) continue;
            int x=job.x,z=job.z;
            double dx=x+.5-job.impact.getX(),dz=z+.5-job.impact.getZ();
            double squared=dx*dx+dz*dz;
            if((squared<=job.radius*job.radius || x==job.originX && z==job.originZ) && world.isChunkLoaded(x>>4,z>>4)
                && world.getWorldBorder().isInside(new Location(world,x+.5,job.impact.getY(),z+.5))) {
                Snow snow=job.layers(squared);
                for(int y=job.maxY;y>=job.minY;y--) {
                    Block place=world.getBlockAt(x,y,z);
                    Block support=place.getRelative(BlockFace.DOWN);
                    if(place.getBlockData() instanceof Snow previous) {
                        if(!o.thickenExisting() || previous.getLayers()>=snow.getLayers()) break;
                    } else {
                        if(!place.isEmpty()) break;
                        if(support.getType()==Material.SNOW) continue;
                    }
                    if(!snow.isSupported(place)) continue;
                    BlockState old=place.getState();
                    place.setBlockData(snow,false);
                    BlockPlaceEvent event=new BlockPlaceEvent(place,old,support,
                        new ItemStack(Material.SNOW),actor,true,EquipmentSlot.HAND);
                    int epoch=configEpoch;
                    Bukkit.getPluginManager().callEvent(event);
                    if((event.isCancelled() || !event.canBuild()) && snow.equals(place.getBlockData())) old.update(true,false);
                    if(configEpoch!=epoch) return;
                    break;
                }
            }
            job.advance(); if(job.more()) covering.addLast(job);
        }
    }
    private static boolean spanLoaded(Location a,Location b) {
        World w=a.getWorld();
        int ax=a.getBlockX()>>4,bx=b.getBlockX()>>4,az=a.getBlockZ()>>4,bz=b.getBlockZ()>>4;
        for(int x=Math.min(ax,bx);x<=Math.max(ax,bx);x++)
            for(int z=Math.min(az,bz);z<=Math.max(az,bz);z++) if(!w.isChunkLoaded(x,z)) return false;
        return true;
    }
    private boolean impactAllowed(Player actor,Entity target,Entity direct) {
        EntityDamageByEntityEvent query=platform.probe(actor,target,direct);
        EntityDamageByEntityEvent prior=permissionProbe;
        permissionProbe=query;
        try { Bukkit.getPluginManager().callEvent(query); }
        finally { permissionProbe=prior; }
        return !query.isCancelled();
    }
    private boolean canMove(LivingEntity target,UUID source) {
        if(target instanceof Player p) {
            return o.players() && p.getGameMode()!=GameMode.SPECTATOR && p.getGameMode()!=GameMode.CREATIVE
                && (!o.respectPvp() || p.getWorld().getPVP() || p.getUniqueId().equals(source));
        }
        return o.mobs();
    }
    private void knock(LivingEntity target,Vector velocity,double horizontal,double up) {
        if(horizontal==0 && up==0) return;
        Vector direction=velocity.clone().setY(0);
        if(direction.lengthSquared()>1e-8) direction.normalize().multiply(horizontal);
        Vector current=target.getVelocity();
        direction.add(current.clone().setY(0).multiply(.5));
        target.setVelocity(direction.setY(Math.max(current.getY(),up)));
    }
    private void burst(Location loc,double size) {
        if(o.particles()) {
            int amount=o.count()+(int)(o.extra()*size);
            World world=loc.getWorld(); double spread=.12+size*.23;
            int flakes=guard.particles(amount),blocks=guard.particles(amount/2),cloud=size>.8?guard.particles(amount/4):0;
            if(flakes>0) world.spawnParticle(Particle.SNOWFLAKE,loc,flakes,spread,spread*.72,spread,.11+size*.055);
            if(blocks>0) world.spawnParticle(Compat.BLOCK_PARTICLE,loc,blocks,spread,spread*.55,spread,.10+size*.04,Material.SNOW_BLOCK.createBlockData());
            if(cloud>0) world.spawnParticle(Particle.CLOUD,loc,cloud,spread,spread*.48,spread,.09);
        }
        sound(loc,Sound.BLOCK_SNOW_BREAK,(float)Math.max(.52,1.27-size*.21));
    }
    private void sound(Location loc,Sound sound,float pitch) {
        if(o.sounds() && o.volume()>0 && guard.sound()) loc.getWorld().playSound(loc,sound,SoundCategory.BLOCKS,o.volume(),pitch);
    }
    private static boolean loaded(Location loc) {
        World w=loc.getWorld();
        return w!=null && w.isChunkLoaded(loc.getBlockX()>>4,loc.getBlockZ()>>4);
    }
    private Landing floor(World w,double x,double y,double z) {
        int ix=(int)Math.floor(x),iz=(int)Math.floor(z),iy=(int)Math.floor(y);
        if(!w.isChunkLoaded(ix>>4,iz>>4)) return null;
        Landing highest=null;
        for(int by=Math.min(w.getMaxHeight()-1,iy+1);by>=Math.max(w.getMinHeight(),iy-2);by--) {
            Block block=w.getBlockAt(ix,by,iz);
            if(block.getBlockData() instanceof Snow snow) {
                double top=by+snow.getLayers()*.125;
                if(top<=y+.30 && (highest==null || top>highest.y)) highest=new Landing(top,block);
                continue;
            }
            if(block.isPassable()) continue;
            for(BoundingBox local:block.getCollisionShape().getBoundingBoxes()) {
                if(x<ix+local.getMinX()-1e-5 || x>ix+local.getMaxX()+1e-5 || z<iz+local.getMinZ()-1e-5 || z>iz+local.getMaxZ()+1e-5) continue;
                double top=by+local.getMaxY();
                if(top<=y+.30 && (highest==null || top>highest.y)) highest=new Landing(top,null);
            }
        }
        return highest;
    }
    private boolean collides(Location pos,double size) { return collides(pos,size,false); }
    private boolean collides(Location pos,double size,boolean exact) {
        double r=size*.45, x=pos.getX(), z=pos.getZ(), y=pos.getY();
        BoundingBox ball=exact?bounds(pos,size):new BoundingBox(x-r,y+.025,z-r,x+r,y+size*.92,z+r);
        World w=pos.getWorld();
        for(int bx=(int)Math.floor(ball.getMinX());bx<=Math.floor(ball.getMaxX());bx++)
            for(int bz=(int)Math.floor(ball.getMinZ());bz<=Math.floor(ball.getMaxZ());bz++) {
                if(!w.isChunkLoaded(bx>>4,bz>>4)) return true;
                for(int by=Math.max(w.getMinHeight(),(int)Math.floor(y));by<=Math.min(w.getMaxHeight()-1,(int)Math.floor(ball.getMaxY()));by++) {
                    Block block=w.getBlockAt(bx,by,bz);
                    if(block.getType()==Material.SNOW || block.isPassable()) continue;
                    for(BoundingBox local:block.getCollisionShape().getBoundingBoxes())
                        if(ball.overlaps(local.shift(bx,by,bz))) return true;
                }
            }
        return false;
    }
}
