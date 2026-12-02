package org.firstinspires.ftc.teamcode.teleop;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;
import com.pedropathing.ivy.Scheduler;
import com.pedropathing.ivy.commands.Commands;

import dev.nextftc.robot.opmode.BulkReadHook;
import dev.nextftc.robot.opmode.NextOpMode;
import dev.nextftc.robot.opmode.NextTeleop;
import dev.nextftc.robot.triggers.CommandGamepad;
import dev.nextftc.robot.triggers.Trigger;

import org.firstinspires.ftc.teamcode.control.FlywheelController;
import org.firstinspires.ftc.teamcode.mechanisms.BlockerSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.FlywheelSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.HoodSubsystem;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;
import org.firstinspires.ftc.teamcode.robot.PoseManager;
import org.firstinspires.ftc.teamcode.robot.ShooterCoordinator;

/**
 * Standalone NextFTC v2 tuning utility for verifying and retuning the Bang-Bang + PIDF
 * flywheel controller, hood positioning, and burst-fire RPM recovery.
 */
@Configurable
@NextTeleop(name = "Shooter & PID Tuner", group = "Tuning")
public class FlywheelTunerTeleOp extends NextOpMode {
    public static double testTargetRpm = 2700.0;
    public static double testHoodPos = HoodSubsystem.homePosition;
    public static double testSpinupTimeoutMs = 1500.0;
    public static double minTargetRpm = 0.0;
    public static double maxTargetRpm = 5600.0;

    private static final double RISE_FRACTION = 0.95;
    private static final double SS_EMA_ALPHA = 0.10;

    private final BioBuzzRobot robot;

    private boolean initialized;
    private boolean flywheelHoldActive;
    private Command holdFlywheelCommand;
    private double lastAppliedHoodPos = Double.NaN;

    // Step-response & burst recovery metrics
    private double lastObservedTargetRpm = 0.0;
    private long stepStartNs = 0L;
    private double stepTargetRpm = 0.0;
    private boolean measuringRiseTime = false;
    private double riseTime95Ms = Double.NaN;

    private double steadyStateErrorEma = 0.0;
    private int steadyStateSamples = 0;

    private ShooterCoordinator.ShotPhase lastPhase = ShooterCoordinator.ShotPhase.IDLE;
    private double burstPeakDipRpm = 0.0;
    private double burstMinRpm = Double.NaN;
    private boolean hasBurstSample = false;

    public FlywheelTunerTeleOp(BioBuzzRobot robot) {
        super(robot, BulkReadHook.INSTANCE);
        this.robot = robot;

        Scheduler.reset();
        robot.initFollower();
    }

    @Override
    public void disabledPeriodic() {
        PoseManager poseManager = robot.getPoseManager();
        if (!initialized) {
            telemetry.setMsTransmissionInterval(50);
            robot.onOpModeInit(false);
            initialized = true;
        }

        poseManager.updateLocalizerOnly(false);

        telemetry.addLine("=== SHOOTER & PID TUNER INIT ===");
        telemetry.addData("Target RPM", "%.0f RPM | Hood=%.3f", testTargetRpm, testHoodPos);
        telemetry.addData("Hub Voltage", "%.2f V", robot.getFlywheel().getHubVoltage());
        telemetry.addLine("A: Toggle Closed-Loop FW | B: Toggle Blocker");
        telemetry.addLine("D-Pad U/D: RPM +/-100 | L/R: RPM +/-25");
        telemetry.addLine("Y/X: Hood -/+0.01 (Up/Down) | RT: FixedShot Burst | Back: Reset Metrics");
        telemetry.update();
    }

    @Override
    public void start() {
        if (!initialized) {
            telemetry.setMsTransmissionInterval(50);
            robot.onOpModeInit(false);
            initialized = true;
        }

        Trigger.Companion.getDefaultEventLoop().clear();
        flywheelHoldActive = false;
        holdFlywheelCommand = robot.getFlywheel().holdRpm(() -> testTargetRpm);
        resetMetrics();

        testHoodPos = clamp(testHoodPos, 0.0, 1.0);
        applyHoodPosition();

        CommandGamepad gp1 = new CommandGamepad(gamepad1);

        gp1.a().onTrue(Commands.instant(this::toggleFlywheelHold));
        gp1.b().onTrue(robot.getBlocker().toggle());

        gp1.dpadUp().onTrue(Commands.instant(() -> stepTargetRpm(100.0)));
        gp1.dpadDown().onTrue(Commands.instant(() -> stepTargetRpm(-100.0)));
        gp1.dpadRight().onTrue(Commands.instant(() -> stepTargetRpm(25.0)));
        gp1.dpadLeft().onTrue(Commands.instant(() -> stepTargetRpm(-25.0)));

        gp1.y().onTrue(Commands.instant(() -> stepHood(-0.01)));
        gp1.x().onTrue(Commands.instant(() -> stepHood(0.01)));

        gp1.rightTrigger().isOver(0.2).whileTrue(buildBurstShotCommand());
        gp1.back().onTrue(Commands.instant(this::resetMetrics));
    }

    @Override
    public void periodic() {
        PoseManager poseManager = robot.getPoseManager();
        poseManager.updateLocalizerOnly(false);

        if (flywheelHoldActive && (holdFlywheelCommand == null || !holdFlywheelCommand.isScheduled())) {
            flywheelHoldActive = false;
        }

        ShooterCoordinator.ShotPhase phase = robot.getShooter().getCurrentPhase();
        if (phase == ShooterCoordinator.ShotPhase.IDLE) {
            double clampedHood = clamp(testHoodPos, 0.0, 1.0);
            if (!Double.isFinite(lastAppliedHoodPos) || Math.abs(clampedHood - lastAppliedHoodPos) > 1e-4) {
                testHoodPos = clampedHood;
                applyHoodPosition();
            }
        }

        updateMetrics(phase);
        updateTelemetry(poseManager, phase);
    }

    @Override
    public void end() {
        flywheelHoldActive = false;
        robot.onOpModeEnd();
    }

    private void toggleFlywheelHold() {
        if (flywheelHoldActive && holdFlywheelCommand != null && holdFlywheelCommand.isScheduled()) {
            holdFlywheelCommand.cancel();
            flywheelHoldActive = false;
            robot.getFlywheel().stop().schedule();
        } else {
            flywheelHoldActive = true;
            if (holdFlywheelCommand == null) {
                holdFlywheelCommand = robot.getFlywheel().holdRpm(() -> testTargetRpm);
            }
            holdFlywheelCommand.schedule();
        }
    }

    private Command buildBurstShotCommand() {
        return Commands.lazy(() -> {
            if (holdFlywheelCommand != null && holdFlywheelCommand.isScheduled()) {
                holdFlywheelCommand.cancel();
            }
            flywheelHoldActive = false;
            double rpm = clamp(testTargetRpm, minTargetRpm, maxTargetRpm);
            double hoodPos = clamp(testHoodPos, 0.0, 1.0);
            double timeoutMs = Double.isFinite(testSpinupTimeoutMs)
                    ? Math.max(0.0, testSpinupTimeoutMs)
                    : 1500.0;
            return robot.getShooter().fixedShot(rpm, hoodPos, timeoutMs);
        }).requiring(
                robot.getFlywheel(),
                robot.getHood(),
                robot.getBlocker(),
                robot.getFeeder(),
                robot.getIntake()
        );
    }

    private void stepTargetRpm(double deltaRpm) {
        double lo = Double.isFinite(minTargetRpm) ? Math.max(0.0, minTargetRpm) : 0.0;
        double hi = Double.isFinite(maxTargetRpm) ? Math.max(lo, maxTargetRpm) : 5600.0;
        double current = Double.isFinite(testTargetRpm) ? testTargetRpm : 2700.0;
        testTargetRpm = clamp(current + deltaRpm, lo, hi);
    }

    private void stepHood(double delta) {
        double current = Double.isFinite(testHoodPos) ? testHoodPos : HoodSubsystem.homePosition;
        testHoodPos = clamp(current + delta, 0.0, 1.0);
        applyHoodPosition();
    }

    private void applyHoodPosition() {
        lastAppliedHoodPos = testHoodPos;
        robot.getHood().setPosition(testHoodPos).schedule();
    }

    private void resetMetrics() {
        lastObservedTargetRpm = 0.0;
        stepStartNs = 0L;
        stepTargetRpm = 0.0;
        measuringRiseTime = false;
        riseTime95Ms = Double.NaN;
        steadyStateErrorEma = 0.0;
        steadyStateSamples = 0;
        lastPhase = ShooterCoordinator.ShotPhase.IDLE;
        burstPeakDipRpm = 0.0;
        burstMinRpm = Double.NaN;
        hasBurstSample = false;
        robot.getFlywheel().resetShotCount();
    }

    private void updateMetrics(ShooterCoordinator.ShotPhase phase) {
        FlywheelSubsystem flywheel = robot.getFlywheel();
        double targetRpm = flywheel.getTargetRpm();
        double avgRpm = flywheel.getAverageRpm();
        double errorRpm = flywheel.getErrorRpm();

        if (targetRpm > 100.0 && targetRpm > lastObservedTargetRpm + 10.0) {
            stepStartNs = System.nanoTime();
            stepTargetRpm = targetRpm;
            if (avgRpm < RISE_FRACTION * targetRpm) {
                measuringRiseTime = true;
                riseTime95Ms = Double.NaN;
            } else {
                measuringRiseTime = false;
                riseTime95Ms = 0.0;
            }
            steadyStateErrorEma = 0.0;
            steadyStateSamples = 0;
        } else if (targetRpm <= 100.0) {
            measuringRiseTime = false;
        } else if (Math.abs(targetRpm - lastObservedTargetRpm) > 10.0) {
            steadyStateErrorEma = 0.0;
            steadyStateSamples = 0;
        }
        lastObservedTargetRpm = targetRpm;

        if (measuringRiseTime && stepTargetRpm > 100.0 && avgRpm >= RISE_FRACTION * stepTargetRpm) {
            riseTime95Ms = (System.nanoTime() - stepStartNs) * 1.0e-6;
            measuringRiseTime = false;
        }

        if (!measuringRiseTime && targetRpm > 100.0 && phase != ShooterCoordinator.ShotPhase.FIRING) {
            if (steadyStateSamples == 0) {
                steadyStateErrorEma = errorRpm;
            } else {
                steadyStateErrorEma += SS_EMA_ALPHA * (errorRpm - steadyStateErrorEma);
            }
            steadyStateSamples++;
        }

        if (phase == ShooterCoordinator.ShotPhase.FIRING) {
            if (lastPhase != ShooterCoordinator.ShotPhase.FIRING) {
                burstPeakDipRpm = 0.0;
                burstMinRpm = avgRpm;
                hasBurstSample = true;
            } else {
                burstMinRpm = Double.isFinite(burstMinRpm) ? Math.min(burstMinRpm, avgRpm) : avgRpm;
            }
            double dip = Math.max(0.0, targetRpm - avgRpm);
            if (dip > burstPeakDipRpm) {
                burstPeakDipRpm = dip;
            }
        }
        lastPhase = phase;
    }

    private void updateTelemetry(PoseManager poseManager, ShooterCoordinator.ShotPhase phase) {
        FlywheelSubsystem flywheel = robot.getFlywheel();
        HoodSubsystem hood = robot.getHood();
        BlockerSubsystem blocker = robot.getBlocker();
        FlywheelController.Output out = flywheel.getLastOutput();
        String region = (out != null && out.region != null) ? out.region.toString() : "IDLE";

        telemetry.addData("Tuner", "Hold=%s | Phase=%s | %.0f Hz | Hub %.2f V",
                flywheelHoldActive ? "ON" : "OFF",
                phase != null ? phase.name() : "IDLE",
                poseManager.getLoopHz(),
                flywheel.getHubVoltage());

        telemetry.addData("Setpoints", "TestTgt=%.0f RPM | ActiveTgt=%.0f RPM | Hood=%.3f (Cmd=%.3f %s) | Blocker=%s",
                testTargetRpm,
                flywheel.getTargetRpm(),
                testHoodPos,
                hood.getCommandedPosition(),
                hood.isAtTarget() ? "AT_TGT" : "MOVING",
                blocker.isOpen() ? "OPEN" : "CLOSED");

        double m1 = flywheel.getPrimaryRpm();
        double m2 = flywheel.getSecondaryRpm();
        telemetry.addData("Motors", "M1=%.0f | M2=%.0f | Diff=%+.0f | Avg=%.0f RPM | Cur=%.1f A",
                m1,
                m2,
                m1 - m2,
                flywheel.getAverageRpm(),
                flywheel.getTotalCurrentAmps());

        telemetry.addData("Control", "Reg=%s | Err=%+.0f RPM | Pwr=%.2f (%.1f V) | AtSpd=%s | Ready=%s | Enc=%s",
                region,
                flywheel.getErrorRpm(),
                flywheel.getPower(),
                flywheel.getEstimatedVoltage(),
                flywheel.isAtSpeed() ? "YES" : "NO",
                flywheel.isReadyToFeed() ? "YES" : "NO",
                flywheel.hasEncoderFault() ? "FAULT" : "OK");

        String riseStr;
        if (measuringRiseTime) {
            double elapsedMs = (System.nanoTime() - stepStartNs) * 1.0e-6;
            riseStr = String.format("rising %.0f ms...", elapsedMs);
        } else if (Double.isFinite(riseTime95Ms)) {
            riseStr = String.format("%.0f ms", riseTime95Ms);
        } else {
            riseStr = "n/a";
        }

        String ssErrStr = steadyStateSamples > 0
                ? String.format("%+.1f RPM", steadyStateErrorEma)
                : "n/a";
        String burstStr = hasBurstSample
                ? String.format("-%.0f RPM (min %.0f)", burstPeakDipRpm, burstMinRpm)
                : "n/a";

        telemetry.addData("Step Metrics", "Rise95=%s | SS Err=%s | BurstDip=%s | Shots=%d",
                riseStr,
                ssErrStr,
                burstStr,
                flywheel.getShotsDetected());

        telemetry.addLine("A: Hold FW | B: Blocker | D-Pad U/D: +/-100 | L/R: +/-25 | Y/X: Hood -/+0.01 | RT: Burst | Back: Reset");
        telemetry.update();
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
