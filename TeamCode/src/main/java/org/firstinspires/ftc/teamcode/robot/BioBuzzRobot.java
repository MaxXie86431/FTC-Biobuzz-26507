package org.firstinspires.ftc.teamcode.robot;

import androidx.annotation.NonNull;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.follower.Follower;
import com.qualcomm.robotcore.util.RobotLog;

import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.control.BallisticsSolver;
import org.firstinspires.ftc.teamcode.mechanisms.BlockerSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.DriveSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.FeederSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.FlywheelSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.HoodSubsystem;
import org.firstinspires.ftc.teamcode.mechanisms.IntakeSubsystem;
import org.firstinspires.ftc.teamcode.pedro.Constants;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.robot.Mechanism;
import dev.nextftc.robot.NextRobot;

/**
 * Root NextFTC v2 robot container for Team 26507 BioBuzz.
 *
 * <p>This is the sole public non-abstract {@link NextRobot} implementation scanned by NextFTC's
 * {@code RobotScanner}. Hardware lookup is deferred until OpMode initialization via
 * {@link #initFollower()} and {@link #onOpModeInit(boolean)}.
 */
@Configurable
public class BioBuzzRobot implements NextRobot {

    private static final String LOG_TAG = "BioBuzzRobot";

    private final DriveSubsystem drive;
    private final FlywheelSubsystem flywheel;
    private final HoodSubsystem hood;
    private final BlockerSubsystem blocker;
    private final IntakeSubsystem intake;
    private final FeederSubsystem feeder;
    private final PoseManager poseManager;
    private final BallisticsSolver ballistics;
    private final ShooterCoordinator shooter;
    private final Set<Mechanism> mechanisms;

    public BioBuzzRobot() {
        this.drive = new DriveSubsystem();
        this.flywheel = new FlywheelSubsystem();
        this.hood = new HoodSubsystem();
        this.blocker = new BlockerSubsystem();
        this.intake = new IntakeSubsystem();
        this.feeder = new FeederSubsystem();
        this.poseManager = new PoseManager();
        this.ballistics = new BallisticsSolver();
        this.shooter = new ShooterCoordinator(
                drive,
                flywheel,
                hood,
                blocker,
                intake,
                feeder,
                poseManager,
                ballistics
        );
        this.mechanisms = Collections.unmodifiableSet(
                new LinkedHashSet<Mechanism>(Arrays.<Mechanism>asList(
                        drive,
                        flywheel,
                        hood,
                        blocker,
                        intake,
                        feeder
                ))
        );
    }

    /** Creates and attaches a fresh Pedro Pathing {@link Follower} for the current OpMode. */
    public Follower initFollower() {
        Follower follower = Constants.create(RobotController.hardwareMap());
        poseManager.attachFollower(follower);
        return follower;
    }

    /** Resets all mechanisms, ballistics state, and drivetrain mode for a new OpMode run. */
    public void onOpModeInit(boolean autonomous) {
        flywheel.resetHardware();
        hood.resetHardware();
        blocker.resetHardware();
        intake.resetHardware();
        feeder.resetHardware();
        ballistics.resetGoalSelection();
        shooter.resetState();

        if (autonomous) {
            drive.prepareForAutonomous();
        } else {
            drive.resetForTeleOp(poseManager.getHeadingRad());
        }
    }

    /** Saves healthy pose and stops/safes every actuator when an OpMode ends. */
    public void onOpModeEnd() {
        runSafely(() -> {
            if (poseManager.isLocalizerHealthy()) {
                PoseManager.saveLastPose(poseManager.getPose());
            }
        });
        runSafely(() -> {
            Follower follower = poseManager.getFollower();
            if (follower != null) {
                follower.stop();
            }
        });
        runSafely(shooter::resetState);
        runSafely(drive::stopMotors);
        runSafely(flywheel::stopImmediate);
        runSafely(intake::stopImmediate);
        runSafely(feeder::stopImmediate);
        runSafely(blocker::closeImmediate);
    }

    /**
     * Continuously updates the idle ballistic preview and (when enabled) pre-aims the hood toward
     * the current goal while idle in TeleOp so shots have minimal hood-slewing latency.
     */
    public void updateBackgroundHoodTracking(Alliance alliance) {
        if (alliance == null) {
            return;
        }
        if (shooter.getCurrentPhase() == ShooterCoordinator.ShotPhase.IDLE
                && poseManager.isLocalizerHealthy()) {
            BallisticsSolver.ShotSolution sol = ballistics.solve(
                    poseManager.getX(),
                    poseManager.getY(),
                    poseManager.getVxIps(),
                    poseManager.getVyIps(),
                    alliance,
                    FlywheelSubsystem.rpmPadding,
                    0.0
            );
            if (sol != null) {
                shooter.setIdleSolution(sol);
                if (HoodSubsystem.continuousBackgroundTracking) {
                    hood.setBaseTarget(sol.hoodPosition);
                }
            }
        }
    }

    @NonNull
    @Override
    public Set<Mechanism> getMechanisms() {
        return mechanisms;
    }

    public DriveSubsystem getDrive() {
        return drive;
    }

    public FlywheelSubsystem getFlywheel() {
        return flywheel;
    }

    public HoodSubsystem getHood() {
        return hood;
    }

    public BlockerSubsystem getBlocker() {
        return blocker;
    }

    public IntakeSubsystem getIntake() {
        return intake;
    }

    public FeederSubsystem getFeeder() {
        return feeder;
    }

    public PoseManager getPoseManager() {
        return poseManager;
    }

    public BallisticsSolver getBallistics() {
        return ballistics;
    }

    public ShooterCoordinator getShooter() {
        return shooter;
    }

    public Follower getFollower() {
        return poseManager.getFollower();
    }

    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            RobotLog.ee(LOG_TAG, e, "Exception during onOpModeEnd cleanup");
        }
    }
}
