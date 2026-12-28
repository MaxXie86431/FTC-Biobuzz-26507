package org.firstinspires.ftc.teamcode.teleop;

import static dev.nextftc.units.Units.RotationsPerMinute;

import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.robot.opmode.BulkReadHook;
import dev.nextftc.robot.opmode.NextOpMode;
import dev.nextftc.robot.opmode.NextTeleop;

import org.firstinspires.ftc.teamcode.mechanisms.Drivetrain;
import org.firstinspires.ftc.teamcode.robot.Robot;

/**
 * Runs each motor on its own so wiring, ports and directions can be checked.
 *
 * Controls (gamepad1) - hold a button to pick a motor, then push the left stick:
 *   Y             - front left
 *   B             - front right
 *   X             - back left
 *   A             - back right
 *   right bumper  - flywheel
 *   left stick Y  - throttle for whichever motors are held (up = positive)
 *   left bumper   - hold for slow mode (25%)
 *
 * Any motor whose button is not held is set to zero.
 */
@NextTeleop(name = "Motor Test", group = "Test")
public class MotorTest extends NextOpMode {
    private static final double SLOW_SCALE = 0.25;
    private static final double DEADBAND = 0.05;

    private final Robot robot;

    private final String[] names = {
            "Front Left  (Y)",
            "Front Right (B)",
            "Back Left   (X)",
            "Back Right  (A)",
            "Flywheel    (RB)"
    };
    private final NextMotor[] motors;

    public MotorTest(Robot robot) {
        super(robot, BulkReadHook.INSTANCE);
        this.robot = robot;

        Drivetrain drivetrain = robot.getDrivetrain();
        motors = new NextMotor[]{
                drivetrain.frontLeft,
                drivetrain.frontRight,
                drivetrain.backLeft,
                drivetrain.backRight,
                robot.getFlywheel().flywheel
        };
    }

    @Override
    public void start() {
        // Keep the flywheel's background control from fighting the manual throttle.
        robot.getFlywheel().setBackgroundEnabled(false).schedule();

        Drivetrain drivetrain = robot.getDrivetrain();
        drivetrain.frontLeft.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        drivetrain.frontRight.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        drivetrain.backLeft.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        drivetrain.backRight.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
    }

    @Override
    public void periodic() {
        double throttle = -gamepad1.left_stick_y;
        if (Math.abs(throttle) < DEADBAND) throttle = 0;
        if (gamepad1.left_bumper) throttle *= SLOW_SCALE;

        boolean[] held = {
                gamepad1.y,
                gamepad1.b,
                gamepad1.x,
                gamepad1.a,
                gamepad1.right_bumper
        };

        telemetry.addLine("Hold a button, then push left stick Y. LB = slow.");
        telemetry.addData("Throttle", "%.2f", throttle);
        for (int i = 0; i < motors.length; i++) {
            double power = held[i] ? throttle : 0;
            motors[i].setThrottle(power);

            telemetry.addData(names[i], "%s %.2f | %.0f rpm",
                    held[i] ? ">>" : "  ",
                    power,
                    motors[i].getEncoderVelocity().into(RotationsPerMinute));
        }
        telemetry.update();
    }

    @Override
    public void end() {
        for (NextMotor motor : motors) {
            motor.setThrottle(0);
        }
    }
}