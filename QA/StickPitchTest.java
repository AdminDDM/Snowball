package rolano.snowroller;

import org.joml.Quaternionf;
import org.joml.Vector3f;

final class StickPitchTest {
    private static final float S=(float)Math.sqrt(.5);
    public static void main(String[] args) {
        Vector3f up=new Vector3f(0,1,0), forward=new Vector3f(0,0,1);
        Vector3f[] normals={new Vector3f(1,0,0), new Vector3f(-1,0,0),
            new Vector3f(0,0,1),new Vector3f(0,0,-1),new Vector3f(0,1,0),new Vector3f(0,-1,0)};
        for(Vector3f n:normals) {
            for(float pitch:new float[]{-90,-65,-43,-15,0,28,65,90}) {
                Quaternionf q=BallDecoration.stickSprite(n,up,forward,pitch);
                Vector3f out=q.transform(new Vector3f(S,S,0));
                double a=Math.toRadians(-Math.clamp(pitch,-65,65));
                near(out.dot(n),Math.cos(a));
                near(out.length(),1);
                if(n.y==0) near(out.y,Math.sin(a));
                Quaternionf ball=new Quaternionf().rotateX(.68f).rotateZ(.31f);
                Quaternionf inv=new Quaternionf(ball).conjugate();
                Quaternionf rotated=BallDecoration.stickSprite(n,inv.transform(new Vector3f(up)),
                    inv.transform(new Vector3f(forward)),pitch);
                Vector3f rotatedOut=new Quaternionf(ball).mul(rotated).transform(new Vector3f(S,S,0));
                near(rotatedOut.dot(ball.transform(new Vector3f(n))),Math.cos(a));
                near(rotatedOut.length(),1);
            }
        }
        System.out.println("PASS: six faces, eight view angles, upright and rolled");
    }

    private static void near(double actual,double expected) {
        if(Math.abs(actual-expected)>1e-5 || !Double.isFinite(actual)) {
            throw new AssertionError(actual+" != "+expected);
        }
    }
}
