package org.firstinspires.ftc.teamcode.auto.paths;

import com.pedropathing.api.Paths;
import com.pedropathing.api.PoseFactory;
import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;

import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.config.FieldGeometry;

/**
 * Alliance-aware Pedro Pathing geometry for both Hive Up and Hive Down autonomous routines.
 */
public class BioBuzzAutoPaths {
    public enum Side {
        HIVE_UP,
        HIVE_DOWN
    }

    private final Side side;
    private final Alliance alliance;
    private final PoseFactory allianceFactory;
    private final Pose startPose;
    private final Pose launchPose;
    private final Pose intermediatePose;
    private final Pose endPose;

    public BioBuzzAutoPaths(Side side, Alliance alliance) {
        this.side = side;
        this.alliance = alliance;

        if (alliance == Alliance.BLUE) {
            this.allianceFactory = AutoPoses.factory
                    .mirrorX(FieldGeometry.SYMMETRY_CENTER_IN)
                    .mirrorY(FieldGeometry.SYMMETRY_CENTER_IN);
        } else {
            this.allianceFactory = AutoPoses.factory;
        }

        if (side == Side.HIVE_UP) {
            this.startPose = transform(AutoPoses.hiveUpStart);
            this.intermediatePose = transform(AutoPoses.hiveUpIntermediate);
            this.endPose = transform(AutoPoses.hiveUpEnd);
        } else {
            this.startPose = transform(AutoPoses.hiveDownStart);
            this.intermediatePose = transform(AutoPoses.hiveDownIntermediate);
            this.endPose = transform(AutoPoses.hiveDownEnd);
        }

        this.launchPose = FieldGeometry.closerToGoal(
                this.startPose,
                alliance,
                AutoPoses.launchAdvanceInches
        );
    }

    private Pose transform(Pose redReferencePose) {
        return allianceFactory.of(
                redReferencePose.x(),
                redReferencePose.y(),
                Math.toDegrees(redReferencePose.heading())
        );
    }

    public Path launchPath() {
        return Paths.line(startPose, launchPose).linear(startPose, launchPose);
    }

    public Path exitMidPath() {
        return Paths.line(launchPose, intermediatePose).linear(launchPose, intermediatePose);
    }

    public Path exitEndPath() {
        return Paths.line(intermediatePose, endPose).linear(intermediatePose, endPose);
    }

    public Pose getStartPose() {
        return startPose;
    }

    public Pose getLaunchPose() {
        return launchPose;
    }

    public Pose getIntermediatePose() {
        return intermediatePose;
    }

    public Pose getEndPose() {
        return endPose;
    }

    public Side getSide() {
        return side;
    }

    public Alliance getAlliance() {
        return alliance;
    }
}
