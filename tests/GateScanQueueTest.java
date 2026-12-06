import local.monocreate.villages.GateScanQueue;
import java.util.ArrayList;
import java.util.List;

public final class GateScanQueueTest {
    public static void main(String[] args) {
        delayedVisibility();
        budgetAndFairness();
        unloadAndReload();
        System.out.println("Gate scan queue regression tests passed.");
    }

    private static void delayedVisibility() {
        var queue=new GateScanQueue<String,Object>();
        var chunk=new Object();
        var lookups=new ArrayList<Long>();
        queue.loaded("gate",chunk,0);
        for(long tick=0;tick<=2500;tick++) {
            final long now=tick;
            // Repeated duplicate notifications cannot turn backoff into per-tick retries.
            queue.loaded("gate",chunk,tick);
            queue.runDue(tick,32,(key,value)-> {assert value==chunk;lookups.add(now);return false;});
        }
        assert lookups.equals(List.of(0L,20L,60L,140L,300L,620L,1260L,2460L)) : lookups;
        assert queue.size()==1 : "Unavailable work must not expire";
        assert queue.runDue(3659,32,(key,value)-> {throw new AssertionError("Premature retry");})==0;
        assert queue.runDue(3660,32,(key,value)->true)==1 : "Later visibility must finish the scan";
        assert queue.size()==0;
        assert queue.runDue(10000,32,(key,value)-> {throw new AssertionError("Already scanned");})==0;
    }

    private static void budgetAndFairness() {
        var queue=new GateScanQueue<Integer,Object>();
        var chunks=new ArrayList<Object>(); // Loaded world owns the chunks, not the scheduler.
        for(int i=0;i<10000;i++) {var chunk=new Object();chunks.add(chunk);queue.loaded(i,chunk,0);}
        int[] seen=new int[10000];
        for(long tick=0;tick<400;tick++) {
            int attempts=queue.runDue(tick,32,(key,value)-> {seen[key]++;return false;});
            assert attempts<=32 : "Null lookups must consume budget too";
        }
        for(int count:seen)assert count>0 : "Sleeping retries starved new work";
        assert queue.size()==10000;
        int[] completed={0};
        for(long tick=400;tick<4000 && queue.size()>0;tick++) {
            assert queue.runDue(tick,32,(key,value)-> {completed[0]++;return true;})<=32;
        }
        assert completed[0]==10000 && queue.size()==0 : "Valid work was lost";
        java.lang.ref.Reference.reachabilityFence(chunks);
    }

    private static void unloadAndReload() {
        var queue=new GateScanQueue<String,Object>();
        var oldChunk=new Object();var newChunk=new Object();
        queue.loaded("gate",oldChunk,0);
        queue.unloaded("gate",oldChunk); // Unload before first scan.
        assert queue.size()==0;
        assert queue.runDue(100,32,(key,value)-> {throw new AssertionError("Unloaded chunk scanned");})==0;
        queue.loaded("gate",oldChunk,101);
        assert queue.runDue(101,32,(key,value)->false)==1;
        queue.unloaded("gate",oldChunk); // Unload during delayed visibility retry.
        assert queue.runDue(200,32,(key,value)-> {throw new AssertionError("Cancelled retry");})==0;
        queue.loaded("gate",newChunk,201);
        queue.unloaded("gate",oldChunk); // Late notification for a previous incarnation.
        assert queue.size()==1;
        assert queue.runDue(201,32,(key,value)-> {assert value==newChunk;return true;})==1;
        queue.loaded("gate",newChunk,202); // A reload can rediscover unfinished marker repairs.
        assert queue.runDue(202,32,(key,value)->true)==1;
        queue.loaded("gate",oldChunk,203);
        assert queue.runDue(203,32,(key,value)->false)==1;
        queue.loaded("gate",newChunk,204); // Replacement wakes work without inheriting old backoff.
        queue.unloaded("gate",oldChunk);
        assert queue.runDue(204,32,(key,value)-> {assert value==newChunk;return true;})==1;
        for(int i=0;i<10000;i++) {queue.loaded("gate",oldChunk,i);queue.unloaded("gate",oldChunk);}
        assert queue.runDue(20000,32,(key,value)-> {throw new AssertionError("Stale entry");})==0;
        queue.loaded("gate",newChunk,20001);queue.clear();
        assert queue.size()==0 && queue.runDue(30000,32,(key,value)->true)==0;
    }
}
