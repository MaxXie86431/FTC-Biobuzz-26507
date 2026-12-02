package org.firstinspires.ftc.teamcode.config;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.math.Pose;

import org.firstinspires.ftc.teamcode.control.AngleMath;

/**
 * Field coordinate geometry, goal selection with hysteresis, aim headings,
 * and alliance mirroring for Team 26507 BioBuzz.
 */
@Configurable
public final class FieldGeometry {
    private FieldGeometry() {}

    public static final double FIELD_SIZE_IN = 141.5;
    public static final double SYMMETRY_CENTER_IN = 70.75;

    public static double RED_GOAL_X = 56.5;
    public static double BLUE_GOAL_X = 85.0;
    public static double NEAR_GOAL_Y = 58.75;
    public static double FAR_GOAL_Y = 82.75;
    public static double GOAL_HYSTERESIS_IN = 3.0;

    /**
     * Immutable field target coordinate representing one of the alliance goals.
     */
    public static final class GoalPoint {
        public final double x;
        public final double y;
        public final boolean isFar;

        public GoalPoint(double x, double y, boolean isFar) {
            this.x = x;
            this.y = y;
            this.isFar = isFar;
        }

        @Override
        public String toString() {
            return "GoalPoint{x=" + x + ", y=" + y + ", isFar=" + isFar + "}";
        }
    }

    /**
     * Selects the closer alliance goal ({@link #NEAR_GOAL_Y} vs {@link #FAR_GOAL_Y})
     * with a hysteresis band of {@link #GOAL_HYSTERESIS_IN} around the tie line
     * ({@code y = 70.75}) so the selected target does not flicker near mid-field.
     */
    public static GoalPoint selectGoal(
            double robotX,
            double robotY,
            Alliance alliance,
            GoalPoint previousGoal) {
        Alliance resolvedAlliance = alliance != null ? alliance : Alliance.RED;
        double goalX = AngleMath.sanitize(resolvedAlliance.goalX(), RED_GOAL_X);
        double nearY = AngleMath.sanitize(NEAR_GOAL_Y, 58.75);
        double farY = AngleMath.sanitize(FAR_GOAL_Y, 82.75);
        double ry = AngleMath.sanitize(robotY, nearY);

        double nearDy = Math.abs(ry - nearY);
        double farDy = Math.abs(ry - farY);
        double hysteresis = Math.max(0.0, AngleMath.sanitize(GOAL_HYSTERESIS_IN, 0.0));

        boolean chooseFar;
        if (previousGoal != null) {
            if (previousGoal.isFar) {
                chooseFar = !(nearDy + hysteresis < farDy);
            } else {
                chooseFar = (farDy + hysteresis < nearDy);
            }
        } else {
            chooseFar = farDy < nearDy;
        }

        return new GoalPoint(goalX, chooseFar ? farY : nearY, chooseFar);
    }

    /**
     * Selects the closer alliance goal without hysteresis history.
     */
    public static GoalPoint selectGoal(double robotX, double robotY, Alliance alliance) {
        return selectGoal(robotX, robotY, alliance, null);
    }

    /**
     * Euclidean distance in inches between two field points, guarded against non-finite inputs.
     */
    public static double distance(double x1, double y1, double x2, double y2) {
        if (!Double.isFinite(x1)
                || !Double.isFinite(y1)
                || !Double.isFinite(x2)
                || !Double.isFinite(y2)) {
            return 0.0;
        }
        return Math.hypot(x2 - x1, y2 - y1);
    }

    /**
     * Distance in inches from the robot position to its nearest alliance goal.
     */
    public static double distanceToGoal(double robotX, double robotY, Alliance alliance) {
        GoalPoint goal = selectGoal(robotX, robotY, alliance);
        return distance(robotX, robotY, goal.x, goal.y);
    }

    /**
     * Computes the required Pedro robot heading (radians in {@code [-PI, PI]}) so that the
     * rear-facing shooter aims directly at {@code (targetX, targetY)}.
     *
     * <p>On BioBuzz, Pedro {@code +heading} points out the intake front while the shooter
     * fires out Pedro {@code -heading} ({@code heading + Math.PI}).
     */
    public static double shooterAimHeadingToPoint(
            double robotX,
            double robotY,
            double targetX,
            double targetY) {
        if (!Double.isFinite(robotX)
                || !Double.isFinite(robotY)
                || !Double.isFinite(targetX)
                || !Double.isFinite(targetY)) {
            return 0.0;
        }
        return AngleMath.wrapRadians(Math.atan2(targetY - robotY, targetX - robotX) + Math.PI);
    }

    /**
     * Translates {@code pose} by {@code inchesCloser} inches toward the nearest alliance goal
     * while preserving its heading. Positive distances are capped at the goal distance to avoid
     * overshooting past the goal point.
     */
    public static Pose closerToGoal(Pose pose, Alliance alliance, double inchesCloser) {
        if (pose == null) {
            return Pose.zero();
        }
        double x = AngleMath.sanitize(pose.x(), 0.0);
        double y = AngleMath.sanitize(pose.y(), 0.0);
        double heading = AngleMath.sanitize(pose.heading(), 0.0);
        double step = AngleMath.sanitize(inchesCloser, 0.0);

        GoalPoint goal = selectGoal(x, y, alliance);
        double dx = goal.x - x;
        double dy = goal.y - y;
        double dist = Math.hypot(dx, dy);
        if (dist < 1e-9 || step == 0.0) {
            return new Pose(x, y, heading);
        }

        double clampedStep = Math.min(step, dist);
        double scale = clampedStep / dist;
        return new Pose(x + dx * scale, y + dy * scale, heading);
    }

    /**
     * Returns {@code redPose} unchanged for {@link Alliance#RED}, or its 180-degree point
     * reflection around {@code (SYMMETRY_CENTER_IN, SYMMETRY_CENTER_IN)} for {@link Alliance#BLUE}.
     */
    public static Pose mirrorForAlliance(Pose redPose, Alliance alliance) {
        if (redPose == null) {
            return Pose.zero();
        }
        if (alliance == null || alliance.isRed()) {
            return redPose;
        }
        double rx = AngleMath.sanitize(redPose.x(), 0.0);
        double ry = AngleMath.sanitize(redPose.y(), 0.0);
        double rh = AngleMath.sanitize(redPose.heading(), 0.0);

        double mirroredX = 2.0 * SYMMETRY_CENTER_IN - rx;
        double mirroredY = 2.0 * SYMMETRY_CENTER_IN - ry;
        double mirroredHeading = AngleMath.wrapRadians(rh + Math.PI);
        return new Pose(mirroredX, mirroredY, mirroredHeading);
    }
}
