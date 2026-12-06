package org.firstinspires.ftc.teamcode.teleop;

import static dev.nextftc.units.Units.RotationsPerMinute;

import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.robot.opmode.BulkReadHook;
import dev.nextftc.robot.opmode.NextOpMode;
import dev.nextftc.robot.triggers.CommandGamepad;
import dev.nextftc.robot.triggers.Trigger;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.follower.Follower;
import com.pedropathing.ivy.Scheduler;

import org.firstinspires.ftc.teamcode.mechanisms.Flywheel;
import org.firstinspires.ftc.teamcode.robot.Robot;
import org.firstinspires.ftc.teamcode.utils.Alliance;
import org.firstinspires.ftc.teamcode.utils.PoseTracker;

@Configurable
public abstract class TeleOp extends NextOpMode{
    private final Robot robot;
    private final Alliance alliance;
    private final PoseTracker poseTracker;
    private Follower follower;
    private boolean initialized;
    protected TeleOp(Robot robot, Alliance alliance) {
        super(robot, BulkReadHook.INSTANCE);
        this.robot = robot;
        this.alliance = alliance;

        robot.createFollower();
        follower = robot.getFollower();
        poseTracker = new PoseTracker(follower);


        Scheduler.reset();
    }

    @Override
    public void disabledPeriodic() {
        if (!initialized) {
            robot.init().schedule();
            Scheduler.execute();
            initialized = true;
        }
    }

    @Override
    public void start() {
        follower.setPose(PoseTracker.getLastPose());
        Trigger.Companion.getDefaultEventLoop().clear();

        CommandGamepad gp1 = new CommandGamepad(gamepad1);
        CommandGamepad gp2 = new CommandGamepad(gamepad2);

        robot.getDrivetrain().frontLeft.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        robot.getDrivetrain().frontRight.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        robot.getDrivetrain().backLeft.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        robot.getDrivetrain().backRight.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        robot.getDrivetrain().drive(gamepad1).schedule();

        // ==================== Actual Control Inputs ====================

        // Intake
        gp1.leftTrigger().isOver(0.2).whileTrue(robot.intake());
        gp1.leftBumper().whileTrue(robot.outTake());

        // Shooting: hood follows the lookup table based on distance to goal
        gp1.rightTrigger().isOver(0.2).whileTrue(robot.calculatedShot(
                () -> Flywheel.manualRPM + Flywheel.padding,
                () -> robot.calculateLaunch(poseTracker.distanceToGoal(alliance))[1]
        ));
        gp1.rightBumper().whileTrue(robot.eject());

        // Stop Flywheel
        gp1.a().whileTrue(
                robot.calculatedShot(
                        () -> Flywheel.manualRPM + Flywheel.padding,
                        () -> robot.getHood().getServoAngle()
        ));

        // Blocker
        gp1.b().onTrue(robot.getBlocker().toggle());

        // Hood Adjustment
        gp1.y().onTrue(robot.getHood().moveServoUp());
        gp1.x().onTrue(robot.getHood().moveServoDown());

        // Padding Adjustments
        gp1.dpadUp().onTrue(robot.getFlywheel().increasePadding());
        gp1.dpadDown().onTrue(robot.getFlywheel().decreasePadding());
        gp1.dpadLeft().onTrue(robot.getFlywheel().decreasePower());
        gp1.dpadRight().onTrue(robot.getFlywheel().increasePower());
    }

    @Override
    public void periodic() {
        poseTracker.update();
        PoseTracker.saveLastPose(poseTracker.getPosition());
        double distance = poseTracker.distanceToGoal(alliance);
        double[] launch = robot.calculateLaunch(distance);
        telemetry.addData("Launcher Motor Power", robot.getFlywheel().getPower());
        telemetry.addData("Launcher Voltage", robot.getFlywheel().getVoltage());
        //telemetry.addData("Servo Launcher Angle", robot.getFlywheel().getServoAngle());
        telemetry.addData("Flywheel RPM", robot.getFlywheel().flywheel.getEncoderVelocity().into(RotationsPerMinute));
        telemetry.addData("Pose", "x: %.1f, y: %.1f, h: %.1f°", poseTracker.getX(), poseTracker.getY(), Math.toDegrees(poseTracker.getHeading()));
        telemetry.addData("Distance from Goal", "%.1f in", distance);
        telemetry.addData("RPM Padding", Flywheel.padding);
        telemetry.addData("Target RPM", "%.1f", launch[0]);
        telemetry.addData("Calculated Hood Position", "%.2f", launch[1]);
        telemetry.addData("Servo Position", robot.getHood().getServoAngle());
        telemetry.update();
    }

    @Override
    public void end() {
        poseTracker.update();
        PoseTracker.saveLastPose(poseTracker.getPosition());
        initialized = false;
    }
}