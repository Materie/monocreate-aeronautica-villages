package local.monocreate.villages;

import java.nio.file.*;
import java.util.*;
import static local.monocreate.villages.ProtectionIndex.Decision.*;

public final class ProtectionPrototypeTest {
    private static ProtectionGeometry.Bounds bounds(int x,int y,int z,int xx,int yy,int zz) {
        return new ProtectionGeometry.Bounds(x,y,z,xx,yy,zz);
    }
    public static void main(String[] args) throws Exception {
        var envelope=ProtectionGeometry.envelope(List.of(bounds(-81,-20,-1,-65,10,9),bounds(15,60,33,17,97,35)),false,-64,16);
        assert envelope.equals(bounds(-128,-36,-48,63,113,79)):envelope;
        assert envelope.contains(-128,-36,-48) && !envelope.contains(-129,-36,-48);
        assert envelope.contains(0,50,0); // gap BETWEEN pieces covered, not piece-only halos
        var tidal=ProtectionGeometry.envelope(List.of(bounds(-16,60,-16,-1,90,-1)),true,-64,16);
        assert tidal.equals(bounds(-80,-64,-80,63,106,63));
        for(int x=-64;x<=64;x++) {
            var b=ProtectionGeometry.envelope(List.of(bounds(x,0,x,x,1,x)),false,-64,16);
            assert b.minX()%16==0 && (b.maxX()+1)%16==0;
            assert x-40-b.minX()>=0 && x-40-b.minX()<=15;
            assert b.maxX()-(x+40)>=0 && b.maxX()-(x+40)<=15;
        }
        // Deck at 65, water underneath, seabed at 40: four below SUPPORT block is 36, not 37.
        assert bottom(Set.of(),40,65)==-64; // dry/ambiguous -> conservative minimum
        Set<Integer> water=new HashSet<>();for(int y=41;y<=63;y++)water.add(y);
        assert bottom(water,40,65)==36;
        assert ProtectionGeometry.tidalBottom(new ProtectionGeometry.Column() {
            public boolean water(int y) {return y>40 && y<64;}
            public boolean support(int y) {return y==40 || y<=28;}
            // Artificial underwater floor/cavity: no independently reliable seabed metadata.
        },-64,65)==-64;
        water.add(12);assert bottom(water,11,65)==7; // deeper cave water: accepted overprotection
        assert bottom(Set.of(-64),-64,65)==-64;
        var index=new ProtectionIndex("synthetic-only",3);
        assert index.snapshot().query(0,0,0)==UNKNOWN;
        long scan=index.beginScan();var old=index.snapshot();
        var a=new ProtectionIndex.Entry("a",envelope);
        index.capture(a);assert old.query(0,0,0)==UNKNOWN;
        assert index.snapshot().query(0,0,0)==PROTECTED;
        index.remove("b");
        try {index.complete(scan,List.of(),"synthetic-only",3,false,true);throw new AssertionError();}
        catch(IllegalStateException expected) {}
        assert !index.snapshot().complete();
        index.complete(scan,List.of(new ProtectionIndex.Entry("b",tidal)),"synthetic-only",3,true,true);
        assert index.snapshot().complete() && index.snapshot().query(10_000,0,0)==CLEAR;
        assert index.snapshot().query(-80,-60,-80)==CLEAR; // tombstone prevents late baseline resurrection
        var completed=index.snapshot();
        index.beginScan();assert !index.snapshot().complete() && completed.complete();
        index.invalidate(4);assert index.snapshot().query(0,0,0)==UNKNOWN;
        Path file=Path.of(args[0]).resolve("synthetic-index.bin");
        ProtectionIndex.checkpoint(completed,file);
        var restored=ProtectionIndex.restore(file,"synthetic-only",3,true);
        assert restored.complete() && restored.query(0,0,0)==PROTECTED;
        try {ProtectionIndex.restore(file,"synthetic-only",3,false);throw new AssertionError();}
        catch(java.io.IOException expected) {}
        try {ProtectionIndex.restore(file,"synthetic-only",4,true);throw new AssertionError();}
        catch(java.io.IOException expected) {}
        try {ProtectionIndex.restore(file,"different",3,true);throw new AssertionError();}
        catch(java.io.IOException expected) {}
        // Orphan pending write cannot replace a valid checkpoint.
        Files.write(file.resolveSibling("synthetic-orphan.pending"),new byte[]{1,2});
        assert ProtectionIndex.restore(file,"synthetic-only",3,true).complete();
        byte[] raw=Files.readAllBytes(file);raw[raw.length-1]^=1;Files.write(file,raw);
        try {ProtectionIndex.restore(file,"synthetic-only",3,true);throw new AssertionError();}
        catch(java.io.IOException expected) {}
        // Budget rejection is a feasibility blocker, NOT truncation to loaded/nearby starts.
        try {index.capture(new ProtectionIndex.Entry("oversize",bounds(-30_000_000,0,-30_000_000,30_000_000,100,30_000_000)));throw new AssertionError();}
        catch(IllegalArgumentException expected) {}
        assert !index.snapshot().complete();
        var concurrent=new ProtectionIndex("synthetic-concurrency",1);
        long ticket=concurrent.beginScan();
        var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
        Thread reader=new Thread(()->{
            try {for(int i=0;i<10_000;i++) {
                var snap=concurrent.snapshot();
                assert snap.query(20_000,0,20_000)==(snap.complete()?CLEAR:UNKNOWN);
            }} catch(Throwable error) {failure.set(error);}
        });
        reader.start();
        for(int i=0;i<30;i++)concurrent.capture(new ProtectionIndex.Entry("new-"+i,bounds(i*32,0,0,i*32+15,16,15)));
        concurrent.complete(ticket,List.of(),"synthetic-concurrency",1,true,true);reader.join();
        if(failure.get()!=null)throw new AssertionError(failure.get());
        for(int i=0;i<30;i++)assert concurrent.snapshot().query(i*32,1,0)==PROTECTED;
        // Synthetic-only scale sample: NOT a world scan, backfill, C2ME or production RAM estimate.
        var scale=new ProtectionIndex("synthetic-scale",1);long scaleTicket=scale.beginScan();
        var baseline=new ArrayList<ProtectionIndex.Entry>();
        for(int i=0;i<1000;i++) {
            int x=(i%40)*1024,z=(i/40)*1024;
            baseline.add(new ProtectionIndex.Entry("synthetic-"+i,ProtectionGeometry.envelope(
                    List.of(bounds(x,64,z,x+80,96,z+80)),false,-64,16)));
        }
        long start=System.nanoTime();scale.complete(scaleTicket,baseline,"synthetic-scale",1,true,true);
        long buildMs=(System.nanoTime()-start)/1_000_000;
        start=System.nanoTime();scale.capture(new ProtectionIndex.Entry("last",bounds(100_000,0,0,100_015,16,15)));
        long captureMs=(System.nanoTime()-start)/1_000_000;
        assert scale.snapshot().complete() && scale.snapshot().chunkBuckets()>100_000;
        try {scale.capture(new ProtectionIndex.Entry("bad",bounds(-30_000_000,0,-30_000_000,30_000_000,100,30_000_000)));throw new AssertionError();}
        catch(IllegalArgumentException expected) {}
        assert !scale.snapshot().complete() && scale.snapshot().query(-10_000,0,-10_000)==UNKNOWN;
        System.out.println("Synthetic ONLY 1000 starts: "+scale.snapshot().chunkBuckets()+" buckets, initial build "+buildMs+"ms, full-rebuild capture "+captureMs+"ms; not world/backfill throughput");
        System.out.println("PASS prototype: aggregate/chunk/vertical geometry, decks/seabed/ambiguity, UNKNOWN, capture/tombstones, stale/corrupt/crash checkpoints, budget rejection");
    }
    private static int bottom(Set<Integer> water,int floor,int top) {
        return ProtectionGeometry.tidalBottom(new ProtectionGeometry.Column() {
            public boolean water(int y) {return water.contains(y);}
            public boolean support(int y) {return y<=floor || y==65;}
            public boolean reliableSeabed(int y) {return y==floor;}
        },-64,top);
    }
}
