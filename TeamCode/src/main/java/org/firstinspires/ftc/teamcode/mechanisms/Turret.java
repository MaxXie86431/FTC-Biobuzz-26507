package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.math.Pose;
import com.pedropathing.math.Vector2D;
import com.pedropathing.utils.Angle;
import com.qualcomm.robotcore.util.ElapsedTime;
import com.qualcomm.robotcore.util.Range;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextServo;
import dev.nextftc.robot.Mechanism;

import org.firstinspires.ftc.teamcode.utils.Alliance;
import org.firstinspires.ftc.teamcode.utils.PoseTracker;

@Configurable
public class Turret implements Mechanism {
    public static double minPosition = 0;
    public static double maxPosition = 1;
    public static double centerPosition = 0.5;
    public static double positionsPerSecond = 1;

    private static final double AIM_SWEEP_DEGREES = 220.0;
    private static final double FORWARD_POSITION = 0.5;

    private final NextServo servo;
    private final ElapsedTime moveTimer = new ElapsedTime();
    private double targetPosition;

    public Turret() {
        servo = new NextServo(RobotController.controlHub(), 5, 0.001);
    }

    public void start() {
        servo.setPwmRange(500, 2500);
        setPosition(centerPosition);
        moveTimer.reset();
    }

    public void move(boolean left, boolean right) {
        double elapsedSeconds = Math.min(moveTimer.seconds(), 0.05);
        moveTimer.reset();
        if (left != right) {
            double step = positionsPerSecond * elapsedSeconds;
            setPosition(targetPosition + (left ? step : -step));
        }
    }

    public double positionForGoal(Pose robotPose, Alliance alliance) {
        Vector2D toGoal = PoseTracker.nearestGoal(robotPose, alliance).minus(robotPose.toVector2D());
        if (toGoal.isZero()) {
            return targetPosition;
        }

        double relativeDegrees = Math.toDegrees(Angle.normalizeSigned(toGoal.theta() - robotPose.heading()));
        return Range.clip(FORWARD_POSITION + relativeDegrees / AIM_SWEEP_DEGREES, 0.0, 1.0);
    }

    public void setPosition(double position) {
        targetPosition = Range.clip(Range.clip(position, minPosition, maxPosition), 0.0, 1.0);
        servo.setPosition(targetPosition);
    }

    public double getPosition() {
        return servo.getPosition();
    }
}
