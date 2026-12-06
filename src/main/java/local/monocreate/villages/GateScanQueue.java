package local.monocreate.villages;

import java.lang.ref.WeakReference;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BiPredicate;

/** Server-thread-only, lifecycle-aware deferred scans. Never owns a chunk or a ticket. */
public final class GateScanQueue<K, C> {
    private static final long MIN_DELAY=20, MAX_DELAY=1200;
    private static final class Entry<K,C> {
        final K key;
        final WeakReference<C> chunk;
        final long sequence;
        long due, delay=MIN_DELAY;
        Entry(K key,C chunk,long due,long sequence) {
            this.key=key;this.chunk=new WeakReference<>(chunk);this.due=due;this.sequence=sequence;
        }
    }
    private final Map<K,Entry<K,C>> entries=new HashMap<>();
    private final TreeSet<Entry<K,C>> due=new TreeSet<>(Comparator
            .<Entry<K,C>>comparingLong(e->e.due).thenComparingLong(e->e.sequence));
    private long sequence;

    public void loaded(K key,C chunk,long tick) {
        var old=entries.get(key);
        if(old!=null && old.chunk.get()==chunk)return; // Duplicate event must not reset backoff.
        remove(key);
        var entry=new Entry<>(key,chunk,tick,sequence++);
        entries.put(key,entry);due.add(entry);
    }

    public void unloaded(K key,C chunk) {
        var old=entries.get(key);
        // An old incarnation's unload must not cancel a newer incarnation's scan.
        if(old!=null && old.chunk.get()==chunk)remove(key);
    }

    private void remove(K key) {
        var old=entries.remove(key);
        if(old!=null)due.remove(old); // No lazy tombstones accumulating under load/unload churn.
    }

    /** False means temporarily unavailable, NOT finished. Every attempted scan consumes budget. */
    public int runDue(long tick,int budget,BiPredicate<K,C> scan) {
        int attempts=0;
        while(attempts<budget && !due.isEmpty() && due.first().due<=tick) {
            var entry=due.pollFirst();
            attempts++;
            var chunk=entry.chunk.get();
            if(chunk==null || scan.test(entry.key,chunk)) {
                entries.remove(entry.key);
            } else {
                entry.due=tick+entry.delay;
                entry.delay=Math.min(MAX_DELAY,entry.delay*2);
                due.add(entry);
            }
        }
        return attempts;
    }

    public int size() {return entries.size();}
    public void clear() {entries.clear();due.clear();sequence=0;}
}
