package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;

import dev.nextftc.hardware.actuators.NextServo;
import dev.nextftc.robot.Mechanism;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.hardware.RobotController;

import static com.pedropathing.ivy.commands.Commands.infinite;
import static com.pedropathing.ivy.commands.Commands.instant;
import static dev.nextftc.units.Units.Degrees;
import static dev.nextftc.units.Units.RotationsPerMinute;

@Configurable
public class Hood implements Mechanism {

    private static final double DEFAULT_POSITION = 0.44;
    private static final int SERVO_PORT = 4;

    public static double servoLaunchPosition = DEFAULT_POSITION;
    public static double cornerLaunchPosition = 0.44;
    private NextServo launcherServo = new NextServo(RobotController.controlHub(), SERVO_PORT);

    public double getServoAngle() {
        return servoLaunchPosition;
    }


    public Command moveServoDown() {
        return instant(() -> {
            servoLaunchPosition = Math.min(1.0, servoLaunchPosition + 0.02);
            launcherServo.setPosition(servoLaunchPosition);
        });
    }

    public Command moveServoUp() {
        return instant(() -> {
            servoLaunchPosition = Math.max(0.0, servoLaunchPosition - 0.02);
            launcherServo.setPosition(servoLaunchPosition);
        });
    }

    public Command resetToDefaultPosition() {
        return instant(() -> {
            // Start with a fresh NextServo cache so INIT sends the position even after a repeat run.
            launcherServo = new NextServo(RobotController.controlHub(), SERVO_PORT);
            applyPosition(DEFAULT_POSITION);
        });
    }

    public Command setPosition(double position) {
        return instant(() -> applyPosition(position));
    }

    private void applyPosition(double position) {
        servoLaunchPosition = Math.max(0.0, Math.min(1.0, position));
        launcherServo.setPosition(servoLaunchPosition);
    }
}
