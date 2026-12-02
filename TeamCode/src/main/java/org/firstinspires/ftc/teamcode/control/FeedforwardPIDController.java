package org.firstinspires.ftc.teamcode.control;

/**
 * Production PIDF controller with:
 * <ul>
 *   <li>Static, velocity, and acceleration feedforward ({@code kS, kV, kA})</li>
 *   <li>Low-pass filtered derivative-on-measurement (zero derivative kick on setpoint steps)</li>
 *   <li>Conditional integration with {@code iZone}, zero-crossing reset, and output-unit clamping</li>
 *   <li>Optional continuous input wrapping</li>
 *   <li>Safe {@code dtSec} and NaN/Infinity guards</li>
 * </ul>
 */
public class FeedforwardPIDController {
    private static final double MIN_DT_SEC = 1e-4;
    private static final double MAX_DT_SEC = 0.2;
    private static final double DEFAULT_DT_SEC = 0.02;
    private static final double DEFAULT_DERIVATIVE_ALPHA = 0.3;

    private double kP = 0.0;
    private double kI = 0.0;
    private double kD = 0.0;
    private double kS = 0.0;
    private double kV = 0.0;
    private double kA = 0.0;

    private double iZone = Double.POSITIVE_INFINITY;
    private double maxIntegral = Double.POSITIVE_INFINITY;

    private double minOutput = Double.NEGATIVE_INFINITY;
    private double maxOutput = Double.POSITIVE_INFINITY;

    private double derivativeFilterAlpha = DEFAULT_DERIVATIVE_ALPHA;

    private boolean continuousInput = false;
    private double continuousMin = -Math.PI;
    private double continuousMax = Math.PI;

    private double integralOutput = 0.0;
    private double lastMeasurement = 0.0;
    private boolean hasLastMeasurement = false;
    private double filteredMeasurementDerivative = 0.0;
    private double lastErrorSign = 0.0;
    private boolean hasLastErrorSign = false;

    private double lastError = 0.0;
    private double lastP = 0.0;
    private double lastI = 0.0;
    private double lastD = 0.0;
    private double lastFF = 0.0;

    public FeedforwardPIDController() {}

    public FeedforwardPIDController(
            double kP,
            double kI,
            double kD,
            double kS,
            double kV,
            double kA) {
        this.kP = AngleMath.sanitize(kP, 0.0);
        this.kI = AngleMath.sanitize(kI, 0.0);
        this.kD = AngleMath.sanitize(kD, 0.0);
        this.kS = AngleMath.sanitize(kS, 0.0);
        this.kV = AngleMath.sanitize(kV, 0.0);
        this.kA = AngleMath.sanitize(kA, 0.0);
    }

    public void setGains(double kP, double kI, double kD, double kS, double kV, double kA) {
        this.kP = AngleMath.sanitize(kP, 0.0);
        this.kI = AngleMath.sanitize(kI, 0.0);
        this.kD = AngleMath.sanitize(kD, 0.0);
        this.kS = AngleMath.sanitize(kS, 0.0);
        this.kV = AngleMath.sanitize(kV, 0.0);
        this.kA = AngleMath.sanitize(kA, 0.0);
    }

    /**
     * Sets conditional integration bounds: integration only runs when {@code |error| <= iZone},
     * and the integral output contribution is clamped to {@code [-maxIntegral, maxIntegral]}.
     */
    public void setIntegralLimits(double iZone, double maxIntegral) {
        if (Double.isNaN(iZone) || iZone < 0.0) {
            this.iZone = Double.POSITIVE_INFINITY;
        } else {
            this.iZone = iZone;
        }

        if (Double.isNaN(maxIntegral) || maxIntegral < 0.0) {
            this.maxIntegral = Double.POSITIVE_INFINITY;
        } else {
            this.maxIntegral = maxIntegral;
        }
        this.integralOutput = AngleMath.clamp(this.integralOutput, -this.maxIntegral, this.maxIntegral);
    }

    /**
     * Clamps controller output to {@code [minOutput, maxOutput]}.
     */
    public void setOutputLimits(double minOutput, double maxOutput) {
        if (Double.isNaN(minOutput) || Double.isNaN(maxOutput)) {
            this.minOutput = Double.NEGATIVE_INFINITY;
            this.maxOutput = Double.POSITIVE_INFINITY;
            return;
        }
        if (minOutput <= maxOutput) {
            this.minOutput = minOutput;
            this.maxOutput = maxOutput;
        } else {
            this.minOutput = maxOutput;
            this.maxOutput = minOutput;
        }
    }

    /**
     * Sets the EMA smoothing factor in {@code [0.0, 1.0]} for the measurement derivative.
     */
    public void setDerivativeFilterAlpha(double alpha) {
        if (!Double.isFinite(alpha)) {
            this.derivativeFilterAlpha = DEFAULT_DERIVATIVE_ALPHA;
        } else {
            this.derivativeFilterAlpha = AngleMath.clamp(alpha, 0.0, 1.0);
        }
    }

    /**
     * Enables circular input wrapping across {@code [min, max]} (for example {@code [-PI, PI]}).
     */
    public void enableContinuousInput(double min, double max) {
        if (!Double.isFinite(min) || !Double.isFinite(max) || min == max) {
            this.continuousInput = false;
            return;
        }
        this.continuousMin = Math.min(min, max);
        this.continuousMax = Math.max(min, max);
        this.continuousInput = true;
    }

    public void disableContinuousInput() {
        this.continuousInput = false;
    }

    /**
     * Calculates controller output assuming zero setpoint rate of change.
     */
    public double calculate(double setpoint, double measurement, double dtSec) {
        return calculate(setpoint, 0.0, measurement, dtSec);
    }

    /**
     * Calculates PIDF output given {@code setpoint}, its time derivative {@code setpointVelocity}
     * (e.g., target acceleration in a velocity loop), current {@code measurement}, and loop step
     * {@code dtSec}.
     */
    public double calculate(
            double setpoint,
            double setpointVelocity,
            double measurement,
            double dtSec) {
        if (!Double.isFinite(setpoint) || !Double.isFinite(measurement)) {
            lastError = 0.0;
            lastP = 0.0;
            lastI = 0.0;
            lastD = 0.0;
            lastFF = 0.0;
            return AngleMath.clamp(0.0, minOutput, maxOutput);
        }

        double spVel = AngleMath.sanitize(setpointVelocity, 0.0);
        double dt = AngleMath.clamp(AngleMath.sanitize(dtSec, DEFAULT_DT_SEC), MIN_DT_SEC, MAX_DT_SEC);

        double error = wrapToRange(setpoint - measurement);
        lastError = error;

        // Proportional term
        lastP = kP * error;

        // Conditional integral with iZone and zero-crossing anti-windup
        if (kI == 0.0 || Math.abs(error) > iZone) {
            integralOutput = 0.0;
        } else {
            if (hasLastErrorSign
                    && ((error > 0.0 && lastErrorSign < 0.0)
                    || (error < 0.0 && lastErrorSign > 0.0))) {
                integralOutput = 0.0;
            }
            integralOutput = AngleMath.clamp(
                    integralOutput + kI * error * dt,
                    -maxIntegral,
                    maxIntegral);
        }
        if (error != 0.0) {
            lastErrorSign = Math.signum(error);
            hasLastErrorSign = true;
        }
        lastI = integralOutput;

        // Filtered derivative-on-measurement (no setpoint derivative kick)
        if (!hasLastMeasurement) {
            lastMeasurement = measurement;
            hasLastMeasurement = true;
            filteredMeasurementDerivative = 0.0;
        } else {
            double deltaMeasurement = wrapToRange(measurement - lastMeasurement);
            double rawMeasurementRate = deltaMeasurement / dt;
            filteredMeasurementDerivative +=
                    derivativeFilterAlpha * (rawMeasurementRate - filteredMeasurementDerivative);
            lastMeasurement = measurement;
        }
        lastD = -kD * filteredMeasurementDerivative;

        // Feedforward term
        double staticTerm = Math.abs(setpoint) > 1e-6 ? Math.copySign(kS, setpoint) : 0.0;
        lastFF = staticTerm + kV * setpoint + kA * spVel;

        double total = lastFF + lastP + lastI + lastD;
        return AngleMath.clamp(total, minOutput, maxOutput);
    }

    public double getLastError() {
        return lastError;
    }

    public double getLastP() {
        return lastP;
    }

    public double getLastI() {
        return lastI;
    }

    public double getLastD() {
        return lastD;
    }

    public double getLastFF() {
        return lastFF;
    }

    /**
     * Resets integrator, derivative filter history, and cached diagnostic terms.
     */
    public void reset() {
        integralOutput = 0.0;
        lastMeasurement = 0.0;
        hasLastMeasurement = false;
        filteredMeasurementDerivative = 0.0;
        lastErrorSign = 0.0;
        hasLastErrorSign = false;
        lastError = 0.0;
        lastP = 0.0;
        lastI = 0.0;
        lastD = 0.0;
        lastFF = 0.0;
    }

    private double wrapToRange(double delta) {
        if (!continuousInput) {
            return delta;
        }
        double range = continuousMax - continuousMin;
        if (!Double.isFinite(range) || range <= 0.0) {
            return delta;
        }
        double wrapped = Math.IEEEremainder(delta, range);
        return wrapped == 0.0 ? 0.0 : wrapped;
    }
}
