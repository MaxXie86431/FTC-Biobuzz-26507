package org.firstinspires.ftc.teamcode.robot;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;
import com.pedropathing.ivy.CommandBuilder;
import com.pedropathing.ivy.commands.Commands;
import com.pedropathing.ivy.groups.Groups;

import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.control.BallisticsSolver;
import org.firstinspires.ftc.teamcode.mechanisms.BlockerSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.DriveSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.FeederSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.FlywheelSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.HoodSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.IntakeSubsystem;

import java.util.Objects;
import java.util.function.DoubleSupplier;

/**
 * Coordinates multi-mechanism shooting, pre-spin, intake, outtake, and eject sequences across
 * TeleOp and Autonomous.
 */
@Configurable
public class ShooterCoordinator {

    public static double reverseClearMs = 220.0;
    public static double maxSpinupWaitMs = 1500.0;
    public static double autoMaxSpinupWaitMs = 2000.0;
    public static boolean enableFeedGating = true;
    public static boolean enableAutoAimOnShoot = true;
    public static boolean requireAimLockBeforeFire = false;
    public static double ejectSpinDelayMs = 250.0;

    public enum ShotPhase {
        IDLE,
        CLEAR_AND_SPINUP,
        OPENING_BLOCKER,
        FIRING,
        EJECTING
    }

    private final DriveSubsystem drive;
    private final FlywheelSubsystem flywheel;
    private final HoodSubsystem hood;
    private final BlockerSubsystem blocker;
    private final IntakeSubsystem intake;
    private final FeederSubsystem feeder;
    private final PoseManager poseManager;
    private final BallisticsSolver ballistics;

    private ShotPhase currentPhase = ShotPhase.IDLE;
    private BallisticsSolver.ShotSolution lastSolution = null;
    private boolean autoAimEnabled = enableAutoAimOnShoot;

    public ShooterCoordinator(
            DriveSubsystem drive,
            FlywheelSubsystem flywheel,
            HoodSubsystem hood,
            BlockerSubsystem blocker,
            IntakeSubsystem intake,
            FeederSubsystem feeder,
            PoseManager poseManager,
            BallisticsSolver ballistics
    ) {
        this.drive = Objects.requireNonNull(drive, "drive");
        this.flywheel = Objects.requireNonNull(flywheel, "flywheel");
        this.hood = Objects.requireNonNull(hood, "hood");
        this.blocker = Objects.requireNonNull(blocker, "blocker");
        this.intake = Objects.requireNonNull(intake, "intake");
        this.feeder = Objects.requireNonNull(feeder, "feeder");
        this.poseManager = Objects.requireNonNull(poseManager, "poseManager");
        this.ballistics = Objects.requireNonNull(ballistics, "ballistics");
    }

    /** Resets coordinator state to idle and re-syncs TeleOp auto-aim enable from static config. */
    public void resetState() {
        currentPhase = ShotPhase.IDLE;
        autoAimEnabled = enableAutoAimOnShoot;
        lastSolution = null;
        drive.clearAutoAim();
    }

    /** Runs intake and feeder inward in parallel. */
    public Command intake() {
        return Groups.parallel(intake.inward(), feeder.inward());
    }

    /** Runs intake and feeder outward in parallel. */
    public Command outtake() {
        return Groups.parallel(intake.outward(), feeder.outward());
    }

    /**
     * Opens the blocker and reverses the flywheel and feeder to clear a jam, with guaranteed full
     * shutdown and blocker closure on end.
     */
    public Command eject() {
        final long[] startNs = new long[1];
        return new CommandBuilder()
                .requiring(flywheel, blocker, feeder, intake)
                .setStart(() -> {
                    currentPhase = ShotPhase.EJECTING;
                    startNs[0] = System.nanoTime();
                    intake.stopImmediate();
                    feeder.stopImmediate();
                    blocker.openImmediate();
                })
                .setExecute(() -> {
                    double elapsedMs = elapsedMsSince(startNs[0]);
                    double spinDelayMs = sanitizeNonNegative(ejectSpinDelayMs, 0.0);
                    if (blocker.isFullyOpen() || elapsedMs >= spinDelayMs) {
                        flywheel.setEjectReverse();
                        feeder.setOutward();
                    }
                })
                .setDone(() -> false)
                .setEnd(condition -> {
                    blocker.closeImmediate();
                    flywheel.stopImmediate();
                    feeder.stopImmediate();
                    intake.stopImmediate();
                    currentPhase = ShotPhase.IDLE;
                });
    }

    /**
     * Live ballistic TeleOp shot command. Does not require {@link DriveSubsystem} so the driver
     * keeps full translational and manual turn control while optional heading assist runs through
     * {@link DriveSubsystem#setAutoAim(boolean, double)}.
     */
    public Command calculatedShot(Alliance alliance) {
        return buildCalculatedShot(alliance, true);
    }

    /**
     * Fixed-setpoint shot command (no auto-aim, no LUT updates) using the same reverse-clear,
     * blocker-gating, and post-shot feed-gating state machine.
     */
    public Command fixedShot(final double targetRpm, final double hoodBasePos, final double spinupTimeoutMs) {
        final long[] startNs = new long[1];
        return new CommandBuilder()
                .requiring(flywheel, hood, blocker, feeder, intake)
                .setStart(() -> {
                    currentPhase = ShotPhase.CLEAR_AND_SPINUP;
                    startNs[0] = System.nanoTime();
                    drive.clearAutoAim();
                    blocker.closeImmediate();
                    intake.stopImmediate();
                    if (sanitizeNonNegative(reverseClearMs, 0.0) > 0.0) {
                        feeder.setOutward();
                    } else {
                        feeder.stopImmediate();
                    }
                    flywheel.setTargetRpm(targetRpm);
                    hood.setBaseTarget(hoodBasePos);
                })
                .setExecute(() -> {
                    double elapsedMs = elapsedMsSince(startNs[0]);
                    flywheel.setTargetRpm(targetRpm);
                    hood.setBaseTarget(hoodBasePos);

                    double timeoutMs = sanitizeNonNegative(spinupTimeoutMs, sanitizeNonNegative(maxSpinupWaitMs, 1500.0));
                    stepShotStateMachine(elapsedMs, timeoutMs, true);
                })
                .setDone(() -> false)
                .setEnd(condition -> finishShotCleanup());
    }

    /**
     * Pre-spins the flywheel and tracks a hood target with the blocker safely closed (for driving
     * toward a shot in Autonomous). Intentionally leaves the flywheel spinning on end so the
     * subsequent shot command transitions at full speed without spin-down.
     */
    public Command preSpinForShot(final DoubleSupplier rpmSupplier, final DoubleSupplier hoodBaseSupplier) {
        Objects.requireNonNull(rpmSupplier, "rpmSupplier");
        Objects.requireNonNull(hoodBaseSupplier, "hoodBaseSupplier");

        return new CommandBuilder()
                .requiring(flywheel, hood, blocker)
                .setStart(() -> {
                    blocker.closeImmediate();
                    applyPreSpinTargets(rpmSupplier, hoodBaseSupplier);
                })
                .setExecute(() -> {
                    blocker.closeImmediate();
                    applyPreSpinTargets(rpmSupplier, hoodBaseSupplier);
                })
                .setDone(() -> false)
                .setEnd(condition -> blocker.closeImmediate());
    }

    /**
     * Timed Autonomous calculated shot. Uses {@link #autoMaxSpinupWaitMs} and leaves drivetrain
     * control exclusively to Pedro Pathing's {@code Follower}.
     */
    public Command autoCalculatedShot(Alliance alliance, double totalDurationMs) {
        double durationMs = sanitizeNonNegative(totalDurationMs, 0.0);
        return calculatedShotForAuto(alliance).raceWith(Commands.waitMs(durationMs));
    }

    public ShotPhase getCurrentPhase() {
        return currentPhase;
    }

    public BallisticsSolver.ShotSolution getLastSolution() {
        return lastSolution;
    }

    /** Updates cached solution during idle background hood tracking so telemetry stays live. */
    void setIdleSolution(BallisticsSolver.ShotSolution solution) {
        if (currentPhase == ShotPhase.IDLE) {
            lastSolution = solution;
        }
    }

    public boolean isAutoAimEnabled() {
        return autoAimEnabled;
    }

    public void toggleAutoAim() {
        setAutoAimEnabled(!autoAimEnabled);
    }

    public void setAutoAimEnabled(boolean enabled) {
        autoAimEnabled = enabled;
        if (!autoAimEnabled) {
            drive.clearAutoAim();
        }
    }

    private Command calculatedShotForAuto(Alliance alliance) {
        return buildCalculatedShot(alliance, false);
    }

    private Command buildCalculatedShot(final Alliance alliance, final boolean useTeleOpAutoAim) {
        Objects.requireNonNull(alliance, "alliance");
        final long[] startNs = new long[1];

        return new CommandBuilder()
                .requiring(flywheel, hood, blocker, feeder, intake)
                .setStart(() -> {
                    currentPhase = ShotPhase.CLEAR_AND_SPINUP;
                    startNs[0] = System.nanoTime();
                    blocker.closeImmediate();
                    intake.stopImmediate();
                    if (sanitizeNonNegative(reverseClearMs, 0.0) > 0.0) {
                        feeder.setOutward();
                    } else {
                        feeder.stopImmediate();
                    }
                    applyCalculatedSolution(alliance, useTeleOpAutoAim);
                })
                .setExecute(() -> {
                    double elapsedMs = elapsedMsSince(startNs[0]);
                    applyCalculatedSolution(alliance, useTeleOpAutoAim);

                    boolean aimReady = !useTeleOpAutoAim
                            || !requireAimLockBeforeFire
                            || !autoAimEnabled
                            || !poseManager.isLocalizerHealthy()
                            || drive.isAimLocked();
                    double timeoutMs = useTeleOpAutoAim
                            ? sanitizeNonNegative(maxSpinupWaitMs, 1500.0)
                            : sanitizeNonNegative(autoMaxSpinupWaitMs, 2000.0);

                    stepShotStateMachine(elapsedMs, timeoutMs, aimReady);
                })
                .setDone(() -> false)
                .setEnd(condition -> finishShotCleanup());
    }

    /**
     * Solves live ballistics with {@code hoodTrim = 0.0} so {@code lastSolution.hoodPosition}
     * remains the clean base LUT hood angle; {@link HoodSubsystem#setBaseTarget(double)} applies
     * {@code hood.getManualTrimOffset()} once internally without double-adding trim.
     */
    private void applyCalculatedSolution(Alliance alliance, boolean useTeleOpAutoAim) {
        BallisticsSolver.ShotSolution solution = ballistics.solve(
                poseManager.getX(),
                poseManager.getY(),
                poseManager.getVxIps(),
                poseManager.getVyIps(),
                alliance,
                FlywheelSubsystem.rpmPadding,
                0.0
        );
        lastSolution = solution;
        if (solution != null) {
            flywheel.setTargetRpm(solution.targetRpm);
            hood.setBaseTarget(solution.hoodPosition);
            if (useTeleOpAutoAim && autoAimEnabled && poseManager.isLocalizerHealthy()) {
                drive.setAutoAim(true, solution.aimHeadingRad);
            } else if (useTeleOpAutoAim) {
                drive.clearAutoAim();
            }
        } else if (useTeleOpAutoAim) {
            drive.clearAutoAim();
        }
    }

    private void stepShotStateMachine(double elapsedMs, double spinupTimeoutMs, boolean aimReady) {
        switch (currentPhase) {
            case CLEAR_AND_SPINUP:
                double clearMs = sanitizeNonNegative(reverseClearMs, 0.0);
                boolean clearDone = elapsedMs >= clearMs;
                if (!clearDone) {
                    feeder.setOutward();
                } else {
                    feeder.stopImmediate();
                }

                boolean allReady = clearDone && flywheel.isAtSpeed() && hood.isAtTarget() && aimReady;
                boolean timedOut = elapsedMs >= spinupTimeoutMs;
                if (allReady || timedOut) {
                    feeder.stopImmediate();
                    blocker.openImmediate();
                    currentPhase = ShotPhase.OPENING_BLOCKER;
                }
                break;

            case OPENING_BLOCKER:
                feeder.stopImmediate();
                if (blocker.isFullyOpen()) {
                    currentPhase = ShotPhase.FIRING;
                    executeFiringOutputs();
                }
                break;

            case FIRING:
                executeFiringOutputs();
                break;

            default:
                break;
        }
    }

    private void executeFiringOutputs() {
        intake.setInward();
        if (!enableFeedGating || flywheel.isReadyToFeed()) {
            feeder.setInward();
        } else {
            feeder.setThrottleRaw(FeederSubsystem.holdBackThrottle);
        }
    }

    private void applyPreSpinTargets(DoubleSupplier rpmSupplier, DoubleSupplier hoodBaseSupplier) {
        double targetRpm = rpmSupplier.getAsDouble();
        if (Double.isFinite(targetRpm)) {
            flywheel.setTargetRpm(targetRpm);
        }
        double hoodBasePos = hoodBaseSupplier.getAsDouble();
        if (Double.isFinite(hoodBasePos)) {
            hood.setBaseTarget(hoodBasePos);
        }
    }

    private void finishShotCleanup() {
        blocker.closeImmediate();
        intake.stopImmediate();
        feeder.stopImmediate();
        drive.clearAutoAim();
        flywheel.returnToIdle();
        currentPhase = ShotPhase.IDLE;
    }

    private static double elapsedMsSince(long startNs) {
        return (System.nanoTime() - startNs) / 1.0e6;
    }

    private static double sanitizeNonNegative(double value, double fallback) {
        return (Double.isFinite(value) && value >= 0.0) ? value : fallback;
    }
}
