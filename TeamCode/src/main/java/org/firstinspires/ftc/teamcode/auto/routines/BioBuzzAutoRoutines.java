package org.firstinspires.ftc.teamcode.auto.routines;

import com.pedropathing.follower.Follower;
import com.pedropathing.ivy.Command;
import com.pedropathing.ivy.commands.Commands;
import com.pedropathing.ivy.groups.Groups;
import com.pedropathing.ivy.pedro.PedroCommands;
import com.pedropathing.math.Pose;

import org.firstinspires.ftc.teamcode.auto.paths.AutoPoses;
import org.firstinspires.ftc.teamcode.auto.paths.BioBuzzAutoPaths;
import org.firstinspires.ftc.teamcode.control.BallisticsSolver;
import org.firstinspires.ftc.teamcode.mechanisms.FlywheelSubsystem;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;

/**
 * Competition autonomous command sequences combining Pedro Pathing with pre-spin ballistics.
 */
public class BioBuzzAutoRoutines {
    private static final double HIVE_DOWN_PRESPIN_LEAD_MS = 1200.0;
    private static final double HIVE_DOWN_SPLIT_THRESHOLD_MS = 1500.0;
    private static final double FALLBACK_SPINUP_TIMEOUT_MS = 1500.0;

    private final BioBuzzRobot robot;
    private final BioBuzzAutoPaths paths;

    public BioBuzzAutoRoutines(BioBuzzRobot robot, BioBuzzAutoPaths paths) {
        this.robot = robot;
        this.paths = paths;
    }

    public Command buildPrimaryRoutine() {
        if (paths.getSide() == BioBuzzAutoPaths.Side.HIVE_UP) {
            return buildHiveUpRoutine();
        }
        return buildHiveDownRoutine();
    }

    private Command buildHiveUpRoutine() {
        Follower follower = robot.getFollower();
        Command followLaunch = PedroCommands.follow(follower, paths.launchPath());
        Command preSpin = buildPreSpinCommand();

        return Groups.sequential(
                Groups.deadline(followLaunch, preSpin),
                buildAutoShotCommand(AutoPoses.hiveUpShootWindowMs),
                PedroCommands.follow(follower, paths.exitMidPath()),
                robot.getFlywheel().stop(),
                PedroCommands.follow(follower, paths.exitEndPath())
        );
    }

    private Command buildHiveDownRoutine() {
        Follower follower = robot.getFollower();

        return Groups.sequential(
                PedroCommands.follow(follower, paths.launchPath()),
                buildHiveDownDelayAndPreSpin(),
                buildAutoShotCommand(AutoPoses.hiveDownShootWindowMs),
                PedroCommands.follow(follower, paths.exitMidPath()),
                robot.getFlywheel().stop(),
                PedroCommands.follow(follower, paths.exitEndPath())
        );
    }

    private Command buildHiveDownDelayAndPreSpin() {
        double delayMs = Math.max(0.0, AutoPoses.hiveDownDelayMs);
        if (delayMs > HIVE_DOWN_SPLIT_THRESHOLD_MS) {
            double silentWaitMs = delayMs - HIVE_DOWN_PRESPIN_LEAD_MS;
            return Groups.sequential(
                    Commands.waitMs(silentWaitMs),
                    Groups.deadline(
                            Commands.waitMs(HIVE_DOWN_PRESPIN_LEAD_MS),
                            buildPreSpinCommand()
                    )
            );
        }
        if (delayMs > 0.0) {
            return Groups.deadline(
                    Commands.waitMs(delayMs),
                    buildPreSpinCommand()
            );
        }
        return Command.NOOP;
    }

    private Command buildPreSpinCommand() {
        return robot.getShooter().preSpinForShot(
                this::computePreSpinRpm,
                this::computePreSpinHood
        );
    }

    private Command buildAutoShotCommand(double shootWindowMs) {
        double clampedWindowMs = Math.max(0.0, shootWindowMs);
        if (AutoPoses.useCalculatedAutoShot) {
            return robot.getShooter().autoCalculatedShot(paths.getAlliance(), clampedWindowMs);
        }
        double spinupTimeoutMs = Math.min(FALLBACK_SPINUP_TIMEOUT_MS, clampedWindowMs);
        return robot.getShooter()
                .fixedShot(AutoPoses.fallbackAutoRpm, AutoPoses.fallbackAutoHood, spinupTimeoutMs)
                .raceWith(Commands.waitMs(clampedWindowMs));
    }

    private double computePreSpinRpm() {
        if (!AutoPoses.useCalculatedAutoShot) {
            return AutoPoses.fallbackAutoRpm;
        }
        BallisticsSolver.ShotSolution solution = solveStationaryLaunch();
        return solution.targetRpm;
    }

    private double computePreSpinHood() {
        if (!AutoPoses.useCalculatedAutoShot) {
            return AutoPoses.fallbackAutoHood;
        }
        BallisticsSolver.ShotSolution solution = solveStationaryLaunch();
        return solution.hoodPosition;
    }

    private BallisticsSolver.ShotSolution solveStationaryLaunch() {
        Pose launchPose = paths.getLaunchPose();
        double rpmTrim = FlywheelSubsystem.rpmPadding;
        // Pass 0.0 for hoodTrim because ShooterCoordinator.preSpinForShot calls
        // HoodSubsystem.setBaseTarget(...), which adds manualTrimOffset internally.
        return robot.getBallistics().solve(
                launchPose.x(),
                launchPose.y(),
                0.0,
                0.0,
                paths.getAlliance(),
                rpmTrim,
                0.0
        );
    }
}
