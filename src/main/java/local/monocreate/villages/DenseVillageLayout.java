package local.monocreate.villages;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Comparator;
import java.util.Arrays;
import java.util.ArrayDeque;
import java.util.Set;

/** Layout 7: inward-facing columns, connected lanes and a small-piece gap-filling pass. */
public final class DenseVillageLayout {
    public static final int WIDTH = 81;
    public static final int CLEARANCE = 32;
    public record Cell(int x, int z) {}
    public record FenceMerge(Cell cell,boolean crops) {}
    public record Building(WalledLayout.Part part, int yOffset, Cell approach, int beds, String role, boolean infill,String kind) {
        public Building(WalledLayout.Part part,int yOffset,Cell approach,int beds,String role,boolean infill) {
            this(part,yOffset,approach,beds,role,infill,"building");
        }
        public boolean agriculture() {return kind.equals("farm") || kind.equals("animals");}
    }
    public record Plan(long seed, String theme, List<Building> buildings, long[] paths) {
        public Plan { buildings = List.copyOf(buildings); paths = paths.clone(); }
        public boolean road(int x, int z) {
            if (x < 0 || z < 0 || x >= WIDTH || z >= WIDTH) return false;
            int index = z * WIDTH + x, word = index >>> 6;
            return word < paths.length && (paths[word] & (1L << (index & 63))) != 0;
        }
        public int beds() { return buildings.stream().mapToInt(Building::beds).sum(); }
        public List<Cell> residents() {
            List<Cell> cells = new ArrayList<>();
            for (Building b : buildings) {
                for (int i = 0; i < b.beds() && cells.size() < 20; i++) cells.add(b.approach());
            }
            return List.copyOf(cells);
        }
    }
    public static List<WalledLayout.Part> wallsFor(int version) {
        if(version != 7) throw new IllegalArgumentException("Unsupported village layout version: "+version);
        return AuthoredPerimeter.WALLS;
    }

    public static String theme(String biome) {
        if (biome.contains("desert") || biome.contains("badlands") || biome.contains("dune")) return "desert";
        if (biome.contains("savanna")) return "savanna";
        if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice")) return "snowy";
        if (biome.contains("taiga") || biome.contains("boreal") || biome.contains("spruce")) return "taiga";
        return "plains";
    }

    public static Plan create(long seed,String theme) {
        for(int attempt=0;attempt<12;attempt++) {
            Plan plan;
            try {plan=pack(seed+attempt*0x9E3779B97F4A7C15L,theme);}
            catch(IllegalStateException unroutable) {continue;}
            if(plan.beds()>=12 && plan.buildings().stream().anyMatch(Building::agriculture)
                    && plan.buildings().stream().anyMatch(b->b.role().equals("smith"))
                    && plan.buildings().stream().anyMatch(b->b.role().equals("civic"))) return plan;
        }
        throw new IllegalStateException("Could not fit required housing/workplaces and actual agriculture for "+theme);
    }

    private static Plan pack(long seed,String theme) {
        Random random = new Random(seed);
        var catalog = BuildingCatalog.available().stream().filter(e -> e.theme().equals(theme)).toList();
        if (catalog.isEmpty()) throw new IllegalArgumentException("Unknown architecture: " + theme);
        List<Building> buildings = new ArrayList<>();
        BitSet paths = new BitSet(WIDTH * WIDTH);
        // Both gate throats and the full spine are exactly x=39..40. Shared lanes are ONE wide.
        road(paths,39,0,41,80); road(paths,3,39,77,41);
        road(paths,36,36,44,44);
        for(int z=38;z<=42;z++) paths.clear(z*WIDTH+38,z*WIDTH+43);
        road(paths,3,3,77,4); road(paths,3,76,77,77);
        road(paths,3,3,4,77); road(paths,76,3,77,77);
        CornerAccess.roads(paths);
        BitSet mandatory=(BitSet)paths.clone();
        Map<String,Integer> used = new HashMap<>();
        Map<String,Integer> roles = new HashMap<>();
        Map<String,Integer> families = new HashMap<>();
        boolean agriculture=false;
        int enclosures=0;
        int beds = 0;
        int[] order = {0,1,2,3};
        for (int i = 3; i > 0; i--) { int j=random.nextInt(i+1),t=order[i]; order[i]=order[j]; order[j]=t; }
        for (int quadrant : order) {
            // Work from the main street toward the outside wall. Every primary entrance
            // faces inward (east in local coordinates); rear columns share parallel alleys.
            int lane = 34;
            while (lane >= 5) {
                int z = 0, columnWidth = 0;
                List<Building> column = new ArrayList<>();
                while (z <= 29) {
                    List<BuildingCatalog.Entry> fits = new ArrayList<>();
                    for (var e : catalog) {
                        int turn = (northTurn(e.facing())+1)%4;
                        int w = turn % 2 == 0 ? e.width() : e.depth();
                        int d = turn % 2 == 0 ? e.depth() : e.width();
                        if(w>lane || d>34-z || used.getOrDefault(e.id(),0)>=2) continue;
                        if(e.kind().equals("animals") && enclosures>=3) continue;
                        int[] opposite=WalledLayout.rotate(e.width()-1,e.depth()-1,turn);
                        var trial=rotatePart(new WalledLayout.Part(e.id(),lane-1-Math.max(0,opposite[0]),
                                z-Math.min(0,opposite[1]),turn,e.width(),e.height(),e.depth()),quadrant);
                        if(!AuthoredPerimeter.reserved(WalledLayout.bounds(trial))) fits.add(e);
                    }
                    if (fits.isEmpty()) {z++;continue;}
                    if(lane==34) {
                        var important=fits.stream().filter(e->!e.agriculture() && !e.role().equals("utility")
                                && (!e.role().equals("home") || e.beds()>=3)).toList();
                        if(!important.isEmpty()) fits=new ArrayList<>(important);
                    } else if(!agriculture) {
                        var growing=fits.stream().filter(BuildingCatalog.Entry::agriculture).toList();
                        if(!growing.isEmpty()) fits=new ArrayList<>(growing);
                    }
                    String wanted = roles.getOrDefault("smith",0)==0 ? "smith"
                            : roles.getOrDefault("civic",0)==0 ? "civic"
                            : roles.getOrDefault("food",0)==0 ? "food"
                            : lane!=34 && beds < 12 ? "home" : null;
                    var preferred = fits.stream().filter(e -> e.role().equals(wanted)).toList();
                    if (!preferred.isEmpty()) fits = new ArrayList<>(preferred);
                    int leastFamily=fits.stream().mapToInt(e->families.getOrDefault(e.family(),0)).min().orElse(0);
                    var novel=fits.stream().filter(e->families.getOrDefault(e.family(),0)==leastFamily).toList();
                    if(!novel.isEmpty()) fits=new ArrayList<>(novel);
                    // Avoid filling the fort with repeated residences or the same profession.
                    int bestRoleCount = fits.stream().mapToInt(e -> roles.getOrDefault(e.role(),0)).min().orElse(0);
                    if (wanted == null && random.nextInt(4)!=0) {
                        int limit=bestRoleCount+1;
                        var diverse=fits.stream().filter(e -> roles.getOrDefault(e.role(),0)<=limit).toList();
                        if (!diverse.isEmpty()) fits=new ArrayList<>(diverse);
                    }
                    var chosen=fits.get(random.nextInt(fits.size()));
                    int turn=(northTurn(chosen.facing())+1)%4;
                    int[] opposite=WalledLayout.rotate(chosen.width()-1,chosen.depth()-1,turn);
                    int px=lane-1-Math.max(0,opposite[0]),pz=z-Math.min(0,opposite[1]);
                    int[] entrance=WalledLayout.rotate(chosen.entranceX(),chosen.entranceZ(),turn);
                    var local=new WalledLayout.Part(chosen.id(),px,pz,turn,chosen.width(),chosen.height(),chosen.depth());
                    var world=rotatePart(local,quadrant);
                    var approach=transform(px+entrance[0]+1,pz+entrance[1],quadrant);
                    column.add(new Building(world,1-chosen.entranceY(),approach,chosen.beds(),chosen.role(),false,chosen.kind()));
                    if(lane==34) {
                        // Actual street frontage: a one-wide doorstep link, not a second
                        // continuous road running beside the main street.
                        paths.set(approach.z()*WIDTH+approach.x());
                    }
                    used.merge(chosen.id(),1,Integer::sum); roles.merge(chosen.role(),1,Integer::sum);
                    families.merge(chosen.family(),1,Integer::sum);agriculture |= chosen.agriculture();
                    if(chosen.kind().equals("animals")) enclosures++;
                    beds += chosen.beds();
                    int w=turn%2==0?chosen.width():chosen.depth();
                    int d=turn%2==0?chosen.depth():chosen.width();
                    z += d+1; columnWidth=Math.max(columnWidth,w);
                }
                if (column.isEmpty()) break;
                buildings.addAll(column);
                lane -= columnWidth+1;
            }
        }
        // Keep fixtures off paths and reserve their footprint before filling remaining plots.
        for(var p:TownSquare.LAMP_COLUMNS) paths.clear(p.z()*WIDTH+p.x());
        connectDoors(paths,buildings);
        fillGaps(buildings,paths,catalog,used,random,theme);
        pruneRoads(paths,mandatory,buildings);
        return new Plan(seed,theme,buildings,paths.toLongArray());
    }

    private record Gap(Building building,WalledLayout.Rect bounds,int priority,int area,int facing,int[] access,long tie) {}
    private record Fit(BuildingCatalog.Entry entry,int turn,int outwardX,int outwardZ,int entryX,int entryZ,
                       int minX,int minZ,int maxX,int maxZ,int rank) {}

    private static void fillGaps(List<Building> buildings,BitSet paths,List<BuildingCatalog.Entry> catalog,
                                 Map<String,Integer> used,Random random,String theme) {
        BitSet occupied=(BitSet)paths.clone();
        BitSet walkingBlocked=new BitSet(WIDTH*WIDTH);
        CornerAccess.blockWalking(occupied);CornerAccess.blockWalking(walkingBlocked);
        buildings.forEach(b->mark(occupied,WalledLayout.bounds(b.part()),1));
        buildings.forEach(b->mark(walkingBlocked,WalledLayout.bounds(b.part()),0));
        for(var p:TownSquare.LAMP_COLUMNS) { occupied.set(p.z()*WIDTH+p.x()); walkingBlocked.set(p.z()*WIDTH+p.x()); }
        occupied.set(AuthoredPerimeter.BELL.z()*WIDTH+AuthoredPerimeter.BELL.x());
        walkingBlocked.set(AuthoredPerimeter.BELL.z()*WIDTH+AuthoredPerimeter.BELL.x());
        for(int z=38;z<=42;z++) { occupied.set(z*WIDTH+38,z*WIDTH+43);walkingBlocked.set(z*WIDTH+38,z*WIDTH+43); }
        BitSet tightOccupied=(BitSet)walkingBlocked.clone(); tightOccupied.or(paths);
        int[][] prefix=prefix(occupied);
        int[][] tightPrefix=prefix(tightOccupied);
        int[] parent=new int[WIDTH*WIDTH], distance=new int[WIDTH*WIDTH];
        Arrays.fill(parent,-1); Arrays.fill(distance,5);
        var queue=new ArrayDeque<Integer>();
        for(int i=paths.nextSetBit(0);i>=0;i=paths.nextSetBit(i+1)) {
            int x=i%WIDTH,z=i/WIDTH;
            if(x>=3 && x<=77 && z>=3 && z<=77 && !walkingBlocked.get(i)) {
                parent[i]=i; distance[i]=0; queue.add(i);
            }
        }
        // A tiny plot need not touch existing paving: allow a short ONE-wide access spur
        // through an empty yard, up to four blocks, without routing through another building.
        while(!queue.isEmpty()) {
            int i=queue.remove(); if(distance[i]>=4) continue;
            int x=i%WIDTH,z=i/WIDTH;
            for(int next:new int[]{i-1,i+1,i-WIDTH,i+WIDTH}) {
                int nx=next%WIDTH,nz=next/WIDTH;
                if(nx<3 || nx>77 || nz<3 || nz>77 || Math.abs(nx-x)+Math.abs(nz-z)!=1) continue;
                if(parent[next]>=0 || walkingBlocked.get(next)) continue;
                parent[next]=i; distance[next]=distance[i]+1; queue.add(next);
            }
        }
        var small=new ArrayList<>(catalog.stream().filter(e->e.width()<=11 && e.depth()<=11
                && used.getOrDefault(e.id(),0)<2).toList());
        small.addAll(BuildingCatalog.infillForTheme(theme));
        boolean needsAgriculture=buildings.stream().noneMatch(Building::agriculture);
        List<Gap> candidates=new ArrayList<>();
        for(int q=0;q<4;q++) {
            int minX=(q==0 || q==3)?5:42, minZ=q<2?5:42;
            var fits=orientations(small,q);
            for(int index=0;index<parent.length;index++) {
                if(parent[index]<0) continue;
                int ax=index%WIDTH,az=index/WIDTH;
                if(ax<minX-1 || ax>minX+34 || az<minZ-1 || az>minZ+34) continue;
                for(var f:fits) {
                    var e=f.entry(); int px=ax-f.outwardX()-f.entryX(),pz=az-f.outwardZ()-f.entryZ();
                    int x0=px+f.minX(),x1=px+f.maxX(),z0=pz+f.minZ(),z1=pz+f.maxZ();
                    if(x0<minX || x1>minX+33 || z0<minZ || z1>minZ+33) continue;
                    if(AuthoredPerimeter.reserved(new WalledLayout.Rect(x0,z0,x1,z1))) continue;
                    // Tiny fenced/garden fixtures may abut a building's back/side; reserve
                    // actual footprints and all access cells, not an unnecessary air border.
                    boolean tiny=e.id().startsWith("monocreate_villages:infill/");
                    var proposedPart=new WalledLayout.Part(e.id(),px,pz,f.turn(),e.width(),e.height(),e.depth());
                    var proposedBounds=new WalledLayout.Rect(x0,z0,x1,z1);
                    if(sum(tiny?tightPrefix:prefix,x0,z0,x1,z1)!=0
                            && !sharedPenFits(buildings,proposedPart,1-e.entranceY(),proposedBounds,tightOccupied,paths))continue;
                    int[] access=new int[distance[index]]; int step=index; boolean blocked=false;
                    for(int k=0;k<access.length;k++) {
                        access[k]=step;
                        if(step%WIDTH>=x0 && step%WIDTH<=x1 && step/WIDTH>=z0 && step/WIDTH<=z1) blocked=true;
                        step=parent[step];
                    }
                    if(blocked) continue;
                    var part=proposedPart;
                    var b=new Building(part,1-e.entranceY(),new Cell(ax,az),e.beds(),e.role(),true,e.kind());
                    int priority=needsAgriculture && e.agriculture()?-1:e.id().startsWith("monocreate_villages:")?2:
                            (e.role().equals("food") || e.role().equals("utility"))?0:1;
                    candidates.add(new Gap(b,new WalledLayout.Rect(x0,z0,x1,z1),priority,
                            e.width()*e.depth(),f.rank(),access,random.nextLong()));
                }
            }
        }
        // Real farms/pens first; prefer larger useful footprints before tiny original fillers.
        // Within a size/role, inward-facing alternatives win. Door cells always touch a real lane.
        candidates.sort(Comparator.comparingInt((Gap c)->c.access().length).thenComparingInt(Gap::priority)
                .thenComparingInt(Gap::facing).thenComparing(Comparator.comparingInt(Gap::area).reversed())
                .thenComparingLong(Gap::tie));
        for(var candidate:candidates) {
            var b=candidate.building(); int cap=b.part().id().startsWith("monocreate_villages:")?8:2;
            if(b.kind().equals("animals") && buildings.stream().filter(p->p.kind().equals("animals")).count()>=4) continue;
            boolean tiny=b.part().id().startsWith("monocreate_villages:infill/");
            if(used.getOrDefault(b.part().id(),0)>=cap)continue;
            if(!free(tiny?tightOccupied:occupied,candidate.bounds())
                    && !sharedPenFits(buildings,b.part(),b.yOffset(),candidate.bounds(),tightOccupied,paths))continue;
            boolean blocked=false;
            for(int index:candidate.access()) if(walkingBlocked.get(index)) { blocked=true; break; }
            if(blocked) continue;
            buildings.add(b); used.merge(b.part().id(),1,Integer::sum);
            mark(occupied,candidate.bounds(),1);
            mark(walkingBlocked,candidate.bounds(),0);
            mark(tightOccupied,candidate.bounds(),0);
            for(int index:candidate.access()) { paths.set(index); occupied.set(index); tightOccupied.set(index); }
        }
    }

    /** Only overlapping fence cells of new local pens are allowed; gates/interiors/roads are never shared. */
    private static boolean sharedPenFits(List<Building> existing,WalledLayout.Part proposed,int yOffset,
                                        WalledLayout.Rect bounds,BitSet occupied,BitSet paths) {
        if(!PenStockingRules.isNewPen(proposed) || yOffset!=0)return false;
        for(int x=bounds.minX();x<=bounds.maxX();x++)for(int z=bounds.minZ();z<=bounds.maxZ();z++) {
            if(paths.get(z*WIDTH+x))return false;
            if(!occupied.get(z*WIDTH+x))continue;
            if(!penFence(proposed,x,z))return false;
            boolean shared=false;
            for(var other:existing) {
                if(!WalledLayout.bounds(other.part()).contains(x,z))continue;
                if(other.yOffset()!=yOffset || !proposed.id().equals(other.part().id()) || !penFence(other.part(),x,z))return false;
                shared=true;
            }
            if(!shared)return false; // Reserved space, safety margin or another structure.
        }
        return true;
    }

    private static boolean penFence(WalledLayout.Part part,int worldX,int worldZ) {
        int[] local=WalledLayout.rotate(worldX-part.x(),worldZ-part.z(),(4-part.turn())%4);
        int x=local[0],z=local[1];
        return x>=0 && x<part.width() && z>=0 && z<part.depth()
                && (x==0 || z==0 || x==part.width()-1 || z==part.depth()-1)
                && !(x==(part.width()-1)/2 && z==0);
    }

    public static boolean shareablePenOverlap(WalledLayout.Part a,WalledLayout.Part b) {
        if(!PenStockingRules.isNewPen(a) || !a.id().equals(b.id()))return false;
        var aa=WalledLayout.bounds(a);var bb=WalledLayout.bounds(b);
        if(!aa.overlaps(bb))return false;
        for(int x=Math.max(aa.minX(),bb.minX());x<=Math.min(aa.maxX(),bb.maxX());x++)
            for(int z=Math.max(aa.minZ(),bb.minZ());z<=Math.min(aa.maxZ(),bb.maxZ());z++)
                if(!penFence(a,x,z) || !penFence(b,x,z))return false;
        return true;
    }

    private static List<Fit> orientations(List<BuildingCatalog.Entry> entries,int q) {
        List<Fit> fits=new ArrayList<>();
        for(var e:entries) for(int rank=0;rank<4;rank++) {
            int desired=switch(rank) {case 0->(q+1)%4;case 1->q;case 2->(q+2)%4;default->(q+3)%4;};
            int turn=(northTurn(e.facing())+desired)%4;
            int[] entrance=WalledLayout.rotate(e.entranceX(),e.entranceZ(),turn);
            int[] outward=WalledLayout.rotate(0,-1,desired);
            int[] opposite=WalledLayout.rotate(e.width()-1,e.depth()-1,turn);
            fits.add(new Fit(e,turn,outward[0],outward[1],entrance[0],entrance[1],
                    Math.min(0,opposite[0]),Math.min(0,opposite[1]),Math.max(0,opposite[0]),Math.max(0,opposite[1]),rank));
        }
        return fits;
    }

    private static void mark(BitSet bits,WalledLayout.Rect r,int margin) {
        for(int z=Math.max(0,r.minZ()-margin);z<=Math.min(WIDTH-1,r.maxZ()+margin);z++) {
            bits.set(z*WIDTH+Math.max(0,r.minX()-margin),z*WIDTH+Math.min(WIDTH-1,r.maxX()+margin)+1);
        }
    }

    private static boolean free(BitSet bits,WalledLayout.Rect r) {
        for(int z=r.minZ();z<=r.maxZ();z++) {
            int first=bits.nextSetBit(z*WIDTH+r.minX());
            if(first>=0 && first<=z*WIDTH+r.maxX()) return false;
        }
        return true;
    }

    private static int[][] prefix(BitSet bits) {
        int[][] p=new int[WIDTH+1][WIDTH+1];
        for(int z=0;z<WIDTH;z++) for(int x=0;x<WIDTH;x++) {
            p[z+1][x+1]=(bits.get(z*WIDTH+x)?1:0)+p[z][x+1]+p[z+1][x]-p[z][x];
        }
        return p;
    }

    private static int sum(int[][] p,int x0,int z0,int x1,int z1) {
        return p[z1+1][x1+1]-p[z0][x1+1]-p[z1+1][x0]+p[z0][x0];
    }

    private static int northTurn(String facing) {
        return switch(facing) { case "north"->0; case "west"->1; case "south"->2; case "east"->3;
            default->throw new IllegalArgumentException("Invalid entrance facing: "+facing); };
    }

    private static WalledLayout.Part rotatePart(WalledLayout.Part p,int quadrant) {
        Cell origin=transform(p.x(),p.z(),quadrant);
        return new WalledLayout.Part(p.id(),origin.x(),origin.z(),(p.turn()+quadrant)%4,p.width(),p.height(),p.depth());
    }

    private static Cell transform(int x,int z,int quadrant) {
        int[] v=WalledLayout.rotate(x,z,quadrant);
        return switch(quadrant) {
            case 0->new Cell(5+v[0],5+v[1]);
            case 1->new Cell(75+v[0],5+v[1]);
            case 2->new Cell(75+v[0],75+v[1]);
            case 3->new Cell(5+v[0],75+v[1]);
            default->throw new IllegalArgumentException();
        };
    }

    private static void road(BitSet paths,int minX,int minZ,int maxX,int maxZ) {
        for(int x=minX;x<=maxX;x++) for(int z=minZ;z<=maxZ;z++) paths.set(z*WIDTH+x);
    }

    private static void pruneRoads(BitSet paths,BitSet mandatory,List<Building> buildings) {
        BitSet keep=(BitSet)mandatory.clone();
        buildings.forEach(b->keep.set(b.approach().z()*WIDTH+b.approach().x()));
        boolean changed;
        do {
            changed=false;
            for(int i=paths.nextSetBit(0);i>=0;i=paths.nextSetBit(i+1)) {
                if(keep.get(i))continue;
                int x=i%WIDTH,z=i/WIDTH,degree=0;
                if(x>0 && paths.get(i-1))degree++;if(x<WIDTH-1 && paths.get(i+1))degree++;
                if(z>0 && paths.get(i-WIDTH))degree++;if(z<WIDTH-1 && paths.get(i+WIDTH))degree++;
                if(degree<=1) {paths.clear(i);changed=true;}
            }
        } while(changed);
    }

    /** Grow shared shortest access branches from the existing network, not whole plot lanes. */
    private static void connectDoors(BitSet paths,List<Building> buildings) {
        BitSet blocked=new BitSet(WIDTH*WIDTH);
        CornerAccess.blockWalking(blocked);
        buildings.forEach(b->mark(blocked,WalledLayout.bounds(b.part()),0));
        for(var p:TownSquare.LAMP_COLUMNS)blocked.set(p.z()*WIDTH+p.x());
        blocked.set(AuthoredPerimeter.BELL.z()*WIDTH+AuthoredPerimeter.BELL.x());
        for(int z=38;z<=42;z++)blocked.set(z*WIDTH+38,z*WIDTH+43);
        Set<Integer> remaining=new java.util.TreeSet<>();
        buildings.forEach(b->remaining.add(b.approach().z()*WIDTH+b.approach().x()));
        while(!remaining.isEmpty()) {
            remaining.removeIf(paths::get);if(remaining.isEmpty())break;
            int[] parent=new int[WIDTH*WIDTH],distance=new int[WIDTH*WIDTH],queue=new int[WIDTH*WIDTH];
            Arrays.fill(parent,-1);int head=0,tail=0;
            for(int i=paths.nextSetBit(0);i>=0;i=paths.nextSetBit(i+1)) {
                if(i%WIDTH<3 || i%WIDTH>77 || i/WIDTH<3 || i/WIDTH>77 || blocked.get(i))continue;
                parent[i]=i;queue[tail++]=i;
            }
            while(head<tail) {
                int i=queue[head++],x=i%WIDTH,z=i/WIDTH;
                for(int d=0;d<4;d++) {
                    int next=switch(d){case 0->i-1;case 1->i+1;case 2->i-WIDTH;default->i+WIDTH;};
                    int nx=next%WIDTH,nz=next/WIDTH;
                    if(nx<3 || nx>77 || nz<3 || nz>77 || Math.abs(nx-x)+Math.abs(nz-z)!=1)continue;
                    if(parent[next]>=0 || blocked.get(next))continue;
                    parent[next]=i;distance[next]=distance[i]+1;queue[tail++]=next;
                }
            }
            int target=-1,best=Integer.MAX_VALUE;
            for(int door:remaining) if(parent[door]>=0 && distance[door]<best) {target=door;best=distance[door];}
            if(target<0)throw new IllegalStateException("No clear doorway access route");
            int at=target;
            while(!paths.get(at)) {paths.set(at);at=parent[at];}
            remaining.remove(target);
        }
    }

    /** Opt-in boundary merging for our known farm/pen templates, never arbitrary prefab fences. */
    public static List<FenceMerge> mergeFences(Plan plan) {
        Map<Cell,Building> owners=new HashMap<>(),fences=new HashMap<>();
        for(var b:plan.buildings()) {
            var p=b.part();
            if(!p.id().startsWith("monocreate_villages:infill/") || !b.agriculture() || b.yOffset()!=0)continue;
            for(int x=0;x<p.width();x++) for(int z=0;z<p.depth();z++) {
                int[] r=WalledLayout.rotate(x,z,p.turn());Cell cell=new Cell(p.x()+r[0],p.z()+r[1]);owners.put(cell,b);
                boolean edge=x==0 || z==0 || x==p.width()-1 || z==p.depth()-1;
                boolean gate=x==(p.width()-1)/2 && z==0;
                if(edge && !gate)fences.put(cell,b);
            }
        }
        List<FenceMerge> result=new ArrayList<>();
        for(var entry:fences.entrySet()) {
            var c=entry.getKey();var owner=entry.getValue();boolean outside=false,same=false,different=false;
            if(PenStockingRules.isNewPen(owner.part()))continue; // Handled by species-aware merging below.
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++) {
                if(dx==0 && dz==0)continue;
                var other=owners.get(new Cell(c.x()+dx,c.z()+dz));
                if(other==null) {outside=true;continue;}
                if(other!=owner && Math.abs(dx)+Math.abs(dz)==1) {
                    if(other.kind().equals(owner.kind()))same=true;else different=true;
                }
            }
            // Compatible plots become one enclosure. Different uses retain the livestock-side
            // divider and remove only the redundant crop-side fence. Outer edges/gates survive.
            if(!outside && (same || different && owner.kind().equals("farm")))
                result.add(new FenceMerge(c,same && !different && owner.kind().equals("farm")));
        }
        mergeNewPens(plan,result);
        result=result.stream().distinct().sorted(Comparator.comparingInt((FenceMerge f)->f.cell().z()).thenComparingInt(f->f.cell().x())).toList();
        return List.copyOf(result);
    }

    private static void mergeNewPens(Plan plan,List<FenceMerge> result) {
        var pens=plan.buildings().stream().filter(b->PenStockingRules.isNewPen(b.part()) && b.yOffset()==0).toList();
        for(int i=0;i<pens.size();i++)for(int j=0;j<i;j++) {
            var a=pens.get(i).part();var b=pens.get(j).part();
            String species=PenStockingRules.species(plan.seed(),a);
            if(!species.equals(PenStockingRules.species(plan.seed(),b)))continue;
            var aa=WalledLayout.bounds(a);var bb=WalledLayout.bounds(b);
            for(var owner:List.of(a,b)) {
                var bounds=WalledLayout.bounds(owner);var other=owner==a?b:a;
                for(int x=bounds.minX();x<=bounds.maxX();x++)for(int z=bounds.minZ();z<=bounds.maxZ();z++) {
                    if(!penFence(owner,x,z))continue;
                    boolean touching=penFence(other,x,z) || penFence(other,x-1,z) || penFence(other,x+1,z)
                            || penFence(other,x,z-1) || penFence(other,x,z+1);
                    if(!touching)continue;
                    boolean outside=false;
                    for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
                        if(!aa.contains(x+dx,z+dz) && !bb.contains(x+dx,z+dz))outside=true;
                    if(outside)continue; // Keep the outer enclosure intact.
                    boolean divider=false;
                    for(var third:pens)if(WalledLayout.bounds(third.part()).contains(x,z)
                            && !species.equals(PenStockingRules.species(plan.seed(),third.part())))divider=true;
                    if(!divider)result.add(new FenceMerge(new Cell(x,z),false));
                }
            }
        }
    }

    private DenseVillageLayout() {}
}
