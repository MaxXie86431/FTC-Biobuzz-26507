package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.qualcomm.robotcore.util.ElapsedTime;
import com.qualcomm.robotcore.util.Range;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextServo;
import dev.nextftc.robot.Mechanism;

@Configurable
public class Turret implements Mechanism {
    public static double minPosition = 0;
    public static double maxPosition = 1;
    public static double centerPosition = 0.5;
    public static double positionsPerSecond = 1;

    private final NextServo servo;
    private final ElapsedTime moveTimer = new ElapsedTime();
    private double targetPosition;

    public Turret() {
        servo = new NextServo(RobotController.controlHub(), 5, 0.001);
    }

    public void start() {
        // The FTC SDK restores the hub's default PWM range between OpModes.
        servo.setPwmRange(500, 2500);
        setPosition(centerPosition);
        moveTimer.reset();
    }

    public void move(boolean left, boolean right) {
        // Limit the target step if the TeleOp loop stalls.
        double elapsedSeconds = Math.min(moveTimer.seconds(), 0.05);
        moveTimer.reset();
        if (left != right) {
            double step = positionsPerSecond * elapsedSeconds;
            setPosition(targetPosition + (left ? step : -step));
        }
    }

    public void setPosition(double position) {
        targetPosition = Range.clip(Range.clip(position, minPosition, maxPosition), 0.0, 1.0);
        servo.setPosition(targetPosition);
    }

    public double getPosition() {
        return servo.getPosition();
    }
}
