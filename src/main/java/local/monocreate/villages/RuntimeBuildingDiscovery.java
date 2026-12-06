package local.monocreate.villages;

import com.google.gson.JsonObject;
import com.google.gson.internal.Streams;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.nbt.*;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import java.util.*;

/** Reads effective installed resources on server-data reload. Never writes extracts to disk.
 * This removes bundled snapshots, not every possible integration/licensing question.
 */
public final class RuntimeBuildingDiscovery extends SimplePreparableReloadListener<RuntimeBuildingDiscovery.Snapshot> {
    private static final Set<String> SOURCES=Set.of("minecraft","natures_spirit","chefsdelight","dynamicvillage");
    private static final Set<String> ALLOWED=Set.of("minecraft","ctov","create","farmersdelight","natures_spirit","chefsdelight","dynamicvillage");
    private static final Set<String> SAFE_ENTITIES=Set.of("cow","pig","sheep","horse","chicken","rabbit","cat","donkey","llama",
            "armor_stand","item_frame","glow_item_frame","painting");
    private static final Set<String> STATIONS=Set.of("blast_furnace","grindstone","smithing_table","fletching_table","brewing_stand",
            "lectern","cartography_table","loom","smoker","composter","stonecutter","cauldron","water_cauldron","powder_snow_cauldron");
    private static final Set<String> GROUND=Set.of("minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol","minecraft:hay_block");
    private static final Map<String,Set<String>> STYLES=Map.of("plains",Set.of("plains","plains_fortified"),
            "desert",Set.of("desert","desert_oasis","mesa_fortified"),"savanna",Set.of("savanna","savanna_na"),
            "snowy",Set.of("snowy_igloo"),"taiga",Set.of("taiga","taiga_fortified"));
    public record Snapshot(List<BuildingCatalog.Entry> entries, Map<String,CompoundTag> details,
                           Map<String,CompoundTag> templates) {}
    private record Marker(int[] pos,String pool,String orientation,String joint,String target) {}
    private record Survey(String id,int[] size,int beds,List<String> loot,Set<String> stations,Set<String> blocks,
                          Set<String> namespaces,List<String> refs,List<String> finalStates,List<String> entities,
                          List<Marker> entrances,List<Marker> markers,int[] stockAnchor) {}

    @Override
    protected Snapshot prepare(ResourceManager resources,ProfilerFiller profiler) {
        var templates=new TreeMap<String,CompoundTag>();var pools=new TreeMap<String,JsonObject>();
        resources.listResources("structure",id->SOURCES.contains(id.getNamespace()) && id.getPath().endsWith(".nbt"))
                .forEach((id,resource)->{
                    String path=id.getPath();
                    if(!candidate(id.getNamespace(),path))return;
                    try(var in=resource.open()) {
                        templates.put(id.getNamespace()+":"+path.substring(10,path.length()-4),
                                NbtIo.readCompressed(in,NbtAccounter.create(64L*1024*1024)));
                    } catch(Exception error) {throw new IllegalStateException("Cannot inspect installed template "+id,error);}
                });
        resources.listResources("worldgen/template_pool",id->SOURCES.contains(id.getNamespace()) && id.getPath().endsWith(".json"))
                .forEach((id,resource)->{
                    try(var reader=resource.openAsReader()) {
                        String path=id.getPath();
                        pools.put(id.getNamespace()+":"+path.substring("worldgen/template_pool/".length(),path.length()-5),
                                parsePool(reader));
                    } catch(Exception error) {
                        // Mirrors the previous audit's handling of malformed optional source pools.
                        org.slf4j.LoggerFactory.getLogger("monocreate_villages").warn("Ignoring malformed installed pool {}",id,error);
                    }
                });
        return discover(templates,pools);
    }

    @Override
    protected void apply(Snapshot snapshot,ResourceManager resources,ProfilerFiller profiler) {
        var compatible=snapshot.entries().stream().filter(e->CatalogValidation.compatible(snapshot.templates().get(e.id()))).toList();
        var usable=BuildingCatalog.forNewPlans(compatible);
        for(String theme:List.of("plains","desert","savanna","snowy","taiga"))
            if(usable.stream().noneMatch(e->e.theme().equals(theme)))
                throw new IllegalStateException("Runtime village catalogue has no usable "+theme+" buildings; retaining no silent fallback");
        // Publish only after the full discovery/validation succeeds. Do not serialize this state.
        // Unsupported CTOV completion is skipped publicly; ordinary CTOV generation is independent.
        TemplateDetails.replace(snapshot.details());
        BuildingCatalog.setAvailable(usable);
        TemplateAttachments.clear();
        org.slf4j.LoggerFactory.getLogger("monocreate_villages").info(
                "Runtime building discovery: {} usable for new plans, {} incompatible, {} excluded; unsupported saved CTOV pieces are skipped",
                usable.size(),snapshot.entries().size()-compatible.size(),compatible.size()-usable.size());
    }

    public static boolean candidate(String namespace,String path) {
        return SOURCES.contains(namespace) && (path.contains("/houses/") || path.contains("/house/")
                || path.contains("/jobsite/") || namespace.equals("chefsdelight") || namespace.equals("dynamicvillage"));
    }

    public static JsonObject parsePool(java.io.Reader input) throws java.io.IOException {
        // JsonParser.parseReader silently accepts comments. The old Python audit did not;
        // accepting previously ignored pools can alter old villages' processor choices.
        var reader=new JsonReader(input);reader.setLenient(false);
        var result=Streams.parse(reader).getAsJsonObject();
        if(reader.peek()!=JsonToken.END_DOCUMENT)throw new java.io.IOException("Trailing pool JSON content");
        return result;
    }

    /** Public for read-only parity tests against installed dependency data, not a persisted catalogue API. */
    public static Snapshot discover(Map<String,CompoundTag> templates,Map<String,JsonObject> pools) {
        var processors=new HashMap<String,SortedSet<String>>();
        for(var pool:pools.values()) if(pool.has("elements")) for(var item:pool.getAsJsonArray("elements")) {
            var e=item.getAsJsonObject().getAsJsonObject("element");
            if(string(e,"location")!=null && string(e,"processors")!=null)
                processors.computeIfAbsent(string(e,"location"),ignored->new TreeSet<>()).add(string(e,"processors"));
        }
        var entries=new ArrayList<BuildingCatalog.Entry>();var details=new TreeMap<String,CompoundTag>();
        for(var item:new TreeMap<>(templates).entrySet()) {
            if(!SupportedVillageView.supported(item.getKey()))continue;
            Survey s=inspect(item.getKey(),item.getValue());if(s==null)continue;
            var entry=select(s);if(entry!=null)entries.add(entry);
            // Unselected historical buildings still need attachments to finish saved starts.
            details.put(s.id(),details(s,pools,processors.getOrDefault(s.id(),new TreeSet<>())));
        }
        return new Snapshot(List.copyOf(entries),Map.copyOf(details),Map.copyOf(templates));
    }

    private static Survey inspect(String id,CompoundTag root) {
        var sizeTag=root.getList("size",3);if(sizeTag.size()!=3)return null;
        int[] size={sizeTag.getInt(0),sizeTag.getInt(1),sizeTag.getInt(2)};
        var palette=root.getList("palette",10);if(palette.isEmpty())return null;
        var blocks=new HashSet<String>();var namespaces=new HashSet<String>();
        for(int i=0;i<palette.size();i++) {String name=palette.getCompound(i).getString("Name");blocks.add(name);namespaces.add(namespace(name));}
        var stations=new HashSet<String>();var refs=new ArrayList<String>();var finals=new ArrayList<String>();
        walk(root,"",refs,finals);
        int beds=0;var loot=new ArrayList<String>();var entrances=new ArrayList<Marker>();var markers=new ArrayList<Marker>();
        var ground=new ArrayList<int[]>();var blockMap=new HashMap<String,String>();var list=root.getList("blocks",10);
        for(int i=0;i<list.size();i++) {
            var b=list.getCompound(i);var p=b.getList("pos",3);int[] pos={p.getInt(0),p.getInt(1),p.getInt(2)};
            for(int axis=0;axis<3;axis++)if(pos[axis]<0 || pos[axis]>=size[axis])return null;
            int index=b.getInt("state");if(index<0 || index>=palette.size())return null;
            var state=palette.getCompound(index);String name=state.getString("Name");var props=state.getCompound("Properties");
            blockMap.put(key(pos[0],pos[1],pos[2]),name);
            if(name.endsWith("_bed") && props.getString("part").equals("head"))beds++;
            String leaf=name.substring(name.indexOf(':')+1);if(STATIONS.contains(leaf))stations.add(leaf);
            if(GROUND.contains(name) && pos[0]>0 && pos[0]<size[0]-1 && pos[2]>0 && pos[2]<size[2]-1 && pos[1]<=2)ground.add(pos);
            if(b.contains("nbt")) {
                var nbt=b.getCompound("nbt");if(nbt.contains("LootTable"))loot.add(nbt.getString("LootTable"));
                Marker marker=new Marker(pos,nbt.getString("pool"),props.getString("orientation"),
                        nbt.contains("joint")?nbt.getString("joint"):"aligned",nbt.contains("target")?nbt.getString("target"):"minecraft:bottom");
                if(nbt.getString("name").equals("minecraft:building_entrance"))entrances.add(marker);
                else if(nbt.contains("pool"))markers.add(marker);
            }
        }
        var entities=new ArrayList<String>();var entityList=root.getList("entities",10);
        for(int i=0;i<entityList.size();i++)entities.add(entityList.getCompound(i).getCompound("nbt").getString("id"));
        ground.removeIf(p->!blockMap.getOrDefault(key(p[0],p[1]+1,p[2]),"minecraft:air").equals("minecraft:air"));
        // Python audit used insertion-order ties for candidates equidistant from the centre.
        ground.sort(Comparator.comparingDouble(p->Math.pow(p[0]-size[0]/2.0,2)+Math.pow(p[2]-size[2]/2.0,2)));
        return new Survey(id,size,beds,loot,stations,blocks,namespaces,refs,finals,entities,entrances,markers,ground.isEmpty()?null:ground.get(0));
    }

    private static BuildingCatalog.Entry select(Survey s) {
        String leaf=s.id().substring(s.id().lastIndexOf('/')+1);
        if(List.of("train","railway","station").stream().anyMatch(leaf::contains))return null;
        if(s.blocks().stream().anyMatch(b->b.startsWith("create:track") || b.contains("bogey") || b.equals("create:windmill_bearing")
                || Set.of("minecraft:rail","minecraft:powered_rail","minecraft:detector_rail","minecraft:activator_rail").contains(b)))return null;
        if(s.id().contains("/zombie/") || s.entrances().size()!=1 || s.entities().stream().anyMatch(e->!namespace(e).equals("minecraft") || !SAFE_ENTITIES.contains(e.substring(e.indexOf(':')+1))))return null;
        if(!ALLOWED.containsAll(s.namespaces()) || s.refs().stream().anyMatch(r->!ALLOWED.contains(namespace(r)))
                || s.finalStates().stream().anyMatch(r->!ALLOWED.contains(namespace(r))))return null;
        // Validate loot references, not a copied loot implementation.
        // Retain the same whitelist as the previous build-time inspection.
        if(s.loot().stream().anyMatch(r->!(r.startsWith("minecraft:") || r.startsWith("natures_spirit:")
                || r.startsWith("chefsdelight:") || r.startsWith("farmersdelight:")
                || r.equals("ctov:chests/village/village_smith") || r.equals("ctov:chests/village/village_library"))))return null;
        int w=s.size()[0],h=s.size()[1],d=s.size()[2];var door=s.entrances().get(0);String facing=door.orientation().split("_")[0];
        int x=door.pos()[0],y=door.pos()[1],z=door.pos()[2];
        if(y>1 || Math.max(w,d)>21 || h>25 || Math.min(w,d)<5)return null;
        if(!switch(facing) {case "north"->z==0;case "south"->z==d-1;case "west"->x==0;case "east"->x==w-1;default->false;})return null;
        String ns=namespace(s.id()),relative=s.id().substring(s.id().indexOf(':')+1);
        String[] parts=relative.split("/");String style=parts.length>1?parts[1]:leaf.split("_")[0];
        if(ns.equals("chefsdelight"))style=relative.split("_")[0];
        if(ns.equals("dynamicvillage"))style=parts[0];
        String theme;
        if(ns.equals("ctov")) {String sourceStyle=style;theme=STYLES.entrySet().stream().filter(e->e.getValue().contains(sourceStyle)).map(Map.Entry::getKey).findFirst().orElse(null);}
        else if(ns.equals("natures_spirit"))theme=Map.of("cypress","plains","wisteria","plains","adobe","desert","coconut","savanna").get(style);
        else theme=STYLES.containsKey(style)?style:null;
        if(theme==null)return null;
        boolean animalMarker=s.markers().stream().anyMatch(m->m.pool().contains("/animals"));
        String kind=animalMarker || leaf.contains("animal_pen") || leaf.contains("stable") || leaf.contains("/pen") || leaf.equals("pen")?"animals":
                s.blocks().contains("minecraft:farmland") || leaf.contains("farm") || leaf.contains("orchard")?"farm":"building";
        if(kind.equals("animals") && !animalMarker && s.entities().isEmpty() && s.stockAnchor()==null)return null;
        if(s.markers().stream().anyMatch(m->!m.pool().equals("minecraft:empty") && List.of("/animals","/villager","/tree","/deco").stream().noneMatch(m.pool()::contains)))return null;
        String role;
        if(intersects(s.stations(),Set.of("grindstone","smithing_table","blast_furnace")))role="smith";
        else if(intersects(s.stations(),Set.of("lectern","brewing_stand","cartography_table")))role="civic";
        else if(intersects(s.stations(),Set.of("smoker","composter")) || s.blocks().stream().anyMatch(b->b.contains("cooking_pot") || b.equals("minecraft:barrel")))role="food";
        else if(s.namespaces().contains("create"))role="industry";
        else if(!s.stations().isEmpty())role="craft";
        else role=s.beds()>0?"home":"utility";
        String family=kind.equals("animals")?"animal_enclosure":kind.equals("farm")?"farm":role.equals("home")?
                (s.beds()>=3?"large_home":s.beds()==2?"medium_home":"small_home"):leaf.contains("library")?"library":
                leaf.contains("temple")?"temple":role.equals("smith")?"smithy":role+"_"+leaf.replaceFirst("[0123456789_]+$","");
        return new BuildingCatalog.Entry(s.id(),theme,role,w,h,d,x,y,z,facing,s.beds(),s.loot().size(),family,kind);
    }

    private static CompoundTag details(Survey s,Map<String,JsonObject> pools,SortedSet<String> processors) {
        var result=new CompoundTag();var markers=new ListTag();
        for(var m:s.markers()) {
            boolean animals=m.pool().contains("/animals");
            if(!animals && !m.pool().contains("/tree") && !m.pool().contains("/deco"))continue;
            var options=choices(pools.get(m.pool()),animals);if(options.isEmpty())continue;
            markers.add(marker(m,animals,options));
        }
        // The old details builder applied this fallback only to selected animal entries.
        var selected=select(s);boolean rootAnimals=s.entities().stream().anyMatch(e->!Set.of("minecraft:armor_stand","minecraft:item_frame","minecraft:glow_item_frame","minecraft:painting").contains(e));
        boolean stocked=false;for(int i=0;i<markers.size();i++)if(markers.getCompound(i).getBoolean("Animals"))stocked=true;
        if(selected!=null && selected.kind().equals("animals") && !stocked && !rootAnimals) {
            int[] anchor=s.stockAnchor();if(anchor==null)anchor=s.markers().stream().filter(m->m.pool().contains("/animals")).findFirst().orElseThrow().pos();
            var fallback=marker(new Marker(anchor,"","up_north","rollable","minecraft:bottom"),true,choices(pools.get("minecraft:village/common/animals"),true));
            markers.add(fallback);
        }
        result.putString("Template",s.id());result.put("Markers",markers);var list=new ListTag();
        for(String p:processors)list.add(StringTag.valueOf(p));result.put("Processors",list);return result;
    }

    private static CompoundTag marker(Marker m,boolean animals,ListTag choices) {
        var result=new CompoundTag();var pos=new ListTag();for(int v:m.pos())pos.add(IntTag.valueOf(v));
        result.put("Pos",pos);result.putBoolean("Animals",animals);result.put("Choices",choices);
        String[] orientation=m.orientation().split("_");result.putString("Front",orientation[0]);result.putString("Top",orientation[orientation.length-1]);
        result.putString("Joint",m.joint());result.putString("Target",m.target());return result;
    }

    private static ListTag choices(JsonObject pool,boolean animals) {
        var result=new ListTag();if(pool==null || !pool.has("elements"))return result;
        for(var item:pool.getAsJsonArray("elements")) {
            var value=item.getAsJsonObject();var element=value.getAsJsonObject("element");String location=string(element,"location");
            if(location==null && animals)continue;
            var choice=new CompoundTag();choice.putString("Template",location==null?"":location);
            choice.putInt("Weight",value.has("weight")?value.get("weight").getAsInt():1);
            if(location==null)choice.putBoolean("Skip",true);result.add(choice);
        }
        return result;
    }

    private static String string(JsonObject object,String key) {
        return object!=null && object.has(key) && object.get(key).isJsonPrimitive() && object.get(key).getAsJsonPrimitive().isString()?object.get(key).getAsString():null;
    }
    private static boolean intersects(Set<String> a,Set<String> b) {return a.stream().anyMatch(b::contains);}
    private static String namespace(String id) {return id.contains(":")?id.substring(0,id.indexOf(':')):id;}
    private static String key(int x,int y,int z) {return x+","+y+","+z;}
    private static void walk(Tag tag,String key,List<String> refs,List<String> finals) {
        if(tag instanceof CompoundTag compound)for(String k:compound.getAllKeys())walk(compound.get(k),k,refs,finals);
        else if(tag instanceof ListTag list)for(Tag child:list)walk(child,key,refs,finals);
        else if(tag instanceof StringTag text) {
            String value=text.getAsString();
            if(key.equals("final_state"))finals.add(value);
            if(key.equals("id") && value.contains(":") && !value.startsWith("minecraft:"))refs.add(value);
        }
    }
}
