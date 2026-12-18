package qa;

import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;

public final class SnowballQA implements ModInitializer {
    int stage,ticks,delay=50,sequence,pushRetries;
    ServerPlayer p; ServerLevel w; MinecraftServer server;
    Object engine,b,top,third; LivingEntity mob;
    Interaction hit;
    Vec3 before;
    int x,z,y=94;
    @Override public void onInitialize(){ServerTickEvents.END_SERVER_TICK.register(s->{
        if(stage<0||s.getPlayerList().getPlayers().isEmpty())return;
        if(++ticks<delay)return;
        ticks=0;delay=11;
        try {
            if(p==null){server=s;p=s.getPlayerList().getPlayers().getFirst();w=p.level();}
            step(stage++);
        } catch(Throwable ex){
            fail(ex);
        }
    });}
    static Object field(Object o,String name)throws Exception{
        var cls=o instanceof Class<?> c?c:o.getClass();
        var f=cls.getDeclaredField(name);f.setAccessible(true);return f.get(o instanceof Class<?>?null:o);
    }
    static void set(Object o,String name,Object value)throws Exception{
        var f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);
    }
    void fail(Throwable ex){
        stage=-1;ex.printStackTrace();record("FAIL "+ex.toString());
    }
    void record(String s) {
        try{Files.writeString(Path.of("qa-results.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception e){throw new RuntimeException(e);}
        System.out.println("SNOWQ "+s);
    }
    void check(boolean ok,String name){if(!ok)throw new AssertionError(name);record("PASS "+name);}
    @SuppressWarnings("unchecked") Collection<Object> balls()throws Exception {return ((Map<Integer,Object>)field(engine,"balls")).values();}
    @SuppressWarnings("unchecked") Map<UUID,Object> small()throws Exception {return (Map<UUID,Object>)field(engine,"small");}
    boolean exists(Object ref)throws Exception{return balls().contains(ref);}
    Vec3 v(Object o)throws Exception {return (Vec3)field(o,"base");}
    double size(Object o)throws Exception{return (double)field(o,"size");}
    String mode(Object o)throws Exception{return field(o,"mode").toString();}
    Interaction hit(Object o)throws Exception{return (Interaction)field(o,"hit");}
    List<?> decor(Object o)throws Exception{return (List<?>)field(o,"decorations");}
    void cmd(String c){server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),c);}
    void go(double dx,double dy,double dz,float yaw,float pitch){p.connection.teleport(x+dx,y+dy,z+dz,yaw,pitch);}
    void item(Item i,int n){p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(i,n));}
    void empty(){p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);}
    BlockPos block(int dx,int dy,int dz){return new BlockPos(x+dx,y+dy,z+dz);}
    void blockClick(int dx,int dz,boolean snowy) {
        var b=block(dx,snowy?0:-1,dz);
        p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
            new BlockHitResult(new Vec3(b.getX()+.5,b.getY()+(snowy?.125:1),b.getZ()+.5),Direction.UP,b,false),++sequence));
    }
    void use(Object target)throws Exception { use(target,0,.62); }
    void use(Object target,double xoff,double yoff)throws Exception {
        p.connection.handleInteract(new ServerboundInteractPacket(hit(target).getId(),InteractionHand.MAIN_HAND,new Vec3(size(target)*xoff,size(target)*yoff,-size(target)*.49),false));
    }
    void swing(){p.connection.handleAnimate(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));}
    void placeAt(int dx,int dz) {
        w.setBlockAndUpdate(block(dx,0,dz),Blocks.SNOW.defaultBlockState());item(Items.SNOWBALL,12);blockClick(dx,dz,true);
    }
    Object find(double x1,double z1)throws Exception {
        for(var o:balls())if(Math.abs(v(o).x-(x+x1))<.8&&Math.abs(v(o).z-(z+z1))<.8)return o;return null;
    }
    void step(int t)throws Exception{
        switch(t){
            case 0 -> {
                engine=((Map<?,?>)field(Class.forName("rolano.snowball.SnowballMod"),"ENGINES")).get(server);
                check(engine!=null,server.isDedicatedServer()?"dedicated Fabric server with unmodded client":"integrated Fabric server");
                x=p.getBlockX();z=p.getBlockZ();
                p.setGameMode(GameType.SURVIVAL);
                w.getGameRules().set(GameRules.SPAWN_MOBS,false,server);
                cmd("fill "+(x-12)+" "+(y-1)+" "+(z-12)+" "+(x+12)+" "+(y-1)+" "+(z+12)+" minecraft:stone");
                cmd("fill "+(x-12)+" "+y+" "+(z-12)+" "+(x+12)+" "+y+" "+(z+12)+" minecraft:snow");
                go(.5,0,.5,180,0);item(Items.SNOWBALL,8);delay=20;
            }
            case 1 -> { p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND,++sequence,180,0));delay=2; }
            case 2 -> {
                check(small().size()==1,"vanilla snowball gained a cube display");
                Object s=small().values().iterator().next();
                var snow=(net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball)field(s,"projectile");
                check(Identifier.withDefaultNamespace("air").equals(snow.getItem().get(DataComponents.ITEM_MODEL)),"original sprite hidden with vanilla air model");
                go(.5,0,.5,0,45);delay=10;
            }
            case 3 -> {placeAt(0,2);check(p.swinging,"native hand swing visible to server");}
            case 4 -> {
                b=find(.5,2.5);
                check(b!=null&&p.getMainHandItem().getCount()==11,"RMB creation spends exactly one snowball");
                before=v(b);go(.12,0,2.15,0,0);delay=9;
            }
            case 5 -> {
                check(v(b).x>before.x+.02&&v(b).z>before.z+.02,"diagonal rolling");
                var v=v(b);go(v.x-x-.30,0,v.z-z-.26,0,0);delay=10;
            }
            case 6 -> {
                if(size(b)<=.38&&pushRetries++<6){
                    var pos=v(b);go(pos.x-x-.28,0,pos.z-z-.27,0,0);stage=6;delay=7;break;
                }
                check(size(b)>.38,"rolling collects snow layers and grows");
                var pos=v(b);go(pos.x-x,0,pos.z-z-1.6,0,37);delay=6;item(Items.CARROT,2);
            }
            case 7 -> {use(b,-.23,.42);}
            case 8 -> {
                check(decor(b).size()==1&&p.getMainHandItem().getCount()==1,"precise carrot decoration consumes one item");
                item(Items.STICK,2);use(b,.01,.64);
            }
            case 9 -> {
                check(decor(b).size()==2,"stick decoration");
                item(Items.BLACKSTONE,2);use(b,.23,.43);
            }
            case 10 -> {
                check(decor(b).size()==3,"blackstone decoration");
                empty();use(b);
            }
            case 11 -> {
                check(mode(b).equals("CARRY")&&decor(b).size()==3,"pickup keeps all decorations");
                var v=v(b);check(v.y>p.getY()+p.getBbHeight(),"carried above head");
                go(1.5,0,1.0,0,41);delay=6;
            }
            case 12 -> {blockClick(1,3,true);}
            case 13 -> {
                check(mode(b).equals("GROUND")&&decor(b).size()==3,"RMB puts down same decorated cube");
                go(3.5,0,1.6,0,37);delay=6;
            }
            case 14 -> {placeAt(3,3);}
            case 15 -> {
                top=find(3.5,3.5);check(top!=null,"second cube");
                empty();use(top);
            }
            case 16 -> {
                go(1.5,0,1.7,0,38);delay=6;
            }
            case 17 -> use(b);
            case 18 -> {
                check(field(top,"below")==b&&field(b,"above")==top,"two cubes stack");
                go(4.5,0,1.7,0,36);delay=6;
            }
            case 19 -> placeAt(4,3);
            case 20 -> {
                third=find(4.5,3.5);check(third!=null,"third cube");
                empty();use(third);
            }
            case 21 -> {go(1.5,0,1.7,0,38);delay=6;}
            case 22 -> use(top);
            case 23 -> {
                check(field(third,"below")==top,"three cubes form a snowman");
                p.connection.handleAttack(new ServerboundAttackPacket(hit(b).getId()));
            }
            case 24 -> {
                check(balls().isEmpty(),"punching supporting cube clears stack");
                go(.5,0,.5,0,30);delay=6;
            }
            case 25 -> placeAt(0,2);
            case 26 -> { b=find(.5,2.5);check(b!=null,"recreated after cleanup");empty();use(b); }
            case 27 -> {
                check(mode(b).equals("CARRY"),"pickup before flight");
                mob=EntityTypes.CREEPER.create(w,EntitySpawnReason.COMMAND);
                mob.setNoGravity(true);((Mob)mob).setNoAi(true);mob.setPos(x+.5,y+.5,z+4.5);w.addFreshEntity(mob);
                go(.5,0,.5,0,19);delay=6;
            }
            case 28 -> {swing();check(mode(b).equals("FLIGHT"),"air left click launches cube");delay=18;}
            case 29 -> {
                check(!exists(b)&&mob.getHealth()<20&&mob.hasEffect(MobEffects.SLOWNESS),"large throw damages and slows a mob");
                check(small().isEmpty(),"small snowball visuals expire");
                cmd("snowball reload");check(balls().isEmpty()&&small().isEmpty(),"reload clears temporary entities");
                go(.5,0,.5,0,35);delay=6;
            }
            case 30 -> placeAt(0,2);
            case 31 -> {
                b=find(.5,2.5);check(b!=null,"target cube for projectile check");
                var snow=new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(w,p,new ItemStack(Items.SNOWBALL));
                var hitPos=v(b).add(0,size(b)*.5,0);
                snow.setPos(hitPos.x,hitPos.y,hitPos.z-.75);
                snow.setDeltaMovement(0,0,.95);
                w.addFreshEntity(snow);delay=8;
            }
            case 32 -> {
                check(exists(b),"small snowball shatters without breaking grounded cube");
                var arrow=new Arrow(w,p.getX(),p.getEyeY(),p.getZ(),new ItemStack(Items.ARROW),null);
                arrow.setOwner(p);
                var h=v(b).add(0,size(b)*.5,0);
                arrow.setPos(h.x,h.y,h.z-.80);
                arrow.setDeltaMovement(0,0,1.1);w.addFreshEntity(arrow);
                delay=9;
            }
            case 33 -> {
                check(!exists(b),"arrow shatters grounded cube");
                check(Files.isRegularFile(Path.of("config/snowball.yml")),"default configuration generated");
                record("ALL PASS "+(server.isDedicatedServer()?"dedicated":"integrated"));stage=-1;
            }
        }
    }
}
