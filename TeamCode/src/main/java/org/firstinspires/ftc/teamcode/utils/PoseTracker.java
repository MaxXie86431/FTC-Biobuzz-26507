package org.firstinspires.ftc.teamcode.utils;

import com.pedropathing.follower.Follower;
import com.pedropathing.math.Pose;
import com.pedropathing.math.Vector2D;

public class PoseTracker {

    private static Pose lastPose = new Pose(0, 0, 0);
    private final Follower follower;
    public PoseTracker(Follower follower) {
        this.follower = follower;
    }

    public static void saveLastPose(Pose pose) {
        lastPose = pose;
    }

    // Keep the latest measured pose across Auto and TeleOp runs.
    public static Pose getLastPose() {
        return lastPose;
    }

    public void update() {
        follower.localizer.update();
    }

    public Pose getPosition() {
        return follower.pose();
    }

    public double getX() {
        return follower.pose().x();
    }

    public double getY() {
        return follower.pose().y();
    }

    public double getHeading() {
        return follower.pose().heading();
    }

    // Goal centers in the Pedro field coordinate frame, in inches.
    private static final double RED_GOAL_X = 56.5;
    private static final double BLUE_GOAL_X = 85;
    private static final double NEAR_GOAL_Y = 58.75;
    private static final double FAR_GOAL_Y = 82.75;

    public static Vector2D nearestGoal(Pose pose, Alliance alliance) {
        double goalX = alliance == Alliance.RED ? RED_GOAL_X : BLUE_GOAL_X;
        double nearYDistance = Math.abs(NEAR_GOAL_Y - pose.y());
        double farYDistance = Math.abs(FAR_GOAL_Y - pose.y());
        return Vector2D.cartesian(goalX, nearYDistance <= farYDistance ? NEAR_GOAL_Y : FAR_GOAL_Y);
    }

    // shortest distance from the robot to the closest goal of the given alliance
    public double distanceToGoal(Alliance alliance) {
        Pose pose = getPosition();
        return nearestGoal(pose, alliance).distance(pose.toVector2D());
    }
}
