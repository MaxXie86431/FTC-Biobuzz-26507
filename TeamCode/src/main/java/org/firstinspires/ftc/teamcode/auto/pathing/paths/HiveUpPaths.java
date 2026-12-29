package org.firstinspires.ftc.teamcode.auto.pathing.paths;

import static com.pedropathing.api.Paths.line;

import com.pedropathing.api.PoseFactory;
import com.pedropathing.math.Pose;
import com.pedropathing.paths.Path;

import org.firstinspires.ftc.teamcode.auto.pathing.poses.HiveUpPoses;
import org.firstinspires.ftc.teamcode.utils.Alliance;

public class HiveUpPaths {
    private PoseFactory allianceFactory;
    private Pose startPose;
    private Pose launchPose;
    private Pose endPose;
    private Pose intermediatePose;

    public HiveUpPaths(Alliance alliance){
        if (alliance == Alliance.BLUE) {
            allianceFactory = HiveUpPoses.factory.mirrorX(70.75).mirrorY(70.75);
        }
        else {
            allianceFactory = HiveUpPoses.factory;
        }
        initPoses();
    }

    private Pose assign(Pose pose) {
        return allianceFactory.of(pose.x(), pose.y(), Math.toDegrees(pose.heading()));
    }
    private void initPoses() {
        startPose = assign(HiveUpPoses.startPose);
        launchPose = assign(HiveUpPoses.launchPose);
        intermediatePose = assign(HiveUpPoses.intermediatePose);
        endPose = assign(HiveUpPoses.endPose);
    }

    // Pedro 3.0.0's linear headings use remaining path fraction, so pass the end heading first.
    public Path launchPath() {
        return line(startPose, launchPose).linear(launchPose, startPose);
    }

    public Path startPath(){
        return line(launchPose, intermediatePose).linear(intermediatePose, launchPose);
    }

    public Path endPath(){
        return line(intermediatePose, endPose).linear(endPose, intermediatePose);
    }

    public Pose getStartPose() {
        return startPose;
    }
}
