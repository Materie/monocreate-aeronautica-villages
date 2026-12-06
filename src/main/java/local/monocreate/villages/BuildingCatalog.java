package local.monocreate.villages;

import java.util.List;

/** Measurements discovered from the running server's installed resources, never a bundled extract. */
public final class BuildingCatalog {
    public record Entry(String id, String theme, String role, int width, int height, int depth,
                        int entranceX, int entranceY, int entranceZ, String facing, int beds, int chests,
                        String family,String kind) {
        public Entry(String id,String theme,String role,int w,int h,int d,int ex,int ey,int ez,String facing,int beds,int chests) {
            this(id,theme,role,w,h,d,ex,ey,ez,facing,beds,chests,id,
                    id.contains("/farm_")?"farm":id.contains("/pen_")?"animals":"building");
        }
        public boolean agriculture() {return kind.equals("farm") || kind.equals("animals");}
    }
    public static volatile List<Entry> ALL = List.of();
    private static volatile List<Entry> available;
    public static List<Entry> available() {
        if (available == null) throw new IllegalStateException("Runtime building discovery has not completed");
        return available;
    }
    public static void setAvailable(List<Entry> entries) {available=List.copyOf(entries);ALL=available;}
    /** Publication policy for NEW plans only. Saved plans retain their original template IDs. */
    public static List<Entry> forNewPlans(List<Entry> entries) {
        return entries.stream().filter(e->!e.id().startsWith("ctov:")).toList();
    }
    static void clear() {available=null;ALL=List.of();}
    public static final List<Entry> INFILL = List.of(
            new Entry("monocreate_villages:infill/farm_5x5","any","infill",5,4,5,2,1,0,"north",0,0),
            new Entry("monocreate_villages:infill/farm_3x5","any","infill",3,4,5,1,1,0,"north",0,0),
            new Entry("monocreate_villages:infill/pen_4x4","any","infill",4,4,4,1,1,0,"north",0,0),
            new Entry("monocreate_villages:infill/garden_3x3","any","infill",3,3,3,1,1,0,"north",0,0));

    public static List<Entry> infillForTheme(String theme) {
        if(!List.of("plains","desert","savanna","snowy","taiga").contains(theme))
            throw new IllegalArgumentException("Unknown infill theme: "+theme);
        String prefix="monocreate_villages:infill/authored_v2/"+theme+"/";
        var result=new java.util.ArrayList<Entry>();
        for(var e:INFILL.subList(0,3)) {
            String leaf=e.id().substring(e.id().lastIndexOf('/')+1);
            result.add(new Entry(prefix+leaf,theme,e.role(),e.width(),e.height(),e.depth(),e.entranceX(),e.entranceY(),
                    e.entranceZ(),e.facing(),e.beds(),e.chests(),e.family(),leaf.startsWith("pen_")?"animals":"farm"));
        }
        for(int variant=0;variant<3;variant++)
            result.add(new Entry(prefix+"flowers_"+variant,theme,"infill",3,3,3,1,1,0,"north",0,0,"flowerbed","building"));
        return List.copyOf(result);
    }

    private BuildingCatalog() {}
}
