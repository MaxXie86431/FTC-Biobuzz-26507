package org.firstinspires.ftc.teamcode.control;

import com.bylazar.configurables.annotations.Configurable;

/**
 * Voltage-domain dual-flywheel velocity controller calibrated to BioBuzz's dual
 * 6000 RPM / 28 CPR motors. Combines:
 * <ul>
 *   <li>Bang-bang full-rail spin-up and post-shot recovery</li>
 *   <li>Voltage-domain PIDF lock with Expansion Hub voltage compensation</li>
 *   <li>Coast-down region (never reverse-brakes in FLOAT mode)</li>
 *   <li>Per-motor {@code kSync} load-sharing balance with single-encoder fault fallback</li>
 *   <li>Debounced {@code atSpeed}, {@code readyToFeed}, and edge-triggered shot dip detection</li>
 * </ul>
 */
@Configurable
public class FlywheelController {
    private static final double MIN_DT_SEC = 1e-4;
    private static final double MAX_DT_SEC = 0.2;
    private static final double DEFAULT_DT_SEC = 0.02;
    private static final double MAX_TARGET_ACCEL_RPM_PER_SEC = 6000.0;
    private static final double ENCODER_FAULT_MIN_TARGET_RPM = 800.0;

    public static double kS = 0.65;
    public static double kV = 0.00255;
    public static double kA = 0.00018;
    public static double kP = 0.011;
    public static double kI = 0.004;
    public static double kD = 0.00025;
    public static double kSync = 0.004;
    public static double iZoneRpm = 180.0;
    public static double maxIntegralVolts = 1.5;
    public static double bangBangBoostThresholdRpm = 220.0;
    public static double bangBangBoostVolts = 12.5;
    public static double coastDownThresholdRpm = 120.0;
    public static double velocityEmaAlpha = 0.35;
    public static double readyToleranceRpm = 45.0;
    public static double readyDebounceSec = 0.06;
    public static double feedPauseDropRpm = 95.0;
    public static double shotDipDetectRpm = 110.0;
    public static double encoderFaultDiffRpm = 600.0;

    public enum ControlRegion {
        IDLE,
        BANG_BANG_BOOST,
        PIDF_LOCK,
        COAST_DOWN
    }

    /**
     * Immutable per-loop command and diagnostic snapshot returned by {@link #update}.
     */
    public static final class Output {
        public final double duty1;
        public final double duty2;
        public final double volts1;
        public final double volts2;
        public final double filteredRpm1;
        public final double filteredRpm2;
        public final double averageRpm;
        public final double errorRpm;
        public final boolean atSpeed;
        public final boolean readyToFeed;
        public final boolean shotJustDetected;
        public final boolean encoderFaultDetected;
        public final ControlRegion region;

        public Output(
                double duty1,
                double duty2,
                double volts1,
                double volts2,
                double filteredRpm1,
                double filteredRpm2,
                double averageRpm,
                double errorRpm,
                boolean atSpeed,
                boolean readyToFeed,
                boolean shotJustDetected,
                boolean encoderFaultDetected,
                ControlRegion region) {
            this.duty1 = duty1;
            this.duty2 = duty2;
            this.volts1 = volts1;
            this.volts2 = volts2;
            this.filteredRpm1 = filteredRpm1;
            this.filteredRpm2 = filteredRpm2;
            this.averageRpm = averageRpm;
            this.errorRpm = errorRpm;
            this.atSpeed = atSpeed;
            this.readyToFeed = readyToFeed;
            this.shotJustDetected = shotJustDetected;
            this.encoderFaultDetected = encoderFaultDetected;
            this.region = region;
        }
    }

    private final VoltageCompensator voltageCompensator = new VoltageCompensator();
    private final FeedforwardPIDController pidController = new FeedforwardPIDController();

    private double filteredRpm1 = 0.0;
    private double filteredRpm2 = 0.0;
    private boolean hasVelocitySample = false;

    private double prevTargetRpm = 0.0;
    private boolean hasPrevTarget = false;

    private double readyTimerSec = 0.0;
    private boolean hasEverReachedSpeed = false;
    private boolean shotArmed = false;
    private int shotsDetected = 0;

    public FlywheelController() {}

    /**
     * Steps the flywheel controller and computes voltage-compensated motor duty cycles.
     */
    public Output update(
            double targetRpm,
            double rawRpm1,
            double rawRpm2,
            double hubVoltage,
            double dtSec) {
        double dt = AngleMath.clamp(AngleMath.sanitize(dtSec, DEFAULT_DT_SEC), MIN_DT_SEC, MAX_DT_SEC);
        double target = Math.max(0.0, AngleMath.sanitize(targetRpm, 0.0));
        double voltage = voltageCompensator.update(hubVoltage);

        double r1 = AngleMath.sanitize(rawRpm1, filteredRpm1);
        double r2 = AngleMath.sanitize(rawRpm2, filteredRpm2);
        double alpha = AngleMath.clamp(AngleMath.sanitize(velocityEmaAlpha, 0.35), 0.01, 1.0);

        if (!hasVelocitySample) {
            filteredRpm1 = r1;
            filteredRpm2 = r2;
            hasVelocitySample = true;
        } else {
            filteredRpm1 += alpha * (r1 - filteredRpm1);
            filteredRpm2 += alpha * (r2 - filteredRpm2);
        }

        double faultDiffThreshold = Math.max(0.0, AngleMath.sanitize(encoderFaultDiffRpm, 600.0));
        boolean encoderFaultDetected = target > ENCODER_FAULT_MIN_TARGET_RPM
                && Math.abs(filteredRpm1 - filteredRpm2) > faultDiffThreshold;

        double controlRpm = encoderFaultDetected
                ? Math.max(filteredRpm1, filteredRpm2)
                : 0.5 * (filteredRpm1 + filteredRpm2);

        double error = target - controlRpm;

        if (target <= 1.0) {
            pidController.reset();
            readyTimerSec = 0.0;
            hasEverReachedSpeed = false;
            shotArmed = false;
            prevTargetRpm = 0.0;
            hasPrevTarget = false;
            return new Output(
                    0.0,
                    0.0,
                    0.0,
                    0.0,
                    filteredRpm1,
                    filteredRpm2,
                    controlRpm,
                    error,
                    false,
                    false,
                    false,
                    encoderFaultDetected,
                    ControlRegion.IDLE);
        }

        double dipThreshold = Math.max(1.0, AngleMath.sanitize(shotDipDetectRpm, 110.0));
        double targetAccel = 0.0;
        if (hasPrevTarget) {
            double deltaTarget = target - prevTargetRpm;
            if (deltaTarget > 0.5 * dipThreshold) {
                // Disarm shot detector on intentional upward setpoint steps.
                shotArmed = false;
            }
            targetAccel = AngleMath.clamp(
                    deltaTarget / dt,
                    -MAX_TARGET_ACCEL_RPM_PER_SEC,
                    MAX_TARGET_ACCEL_RPM_PER_SEC);
        }
        prevTargetRpm = target;
        hasPrevTarget = true;

        double boostThreshold = Math.max(0.0, AngleMath.sanitize(bangBangBoostThresholdRpm, 220.0));
        double coastThreshold = Math.max(0.0, AngleMath.sanitize(coastDownThresholdRpm, 120.0));
        double boostVolts = Math.max(0.0, AngleMath.sanitize(bangBangBoostVolts, 12.5));
        double maxVolts = voltage;

        ControlRegion region;
        double volts1;
        double volts2;

        if (error > boostThreshold) {
            region = ControlRegion.BANG_BANG_BOOST;
            pidController.reset();
            volts1 = boostVolts;
            volts2 = boostVolts;
        } else if (error < -coastThreshold) {
            region = ControlRegion.COAST_DOWN;
            pidController.reset();
            volts1 = 0.0;
            volts2 = 0.0;
        } else {
            region = ControlRegion.PIDF_LOCK;
            pidController.setGains(kP, kI, kD, kS, kV, kA);
            pidController.setIntegralLimits(iZoneRpm, maxIntegralVolts);
            pidController.setOutputLimits(0.0, maxVolts);

            double baseVolts = pidController.calculate(target, targetAccel, controlRpm, dt);
            double syncGain = Math.max(0.0, AngleMath.sanitize(kSync, 0.0));
            double sync1 = encoderFaultDetected ? 0.0 : syncGain * (filteredRpm2 - filteredRpm1);
            double sync2 = encoderFaultDetected ? 0.0 : syncGain * (filteredRpm1 - filteredRpm2);

            volts1 = AngleMath.clamp(baseVolts + sync1, 0.0, maxVolts);
            volts2 = AngleMath.clamp(baseVolts + sync2, 0.0, maxVolts);
        }

        double duty1 = AngleMath.clamp(voltageCompensator.voltageToDutyCycle(volts1), 0.0, 1.0);
        double duty2 = AngleMath.clamp(voltageCompensator.voltageToDutyCycle(volts2), 0.0, 1.0);

        // Debounced atSpeed check
        double readyTol = Math.max(0.0, AngleMath.sanitize(readyToleranceRpm, 45.0));
        double readyDebounce = Math.max(0.0, AngleMath.sanitize(readyDebounceSec, 0.06));
        if (Math.abs(error) <= readyTol) {
            readyTimerSec += dt;
        } else {
            readyTimerSec = 0.0;
        }
        boolean atSpeed = readyTimerSec >= readyDebounce;

        // Ready-to-feed gate
        double feedDrop = Math.max(0.0, AngleMath.sanitize(feedPauseDropRpm, 95.0));
        boolean readyToFeed = target > 1.0
                && error <= feedDrop
                && controlRpm >= (target - feedDrop);

        // Edge-triggered shot dip detection state machine
        boolean shotJustDetected = false;
        if (atSpeed) {
            hasEverReachedSpeed = true;
            shotArmed = true;
        } else if (shotArmed && error >= dipThreshold) {
            shotJustDetected = true;
            shotsDetected++;
            shotArmed = false;
        } else if (hasEverReachedSpeed && !shotArmed && Math.abs(error) <= readyTol) {
            shotArmed = true;
        }

        return new Output(
                duty1,
                duty2,
                volts1,
                volts2,
                filteredRpm1,
                filteredRpm2,
                controlRpm,
                error,
                atSpeed,
                readyToFeed,
                shotJustDetected,
                encoderFaultDetected,
                region);
    }

    public int getShotsDetected() {
        return shotsDetected;
    }

    public void resetShotCount() {
        shotsDetected = 0;
    }

    /**
     * Resets all controller state including PID, voltage filter, velocity filter, ready timer,
     * and shot detection counters.
     */
    public void reset() {
        voltageCompensator.reset();
        pidController.reset();
        filteredRpm1 = 0.0;
        filteredRpm2 = 0.0;
        hasVelocitySample = false;
        prevTargetRpm = 0.0;
        hasPrevTarget = false;
        readyTimerSec = 0.0;
        hasEverReachedSpeed = false;
        shotArmed = false;
        shotsDetected = 0;
    }
}
