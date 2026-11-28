package dev.sablehinges.hinge;

import com.mojang.serialization.MapCodec;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockSubLevelCollisionShape;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHinges;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class HingeBlock extends BaseEntityBlock implements BlockSubLevelCollisionShape {
    public static final MapCodec<HingeBlock> CODEC = simpleCodec(HingeBlock::new);
    public static final DirectionProperty FACING = DirectionProperty.create("facing", Direction.values());
    public static final BooleanProperty EDGE = BooleanProperty.create("edge");

    // Matches hinge.json (corner [0..4, 15..17, 0..4]) & hinge_edge.json (edge [6..10, 15..17, 0..4])
    public static final double HALF_PLANE_BLOCKS = 0.125;
    public static final double DEPTH_BLOCKS = 0.125;
    public static final double CORNER_ANCHOR_OFFSET = 0.125;
    public static final double EDGE_CENTER_OFFSET = 0.5;
    private static final double HALF_DEPTH_BLOCKS = 0.0625;
    private static final double CORNER_WIDTH = 0.25;

    private static final VoxelShape SHAPE_UP = plate(Direction.UP, false);
    private static final VoxelShape SHAPE_DOWN = plate(Direction.DOWN, false);
    private static final VoxelShape SHAPE_NORTH = plate(Direction.NORTH, false);
    private static final VoxelShape SHAPE_SOUTH = plate(Direction.SOUTH, false);
    private static final VoxelShape SHAPE_WEST = plate(Direction.WEST, false);
    private static final VoxelShape SHAPE_EAST = plate(Direction.EAST, false);

    private static final VoxelShape EDGE_SHAPE_UP = plate(Direction.UP, true);
    private static final VoxelShape EDGE_SHAPE_DOWN = plate(Direction.DOWN, true);
    private static final VoxelShape EDGE_SHAPE_NORTH = plate(Direction.NORTH, true);
    private static final VoxelShape EDGE_SHAPE_SOUTH = plate(Direction.SOUTH, true);
    private static final VoxelShape EDGE_SHAPE_WEST = plate(Direction.WEST, true);
    private static final VoxelShape EDGE_SHAPE_EAST = plate(Direction.EAST, true);

    public HingeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.UP)
                .setValue(EDGE, false));
    }

    public static BlockBehaviour.Properties defaultProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(3.0f, 6.0f)
                .sound(SoundType.NETHERITE_BLOCK)
                .requiresCorrectToolForDrops()
                .noOcclusion();
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, EDGE);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return null;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(SableHinges.HINGE.get());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HingeBlockEntity(pos, state);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide() && level instanceof ServerLevel serverLevel) {
            SubLevel sub = Sable.HELPER.getContaining(level, pos);
            if (sub instanceof ServerSubLevel ssl
                    && !ssl.isRemoved()
                    && ssl.getPlot().getCenterBlock().equals(pos)
                    && !HingeRemoval.isRemoving(ssl.getUniqueId())) {
                HingeRemoval.onHingeBlockRemoved(serverLevel, ssl);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeFor(state.getValue(FACING), state.getValue(EDGE));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext entityContext && entityContext.getEntity() instanceof Player) {
            return Shapes.empty();
        }
        return shapeFor(state.getValue(FACING), state.getValue(EDGE));
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    @Override
    public VoxelShape getSubLevelCollisionShape(BlockGetter blockGetter, BlockState state) {
        return Shapes.empty();
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    public static VoxelShape shapeForFacing(Direction face) {
        return shapeFor(face, false);
    }

    public static VoxelShape shapeFor(Direction face, boolean edge) {
        if (edge) {
            return switch (face) {
                case UP -> EDGE_SHAPE_UP;
                case DOWN -> EDGE_SHAPE_DOWN;
                case NORTH -> EDGE_SHAPE_NORTH;
                case SOUTH -> EDGE_SHAPE_SOUTH;
                case WEST -> EDGE_SHAPE_WEST;
                case EAST -> EDGE_SHAPE_EAST;
            };
        }
        return switch (face) {
            case UP -> SHAPE_UP;
            case DOWN -> SHAPE_DOWN;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            case EAST -> SHAPE_EAST;
        };
    }

    private static VoxelShape plate(Direction face, boolean edge) {
        double w = CORNER_WIDTH;
        double hd = HALF_DEPTH_BLOCKS;
        double cMin = edge ? 0.5 - HALF_PLANE_BLOCKS : 0.0;
        double cMax = edge ? 0.5 + HALF_PLANE_BLOCKS : w;
        return switch (face) {
            case UP -> Shapes.box(cMin, 1.0 - hd, 0.0, cMax, 1.0 + hd, w);
            case DOWN -> Shapes.box(cMin, -hd, 0.0, cMax, hd, w);
            case NORTH -> Shapes.box(cMin, 0.0, -hd, cMax, w, hd);
            case SOUTH -> Shapes.box(cMin, 0.0, 1.0 - hd, cMax, w, 1.0 + hd);
            case WEST -> Shapes.box(-hd, 0.0, cMin, hd, w, cMax);
            case EAST -> Shapes.box(1.0 - hd, 0.0, cMin, 1.0 + hd, w, cMax);
        };
    }
}

