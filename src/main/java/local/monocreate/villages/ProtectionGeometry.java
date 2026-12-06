package local.monocreate.villages;

import java.util.List;

/** Immutable primitive geometry, no world/registry reads. Local MIT, AI-assisted Nov26. */
public final class ProtectionGeometry {
    public record Bounds(int minX,int minY,int minZ,int maxX,int maxY,int maxZ) {
        public Bounds {
            if(minX>maxX || minY>maxY || minZ>maxZ)throw new IllegalArgumentException("Inverted bounds");
        }
        public boolean contains(int x,int y,int z) {
            return x>=minX && x<=maxX && y>=minY && y<=maxY && z>=minZ && z<=maxZ;
        }
    }
    public static Bounds envelope(List<Bounds> pieces,boolean tidal,int minBuildY,int above) {
        if(pieces.isEmpty() || above<0)throw new IllegalArgumentException("Missing envelope");
        int x0=Integer.MAX_VALUE,y0=Integer.MAX_VALUE,z0=Integer.MAX_VALUE;
        int x1=Integer.MIN_VALUE,y1=Integer.MIN_VALUE,z1=Integer.MIN_VALUE;
        for(var b:pieces) {
            x0=Math.min(x0,b.minX);y0=Math.min(y0,b.minY);z0=Math.min(z0,b.minZ);
            x1=Math.max(x1,b.maxX);y1=Math.max(y1,b.maxY);z1=Math.max(z1,b.maxZ);
        }
        int horizontal=tidal?64:40;
        // Expand the FULL envelope, then round outwards. floorDiv is essential below zero.
        x0=Math.multiplyExact(Math.floorDiv(Math.subtractExact(x0,horizontal),16),16);
        z0=Math.multiplyExact(Math.floorDiv(Math.subtractExact(z0,horizontal),16),16);
        x1=Math.addExact(Math.multiplyExact(Math.floorDiv(Math.addExact(x1,horizontal),16),16),15);
        z1=Math.addExact(Math.multiplyExact(Math.floorDiv(Math.addExact(z1,horizontal),16),16),15);
        return new Bounds(x0,tidal?minBuildY:Math.max(minBuildY,Math.subtractExact(y0,16)),z0,
                x1,Math.addExact(y1,above),z1);
    }

    public interface Column {
        boolean water(int y);
        boolean support(int y);
        // Requires independent provenance, e.g. a pre-structure terrain capture.
        // A block type/heightmap alone cannot prove a natural supporting floor.
        default boolean reliableSeabed(int y) {return false;}
    }
    /** Literal supporting block minus FOUR. Deep ambiguous water/underwater floors err downward.
     * Reads must be supplied from an already-loaded immutable column by the future adapter.
     */
    public static int tidalBottom(Column column,int minY,int topY) {
        if(topY<minY)throw new IllegalArgumentException("Inverted column");
        int lowestWater=Integer.MAX_VALUE;
        for(int y=topY;;y--) {
            if(column.water(y))lowestWater=y;
            if(y==minY)break;
        }
        if(lowestWater==Integer.MAX_VALUE || lowestWater==minY)return minY;
        for(int y=lowestWater-1;;y--) {
            if(column.support(y))return column.reliableSeabed(y)?(int)Math.max(minY,(long)y-4):minY;
            if(y==minY)return minY;
        }
    }
    private ProtectionGeometry() {}
}
