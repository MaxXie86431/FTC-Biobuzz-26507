package org.firstinspires.ftc.teamcode.robot;

import com.pedropathing.follower.Follower;
import com.pedropathing.math.Pose;
import com.pedropathing.math.Velocity;

/**
 * Owns Pedro Pathing {@link Follower} localization updates, finite-value sanitization, loop
 * frequency telemetry, and Auto-to-TeleOp pose handoff.
 */
public class PoseManager {

    private static final double LOOP_HZ_EMA_ALPHA = 0.15;

    private static volatile Pose lastSavedPose = new Pose(0.0, 0.0, 0.0);
    private static volatile boolean poseSaved = false;

    private Follower follower;
    private Pose currentPose = new Pose(0.0, 0.0, 0.0);
    private double vxIps = 0.0;
    private double vyIps = 0.0;
    private double omegaRadPerSec = 0.0;
    private boolean localizerHealthy = false;
    private double loopHz = 0.0;
    private long lastUpdateNs = 0L;

    /**
     * Persists the robot pose across OpMode transitions (e.g. Auto -> TeleOp) when all components
     * are finite.
     */
    public static void saveLastPose(Pose pose) {
        if (isFinitePose(pose)) {
            lastSavedPose = new Pose(pose.x(), pose.y(), pose.heading());
            poseSaved = true;
        }
    }

    /** Returns the last saved finite pose, or {@code (0, 0, 0)} if none has been saved yet. */
    public static Pose getLastPose() {
        return lastSavedPose;
    }

    /** Returns whether a valid pose has been saved during this Robot Controller session. */
    public static boolean hasSavedPose() {
        return poseSaved;
    }

    /**
     * Attaches the active OpMode's Pedro {@link Follower}, seeds cached pose if valid, and resets
     * loop-frequency tracking. Does not overwrite {@link #getLastPose()} so TeleOp can still read
     * and restore the saved Autonomous pose after creating its follower.
     */
    public void attachFollower(Follower follower) {
        this.follower = follower;
        this.lastUpdateNs = 0L;
        this.loopHz = 0.0;
        this.vxIps = 0.0;
        this.vyIps = 0.0;
        this.omegaRadPerSec = 0.0;
        this.localizerHealthy = false;

        if (follower == null) {
            return;
        }

        Pose initialPose = follower.pose();
        Velocity initialVel = follower.velocity();
        if (isFinitePose(initialPose)) {
            this.currentPose = new Pose(initialPose.x(), initialPose.y(), initialPose.heading());
            if (isFiniteVelocity(initialVel)) {
                this.vxIps = initialVel.vx;
                this.vyIps = initialVel.vy;
                this.omegaRadPerSec = initialVel.omega;
                this.localizerHealthy = true;
            }
        }
    }

    /** Returns the attached Pedro {@link Follower}, or {@code null} if not yet initialized. */
    public Follower getFollower() {
        return follower;
    }

    /**
     * TeleOp update path: updates only the Pedro localizer (leaving drivetrain control to
     * {@code DriveSubsystem}), validates pose/velocity finiteness, persists healthy poses, and
     * updates the loop-frequency EMA.
     */
    public void updateLocalizerOnly() {
        updateLocalizerOnly(true);
    }

    /**
     * Updates only the Pedro localizer and optionally persists healthy poses to
     * {@link #getLastPose()}. Pass {@code false} during {@code disabledPeriodic()} so Pinpoint
     * IMU recalibration cannot overwrite a saved Autonomous handoff pose before TeleOp starts.
     */
    public void updateLocalizerOnly(boolean persistPose) {
        if (follower == null || follower.localizer == null) {
            localizerHealthy = false;
            return;
        }
        follower.localizer.update();
        readAndValidateFollowerState(persistPose);
        updateLoopHz();
    }

    /**
     * Autonomous update path: updates the full Pedro {@link Follower}, validates pose/velocity
     * finiteness, persists healthy poses, and updates the loop-frequency EMA.
     */
    public void updateFollower() {
        if (follower == null) {
            localizerHealthy = false;
            return;
        }
        follower.update();
        readAndValidateFollowerState(true);
        updateLoopHz();
    }

    /**
     * Sets the robot pose on the attached Pedro {@link Follower} (if present), updates the local
     * cache, and persists the pose for Auto -> TeleOp handoff. Ignores null or non-finite poses.
     */
    public void setPose(Pose pose) {
        if (!isFinitePose(pose)) {
            return;
        }
        Pose clean = new Pose(pose.x(), pose.y(), pose.heading());
        if (follower != null) {
            follower.setPose(clean);
        }
        currentPose = clean;
        saveLastPose(clean);
    }

    public Pose getPose() {
        return currentPose;
    }

    public double getX() {
        return currentPose.x();
    }

    public double getY() {
        return currentPose.y();
    }

    public double getHeadingRad() {
        return currentPose.heading();
    }

    public double getVxIps() {
        return vxIps;
    }

    public double getVyIps() {
        return vyIps;
    }

    public double getOmegaRadPerSec() {
        return omegaRadPerSec;
    }

    public double getSpeedIps() {
        return Math.hypot(vxIps, vyIps);
    }

    public double getLoopHz() {
        return loopHz;
    }

    public boolean isLocalizerHealthy() {
        return localizerHealthy;
    }

    private void readAndValidateFollowerState(boolean persistPose) {
        Pose rawPose = follower.pose();
        Velocity rawVelocity = follower.velocity();

        if (isFinitePose(rawPose) && isFiniteVelocity(rawVelocity)) {
            currentPose = new Pose(rawPose.x(), rawPose.y(), rawPose.heading());
            vxIps = rawVelocity.vx;
            vyIps = rawVelocity.vy;
            omegaRadPerSec = rawVelocity.omega;
            localizerHealthy = true;
            if (persistPose) {
                saveLastPose(currentPose);
            }
        } else {
            // Keep the last known good pose; zero velocity so stale speed cannot skew lead math.
            vxIps = 0.0;
            vyIps = 0.0;
            omegaRadPerSec = 0.0;
            localizerHealthy = false;
        }
    }

    private void updateLoopHz() {
        long nowNs = System.nanoTime();
        if (lastUpdateNs != 0L) {
            long dtNs = nowNs - lastUpdateNs;
            if (dtNs > 0L) {
                double instantHz = 1.0e9 / (double) dtNs;
                if (Double.isFinite(instantHz) && instantHz > 0.0) {
                    if (loopHz <= 0.0) {
                        loopHz = instantHz;
                    } else {
                        loopHz = loopHz + LOOP_HZ_EMA_ALPHA * (instantHz - loopHz);
                    }
                }
            }
        }
        lastUpdateNs = nowNs;
    }

    private static boolean isFinitePose(Pose pose) {
        return pose != null
                && Double.isFinite(pose.x())
                && Double.isFinite(pose.y())
                && Double.isFinite(pose.heading());
    }

    private static boolean isFiniteVelocity(Velocity velocity) {
        return velocity != null
                && Double.isFinite(velocity.vx)
                && Double.isFinite(velocity.vy)
                && Double.isFinite(velocity.omega);
    }
}
