package local.monocreate.villages;

/** Horizontal safe-ring only; never chunk-round the ring or kill walking entities. */
public final class RegionalRaidPolicy {
    public static boolean inside(double x,double z,double centerX,double centerZ,int radius) {
        return Math.hypot(x-centerX,z-centerZ)<radius;
    }
    public static <T> T outsideCandidate(java.util.function.Supplier<T> candidates,
                                         java.util.function.Predicate<T> protectedAt,int budget) {
        if(budget<0 || budget>4)throw new IllegalArgumentException("Bounded search required");
        for(int i=0;i<budget;i++) {
            T candidate=candidates.get();
            if(candidate!=null && !protectedAt.test(candidate))return candidate;
        }
        return null;
    }
    private RegionalRaidPolicy() {}
}
