package local.monocreate.villages;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Local stocking specification: one farm-animal species per pen, no template extraction. */
public final class PenStockingRules {
    public record Animal(String species,double x,double z) {}
    public static long detailSeed(long planSeed,WalledLayout.Part part) {
        return planSeed^((long)part.x()<<32)^part.z()^part.id().hashCode();
    }
    public static boolean isNewPen(WalledLayout.Part part) {
        return part.id().startsWith("monocreate_villages:infill/authored_v2/") && part.id().endsWith("/pen_4x4");
    }
    public static String species(long planSeed,WalledLayout.Part part) {
        return plan(detailSeed(planSeed,part)).get(0).species();
    }
    public static List<Animal> plan(long seed) {
        return plan(seed,null);
    }
    public static List<Animal> forTemplate(String id,long seed) {
        // Saved old pens were stocked with pigs and could have their dividers merged.
        // Keep that species rather than introducing mixed herds into unfinished legacy pens.
        return plan(seed,id.equals("monocreate_villages:infill/pen_4x4")?"pig":null);
    }
    private static List<Animal> plan(long seed,String forcedSpecies) {
        var random=new SplittableRandom(seed);
        String selected=List.of("cow","pig","sheep","chicken").get(random.nextInt(4));
        String species=forcedSpecies==null?selected:forcedSpecies;
        boolean chicken=species.equals("chicken");
        int count=(chicken?4:2)+random.nextInt(3);
        var result=new ArrayList<Animal>();
        for(int i=0;i<count;i++) {
            double x=chicken?1.25+(i%3)*0.75:1.5+(i%2);
            double z=chicken?1.4+(i/3)*1.2:1.5+(i/2);
            result.add(new Animal(species,x,z));
        }
        return List.copyOf(result);
    }
    private PenStockingRules() {}
}
