package local.monocreate.villages;

public final class RegionalRaidPolicyTest {
    public static void main(String[] args) {
        assert RegionalRaidPolicy.inside(499,0,0,0,500);
        assert !RegionalRaidPolicy.inside(500,0,0,0,500);
        assert !RegionalRaidPolicy.inside(-500,0,0,0,500);
        assert RegionalRaidPolicy.inside(100,199,100,200,500);
        int[] calls={0};
        assert RegionalRaidPolicy.outsideCandidate(()->++calls[0],x->x<3,4)==3 && calls[0]==3;
        calls[0]=0;
        assert RegionalRaidPolicy.outsideCandidate(()->++calls[0],x->true,4)==null && calls[0]==4;
        assert RegionalRaidPolicy.outsideCandidate(()->null,x->true,4)==null;
        try {RegionalRaidPolicy.outsideCandidate(()->1,x->true,5);throw new AssertionError();}
        catch(IllegalArgumentException expected) {}
        System.out.println("PASS regional raid policy: exact circle, boundary, bounded outside retries/no-candidate fallback");
    }
}
