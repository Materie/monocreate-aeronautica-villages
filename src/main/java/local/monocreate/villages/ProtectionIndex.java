package local.monocreate.villages;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** PRIVATE PROTOTYPE: not registered with game events. No world scanner or spawn fallback.
 * Source identity/generation must be supplied by an authorized adapter, never guessed here.
 */
public final class ProtectionIndex {
    public static final int VERSION=1;
    public enum Decision { PROTECTED, CLEAR, UNKNOWN }
    public record Entry(String id,ProtectionGeometry.Bounds bounds) {
        public Entry { Objects.requireNonNull(id);Objects.requireNonNull(bounds); }
    }
    public static final class Snapshot {
        private final String identity;
        private final long generation;
        private final boolean complete;
        private final Map<String,Entry> entries;
        private final Map<Long,List<ProtectionGeometry.Bounds>> chunks;
        private Snapshot(String identity,long generation,boolean complete,Map<String,Entry> entries) {
            this.identity=Objects.requireNonNull(identity);this.generation=generation;this.complete=complete;
            this.entries=Map.copyOf(entries);
            var buckets=new HashMap<Long,List<ProtectionGeometry.Bounds>>();
            for(var e:entries.values()) {
                var b=e.bounds();
                long width=(long)Math.floorDiv(b.maxX(),16)-Math.floorDiv(b.minX(),16)+1;
                long depth=(long)Math.floorDiv(b.maxZ(),16)-Math.floorDiv(b.minZ(),16)+1;
                // A budget failure rejects publication, NEVER silently truncates coverage.
                if(width*depth>1_000_000 || buckets.size()+width*depth>2_000_000)
                    throw new IllegalArgumentException("Index budget exceeded; retain UNKNOWN and measure cost");
                for(int x=Math.floorDiv(b.minX(),16);x<=Math.floorDiv(b.maxX(),16);x++)
                    for(int z=Math.floorDiv(b.minZ(),16);z<=Math.floorDiv(b.maxZ(),16);z++)
                        buckets.computeIfAbsent(key(x,z),ignored->new ArrayList<>()).add(b);
            }
            var immutable=new HashMap<Long,List<ProtectionGeometry.Bounds>>();
            buckets.forEach((k,v)->immutable.put(k,List.copyOf(v)));chunks=Map.copyOf(immutable);
        }
        public Decision query(int x,int y,int z) {
            for(var b:chunks.getOrDefault(key(Math.floorDiv(x,16),Math.floorDiv(z,16)),List.of()))
                if(b.contains(x,y,z))return Decision.PROTECTED;
            return complete?Decision.CLEAR:Decision.UNKNOWN;
        }
        public boolean complete() {return complete;}
        public long generation() {return generation;}
        public int chunkBuckets() {return chunks.size();}
    }
    private volatile Snapshot published;
    private final Map<String,Entry> changes=new HashMap<>();
    private final Set<String> removals=new HashSet<>();
    private long revision;
    private long scanRevision=-1;
    public ProtectionIndex(String identity,long generation) {
        published=new Snapshot(identity,generation,false,Map.of());
    }
    public Snapshot snapshot() {return published;}
    public synchronized long beginScan() {
        if(scanRevision!=-1)throw new IllegalStateException("Scan already active");
        published=new Snapshot(published.identity,published.generation,false,published.entries);
        scanRevision=revision;return scanRevision;
    }
    /** Called BEFORE starts become eligible for spawn decisions, including C2ME publication. */
    public synchronized void capture(Entry entry) {
        var next=new HashMap<>(published.entries);next.put(entry.id(),entry);
        Snapshot candidate;
        try {candidate=new Snapshot(published.identity,published.generation,published.complete,next);}
        catch(IllegalArgumentException error) {
            // A newly discovered unindexable start invalidates CLEAR, even on an old complete snapshot.
            published=new Snapshot(published.identity,published.generation,false,published.entries);
            throw error;
        }
        changes.put(entry.id(),entry);removals.remove(entry.id());revision++;published=candidate;
    }
    public synchronized void remove(String id) {
        var next=new HashMap<>(published.entries);next.remove(id);
        var candidate=new Snapshot(published.identity,published.generation,published.complete,next);
        changes.remove(id);removals.add(id);revision++;published=candidate;
    }
    public synchronized void complete(long ticket,Collection<Entry> baseline,String identity,long generation,
                                      boolean inventoryStable,boolean allChunksRead) {
        if(ticket!=scanRevision || scanRevision<0 || !inventoryStable || !allChunksRead
                || !published.identity.equals(identity) || published.generation!=generation)
            throw new IllegalStateException("Incomplete/stale scan; no CLEAR decisions permitted");
        var merged=new HashMap<String,Entry>();
        for(var e:baseline)if(merged.put(e.id(),e)!=null)throw new IllegalArgumentException("Duplicate start");
        // Captures/tombstones win over baseline even when the scan finishes later.
        removals.forEach(merged::remove);merged.putAll(changes);
        var candidate=new Snapshot(identity,generation,true,merged);
        published=candidate;scanRevision=-1;changes.clear();removals.clear();
    }
    public synchronized void invalidate(long generation) {
        // Existing facts are not reused across stale generations (deleted/regenerated starts).
        published=new Snapshot(published.identity,generation,false,Map.of());
        changes.clear();removals.clear();scanRevision=-1;revision++;
    }
    private static long key(int x,int z) {
        // Bijective mixing before Long.hashCode: raw (x<<32)|z hashes as x^z and
        // creates catastrophic clustering for regular village/chunk grids in Map.copyOf.
        // Odd multiplication and xor-shifts retain distinct 64-bit coordinate keys.
        long packed=((long)x<<32)^(z&0xffffffffL);
        packed=(packed^(packed>>>30))*0xbf58476d1ce4e5b9L;
        packed=(packed^(packed>>>27))*0x94d049bb133111ebL;
        return packed^(packed>>>31);
    }

    /** Synthetic/offline persistence only until an adapter supplies a coherent save watermark.
     * Atomic replacement required. A crash before replacement leaves the previous snapshot.
     * An absent/corrupt/stale checkpoint must be treated as UNKNOWN, never as an empty index.
     */
    public static void checkpoint(Snapshot snapshot,Path destination) throws IOException {
        byte[] body=encode(snapshot);
        Path temp=Files.createTempFile(destination.toAbsolutePath().getParent(),"index-",".pending");
        try {
            try(var file=new FileOutputStream(temp.toFile());var out=new DataOutputStream(file)) {
                out.writeInt(body.length);out.write(body);out.write(digest(body));out.flush();file.getFD().sync();
            }
            Files.move(temp,destination,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(temp);}
    }
    public static Snapshot restore(Path source,String identity,long generation,boolean coherentWatermark) throws IOException {
        if(!coherentWatermark)throw new IOException("External save/index watermark not proven; rebuild before CLEAR");
        if(Files.size(source)>128L*1024*1024)throw new IOException("Oversize checkpoint");
        try(var in=new DataInputStream(Files.newInputStream(source))) {
            int size=in.readInt();if(size<0 || size>128*1024*1024)throw new IOException("Invalid size");
            byte[] body=in.readNBytes(size),hash=in.readNBytes(32);
            if(body.length!=size || !MessageDigest.isEqual(hash,digest(body)) || in.read()!=-1)
                throw new IOException("Incomplete/corrupt checkpoint");
            try(var data=new DataInputStream(new ByteArrayInputStream(body))) {
                if(data.readInt()!=VERSION || !data.readUTF().equals(identity) || data.readLong()!=generation)
                    throw new IOException("Stale/unsupported checkpoint");
                boolean complete=data.readBoolean();int count=data.readInt();
                if(count<0 || count>100_000)throw new IOException("Invalid count");
                var entries=new HashMap<String,Entry>();
                for(int i=0;i<count;i++) {
                    String id=data.readUTF();var b=new ProtectionGeometry.Bounds(data.readInt(),data.readInt(),data.readInt(),
                            data.readInt(),data.readInt(),data.readInt());
                    if(entries.put(id,new Entry(id,b))!=null)throw new IOException("Duplicate start");
                }
                if(data.read()!=-1)throw new IOException("Trailing content");
                return new Snapshot(identity,generation,complete,entries);
            } catch(IllegalArgumentException error) {throw new IOException("Invalid geometry",error);}
        }
    }
    private static byte[] encode(Snapshot snapshot) throws IOException {
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)) {
            out.writeInt(VERSION);out.writeUTF(snapshot.identity);out.writeLong(snapshot.generation);out.writeBoolean(snapshot.complete);
            out.writeInt(snapshot.entries.size());
            for(var e:new TreeMap<>(snapshot.entries).values()) {
                out.writeUTF(e.id());var b=e.bounds();
                out.writeInt(b.minX());out.writeInt(b.minY());out.writeInt(b.minZ());
                out.writeInt(b.maxX());out.writeInt(b.maxY());out.writeInt(b.maxZ());
            }
        }
        return bytes.toByteArray();
    }
    private static byte[] digest(byte[] data) {
        try{return MessageDigest.getInstance("SHA-256").digest(data);}
        catch(java.security.NoSuchAlgorithmException error){throw new AssertionError(error);}
    }
}
