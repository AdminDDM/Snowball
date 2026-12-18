package rolano.snowball;

import net.minecraft.world.entity.Display;
import rolano.snowball.mixin.DisplayAccess;
import com.mojang.math.Transformation;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class BallDecoration {
    // Convex outline of the green pixels in the vanilla 16x16 carrot sprite.
    // It lets the green stay inside even on a face edge, while the point sticks out.
    private static final int[][] GREENS={{5,3},{7,1},{10,1},{14,2},{16,7},{16,8},{14,10},{11,10},{5,4}};
    private static final float DIAGONAL=(float)Math.sqrt(.5);
    // Bounding corners of the back end of the vanilla stick sprite, including item thickness.
    private static final int[][] STICK_ROOT={{2,12},{4,11},{5,11},{5,13},{4,14},{2,14}};
    enum Kind { CARROT, STICK, BLACKSTONE }
    final Vector3f anchor;
    final Vector3f normal;
    final Display model;
    private final Kind kind;
    private final Quaternionf tangent;
    private final Vector3f minimum=new Vector3f(Float.POSITIVE_INFINITY);
    private final Vector3f maximum=new Vector3f(Float.NEGATIVE_INFINITY);

    BallDecoration(Vector3f anchor,Vector3f normal,Kind kind,Display model,Vector3f up,Vector3f forward,float pitch) {
        this.anchor=anchor;
        this.normal=normal;
        this.model=model;
        this.kind=kind;
        if(kind==Kind.CARROT) {
            // The carrot's diagonal is perpendicular to the snow face: stem in, tip straight out.
            Vector3f stem=new Vector3f(normal).negate();
            Vector3f across=Math.abs(normal.y)<.9f?new Vector3f(0,1,0):new Vector3f(0,0,-1);
            Vector3f x=new Vector3f(stem).sub(across).mul(DIAGONAL);
            Vector3f y=new Vector3f(stem).add(across).mul(DIAGONAL);
            Quaternionf sprite=new Quaternionf().setFromNormalized(new Matrix3f()
                .setColumn(0,x).setColumn(1,y).setColumn(2,new Vector3f(x).cross(y)));
            includePixels(sprite,GREENS);
            // The ItemDisplay renderer itself rotates generated item geometry 180 degrees on Y.
            tangent=new Quaternionf(sprite).rotateY((float)Math.PI);
        } else if(kind==Kind.STICK) {
            Quaternionf sprite=stickSprite(normal,up,forward,pitch);
            includePixels(sprite,STICK_ROOT);
            tangent=new Quaternionf(sprite).rotateY((float)Math.PI);
        } else tangent=new Quaternionf().rotationTo(new Vector3f(0,0,1),normal);
    }

    private void includePixels(Quaternionf sprite,int[][] pixels) {
        for(int[] pixel:pixels) for(float depth:new float[]{-.046875f,.046875f}) {
            Vector3f corner=sprite.transform(new Vector3f(pixel[0]/16f-.5f,.5f-pixel[1]/16f,depth));
            minimum.min(corner);
            maximum.max(corner);
        }
    }

    static Quaternionf stickSprite(Vector3f normal,Vector3f up,Vector3f forward,float pitch) {
        // Use the player's up direction as the tangent on a wall. On a near-horizontal
        // face use their heading so the tilt still has a well-defined direction.
        Vector3f vertical=new Vector3f(up).fma(-up.dot(normal),normal);
        if(vertical.lengthSquared()<.04f) {
            vertical.set(forward).fma(-forward.dot(normal),normal);
            if(normal.dot(up)>0) vertical.negate();
        }
        vertical.normalize();
        // Keep enough outward component for a visible tip even at vertical view angles.
        float a=(float)Math.toRadians(-Math.clamp(pitch,-65f,65f));
        float cos=(float)Math.cos(a), sin=(float)Math.sin(a);
        Vector3f tip=new Vector3f(normal).mul(cos).fma(sin,vertical);
        Vector3f across=new Vector3f(vertical).mul(cos).fma(-sin,normal);
        Vector3f x=new Vector3f(tip).sub(across).mul(DIAGONAL);
        Vector3f y=new Vector3f(tip).add(across).mul(DIAGONAL);
        return new Quaternionf().setFromNormalized(new Matrix3f()
            .setColumn(0,x).setColumn(1,y).setColumn(2,new Vector3f(x).cross(y)));
    }

    void update(double size,Quaternionf rotation) {
        float s=(float)size;
        Quaternionf aim=new Quaternionf(rotation).mul(tangent);
        Vector3f local=new Vector3f(anchor).mul(s);
        Vector3f scale;
        if(kind!=Kind.BLACKSTONE) {
            float itemSize=kind==Kind.CARROT?Math.clamp(s*.49f,.13f,.61f):Math.clamp(s*.72f,.17f,.91f);
            float extent=s*.5f-.003f;
            local.set(
                Math.clamp(local.x,-extent-minimum.x*itemSize,extent-maximum.x*itemSize),
                Math.clamp(local.y,-extent-minimum.y*itemSize,extent-maximum.y*itemSize),
                Math.clamp(local.z,-extent-minimum.z*itemSize,extent-maximum.z*itemSize));
            scale=new Vector3f(itemSize);
        } else {
            float width=Math.clamp(s*.078f,.032f,.13f);
            local.add(tangent.transform(new Vector3f(-width*.5f,-width*.5f,-width*.30f)));
            scale=new Vector3f(width,width,width*.66f);
        }
        Vector3f offset=rotation.transform(local).add(0,s*.5f,0);
        ((DisplayAccess)model).snowball$transform(new Transformation(offset,aim,scale,new Quaternionf()));
        ((DisplayAccess)model).snowball$delay(0);
    }
}
