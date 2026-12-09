package sculk.core.world;

/** Seeded 3D regions. Geometry and uniformly assigned biome labels use separate
 * hashes so region volume cannot favour a particular biome. No chunk reads.
 */
final class SculkCaveRegions {
    private final long seed;
    SculkCaveRegions(long seed){this.seed=seed;}

    int index(int x,int y,int z,int count){
        double px=x/160D,py=y/96D,pz=z/160D;
        int cx=(int)Math.floor(px),cy=(int)Math.floor(py),cz=(int)Math.floor(pz);
        double nearest=Double.POSITIVE_INFINITY;long selected=0;
        for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
            long cell=cell(cx+dx,cy+dy,cz+dz);
            double ax=cx+dx+.25+.5*unit(mix(cell)),ay=cy+dy+.25+.5*unit(mix(cell+1)),az=cz+dz+.25+.5*unit(mix(cell+2));
            double distance=(px-ax)*(px-ax)+(py-ay)*(py-ay)+(pz-az)*(pz-az);
            if(distance<nearest){nearest=distance;selected=cell;}
        }
        return (int)(unit(mix(selected^0xD1B54A32D192ED03L))*count);
    }

    /** A shared column offset makes a narrow, reproducible material blend at
     * borders without changing the biome used for mobs, structures or UI.
     */
    int materialOffset(int x,int z,int axis){
        // Per-block white noise tore thin cave surfaces into isolated blocks:
        // neighbouring columns could jump to palettes 24 blocks apart. Warp
        // the boundary with a smooth 16-block lattice instead. Region identity
        // and equal biome weights remain unchanged.
        int cx=x>>4,cz=z>>4;
        double tx=(x&15)/16D,tz=(z&15)/16D;
        tx=tx*tx*(3-2*tx);tz=tz*tz*(3-2*tz);
        double a=materialNode(cx,cz,axis),b=materialNode(cx+1,cz,axis);
        double c=materialNode(cx,cz+1,axis),d=materialNode(cx+1,cz+1,axis);
        double near=a+(b-a)*tx,far=c+(d-c)*tx;
        return (int)Math.round(near+(far-near)*tz);
    }
    private double materialNode(int x,int z,int axis){return unit(mix(cell(x,axis,z)^0x94D049BB133111EBL))*24-12;}
    private long cell(int x,int y,int z){return seed ^ x*0x632BE59BD9B4E019L ^ y*0x9E3779B97F4A7C15L ^ z*0xC6BC279692B5CC83L;}
    private static double unit(long hash){return (hash>>>11)*0x1.0p-53;}
    private static long mix(long value){value=(value^(value>>>30))*0xBF58476D1CE4E5B9L;value=(value^(value>>>27))*0x94D049BB133111EBL;return value^(value>>>31);}
}
