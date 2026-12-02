package org.firstinspires.ftc.teamcode.control;

import com.bylazar.configurables.annotations.Configurable;

/**
 * Closed-loop TeleOp heading stabilization and auto-aim turn controller.
 *
 * <p>Sign convention (verified against Pedro Pathing {@code Constants} / {@code Mecanum}):
 * positive {@code headingError = shortestAngleErrorRadians(target, current)} means the robot
 * needs counter-clockwise ({@code +d(heading)/dt}) rotation, so a positive {@code turnCommand}
 * drives CCW rotation and {@code -kD * currentOmegaRadPerSec} damps angular velocity.
 */
@Configurable
public class AntiDriftHeadingController {
    private static final double MIN_DT_SEC = 1e-4;
    private static final double MAX_DT_SEC = 0.2;
    private static final double DEFAULT_DT_SEC = 0.02;
    private static final double AUTO_AIM_MAX_SETTLE_OMEGA = 0.35;
    private static final double HOLD_STATIONARY_OMEGA = 0.08;

    public static boolean enabled = true;
    public static boolean invertCorrectionSign = false;
    public static double holdKp = 1.45;
    public static double holdKd = 0.14;
    public static double aimKp = 2.10;
    public static double aimKd = 0.18;
    public static double aimKs = 0.045;
    public static double holdDeadbandDeg = 0.8;
    public static double aimToleranceDeg = 2.0;
    public static double maxHoldTurnPower = 0.45;
    public static double maxAimTurnPower = 0.65;
    public static double driverTurnThreshold = 0.04;
    public static double settleOmegaRadPerSec = 0.22;
    public static double settleDelaySec = 0.08;
    public static double strafeDriftDampingGain = 0.0035;

    public enum Mode {
        MANUAL,
        HEADING_HOLD,
        AUTO_AIM
    }

    /**
     * Immutable per-loop turn command and target telemetry returned by {@link #update}.
     */
    public static final class Result {
        public final double turnCommand;
        public final double targetHeadingRad;
        public final double headingErrorRad;
        public final boolean onTarget;
        public final Mode mode;

        public Result(
                double turnCommand,
                double targetHeadingRad,
                double headingErrorRad,
                boolean onTarget,
                Mode mode) {
            this.turnCommand = turnCommand;
            this.targetHeadingRad = targetHeadingRad;
            this.headingErrorRad = headingErrorRad;
            this.onTarget = onTarget;
            this.mode = mode;
        }
    }

    private double lockedHeadingRad = 0.0;
    private boolean headingLocked = false;
    private double settleTimerSec = 0.0;

    public AntiDriftHeadingController() {}

    /**
     * Computes the turn command for this TeleOp control cycle across {@link Mode#MANUAL},
     * {@link Mode#AUTO_AIM}, and {@link Mode#HEADING_HOLD}.
     */
    public Result update(
            double driverTurnInput,
            boolean isTranslating,
            double currentHeadingRad,
            double currentOmegaRadPerSec,
            boolean autoAimRequested,
            double autoAimTargetRad,
            double dtSec) {
        double driverTurn = AngleMath.clamp(driverTurnInput, -1.0, 1.0);
        double heading = AngleMath.wrapRadians(AngleMath.sanitize(currentHeadingRad, 0.0));
        double omega = AngleMath.sanitize(currentOmegaRadPerSec, 0.0);
        double dt = AngleMath.clamp(AngleMath.sanitize(dtSec, DEFAULT_DT_SEC), MIN_DT_SEC, MAX_DT_SEC);

        if (!enabled || !Double.isFinite(currentHeadingRad)) {
            headingLocked = false;
            settleTimerSec = 0.0;
            return new Result(driverTurn, heading, 0.0, false, Mode.MANUAL);
        }

        double turnThreshold = Math.max(0.0, AngleMath.sanitize(driverTurnThreshold, 0.04));
        if (Math.abs(driverTurn) > turnThreshold) {
            headingLocked = false;
            settleTimerSec = 0.0;
            lockedHeadingRad = heading;
            return new Result(driverTurn, heading, 0.0, false, Mode.MANUAL);
        }

        if (autoAimRequested && Double.isFinite(autoAimTargetRad)) {
            double target = AngleMath.wrapRadians(autoAimTargetRad);
            double error = AngleMath.shortestAngleErrorRadians(target, heading);
            double tolDeg = Math.max(0.0, AngleMath.sanitize(aimToleranceDeg, 2.0));
            double tolRad = Math.toRadians(tolDeg);

            double kp = AngleMath.sanitize(aimKp, 2.10);
            double kd = AngleMath.sanitize(aimKd, 0.18);
            double ks = Math.max(0.0, AngleMath.sanitize(aimKs, 0.045));
            double maxPower = AngleMath.clamp(AngleMath.sanitize(maxAimTurnPower, 0.65), 0.0, 1.0);

            double staticFeedforward = Math.abs(error) > tolRad ? Math.copySign(ks, error) : 0.0;
            double u = kp * error - kd * omega + staticFeedforward;
            u = AngleMath.clamp(u, -maxPower, maxPower);
            if (invertCorrectionSign) {
                u = -u;
            }

            // Keep locked heading aligned with auto-aim so releasing aim transitions cleanly.
            lockedHeadingRad = target;
            headingLocked = true;
            settleTimerSec = Math.max(0.0, AngleMath.sanitize(settleDelaySec, 0.08));

            boolean onTarget = Math.abs(Math.toDegrees(error)) <= tolDeg
                    && Math.abs(omega) <= AUTO_AIM_MAX_SETTLE_OMEGA;
            return new Result(u, target, error, onTarget, Mode.AUTO_AIM);
        }

        // HEADING_HOLD mode
        double kp = AngleMath.sanitize(holdKp, 1.45);
        double kd = AngleMath.sanitize(holdKd, 0.14);
        double maxPower = AngleMath.clamp(AngleMath.sanitize(maxHoldTurnPower, 0.45), 0.0, 1.0);

        if (!headingLocked) {
            double maxSettleOmega = Math.max(0.0, AngleMath.sanitize(settleOmegaRadPerSec, 0.22));
            double requiredSettle = Math.max(0.0, AngleMath.sanitize(settleDelaySec, 0.08));

            if (Math.abs(omega) <= maxSettleOmega) {
                settleTimerSec += dt;
            } else {
                settleTimerSec = 0.0;
            }

            if (settleTimerSec >= requiredSettle) {
                lockedHeadingRad = heading;
                headingLocked = true;
            } else {
                double damping = 0.0;
                if (isTranslating) {
                    damping = AngleMath.clamp(-kd * omega * 0.5, -maxPower, maxPower);
                    if (invertCorrectionSign) {
                        damping = -damping;
                    }
                }
                return new Result(damping, heading, 0.0, false, Mode.HEADING_HOLD);
            }
        }

        double error = AngleMath.shortestAngleErrorRadians(lockedHeadingRad, heading);
        double deadbandDeg = Math.max(0.0, AngleMath.sanitize(holdDeadbandDeg, 0.8));
        boolean withinDeadband = Math.abs(Math.toDegrees(error)) <= deadbandDeg;
        boolean onTarget = withinDeadband && Math.abs(omega) < HOLD_STATIONARY_OMEGA;

        if (onTarget) {
            return new Result(0.0, lockedHeadingRad, error, true, Mode.HEADING_HOLD);
        }

        double u = kp * error - kd * omega;
        u = AngleMath.clamp(u, -maxPower, maxPower);
        if (invertCorrectionSign) {
            u = -u;
        }
        return new Result(u, lockedHeadingRad, error, false, Mode.HEADING_HOLD);
    }

    /**
     * Immediately locks heading hold to {@code headingRad}.
     */
    public void lockHeading(double headingRad) {
        if (!Double.isFinite(headingRad)) {
            return;
        }
        this.lockedHeadingRad = AngleMath.wrapRadians(headingRad);
        this.headingLocked = true;
        this.settleTimerSec = Math.max(0.0, AngleMath.sanitize(settleDelaySec, 0.08));
    }

    /**
     * Unlocks heading hold so it re-latches after the robot finishes settling.
     */
    public void unlock() {
        this.headingLocked = false;
        this.settleTimerSec = 0.0;
    }

    public double getLockedHeadingRad() {
        return lockedHeadingRad;
    }

    /**
     * Resets controller state and locks onto {@code currentHeadingRad}.
     */
    public void reset(double currentHeadingRad) {
        this.lockedHeadingRad = AngleMath.wrapRadians(AngleMath.sanitize(currentHeadingRad, 0.0));
        this.headingLocked = true;
        this.settleTimerSec = Math.max(0.0, AngleMath.sanitize(settleDelaySec, 0.08));
    }
}
