package rolano.snowball;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.math.Transformation;
import java.io.IOException;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.*;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rolano.snowball.mixin.*;

public final class SnowballMod implements ModInitializer {
    private static Engine get(ServerLevel level) { return ENGINES.get(level.getServer()); }
    private static final Map<MinecraftServer,Engine> ENGINES=new IdentityHashMap<>();
    private static final Identifier AIR_MODEL=Identifier.withDefaultNamespace("air");

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTING.register(server->{try {
            ENGINES.put(server,new Engine(server,Config.read()));
        } catch(IOException e) { throw new IllegalStateException("Snowball could not read config/snowball.yml",e); }});
        ServerLifecycleEvents.SERVER_STOPPING.register(server->{var e=ENGINES.remove(server); if(e!=null)e.clear();});
        ServerTickEvents.END_SERVER_TICK.register(server->{var e=ENGINES.get(server); if(e!=null)e.tick();});
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            var e=ENGINES.get(server); if(e!=null)e.leave(handler.player.getUUID());
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity,level)->{
            var e=get(level);
            if(e!=null&&entity instanceof Snowball snow)e.addSmall(level,snow);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity,level)->{
            var e=get(level);
            if(e!=null && entity instanceof Hit hit && hit.ball!=null)e.retire(hit.ball);
        });
        UseBlockCallback.EVENT.register((player,world,hand,hit)->{
            if(!(player instanceof ServerPlayer p)||!(world instanceof ServerLevel w))return InteractionResult.PASS;
            var e=get(w); return e==null?InteractionResult.PASS:e.useBlock(p,hand,hit);
        });
        UseItemCallback.EVENT.register((player,world,hand)->{
            if(!(player instanceof ServerPlayer p)||!(world instanceof ServerLevel w))return InteractionResult.PASS;
            var e=get(w);
            if(e!=null&&e.held.containsKey(p.getUUID())) {e.lastUse.put(p.getUUID(),e.clock);return InteractionResult.FAIL;}
            return InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player,world,hand,target,hit)->{
            if(!(player instanceof ServerPlayer p)||!(world instanceof ServerLevel w)||target instanceof Hit)return InteractionResult.PASS;
            var e=get(w);
            if(e!=null&&e.held.containsKey(p.getUUID())){e.lastUse.put(p.getUUID(),e.clock);return InteractionResult.FAIL;}
            return InteractionResult.PASS;
        });
        AttackBlockCallback.EVENT.register((player,world,hand,pos,face)->{
            if(!(player instanceof ServerPlayer p)||!(world instanceof ServerLevel w)||hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
            var e=get(w);
            if(e==null||!e.held.containsKey(p.getUUID()))return InteractionResult.PASS;
            if(w.mayInteract(p,pos))e.launch(p);
            return InteractionResult.FAIL;
        });
        AttackEntityCallback.EVENT.register((player,world,hand,target,hit)->{
            if(!(player instanceof ServerPlayer p)||!(world instanceof ServerLevel w)||hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
            var e=get(w); if(e==null)return InteractionResult.PASS;
            if(e.held.containsKey(p.getUUID())){ e.launch(p);return InteractionResult.FAIL; }
            if(target instanceof Hit h && h.ball!=null) {
                if(e.reachable(p,h.ball)&&e.opt.breakOnHit())e.breakBall(h.ball,p);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,selection)->{
            command(dispatcher,"snowball"); command(dispatcher,"snowroller");
        });
    }
    private static void command(CommandDispatcher<CommandSourceStack> dispatcher,String name) {
        dispatcher.register(Commands.literal(name).requires(s->s.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
            .then(Commands.literal("reload").executes(c->{
                var e=ENGINES.get(c.getSource().getServer());
                if(e==null)return 0;
                try { var next=Config.read(); e.clear();e.load(next); }
                catch(IOException ex){ c.getSource().sendFailure(Component.literal(ex.getMessage()));return 0; }
                c.getSource().sendSuccess(()->Component.literal("Snowball reloaded; active snowballs cleared."),false);
                return 1;
            })));
    }
    public static void swing(ServerPlayer p,InteractionHand hand) {
        var e=get(p.level());
        if(e!=null && hand==InteractionHand.MAIN_HAND && e.held.containsKey(p.getUUID())
            && e.clock-e.lastUse.getOrDefault(p.getUUID(),e.clock-100)>2) e.launch(p);
    }
    public static boolean hasSmallVisual(Snowball snowball) {
        if(!(snowball.level() instanceof ServerLevel world)) return false;
        var e=get(world);
        return e!=null && e.small.containsKey(snowball.getUUID());
    }
    public static boolean projectileHit(Projectile projectile,HitResult hit) {
        if(!(projectile.level() instanceof ServerLevel world)) return false;
        var e=get(world); if(e==null)return false;
        if(hit instanceof EntityHitResult er && er.getEntity() instanceof Hit h && h.ball!=null && h.ball.mode==Mode.GROUND) {
            var owner=projectile.getOwner();
            if(projectile instanceof Snowball) {
                e.removeSmall(projectile.getUUID());
                e.burst(world,hit.getLocation(),e.opt.normalSize());
                projectile.discard();
                return true;
            }
            if(e.opt.breakOnProjectile() && owner instanceof ServerPlayer p && e.allowed(p) && world.mayInteract(p,BlockPos.containing(h.ball.base)))e.breakBall(h.ball,p);
            else if(e.opt.breakOnProjectile() && !(owner instanceof Player))e.breakBall(h.ball,null);
            return false;
        }
        if(projectile instanceof Snowball) {
            var old=e.removeSmall(projectile.getUUID());
            if(old!=null) {
                if(hit instanceof EntityHitResult er && er.getEntity() instanceof ServerPlayer p
                    && projectile.getOwner() instanceof ServerPlayer actor && e.allowed(actor)
                    && e.opt.players() && (!e.opt.respectPvp() || world.getGameRules().get(GameRules.PVP))
                    && (actor.getTeam()==null || actor.getTeam()!=p.getTeam() || actor.getTeam().isAllowFriendlyFire())
                    && !p.isCreative() && !p.isSpectator())
                    e.knock(p,projectile.getDeltaMovement(),e.opt.knock(),e.opt.lift());
                e.burst(world,hit.getLocation(),e.opt.normalSize());
            }
        }
        return false;
    }

    private enum Mode { GROUND,CARRY,FLIGHT }
    private static final class Hit extends Interaction {
        Ball ball;
        Hit(ServerLevel w){super(EntityTypes.INTERACTION,w);}
        @Override public boolean canBeHitByProjectile(){return isAlive()&&ball!=null&&ball.mode==Mode.GROUND;}
        @Override public boolean save(ValueOutput out){return false;}
        @Override public boolean saveAsPassenger(ValueOutput out){return false;}
        @Override public InteractionResult interact(Player player,InteractionHand hand,Vec3 at) {
            if(player instanceof ServerPlayer p && ball!=null) {
                var e=SnowballMod.get(p.level()); if(e!=null)return e.useBall(p,hand,ball,at);
            }
            return InteractionResult.PASS;
        }
        void size(double value,boolean usable) {
            var mix=(InteractionAccess)(Object)this;
            float size=usable?(float)value:0;
            mix.snowball$width(size);mix.snowball$height(size);mix.snowball$response(usable);
        }
    }
    private static final class BlockModel extends Display.BlockDisplay {
        BlockModel(ServerLevel w) {super(EntityTypes.BLOCK_DISPLAY,w);}
        @Override public boolean save(ValueOutput out){return false;}
        @Override public boolean saveAsPassenger(ValueOutput out){return false;}
    }
    private static final class ItemModel extends Display.ItemDisplay {
        ItemModel(ServerLevel w) {super(EntityTypes.ITEM_DISPLAY,w);}
        @Override public boolean save(ValueOutput out){return false;}
        @Override public boolean saveAsPassenger(ValueOutput out){return false;}
    }
    private static final class Ball {
        final ServerLevel level;
        final UUID creator;
        final Hit hit;
        final BlockModel model;
        final Quaternionf rotation=new Quaternionf();
        final Set<BlockPos> gathered=new HashSet<>();
        final List<BallDecoration> decorations=new ArrayList<>();
        Vec3 base,velocity=Vec3.ZERO;
        double size;
        UUID actor;
        int age,groundTicks,pickup,collect;
        boolean falling;
        Mode mode=Mode.GROUND;
        Ball above,below;
        Ball(ServerLevel w,UUID p,Hit h,BlockModel m,Vec3 pos,double s) {
            level=w;creator=actor=p;hit=h;model=m;base=pos;size=s;h.ball=this;
        }
    }
    private record Small(Snowball projectile,BlockModel model,UUID creator,ItemStack original,int since) {}
    private record Chunk(ServerLevel level,int x,int z) {}
    private record Floor(double y,BlockPos snow) {}
    private record DecClick(int target,int at) {}
    private static final class Cover {
        final ServerLevel level; final Vec3 p; final UUID actor; final int since,maxX,minZ,maxZ; int x,z;
        Cover(ServerLevel level,Vec3 p,UUID actor,int since,double radius) {
            this.level=level;this.p=p;this.actor=actor;this.since=since;
            x=floorInt(p.x-radius);maxX=floorInt(p.x+radius);
            z=minZ=floorInt(p.z-radius);maxZ=floorInt(p.z+radius);
        }
        boolean next(){if(++z>maxZ){z=minZ;x++;}return x<=maxX;}
    }
    private static final class Engine {
        final MinecraftServer server;
        final Map<Integer,Ball> balls=new LinkedHashMap<>();
        final Map<UUID,Ball> held=new HashMap<>();
        final Map<UUID,Small> small=new HashMap<>();
        final Map<UUID,Integer> lastCreate=new HashMap<>(),lastUse=new HashMap<>();
        final Map<UUID,DecClick> lastDecor=new HashMap<>();
        final Map<ServerLevel,Integer> worlds=new IdentityHashMap<>();
        final Map<Chunk,List<ServerPlayer>> nearby=new HashMap<>();
        final ArrayDeque<Cover> covering=new ArrayDeque<>();
        final ArrayDeque<Runnable> spawnVisuals=new ArrayDeque<>();
        final Guardrails limits=new Guardrails();
        final Guardrails.Counts ballCounts=new Guardrails.Counts(),smallCounts=new Guardrails.Counts();
        Options opt;
        Guardrails.Caps caps;
        int clock,flights,decorations;
        Engine(MinecraftServer server,Config config) {this.server=server;load(config);}
        void load(Config config) {opt=Options.load(config);caps=Guardrails.Caps.read(config);limits.refill(caps);}
        boolean in(ServerLevel w) {
            var id=w.dimension().identifier();
            String legacy=id.equals(Identifier.withDefaultNamespace("overworld"))?"world":
                id.equals(Identifier.withDefaultNamespace("the_nether"))?"world_nether":
                id.equals(Identifier.withDefaultNamespace("the_end"))?"world_the_end":id.getPath();
            return opt.in(id.toString())||opt.in(id.getPath())||opt.in(legacy);
        }
        boolean allowed(ServerPlayer p){return p.isAlive()&&!p.isSpectator()&&in(p.level());}
        void leave(UUID id){var b=held.get(id);if(b!=null)retire(b);lastUse.remove(id);lastCreate.remove(id);lastDecor.remove(id);}
        void clear() {
            for(Ball b:List.copyOf(balls.values()))retire(b);
            for(UUID id:List.copyOf(small.keySet()))removeSmall(id);
            held.clear();lastCreate.clear();lastUse.clear();lastDecor.clear();nearby.clear();worlds.clear();covering.clear();spawnVisuals.clear();
            ballCounts.clear();smallCounts.clear();flights=decorations=0;
        }
        boolean reachable(ServerPlayer p,Ball b) {
            return allowed(p)&&p.level()==b.level&&b.mode==Mode.GROUND&&p.canInteractWithLevel()
                && bounds(b.base,b.size).distanceToSqr(p.getEyePosition())<=Math.pow(p.entityInteractionRange()+.25,2)
                && b.level.mayInteract(p,BlockPos.containing(b.base));
        }
        boolean canModify(ServerPlayer p,ServerLevel w,BlockPos pos,ItemStack item) {
            return p.level()==w&&w.mayInteract(p,pos)&&w.getWorldBorder().isWithinBounds(pos)
                && p.mayUseItemAt(pos,Direction.UP,item);
        }
        InteractionResult useBlock(ServerPlayer p,InteractionHand hand,BlockHitResult click) {
            if(!allowed(p)||hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
            var w=p.level(); var spot=click.getBlockPos();var item=p.getMainHandItem();
            var carrying=held.get(p.getUUID());
            if(carrying!=null) {
                lastUse.put(p.getUUID(),clock);
                if(carrying.level==w && opt.putDown() && canModify(p,w,spot,item) && putDown(p,carrying,spot))
                    return InteractionResult.SUCCESS_SERVER;
                return InteractionResult.FAIL;
            }
            if(!opt.rolling()||!item.is(Items.SNOWBALL)||!w.getBlockState(spot).is(Blocks.SNOW))return InteractionResult.PASS;
            if(!canModify(p,w,spot,item)|| !ballCounts.canReserve(p.getUUID(),caps.balls(),caps.ballsEach())||
               worlds.getOrDefault(w,0)>=opt.limit()||clock-lastCreate.getOrDefault(p.getUUID(),clock-100)<caps.spawnGap())return InteractionResult.FAIL;
            var f=floor(w,spot.getX()+.5,spot.getY()+.5,spot.getZ()+.5);
            if(f==null)return InteractionResult.FAIL;
            var v=new Vec3(spot.getX()+.5,f.y,spot.getZ()+.5);
            if(collides(w,v,opt.start(),false)||overlap(w,v,opt.start(),null,null))return InteractionResult.FAIL;
            var b=spawn(w,p.getUUID(),v,opt.start());
            if(b==null)return InteractionResult.FAIL;
            b.gathered.add(spot.immutable());lastCreate.put(p.getUUID(),clock);
            if(opt.consumeItem()&&!p.isCreative()) item.shrink(1);
            sound(w,v,SoundEvents.SNOW_PLACE,1.08f);
            return InteractionResult.SUCCESS_SERVER;
        }
        InteractionResult useBall(ServerPlayer p,InteractionHand hand,Ball b,Vec3 clicked) {
            lastUse.put(p.getUUID(),clock);
            if(hand!=InteractionHand.MAIN_HAND||!reachable(p,b))return InteractionResult.FAIL;
            var carrying=held.get(p.getUUID());
            if(carrying!=null)return opt.stack()&&stack(p,carrying,b)?InteractionResult.SUCCESS_SERVER:InteractionResult.FAIL;
            var item=p.getMainHandItem();
            var kind=item.is(Items.CARROT)?BallDecoration.Kind.CARROT:item.is(Items.STICK)?BallDecoration.Kind.STICK:
                item.is(Items.BLACKSTONE)?BallDecoration.Kind.BLACKSTONE:null;
            if(opt.decorate()&&kind!=null)return decorate(p,b,clicked,item,kind)?InteractionResult.SUCCESS_SERVER:InteractionResult.FAIL;
            var previous=lastDecor.get(p.getUUID());
            if(b.above!=null||previous!=null&&previous.target==b.hit.getId()&&clock-previous.at<=3)return InteractionResult.FAIL;
            detach(b);b.mode=Mode.CARRY;b.actor=p.getUUID();b.pickup=clock;b.velocity=Vec3.ZERO;b.rotation.identity();
            held.put(b.actor,b);b.hit.size(b.size,false);shape(b);move(b,carryPoint(p));
            sound(b.level,b.base,SoundEvents.SNOW_STEP,1.16f);
            return InteractionResult.SUCCESS_SERVER;
        }
        boolean decorate(ServerPlayer p,Ball b,Vec3 point,ItemStack item,BallDecoration.Kind kind) {
            if(b.decorations.size()>=opt.decoPerBall()||decorations>=opt.decoDisplays()||
               clock-Optional.ofNullable(lastDecor.get(p.getUUID())).map(DecClick::at).orElse(clock-100)<=3)return false;
            double h=b.size*.5;
            if(!finite(point)||Math.abs(point.x)>h+.05||Math.abs(point.z)>h+.05||point.y<-.05||point.y>b.size+.05)return false;
            var inv=new Quaternionf(b.rotation).conjugate();
            var center=b.base.add(0,h,0);
            var start=rotate(inv,p.getEyePosition().subtract(center));
            var end=rotate(inv,point.add(0,-h,0));
            var dir=end.subtract(start).normalize();
            var ray=List.of(new AABB(-h,-h,-h,h,h,h));
            var trace=AABB.clip(ray,start,end.add(dir.scale(Math.min(.6,b.size*.38))),BlockPos.ZERO);
            if(trace==null)return false;
            var loc=trace.getLocation().scale(1/b.size);
            var n=trace.getDirection().getUnitVec3();
            var anchor=vf(loc);var normal=vf(n);
            for(var d:b.decorations)if(d.normal.equals(normal)&&d.anchor.distanceSquared(anchor)<.0036f)return false;
            double yaw=Math.toRadians(p.getYRot());
            var up=inv.transform(new Vector3f(0,1,0));
            var forward=inv.transform(new Vector3f(-(float)Math.sin(yaw),0,(float)Math.cos(yaw)));
            Display model=kind==BallDecoration.Kind.BLACKSTONE?blockModel(b.level,b.base,Blocks.BLACKSTONE.defaultBlockState()):itemModel(b.level,b.base,item);
            if(model==null)return false;
            var deco=new BallDecoration(anchor,normal,kind,model,up,forward,p.getXRot());
            deco.update(b.size,b.rotation);b.decorations.add(deco);decorations++;b.age=0;
            lastDecor.put(p.getUUID(),new DecClick(b.hit.getId(),clock));
            if(!p.isCreative())item.shrink(1);
            sound(b.level,b.base,switch(kind){case BLACKSTONE->SoundEvents.STONE_PLACE;case STICK->SoundEvents.WOOD_PLACE;case CARROT->SoundEvents.SNOW_STEP;},1.3f);
            return true;
        }
        Ball spawn(ServerLevel w,UUID id,Vec3 v,double size) {
            var m=blockModel(w,v,Blocks.SNOW_BLOCK.defaultBlockState());
            if(m==null)return null;
            var h=new Hit(w);h.size(size,true);h.setPos(v.x,v.y,v.z);
            if(!w.addFreshEntity(h)){m.discard();return null;}
            var b=new Ball(w,id,h,m,v,size);
            balls.put(h.getId(),b);ballCounts.add(id);worlds.merge(w,1,Integer::sum);
            shape(b);return b;
        }
        void retire(Ball b) {
            if(!balls.remove(b.hit.getId(),b))return;
            b.hit.ball=null;
            detach(b);if(b.above!=null){var above=b.above;b.above=null;above.below=null;retire(above);}
            if(b.mode==Mode.FLIGHT)flights--;if(b.mode==Mode.CARRY)held.remove(b.actor,b);
            b.hit.discard();b.model.discard();
            for(var d:b.decorations)d.model.discard();
            decorations-=b.decorations.size();ballCounts.remove(b.creator);
            worlds.computeIfPresent(b.level,(w,n)->n<=1?null:n-1);
        }
        void breakBall(Ball b,ServerPlayer p) {
            if(b.mode!=Mode.GROUND)return;
            queueCover(b.level,b.base,b.size,p);burst(b.level,b.base.add(0,b.size*.42,0),b.size);retire(b);
        }
        boolean putDown(ServerPlayer p,Ball b,BlockPos clicked) {
            if(clock<=b.pickup)return false;
            var floor=floor(b.level,clicked.getX()+.5,clicked.getY()+.76,clicked.getZ()+.5);
            if(floor==null||floor.y<clicked.getY()-.1)return false;
            var v=new Vec3(clicked.getX()+.5,floor.y,clicked.getZ()+.5);
            if(!b.level.getWorldBorder().isWithinBounds(BlockPos.containing(v))||collides(b.level,v,b.size,false)||
               bounds(v,b.size).intersects(p.getBoundingBox())||overlap(b.level,v,b.size,b,null))return false;
            put(b,v);sound(b.level,v,SoundEvents.SNOW_PLACE,.88f);return true;
        }
        boolean stack(ServerPlayer p,Ball b,Ball support) {
            if(b.level!=support.level||clock<=b.pickup||support.above!=null||b.size>support.size+1e-6)return false;
            int depth=1;var root=support;
            while(root.below!=null){root=root.below;depth++;}
            if(depth>=opt.stackLimit()||!supported(root))return false;
            var v=support.base.add(0,support.size,0);
            if(v.y+b.size>b.level.getMaxY()+1 || collides(b.level,v,b.size,true) ||
               bounds(v,b.size).intersects(p.getBoundingBox())||overlap(b.level,v,b.size,b,support)||
               !b.level.getWorldBorder().isWithinBounds(BlockPos.containing(v)))return false;
            if(depth==1){if(collides(root.level,root.base,root.size,true))return false;root.rotation.identity();shape(root);}
            for(var part=support;part!=null;part=part.below){part.age=0;part.velocity=Vec3.ZERO;}
            b.below=support;support.above=b;
            put(b,v);sound(b.level,v,SoundEvents.SNOW_PLACE,1.04f);return true;
        }
        void put(Ball b,Vec3 v) {
            held.remove(b.actor,b);b.mode=Mode.GROUND;b.falling=false;b.age=0;b.velocity=Vec3.ZERO;b.rotation.identity();
            b.hit.size(b.size,true);shape(b);move(b,v);
        }
        boolean overlap(ServerLevel w,Vec3 v,double size,Ball ignore,Ball support) {
            var box=bounds(v,size).deflate(1e-5);
            for(var other:balls.values())if(other!=ignore&&other!=support&&other.level==w&&other.mode==Mode.GROUND&&box.intersects(bounds(other.base,other.size)))return true;
            return false;
        }
        void launch(ServerPlayer p) {
            var b=held.get(p.getUUID());
            if(b==null||!allowed(p)||b.level!=p.level()||clock-b.pickup<=2||flights>=caps.inFlight())return;
            held.remove(b.actor,b);b.mode=Mode.FLIGHT;b.age=0;b.rotation.identity();flights++;
            shape(b);move(b,carryPoint(p));b.velocity=p.getLookAngle().normalize().scale(opt.speed());
            sound(b.level,b.base,SoundEvents.SNOWBALL_THROW,.84f);
        }
        void addSmall(ServerLevel w,Snowball snow) {
            if(!opt.normal()||!(snow.getOwner() instanceof ServerPlayer player)||!allowed(player)||
               !smallCounts.canReserve(player.getUUID(),caps.visuals(),caps.visualsEach())||small.containsKey(snow.getUUID()))return;
            // Do not add a display reentrantly while vanilla is still inserting the projectile.
            if(spawnVisuals.size()>=caps.visuals())return;
            spawnVisuals.addLast(()->{
                if(get(w)!=this||!snow.isAlive()||snow.level()!=w||!opt.normal()||!allowed(player)||!smallCounts.canReserve(player.getUUID(),caps.visuals(),caps.visualsEach())||small.containsKey(snow.getUUID()))return;
                var m=blockModel(w,snow.position(),Blocks.SNOW_BLOCK.defaultBlockState());
                if(m==null)return;
                transform(m,opt.normalSize(),new Quaternionf(),true);
                var original=snow.getItem().copy();var hidden=original.copy();hidden.set(DataComponents.ITEM_MODEL,AIR_MODEL);
                snow.setItem(hidden);
                small.put(snow.getUUID(),new Small(snow,m,player.getUUID(),original,clock));smallCounts.add(player.getUUID());
            });
        }
        Small removeSmall(UUID id) {
            var s=small.remove(id);
            if(s!=null){s.model.discard();if(s.projectile.isAlive())s.projectile.setItem(s.original);smallCounts.remove(s.creator);}
            return s;
        }
        void tick() {
            clock++;limits.refill(caps);
            while(!spawnVisuals.isEmpty())spawnVisuals.removeFirst().run();
            nearby.clear();
            if(!worlds.isEmpty())for(var p:server.getPlayerList().getPlayers()) {
                var w=p.level();
                if(worlds.containsKey(w)&&allowed(p)&&!held.containsKey(p.getUUID()))nearby.computeIfAbsent(
                    new Chunk(w,p.blockPosition().getX()>>4,p.blockPosition().getZ()>>4),k->new ArrayList<>()).add(p);
            }
            for(var s:List.copyOf(small.values())){
                var snow=s.projectile;
                if(!snow.isAlive()||!s.model.isAlive()||snow.level()!=s.model.level()||clock-s.since>200||
                    !loaded((ServerLevel)s.model.level(),snow.position()))removeSmall(snow.getUUID());
                else set(s.model,snow.position());
            }
            for(var b:List.copyOf(balls.values())){
                if(!balls.containsKey(b.hit.getId()))continue;
                if(!in(b.level)||!b.model.isAlive()||!b.hit.isAlive()||!loaded(b.level,b.base)){retire(b);continue;}
                switch(b.mode){
                    case GROUND -> ground(b);
                    case CARRY -> {
                        var p=server.getPlayerList().getPlayer(b.actor);
                        if(p==null||p.level()!=b.level||!allowed(p)||p.position().distanceToSqr(b.base)>144)retire(b);
                        else move(b,carryPoint(p));
                    }
                    case FLIGHT -> flight(b);
                }
            }
            processCover();
        }
        void ground(Ball b) {
            if(++b.age>opt.idle()||++b.groundTicks>opt.idle()*3){retire(b);return;}
            var v=b.base;var w=b.level;var radius=b.size*.5;
            if(b.below!=null||b.above!=null){
                if(((clock+b.hit.getId())&7)==0&&(collides(w,v,b.size,true)||(b.below==null&&!supported(b))))retire(b);
                return;
            }
            double reach=radius+.34+opt.reach(),best=Double.POSITIVE_INFINITY;
            ServerPlayer pushing=null;
            for(int x=floorInt(v.x-reach)>>4;x<=floorInt(v.x+reach)>>4;x++)
                for(int z=floorInt(v.z-reach)>>4;z<=floorInt(v.z+reach)>>4;z++)
                    for(var p:nearby.getOrDefault(new Chunk(w,x,z),List.of())){
                        var pb=p.getBoundingBox();
                        if(pb.minY>=v.y+b.size||pb.maxY<=v.y+.02||!w.mayInteract(p,BlockPos.containing(v)))continue;
                        var d=p.position().subtract(v).multiply(1,0,1).lengthSqr();
                        if(d<best&&d<=reach*reach){best=d;pushing=p;}
                    }
            if(pushing!=null){
                var away=v.subtract(pushing.position()).multiply(1,0,1);
                if(away.lengthSqr()<1e-5)away=pushing.getLookAngle().multiply(1,0,1);
                if(away.lengthSqr()<1e-5)away=new Vec3(1,0,0);
                away=away.normalize();b.age=0;b.actor=pushing.getUUID();
                b.velocity=away.scale(opt.push()/Math.sqrt(Math.max(1,b.size)));
                if(opt.nudge()>0&&best<Math.pow(radius+.24,2)) {
                    var current=pushing.getDeltaMovement();var projection=current.dot(away);
                    if(projection>-opt.nudge())impulse(pushing,current.subtract(away.scale(projection+opt.nudge())));
                }
            } else b.velocity=b.velocity.scale(.72);
            boolean moving=b.velocity.lengthSqr()>.00006;
            if(!moving&&!b.falling&&((clock+b.hit.getId())&7)!=0)return;
            var next=moving?v.add(b.velocity):v;
            if(!loaded(w,next)||!w.getWorldBorder().isWithinBounds(BlockPos.containing(next))){b.velocity=Vec3.ZERO;return;}
            var f=floor(w,next.x,v.y+.12,next.z);
            if(f!=null&&f.y<=v.y+.28){b.falling=f.y<v.y-.28;next=new Vec3(next.x,Math.max(v.y-.28,f.y),next.z);}
            else if(f==null){b.falling=true;next=next.add(0,-.23,0);}
            else{b.velocity=Vec3.ZERO;return;}
            if(next.y<w.getMinY()-1){retire(b);return;}
            if(collides(w,next,b.size,false)){b.velocity=Vec3.ZERO;return;}
            if(next.distanceToSqr(v)>1e-8){
                if(moving){var d=b.velocity.normalize();b.rotation.premul(new Quaternionf().rotateAxis((float)(b.velocity.length()/radius),(float)d.z,0,(float)-d.x)).normalize();shape(b);}
                move(b,next);
            }
            if(moving&&pushing!=null&&b.size<opt.max()-1e-6&&Math.floorMod(clock+b.hit.getId(),3)==0&&clock-b.collect>=3){
                b.collect=clock;gather(b,pushing);
            }
        }
        void gather(Ball b,ServerPlayer p) {
            var v=b.base;var w=b.level;
            if(b.velocity.lengthSqr()<1e-8)return;
            var side=new Vec3(-b.velocity.z,0,b.velocity.x).normalize().scale(b.size*.40);
            Set<BlockPos> cells=new LinkedHashSet<>();
            if(b.size>=opt.wideAt()) {column(b,v.add(side),cells);column(b,v.subtract(side),cells);}
            if(cells.size()<(b.size>=opt.wideAt()?2:1))column(b,v,cells);
            b.gathered.removeIf(pos->Math.abs(pos.getX()+.5-v.x)>2+b.size||Math.abs(pos.getZ()+.5-v.z)>2+b.size||Math.abs(pos.getY()-v.y)>2);
            for(var pos:cells){
                if(b.size>=opt.max()-1e-6||b.gathered.contains(pos)||!canModify(p,w,pos,new ItemStack(Items.SNOWBALL)))continue;
                var state=w.getBlockState(pos);
                if(!state.is(Blocks.SNOW))continue;
                int layers=state.getValue(SnowLayerBlock.LAYERS);
                int units=Math.min(layers,Math.min(opt.layers(),(int)Math.ceil((opt.max()-b.size)/opt.growth())));
                double newSize=Math.min(opt.max(),b.size+units*opt.growth());
                if(collides(w,v,newSize,false))continue;
                if(!limits.gather())break;
                if(!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(w,p,pos,state,w.getBlockEntity(pos))
                    ||w.getBlockState(pos)!=state||!balls.containsKey(b.hit.getId()))continue;
                b.gathered.add(pos.immutable());
                if(opt.consumeLayers()&&!w.setBlock(pos,units==layers?Blocks.AIR.defaultBlockState():state.setValue(SnowLayerBlock.LAYERS,layers-units),Block.UPDATE_ALL))continue;
                b.size=newSize;b.hit.size(newSize,true);shape(b);
                if(opt.particles()){int count=limits.particles(4);if(count>0)w.sendParticles(ParticleTypes.SNOWFLAKE,
                    pos.getX()+.5,pos.getY()+.2,pos.getZ()+.5,count,.22,.07,.22,.035);}
            }
        }
        void column(Ball b,Vec3 v,Set<BlockPos> cells) {
            var f=floor(b.level,v.x,v.y+.14,v.z);
            if(f!=null&&f.snow!=null&&Math.abs(f.y-v.y)<.4)cells.add(f.snow);
        }
        void flight(Ball b) {
            if(++b.age>opt.flight()){retire(b);return;}
            var w=b.level;var from=b.base.add(0,b.size*.5,0);var end=from.add(b.velocity);
            double radius=b.size*.46,length=b.velocity.length();
            var area=new AABB(from,end).inflate(radius+.002);
            if(!spanLoaded(w,area)||!w.getWorldBorder().isWithinBounds(BlockPos.containing(end))||end.y-b.size*.5<w.getMinY()-1){retire(b);return;}
            if(length<1e-8){b.velocity=new Vec3(0,-opt.gravity(),0);return;}
            var dir=b.velocity.scale(1/length);
            var side=dir.cross(new Vec3(0,1,0));if(side.lengthSqr()<1e-8)side=new Vec3(1,0,0);
            side=side.normalize().scale(radius*.8);
            var up=dir.cross(side);
            double nearest=length+1;
            Vec3 stop=null;
            boolean liquid=false,snowball=false;
            LivingEntity target=null;
            for(var shift:List.of(Vec3.ZERO,side,side.reverse(),up,up.reverse())){
                var a=from.add(shift);var z=end.add(shift);
                var solid=w.clip(new ClipContext(a,z,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,b.hit));
                if(solid.getType()!=HitResult.Type.MISS){
                    double d=solid.getLocation().distanceTo(a);
                    if(d<nearest){nearest=d;stop=from.add(dir.scale(d));liquid=false;}
                }
                if(opt.breakOnLiquid()){
                    var impact=w.clip(new ClipContext(a,z,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,b.hit));
                    var fluid=w.getFluidState(impact.getBlockPos());
                    if(impact.getType()!=HitResult.Type.MISS&&(fluid.is(FluidTags.WATER)||fluid.is(FluidTags.LAVA))){
                        double d=impact.getLocation().distanceTo(a);
                        if(d<=nearest){nearest=d;stop=from.add(dir.scale(d));liquid=true;}
                    }
                }
            }
            for(var entity:w.getEntities(b.hit,area,e->!e.getUUID().equals(b.actor)&&
                (e instanceof LivingEntity l&&l.isAlive()&&!l.isSpectator()||e instanceof Hit h&&h.ball!=null&&h.ball.mode==Mode.GROUND))){
                var box=entity.getBoundingBox().inflate(radius);
                var hit=box.contains(from)?Optional.of(from):box.clip(from,end);
                if(hit.isEmpty())continue;
                double d=hit.get().distanceTo(from);
                if(d<nearest){nearest=d;stop=hit.get();liquid=false;target=entity instanceof LivingEntity l?l:null;snowball=target==null;}
            }
            if(stop!=null){
                var p=server.getPlayerList().getPlayer(b.actor);
                if(p!=null&&p.level()==w&&allowed(p)&&target!=null&&affects(b,p,target)){
                    var before=target.getDeltaMovement();
                    boolean applied=opt.damage()<=0||target.hurtServer(w,w.damageSources().playerAttack(p),(float)opt.damage());
                    if(applied&&target.isAlive()){
                        if(opt.damage()>0)target.setDeltaMovement(before);
                        target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,opt.slow(),opt.level(b.size)-1),p);
                        double m=opt.knockMultiplier(b.size);
                        knock(target,b.velocity,opt.bigKnock()*m,opt.bigLift()*Math.sqrt(m));
                    }
                }
                if(!liquid&&!snowball)queueCover(w,stop,b.size,p);
                burst(w,stop,b.size);retire(b);return;
            }
            b.rotation.premul(new Quaternionf().rotateX((float)Math.min(.55,length/(b.size*1.5)))).normalize();
            shape(b);move(b,end.add(0,-b.size*.5,0));
            b.velocity=b.velocity.scale(.992).add(0,-opt.gravity(),0);
        }
        boolean affects(Ball b,ServerPlayer p,LivingEntity target) {
            if(!(target instanceof ServerPlayer victim))return opt.mobs();
            return opt.players()&&!victim.isCreative()&&!victim.isSpectator()&&
                (!opt.respectPvp()||b.level.getGameRules().get(GameRules.PVP))&&p.canHarmPlayer(victim);
        }
        void queueCover(ServerLevel w,Vec3 p,double size,ServerPlayer actor) {
            if(!opt.snowCover()||opt.coverRadius()<=0||size<opt.coverMinSize()||actor==null||actor.level()!=w||
               !allowed(actor)||caps.coverColumns()==0||covering.size()>=caps.coverJobs())return;
            covering.addLast(new Cover(w,p,actor.getUUID(),clock,opt.coverRadius()));
        }
        void processCover() {
            for(int n=0;n<caps.coverColumns()&&!covering.isEmpty();n++){
                var job=covering.removeFirst();var w=job.level;
                var p=server.getPlayerList().getPlayer(job.actor);
                if(p==null||p.level()!=w||!allowed(p)||clock-job.since>160)continue;
                var r=opt.coverRadius();
                double dx=job.x+.5-job.p.x,dz=job.z+.5-job.p.z,d2=dx*dx+dz*dz;
                boolean core=job.x==floorInt(job.p.x)&&job.z==floorInt(job.p.z);
                if((core||d2<=r*r)&&w.hasChunk(job.x>>4,job.z>>4)){
                    int depth=core?opt.centerLayers():opt.coverLayers()+(int)Math.round((opt.centerLayers()-opt.coverLayers())*(1-Math.min(1,Math.sqrt(d2)/r)));
                    var state=Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,depth);
                    for(int y=Math.min(w.getMaxY(),floorInt(job.p.y)+1);y>=Math.max(w.getMinY()+1,floorInt(job.p.y)-4);y--){
                        var pos=new BlockPos(job.x,y,job.z);var old=w.getBlockState(pos);
                        if(old.is(Blocks.SNOW)){
                            if(!opt.thickenExisting()||old.getValue(SnowLayerBlock.LAYERS)>=depth)break;
                        }else if(!old.isAir())break;
                        else if(w.getBlockState(pos.below()).is(Blocks.SNOW))continue;
                        if(!state.canSurvive(w,pos))continue;
                        if(canModify(p,w,pos,new ItemStack(Items.SNOW)))w.setBlock(pos,state,Block.UPDATE_ALL);
                        break;
                    }
                }
                if(job.next())covering.addLast(job);
            }
        }
        void knock(LivingEntity target,Vec3 direction,double horizontal,double up) {
            if(horizontal==0&&up==0)return;
            var old=target.getDeltaMovement();
            var v=direction.multiply(1,0,1).normalize().scale(horizontal).add(old.multiply(.5,0,.5));
            impulse(target,new Vec3(v.x,Math.max(old.y,up),v.z));
        }
        void burst(ServerLevel w,Vec3 p,double size) {
            if(opt.particles()){
                int amount=opt.count()+(int)(opt.extra()*size);
                double spread=.12+size*.23;
                particles(w,ParticleTypes.SNOWFLAKE,p,limits.particles(amount),spread,.72,.11+size*.055);
                particles(w,new BlockParticleOption(ParticleTypes.BLOCK,Blocks.SNOW_BLOCK.defaultBlockState()),p,limits.particles(amount/2),spread,.55,.10+size*.04);
                if(size>.8)particles(w,ParticleTypes.CLOUD,p,limits.particles(amount/4),spread,.48,.09);
            }
            sound(w,p,SoundEvents.SNOW_BREAK,(float)Math.max(.52,1.27-size*.21));
        }
        void sound(ServerLevel w,Vec3 v,SoundEvent snd,float pitch){
            if(opt.sounds()&&opt.volume()>0&&limits.sound())w.playSound(null,v.x,v.y,v.z,snd,SoundSource.BLOCKS,opt.volume(),pitch);
        }
    }

    private static void particles(ServerLevel w,ParticleOptions type,Vec3 v,int n,double spread,double y,double speed){
        if(n>0)w.sendParticles(type,v.x,v.y,v.z,n,spread,spread*y,spread,speed);
    }
    private static void impulse(Entity entity,Vec3 v){entity.setDeltaMovement(v);entity.hurtMarked=true;entity.needsSync=true;}
    private static boolean finite(Vec3 v){return v!=null&&Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);}
    private static int floorInt(double d){return (int)Math.floor(d);}
    private static Vec3 carryPoint(ServerPlayer p){return p.position().add(0,p.getBbHeight()+get(p.level()).opt.carryHeight(),0);}
    private static Vector3f vf(Vec3 v){return new Vector3f((float)v.x,(float)v.y,(float)v.z);}
    private static Vec3 rotate(Quaternionf q,Vec3 v){var r=q.transform(vf(v));return new Vec3(r.x,r.y,r.z);}
    private static void detach(Ball b){if(b.below!=null){b.below.above=null;b.below=null;}}
    private static void set(Entity e,Vec3 v){if(e.position().distanceToSqr(v)>1e-10)e.setPos(v.x,v.y,v.z);}
    private static void move(Ball b,Vec3 v){b.base=v;set(b.hit,v);set(b.model,v);for(var d:b.decorations)set(d.model,v);}
    private static void shape(Ball b){transform(b.model,b.size,b.rotation,false);for(var d:b.decorations)d.update(b.size,b.rotation);}
    private static void transform(Display d,double width,Quaternionf rot,boolean center){
        float s=(float)width;var translation=rot.transform(new Vector3f(-s*.5f));
        if(!center)translation.add(0,s*.5f,0);
        var a=(DisplayAccess)d;
        a.snowball$transform(new Transformation(translation,new Quaternionf(rot),new Vector3f(s),new Quaternionf()));
        a.snowball$delay(0);
    }
    private static void setup(Display d,Vec3 v) {
        d.setPos(v.x,v.y,v.z);
        var a=(DisplayAccess)d;
        a.snowball$interpolate(1);a.snowball$teleport(1);a.snowball$width(5);a.snowball$height(5);
    }
    private static BlockModel blockModel(ServerLevel w,Vec3 v,BlockState state){
        var m=new BlockModel(w);setup(m,v);((BlockDisplayAccess)(Object)m).snowball$block(state);
        return w.addFreshEntity(m)?m:null;
    }
    private static ItemModel itemModel(ServerLevel w,Vec3 v,ItemStack item){
        var m=new ItemModel(w);setup(m,v);((ItemDisplayAccess)(Object)m).snowball$item(new ItemStack(item.getItem()));
        return w.addFreshEntity(m)?m:null;
    }
    private static AABB bounds(Vec3 v,double size){double r=size*.5;return new AABB(v.x-r,v.y,v.z-r,v.x+r,v.y+size,v.z+r);}
    private static boolean loaded(ServerLevel w,Vec3 v){return w.hasChunk(floorInt(v.x)>>4,floorInt(v.z)>>4);}
    private static boolean spanLoaded(ServerLevel w,AABB a){
        for(int x=floorInt(a.minX)>>4;x<=floorInt(a.maxX)>>4;x++)
            for(int z=floorInt(a.minZ)>>4;z<=floorInt(a.maxZ)>>4;z++)if(!w.hasChunk(x,z))return false;
        return true;
    }
    private static boolean supported(Ball b){var f=floor(b.level,b.base.x,b.base.y+.04,b.base.z);return f!=null&&Math.abs(f.y-b.base.y)<=.065;}
    private static Floor floor(ServerLevel w,double x,double y,double z){
        int ix=floorInt(x),iz=floorInt(z),iy=floorInt(y);
        if(!w.hasChunk(ix>>4,iz>>4))return null;
        Floor high=null;
        for(int by=Math.min(w.getMaxY(),iy+1);by>=Math.max(w.getMinY(),iy-2);by--){
            var pos=new BlockPos(ix,by,iz);var state=w.getBlockState(pos);
            if(state.is(Blocks.SNOW)){
                double top=by+state.getValue(SnowLayerBlock.LAYERS)*.125;
                if(top<=y+.30&&(high==null||top>high.y))high=new Floor(top,pos);
            }else for(var a:state.getCollisionShape(w,pos).toAabbs()){
                if(x<ix+a.minX-1e-5||x>ix+a.maxX+1e-5||z<iz+a.minZ-1e-5||z>iz+a.maxZ+1e-5)continue;
                double top=by+a.maxY;
                if(top<=y+.30&&(high==null||top>high.y))high=new Floor(top,null);
            }
        }
        return high;
    }
    private static boolean collides(ServerLevel w,Vec3 pos,double size,boolean exact){
        double r=size*.45;var a=exact?bounds(pos,size):new AABB(pos.x-r,pos.y+.025,pos.z-r,pos.x+r,pos.y+size*.92,pos.z+r);
        if(!spanLoaded(w,a))return true;
        var m=new BlockPos.MutableBlockPos();
        for(int x=floorInt(a.minX);x<=floorInt(a.maxX);x++)for(int z=floorInt(a.minZ);z<=floorInt(a.maxZ);z++)
            for(int y=Math.max(w.getMinY(),floorInt(a.minY));y<=Math.min(w.getMaxY(),floorInt(a.maxY));y++){
                m.set(x,y,z);var state=w.getBlockState(m);
                if(state.is(Blocks.SNOW))continue;
                for(var rect:state.getCollisionShape(w,m).toAabbs())if(a.intersects(rect.move(x,y,z)))return true;
            }
        return false;
    }
}
