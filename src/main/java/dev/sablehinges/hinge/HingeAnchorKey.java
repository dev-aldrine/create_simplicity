package dev.sablehinges.hinge;

import java.util.Objects;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

public record HingeAnchorKey(HingeHostKey host, Direction face, double lx, double ly, double lz) {
    public HingeAnchorKey {
        Objects.requireNonNull(host);
        Objects.requireNonNull(face);
    }

    public static HingeAnchorKey from(Level level, HingePlacement.Resolved placement) {
        return new HingeAnchorKey(
                HingeHostKey.of(level, placement.host()),
                placement.face(),
                placement.lx(),
                placement.ly(),
                placement.lz()
        );
    }

    public HingeAnchorKey withHost(HingeHostKey newHost) {
        return new HingeAnchorKey(newHost, this.face, this.lx, this.ly, this.lz);
    }

    public HingeAnchorKey withFaceAndAttachment(Direction newFace, HingePlacement.Attachment attachment) {
        return new HingeAnchorKey(this.host, newFace, attachment.lx(), attachment.ly(), attachment.lz());
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) {
            return true;
        }
        if (!(obj instanceof HingeAnchorKey other)) {
            return false;
        }
        return this.host.equals(other.host)
                && this.face == other.face
                && doubleEquals(this.lx, other.lx)
                && doubleEquals(this.ly, other.ly)
                && doubleEquals(this.lz, other.lz);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.host, this.face, Double.hashCode(this.lx), Double.hashCode(this.ly), Double.hashCode(this.lz));
    }

    private static boolean doubleEquals(double a, double b) {
        return Math.abs(a - b) < 1.0E-4;
    }
}

