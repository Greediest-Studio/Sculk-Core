package sculk.core.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.math.MathHelper;
import xy177.farmersfuturedelight.common.world.terrain.FFDDensityFunction;
import xy177.farmersfuturedelight.common.world.terrain.FFDModernWorldgenData;

/** Shared, dry cavern envelope. Coordinates are always source Y (-64..64).
 * Blended 3D terrain and cheese noise form broad halls, shelves and pillars;
 * floor/ceiling slides enclose them, like a Nether-style dimension.
 */
public final class SculkCavernNoise {
    public static boolean ENABLED = false;
    private final ThreadLocal<Context> contexts;

    public SculkCavernNoise(long seed) { contexts=ThreadLocal.withInitial(()->new Context(seed)); }

    /** Bounded, thread-local grids; neighbouring chunks share exactly the same boundary samples. */
    public Chunk chunk(int x,int z) {
        Context c=contexts.get();long key=((long)x<<32)^(z&0xffffffffL);
        Chunk result=c.chunks.get(key);
        if(result==null){result=new Chunk(c,x,z);c.chunks.put(key,result);}
        return result;
    }

    private static final class Context {
        final FFDDensityFunction terrain,cheese;
        final Map<Long,Chunk> chunks=new LinkedHashMap<Long,Chunk>(32,.75F,true){
            @Override protected boolean removeEldestEntry(Map.Entry<Long,Chunk> e){return size()>32;}
        };
        Context(long seed) {
            FFDModernWorldgenData data=new FFDModernWorldgenData(seed,4096);
            try {
                Method parse=FFDModernWorldgenData.class.getDeclaredMethod("parse",JsonElement.class);parse.setAccessible(true);
                // 1.6x wider horizontal features; the vertical envelope is not stretched by height mode.
                terrain=(FFDDensityFunction)parse.invoke(data,new JsonParser().parse("{\"type\":\"minecraft:old_blended_noise\",\"xz_scale\":0.15625,\"y_scale\":0.125,\"xz_factor\":80,\"y_factor\":160,\"smear_scale_multiplier\":8}"));
                cheese=(FFDDensityFunction)parse.invoke(data,new JsonParser().parse("{\"type\":\"minecraft:noise\",\"noise\":\"minecraft:cave_cheese\",\"xz_scale\":0.625,\"y_scale\":0.6666666666666666}"));
            }catch(ReflectiveOperationException e){throw new IllegalStateException("FFD cannot create the shared cavern noise",e);}
        }
        double sample(int x,int y,int z) {
            double c=cheese.sample(x,y,z);
            double density=terrain.sample(x,y,z)-.15+(c<0?c*.5:c);
            density=lerp(MathHelper.clamp(y/28D,0,1),2.5,density);
            return lerp(MathHelper.clamp((y-108)/20D,0,1),density,1.2);
        }
    }

    public static final class Chunk {
        public final int chunkX,chunkZ;
        private final double[] nodes=new double[5*5*17];
        private Chunk(Context c,int x,int z) {
            chunkX=x;chunkZ=z;
            for(int ix=0;ix<=4;ix++)for(int iz=0;iz<=4;iz++)for(int iy=0;iy<=16;iy++)
                nodes[index(ix,iy,iz)]=c.sample(x*16+ix*4,iy*8,z*16+iz*4);
        }
        private static int index(int x,int y,int z){return (x*5+z)*17+y;}
        /** Local X/Z may include 16 for seam validation; Y is in unchanged source coordinates. */
        public double density(int x,int sourceY,int z) {
            if(x<0||x>16||z<0||z>16||sourceY< -64||sourceY>64)throw new IllegalArgumentException("Outside cavern grid");
            int y=sourceY+64,ix=Math.min(3,x/4),iz=Math.min(3,z/4),iy=Math.min(15,y/8);
            double fx=(x-ix*4)/4D,fz=(z-iz*4)/4D,fy=(y-iy*8)/8D;
            double a=lerp(fx,nodes[index(ix,iy,iz)],nodes[index(ix+1,iy,iz)]);
            double b=lerp(fx,nodes[index(ix,iy+1,iz)],nodes[index(ix+1,iy+1,iz)]);
            double c=lerp(fx,nodes[index(ix,iy,iz+1)],nodes[index(ix+1,iy,iz+1)]);
            double d=lerp(fx,nodes[index(ix,iy+1,iz+1)],nodes[index(ix+1,iy+1,iz+1)]);
            double v=MathHelper.clamp(lerp(fz,lerp(fy,a,b),lerp(fy,c,d))*.64,-1,1);
            return v/2-v*v*v/24;
        }
    }
    private static double lerp(double t,double a,double b){return a+(b-a)*t;}
}
