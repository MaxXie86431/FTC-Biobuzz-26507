package org.firstinspires.ftc.teamcode.auto.ops;

import com.pedropathing.ivy.Scheduler;
import com.pedropathing.math.Pose;

import dev.nextftc.robot.opmode.BulkReadHook;
import dev.nextftc.robot.opmode.NextOpMode;

import org.firstinspires.ftc.teamcode.auto.paths.AutoPoses;
import org.firstinspires.ftc.teamcode.auto.paths.BioBuzzAutoPaths;
import org.firstinspires.ftc.teamcode.auto.routines.BioBuzzAutoRoutines;
import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.config.FieldGeometry;
import org.firstinspires.ftc.teamcode.control.FlywheelController;
import org.firstinspires.ftc.teamcode.mechanisms.FlywheelSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.HoodSubsystem;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;
import org.firstinspires.ftc.teamcode.robot.PoseManager;
import org.firstinspires.ftc.teamcode.robot.ShooterCoordinator;

/**
 * Shared base OpMode for all BioBuzz autonomous programs.
 */
public abstract class BaseAutoOpMode extends NextOpMode {
    protected final BioBuzzRobot robot;
    protected final BioBuzzAutoPaths paths;
    protected final BioBuzzAutoRoutines routines;
    protected final BioBuzzAutoPaths.Side side;
    protected final Alliance alliance;

    private boolean initialized;

    protected BaseAutoOpMode(BioBuzzRobot robot, BioBuzzAutoPaths.Side side, Alliance alliance) {
        super(robot, BulkReadHook.INSTANCE);
        this.robot = robot;
        this.side = side;
        this.alliance = alliance;

        Scheduler.reset();
        robot.initFollower();
        this.paths = new BioBuzzAutoPaths(side, alliance);
        this.routines = new BioBuzzAutoRoutines(robot, paths);
    }

    @Override
    public void disabledPeriodic() {
        PoseManager poseManager = robot.getPoseManager();
        if (!initialized) {
            telemetry.setMsTransmissionInterval(50);
            poseManager.setPose(paths.getStartPose());
            robot.onOpModeInit(true);
            initialized = true;
        }

        poseManager.updateLocalizerOnly(false);
        Pose current = poseManager.getPose();
        Pose launch = paths.getLaunchPose();
        double launchDist = FieldGeometry.distanceToGoal(launch.x(), launch.y(), alliance);

        telemetry.addLine("=== BIOBUZZ AUTO INIT ===");
        telemetry.addData("Routine", "%s | %s -> %s",
                side.name(), alliance.name(), alliance.teleOpName());
        telemetry.addData("Live Pose", "x=%.1f, y=%.1f, h=%.1f deg",
                current.x(), current.y(), Math.toDegrees(current.heading()));
        telemetry.addData("Launch Pose", "x=%.1f, y=%.1f, h=%.1f deg (Dist=%.1f in)",
                launch.x(), launch.y(), Math.toDegrees(launch.heading()), launchDist);
        telemetry.addData("Shot Mode", AutoPoses.useCalculatedAutoShot
                ? "CALCULATED"
                : String.format("FIXED (%.0f RPM, Hood %.2f)", AutoPoses.fallbackAutoRpm, AutoPoses.fallbackAutoHood));
        if (side == BioBuzzAutoPaths.Side.HIVE_DOWN) {
            telemetry.addData("Timing", "Delay=%.0f ms | Shoot=%.0f ms",
                    AutoPoses.hiveDownDelayMs, AutoPoses.hiveDownShootWindowMs);
        } else {
            telemetry.addData("Timing", "Shoot=%.0f ms (Pre-spin on approach)",
                    AutoPoses.hiveUpShootWindowMs);
        }
        telemetry.addData("Hub Voltage", "%.2f V", robot.getFlywheel().getHubVoltage());
        telemetry.addData("Pinpoint", poseManager.isLocalizerHealthy() ? "OK" : "FAULT / OFFLINE");
        telemetry.update();
    }

    @Override
    public void start() {
        if (!initialized) {
            telemetry.setMsTransmissionInterval(50);
            robot.onOpModeInit(true);
            initialized = true;
        }
        // Re-assert startPose right on PLAY after Pinpoint's async INIT IMU calibration finishes.
        robot.getPoseManager().setPose(paths.getStartPose());
        Scheduler.schedule(routines.buildPrimaryRoutine());
    }

    @Override
    public void periodic() {
        PoseManager poseManager = robot.getPoseManager();
        poseManager.updateFollower();

        FlywheelSubsystem flywheel = robot.getFlywheel();
        HoodSubsystem hood = robot.getHood();
        ShooterCoordinator shooter = robot.getShooter();
        ShooterCoordinator.ShotPhase phase = shooter.getCurrentPhase();
        FlywheelController.Output fwOut = flywheel.getLastOutput();
        String fwRegion = (fwOut != null && fwOut.region != null)
                ? fwOut.region.toString()
                : "IDLE";

        telemetry.addData("Auto", "%s | %s | %.0f Hz | Hub %.2f V",
                side.name(),
                alliance.name(),
                poseManager.getLoopHz(),
                flywheel.getHubVoltage());
        telemetry.addData("Pose", "x=%.1f, y=%.1f, h=%.1f deg | %.1f in/s | Loc=%s",
                poseManager.getX(),
                poseManager.getY(),
                Math.toDegrees(poseManager.getHeadingRad()),
                poseManager.getSpeedIps(),
                poseManager.isLocalizerHealthy() ? "OK" : "FAULT");
        telemetry.addData("Shot", "Phase=%s | Shots=%d | Blocker=%s",
                phase != null ? phase.name() : "IDLE",
                flywheel.getShotsDetected(),
                robot.getBlocker().isOpen() ? "OPEN" : "CLOSED");
        telemetry.addData("Flywheel", "M1=%.0f M2=%.0f Avg=%.0f | Tgt=%.0f | Reg=%s | AtSpd=%s",
                flywheel.getPrimaryRpm(),
                flywheel.getSecondaryRpm(),
                flywheel.getAverageRpm(),
                flywheel.getTargetRpm(),
                fwRegion,
                flywheel.isAtSpeed() ? "YES" : "NO");
        telemetry.addData("Hood", "Pos=%.3f (Base=%.3f Trim=%+.3f %s)",
                hood.getCommandedPosition(),
                hood.getBaseTargetPosition(),
                hood.getManualTrimOffset(),
                hood.isAtTarget() ? "AT_TGT" : "MOVING");
        telemetry.update();
    }

    @Override
    public void end() {
        robot.onOpModeEnd();
    }
}
