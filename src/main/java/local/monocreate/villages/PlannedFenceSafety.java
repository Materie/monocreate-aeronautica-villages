package local.monocreate.villages;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import java.util.HashMap;
import java.util.Map;

/** Uses complete source geometry, not reads from neighbouring worldgen chunks. */
final class PlannedFenceSafety {
    static Map<BlockPos,BlockState> plan(WorldGenLevel level,DenseVillageLayout.Plan plan,
                                       java.util.List<DenseVillageLayout.FenceMerge> merges,int version) {
        var states=new HashMap<BlockPos,BlockState>();
        for(var building:plan.buildings()) {
            var part=building.part();
            add(level,states,part,building.yOffset());
            long seed=plan.seed()^((long)part.x()<<32)^part.z()^part.id().hashCode();
            TemplateDetails.snapshotAttachments(level,part,new BlockPos(part.x(),building.yOffset(),part.z()),seed,states);
        }
        for(var wall:DenseVillageLayout.wallsFor(version))add(level,states,wall,0);
        for(var piece:TownSquare.PIECES)add(level,states,piece.part(),piece.yOffset());
        for(var piece:CornerAccess.PIECES)add(level,states,piece.part(),piece.yOffset());
        for(var merge:merges) {
            var p=new BlockPos(merge.cell().x(),1,merge.cell().z());
            if(states.getOrDefault(p,Blocks.AIR.defaultBlockState()).getBlock() instanceof FenceBlock)
                states.put(p,Blocks.AIR.defaultBlockState());
        }
        var kinds=new HashMap<FenceSafety.Cell,FenceSafety.Kind>();
        states.forEach((p,state)->kinds.put(new FenceSafety.Cell(p.getX(),p.getY(),p.getZ()),kind(state,p)));
        var raised=new HashMap<BlockPos,BlockState>();
        for(var cell:FenceSafety.raised(kinds)) {
            var p=new BlockPos(cell.x(),cell.y(),cell.z());
            raised.put(p,states.get(p.below()));
        }
        // Upper rails connect to other upper rails, not to the low stone step below them.
        var connected=new HashMap<BlockPos,BlockState>();
        raised.forEach((p,state)->{
            var upper=state.getBlock().defaultBlockState();
            for(var direction:net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var neighbour=raised.getOrDefault(p.relative(direction),states.getOrDefault(p.relative(direction),Blocks.AIR.defaultBlockState()));
                var property=switch(direction) {
                    case NORTH->net.minecraft.world.level.block.state.properties.BlockStateProperties.NORTH;
                    case EAST->net.minecraft.world.level.block.state.properties.BlockStateProperties.EAST;
                    case SOUTH->net.minecraft.world.level.block.state.properties.BlockStateProperties.SOUTH;
                    case WEST->net.minecraft.world.level.block.state.properties.BlockStateProperties.WEST;
                    default->throw new IllegalStateException();
                };
                boolean solid=neighbour.isFaceSturdy(EmptyBlockGetter.INSTANCE,p.relative(direction),direction.getOpposite());
                upper=upper.setValue(property,((FenceBlock)upper.getBlock()).connectsTo(neighbour,solid,direction.getOpposite()));
            }
            connected.put(p,upper);
        });
        return Map.copyOf(connected);
    }

    private static FenceSafety.Kind kind(BlockState state,BlockPos p) {
        if(state.getBlock() instanceof FenceBlock)return FenceSafety.Kind.FENCE;
        if(state.getBlock() instanceof FenceGateBlock || state.getBlock() instanceof WallBlock)return FenceSafety.Kind.BLOCKED;
        return state.getCollisionShape(EmptyBlockGetter.INSTANCE,p).isEmpty()?FenceSafety.Kind.OPEN:FenceSafety.Kind.STEP;
    }

    private static void add(WorldGenLevel level,Map<BlockPos,BlockState> states,WalledLayout.Part part,int yOffset) {
        var template=level.getLevel().getStructureManager().get(ResourceLocation.parse(part.id()))
                .orElseThrow(()->new IllegalStateException("Missing fence-safety template: "+part.id()));
        Rotation turn=Rotation.values()[part.turn()];
        TemplateAttachments.snapshot(template).forEach((local,state)->{
            int y=local.getY()+yOffset;
            if(y<1 || y>3)return;
            var p=StructureTemplate.transform(local,Mirror.NONE,turn,BlockPos.ZERO).offset(part.x(),yOffset,part.z());
            states.put(p,state.rotate(turn));
        });
    }

    static void place(WorldGenLevel level,BoundingBox clip,BlockPos origin,Map<BlockPos,BlockState> raised) {
        raised.forEach((local,state)->{
            var p=origin.offset(local);
            if(!clip.isInside(p) || !level.getBlockState(p).isAir())return;
            // Do not overwrite decorations, merged boundaries or fences replaced by processors.
            if(level.getBlockState(p.below()).getBlock()!=state.getBlock())return;
            level.setBlock(p,state,2);
        });
    }
    private PlannedFenceSafety() {}
}
