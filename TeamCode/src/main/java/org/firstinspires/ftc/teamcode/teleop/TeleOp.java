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
    private static final double SHOOT_TRIGGER_THRESHOLD = 0.2;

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
        robot.getFlywheel().stop().start();
        robot.getTurret().start();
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

        // Shooting
        gp1.rightTrigger().isOver(SHOOT_TRIGGER_THRESHOLD)
                .whileTrue(robot.aimedShot(alliance))
                .onFalse(robot.getFlywheel().setBackgroundEnabled(true));
        gp1.a().onTrue(robot.getFlywheel().setBackgroundEnabled(false));
        gp1.rightBumper().whileTrue(robot.eject());

        // Blocker
        gp1.b().onTrue(robot.getBlocker().toggle());

        // Padding Adjustments
        gp1.dpadUp().onTrue(robot.getFlywheel().increasePadding());
        gp1.dpadDown().onTrue(robot.getFlywheel().decreasePadding());

        robot.getLimelight().start();
    }

    @Override
    public void periodic() {
        boolean manualTurret = gamepad1.right_trigger <= SHOOT_TRIGGER_THRESHOLD;
        robot.getTurret().move(manualTurret && gamepad1.dpad_left, manualTurret && gamepad1.dpad_right);
        poseTracker.update();
        PoseTracker.saveLastPose(poseTracker.getPosition());
        double distance = poseTracker.distanceToGoal(alliance);
        telemetry.addData("Launcher Motor Power", robot.getFlywheel().getPower());
        telemetry.addData("Launcher Voltage", robot.getFlywheel().getVoltage());
        telemetry.addData("Flywheel RPM", robot.getFlywheel().flywheel.getEncoderVelocity().into(RotationsPerMinute));
        telemetry.addData("Pose", "x: %.1f, y: %.1f, h: %.1f°", poseTracker.getX(), poseTracker.getY(), Math.toDegrees(poseTracker.getHeading()));
        telemetry.addData("Distance from Goal", "%.1f in", distance);
        telemetry.addData("RPM Padding", Flywheel.padding);
        telemetry.addData("Target RPM", Flywheel.getManualTargetRPM());
        telemetry.addData("Blocker Position Command", "%.3f", robot.getBlocker().getPosition());
        telemetry.addData("Turret Position Command", "%.3f", robot.getTurret().getPosition());
        telemetry.addData("Limelight AprilTag IDs", robot.getLimelight().getVisibleTagIds());
        telemetry.update();
    }

    @Override
    public void end() {
        robot.getLimelight().stop();
        poseTracker.update();
        PoseTracker.saveLastPose(poseTracker.getPosition());
        initialized = false;
    }
}
