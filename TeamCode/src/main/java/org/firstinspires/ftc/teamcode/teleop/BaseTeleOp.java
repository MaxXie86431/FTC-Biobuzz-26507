package org.firstinspires.ftc.teamcode.teleop;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Scheduler;
import com.pedropathing.ivy.commands.Commands;
import com.pedropathing.math.Pose;

import dev.nextftc.robot.opmode.BulkReadHook;
import dev.nextftc.robot.opmode.NextOpMode;
import dev.nextftc.robot.triggers.CommandGamepad;
import dev.nextftc.robot.triggers.Trigger;

import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.config.FieldGeometry;
import org.firstinspires.ftc.teamcode.control.AntiDriftHeadingController;
import org.firstinspires.ftc.teamcode.control.BallisticsSolver;
import org.firstinspires.ftc.teamcode.control.FlywheelController;
import org.firstinspires.ftc.teamcode.mechanisms.BlockerSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.DriveSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.FeederSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.FlywheelSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.HoodSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.IntakeSubsystem;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;
import org.firstinspires.ftc.teamcode.robot.PoseManager;
import org.firstinspires.ftc.teamcode.robot.ShooterCoordinator;

/**
 * Shared competition TeleOp base for BioBuzz 26507.
 * Preserves 100% of primary Gamepad 1 bindings while adding non-intrusive extras,
 * optional Gamepad 2 co-driver assist, edge-triggered haptics, and structured telemetry.
 */
@Configurable
public abstract class BaseTeleOp extends NextOpMode {
    public static boolean enableHaptics = true;

    protected final BioBuzzRobot robot;
    protected final Alliance alliance;
    private final Pose handoffPose;

    private boolean initialized;
    private ShooterCoordinator.ShotPhase lastShotPhase = ShooterCoordinator.ShotPhase.IDLE;
    private boolean lastIntakeJammed;
    private boolean lastFeederJammed;
    private boolean encoderFaultRumbled;

    protected BaseTeleOp(BioBuzzRobot robot, Alliance alliance) {
        super(robot, BulkReadHook.INSTANCE);
        this.robot = robot;
        this.alliance = alliance;
        // Capture Auto -> TeleOp handoff pose before Pinpoint IMU recalibration runs during INIT.
        this.handoffPose = PoseManager.getLastPose();

        Scheduler.reset();
        robot.initFollower();
    }

    @Override
    public void disabledPeriodic() {
        PoseManager poseManager = robot.getPoseManager();
        if (!initialized) {
            telemetry.setMsTransmissionInterval(50);
            poseManager.setPose(handoffPose);
            robot.onOpModeInit(false);
            initialized = true;
        }

        poseManager.updateLocalizerOnly(false);
        Pose pose = poseManager.getPose();

        telemetry.addLine("=== BIOBUZZ TELEOP INIT ===");
        telemetry.addData("Alliance", "%s (%s)", alliance.name(), alliance.teleOpName());
        telemetry.addData("Pose", "x=%.1f, y=%.1f, h=%.1f deg (%s)",
                pose.x(),
                pose.y(),
                Math.toDegrees(pose.heading()),
                PoseManager.hasSavedPose() ? "saved" : "default");
        telemetry.addData("Hub Voltage", "%.2f V", robot.getFlywheel().getHubVoltage());
        telemetry.addData("Pinpoint", poseManager.isLocalizerHealthy() ? "OK" : "FAULT / OFFLINE");
        telemetry.addLine("--- GP1 Controls ---");
        telemetry.addLine("LT: Intake | LB: Outtake | RT: Shoot | RB: Eject");
        telemetry.addLine("A: Stop FW | B: Blocker | Y/X: Hood Trim | D-Pad U/D: Pad | L/R: Pwr");
        telemetry.addLine("L3: Slow | R3: Auto-Aim | Back: Field/Robot + Zero");
        telemetry.addLine("GP2 Assist: D-Pad U/D Pad | Y/X Hood | A Reset Hood | B Blocker");
        telemetry.update();
    }

    @Override
    public void start() {
        PoseManager poseManager = robot.getPoseManager();
        if (!initialized) {
            telemetry.setMsTransmissionInterval(50);
            robot.onOpModeInit(false);
            initialized = true;
        }

        // Re-apply captured handoff pose after Pinpoint's async INIT IMU calibration completes.
        poseManager.setPose(handoffPose);
        Trigger.Companion.getDefaultEventLoop().clear();

        lastShotPhase = ShooterCoordinator.ShotPhase.IDLE;
        lastIntakeJammed = false;
        lastFeederJammed = false;
        encoderFaultRumbled = false;

        DriveSubsystem drive = robot.getDrive();
        drive.resetForTeleOp(poseManager.getHeadingRad());
        drive.setFieldCentricZeroHeading(poseManager.getHeadingRad());
        drive.teleOpDrive(
                gamepad1,
                poseManager::getHeadingRad,
                poseManager::getOmegaRadPerSec
        ).schedule();

        CommandGamepad gp1 = new CommandGamepad(gamepad1);
        CommandGamepad gp2 = new CommandGamepad(gamepad2);

        // ==================== Primary Driver (GP1) - Exact Original Controls ====================
        gp1.leftTrigger().isOver(0.2).whileTrue(robot.getShooter().intake());
        gp1.leftBumper().whileTrue(robot.getShooter().outtake());
        gp1.rightTrigger().isOver(0.2).whileTrue(robot.getShooter().calculatedShot(alliance));
        gp1.rightBumper().whileTrue(robot.getShooter().eject());

        gp1.a().whileTrue(robot.getFlywheel().stop());
        gp1.b().onTrue(robot.getBlocker().toggle());
        gp1.y().onTrue(robot.getHood().trimUp());
        gp1.x().onTrue(robot.getHood().trimDown());

        gp1.dpadUp().onTrue(robot.getFlywheel().increasePadding());
        gp1.dpadDown().onTrue(robot.getFlywheel().decreasePadding());
        gp1.dpadLeft().onTrue(robot.getFlywheel().decreasePower());
        gp1.dpadRight().onTrue(robot.getFlywheel().increasePower());

        // ==================== GP1 Non-Intrusive Extras (Previously Unused Controls) ====================
        gp1.leftStickButton().onTrue(Commands.instant(() -> drive.toggleSlowMode()));
        gp1.rightStickButton().onTrue(Commands.instant(() -> robot.getShooter().toggleAutoAim()));
        gp1.back().onTrue(Commands.instant(() -> {
            drive.setFieldCentricZeroHeading(poseManager.getHeadingRad());
            drive.toggleFieldCentric();
        }));

        // ==================== GP2 Co-Driver Assist (Trims & Blocker Only) ====================
        gp2.dpadUp().onTrue(robot.getFlywheel().increasePadding());
        gp2.dpadDown().onTrue(robot.getFlywheel().decreasePadding());
        gp2.y().onTrue(robot.getHood().trimUp());
        gp2.x().onTrue(robot.getHood().trimDown());
        gp2.a().onTrue(robot.getHood().resetTrim());
        gp2.b().onTrue(robot.getBlocker().toggle());
    }

    @Override
    public void periodic() {
        robot.getPoseManager().updateLocalizerOnly();
        robot.updateBackgroundHoodTracking(alliance);

        updateDriverHaptics();
        updateTelemetry();
    }

    @Override
    public void end() {
        robot.onOpModeEnd();
    }

    private void updateDriverHaptics() {
        ShooterCoordinator.ShotPhase currentPhase = robot.getShooter().getCurrentPhase();
        boolean intakeJammed = robot.getIntake().isJammed();
        boolean feederJammed = robot.getFeeder().isJammed();
        boolean encoderFault = robot.getFlywheel().hasEncoderFault();

        if (enableHaptics) {
            if (encoderFault && !encoderFaultRumbled) {
                gamepad1.rumble(150);
                encoderFaultRumbled = true;
            } else {
                boolean enteredFiring = currentPhase == ShooterCoordinator.ShotPhase.FIRING
                        && lastShotPhase != ShooterCoordinator.ShotPhase.FIRING;
                boolean jamStarted = (intakeJammed && !lastIntakeJammed)
                        || (feederJammed && !lastFeederJammed);
                if (enteredFiring || jamStarted) {
                    gamepad1.rumble(75);
                }
            }
        }

        lastShotPhase = currentPhase;
        lastIntakeJammed = intakeJammed;
        lastFeederJammed = feederJammed;
    }

    private void updateTelemetry() {
        PoseManager poseManager = robot.getPoseManager();
        DriveSubsystem drive = robot.getDrive();
        FlywheelSubsystem flywheel = robot.getFlywheel();
        HoodSubsystem hood = robot.getHood();
        BlockerSubsystem blocker = robot.getBlocker();
        IntakeSubsystem intake = robot.getIntake();
        FeederSubsystem feeder = robot.getFeeder();
        ShooterCoordinator shooter = robot.getShooter();

        telemetry.addData("System", "%s | %.0f Hz | Hub %.2f V",
                alliance.name(),
                poseManager.getLoopHz(),
                flywheel.getHubVoltage());

        telemetry.addData("Pose", "x=%.1f, y=%.1f, h=%.1f deg | %.1f in/s | Loc=%s",
                poseManager.getX(),
                poseManager.getY(),
                Math.toDegrees(poseManager.getHeadingRad()),
                poseManager.getSpeedIps(),
                poseManager.isLocalizerHealthy() ? "OK" : "FAULT");

        AntiDriftHeadingController.Result headingResult = drive.getLastHeadingResult();
        String headingMode = (headingResult != null && headingResult.mode != null)
                ? headingResult.mode.toString()
                : "IDLE";
        telemetry.addData("Drive", "%s | Slow=%s | Hold=%s (err=%.1f deg) | AutoAim=%s",
                drive.isFieldCentric() ? "FIELD" : "ROBOT",
                drive.isSlowMode() ? "ON" : "OFF",
                headingMode,
                drive.getHeadingErrorDeg(),
                shooter.isAutoAimEnabled() ? "ON" : "OFF");

        ShooterCoordinator.ShotPhase phase = shooter.getCurrentPhase();
        BallisticsSolver.ShotSolution solution = shooter.getLastSolution();
        double rawDist = solution != null
                ? solution.rawDistanceIn
                : FieldGeometry.distanceToGoal(poseManager.getX(), poseManager.getY(), alliance);
        double effDist = solution != null ? solution.effectiveDistanceIn : rawDist;
        double leadDeg = solution != null ? Math.toDegrees(solution.leadAngleRad) : 0.0;
        boolean inRange = solution == null || solution.inRange;

        telemetry.addData("Shot", "Phase=%s | Shots=%d | Range=%s",
                phase != null ? phase.name() : "IDLE",
                flywheel.getShotsDetected(),
                inRange ? "IN" : "OUT");
        telemetry.addData("Ballistics", "Dist=%.1f in | SOTM=%.1f in | Lead=%+.1f deg",
                rawDist,
                effDist,
                leadDeg);

        FlywheelController.Output fwOut = flywheel.getLastOutput();
        String fwRegion = (fwOut != null && fwOut.region != null)
                ? fwOut.region.toString()
                : "IDLE";
        double rpmPadding = FlywheelSubsystem.rpmPadding;
        double openLoopPower = FlywheelSubsystem.openLoopPower;

        telemetry.addData("Flywheel RPM", "M1=%.0f M2=%.0f Avg=%.0f | Tgt=%.0f (Err=%+.0f)",
                flywheel.getPrimaryRpm(),
                flywheel.getSecondaryRpm(),
                flywheel.getAverageRpm(),
                flywheel.getTargetRpm(),
                flywheel.getErrorRpm());
        telemetry.addData("Flywheel State", "Reg=%s | AtSpd=%s | Ready=%s | Enc=%s | %.1f A",
                fwRegion,
                flywheel.isAtSpeed() ? "YES" : "NO",
                flywheel.isReadyToFeed() ? "YES" : "NO",
                flywheel.hasEncoderFault() ? "FAULT" : "OK",
                flywheel.getTotalCurrentAmps());
        telemetry.addData("Flywheel Trim", "Pad=%+.0f RPM | OpenPwr=%.2f (Est=%.1f V)",
                rpmPadding,
                openLoopPower,
                flywheel.getEstimatedVoltage());

        telemetry.addData("Hood / Blocker", "Hood=%.3f (Base=%.3f Trim=%+.3f %s) | Blocker=%s",
                hood.getCommandedPosition(),
                hood.getBaseTargetPosition(),
                hood.getManualTrimOffset(),
                hood.isAtTarget() ? "AT_TGT" : "MOVING",
                blocker.isOpen() ? "OPEN" : "CLOSED");

        boolean intakeJammed = intake.isJammed();
        boolean feederJammed = feeder.isJammed();
        if (intakeJammed || feederJammed) {
            telemetry.addData("JAM ALERT", "Intake=%s (%.1f A) | Feeder=%s (%.1f A)",
                    intakeJammed ? "JAMMED" : "OK",
                    intake.getCurrentAmps(),
                    feederJammed ? "JAMMED" : "OK",
                    feeder.getCurrentAmps());
        }
        if (flywheel.hasEncoderFault()) {
            telemetry.addData("ENCODER FAULT", "Flywheel running degraded encoder fallback");
        }

        telemetry.update();
    }
}
