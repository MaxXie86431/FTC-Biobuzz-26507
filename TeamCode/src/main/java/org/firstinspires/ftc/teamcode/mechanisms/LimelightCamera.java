package org.firstinspires.ftc.teamcode.mechanisms;

import com.qualcomm.hardware.limelightvision.LLResult;
import com.qualcomm.hardware.limelightvision.LLResultTypes.FiducialResult;
import com.qualcomm.hardware.limelightvision.Limelight3A;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.robot.Mechanism;

public class LimelightCamera implements Mechanism {
    private static final long MAX_RESULT_AGE_MS = 250;

    private Limelight3A camera;

    public void start() {
        camera = RobotController.hardwareMap().tryGet(Limelight3A.class, "limelight");
        if (camera != null) {
            camera.start();
        }
    }

    public void stop() {
        if (camera != null) {
            camera.stop();
            camera = null;
        }
    }

    public List<Integer> getVisibleTagIds() {
        LLResult result = camera == null ? null : camera.getLatestResult();
        if (result == null || !result.isValid() || result.getStaleness() > MAX_RESULT_AGE_MS) {
            return Collections.emptyList();
        }

        List<FiducialResult> visibleTags = result.getFiducialResults();
        List<Integer> ids = new ArrayList<>(visibleTags.size());
        for (FiducialResult tag : visibleTags) {
            ids.add(tag.getFiducialId());
        }
        return ids;
    }
}
