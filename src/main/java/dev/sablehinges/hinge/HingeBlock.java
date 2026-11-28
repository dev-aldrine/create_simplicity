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
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class HingeBlock extends BaseEntityBlock implements BlockSubLevelCollisionShape {
    public enum MountType implements StringRepresentable {
        CORNER("corner"),
        EDGE("edge"),
        CENTER("center");

        private final String name;

        MountType(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    public static final MapCodec<HingeBlock> CODEC = simpleCodec(HingeBlock::new);
    public static final DirectionProperty FACING = DirectionProperty.create("facing", Direction.values());
    public static final EnumProperty<MountType> MOUNT = EnumProperty.create("mount", MountType.class);

    public static final double HALF_PLANE_BLOCKS = 0.125;
    public static final double DEPTH_BLOCKS = 0.125;
    public static final double CORNER_ANCHOR_OFFSET = 0.125;
    public static final double CENTER_ANCHOR_OFFSET = 0.5;
    private static final double HALF_DEPTH_BLOCKS = 0.0625;
    private static final double CORNER_WIDTH = 0.25;

    private static final VoxelShape[][] SHAPES = new VoxelShape[MountType.values().length][Direction.values().length];

    static {
        for (MountType mount : MountType.values()) {
            for (Direction dir : Direction.values()) {
                SHAPES[mount.ordinal()][dir.ordinal()] = plate(dir, mount);
            }
        }
    }

    public HingeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.UP)
                .setValue(MOUNT, MountType.CORNER));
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
        builder.add(FACING, MOUNT);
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
        return shapeFor(state.getValue(FACING), state.getValue(MOUNT));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext entityContext && entityContext.getEntity() instanceof Player) {
            return Shapes.empty();
        }
        return shapeFor(state.getValue(FACING), state.getValue(MOUNT));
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
        return shapeFor(face, MountType.CORNER);
    }

    public static VoxelShape shapeFor(Direction face, MountType mount) {
        return SHAPES[mount.ordinal()][face.ordinal()];
    }

    private static VoxelShape plate(Direction face, MountType mount) {
        double hd = HALF_DEPTH_BLOCKS;
        double aMin = mount == MountType.CORNER ? 0.0 : 0.5 - HALF_PLANE_BLOCKS;
        double aMax = mount == MountType.CORNER ? CORNER_WIDTH : 0.5 + HALF_PLANE_BLOCKS;
        double bMin = mount == MountType.CENTER ? 0.5 - HALF_PLANE_BLOCKS : 0.0;
        double bMax = mount == MountType.CENTER ? 0.5 + HALF_PLANE_BLOCKS : CORNER_WIDTH;
        return switch (face) {
            case UP -> Shapes.box(aMin, 1.0 - hd, bMin, aMax, 1.0 + hd, bMax);
            case DOWN -> Shapes.box(aMin, -hd, bMin, aMax, hd, bMax);
            case NORTH -> Shapes.box(aMin, bMin, -hd, aMax, bMax, hd);
            case SOUTH -> Shapes.box(aMin, bMin, 1.0 - hd, aMax, bMax, 1.0 + hd);
            case WEST -> Shapes.box(-hd, bMin, aMin, hd, bMax, aMax);
            case EAST -> Shapes.box(1.0 - hd, bMin, aMin, 1.0 + hd, bMax, aMax);
        };
    }
}
