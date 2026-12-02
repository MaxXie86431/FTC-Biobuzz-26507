package org.firstinspires.ftc.teamcode.control;

import org.firstinspires.ftc.teamcode.config.HardwareMapConfig;

/**
 * EMA-filtered rail voltage tracker and voltage-to-duty-cycle compensator.
 * Rejects non-finite and out-of-range voltage readings to prevent brownout or glitch spikes.
 */
public class VoltageCompensator {
    private static final double DEFAULT_EMA_ALPHA = 0.20;

    private final double emaAlpha;
    private double filteredVoltage;

    public VoltageCompensator() {
        this(DEFAULT_EMA_ALPHA);
    }

    public VoltageCompensator(double emaAlpha) {
        if (!Double.isFinite(emaAlpha) || emaAlpha <= 0.0) {
            this.emaAlpha = DEFAULT_EMA_ALPHA;
        } else {
            this.emaAlpha = Math.min(1.0, emaAlpha);
        }
        this.filteredVoltage = HardwareMapConfig.NOMINAL_VOLTAGE;
    }

    /**
     * Updates the EMA-filtered voltage if {@code rawVoltage} is finite and within
     * {@code [MIN_SAFE_VOLTAGE, MAX_SAFE_VOLTAGE]}; otherwise preserves the last valid estimate.
     */
    public double update(double rawVoltage) {
        if (Double.isFinite(rawVoltage)
                && rawVoltage >= HardwareMapConfig.MIN_SAFE_VOLTAGE
                && rawVoltage <= HardwareMapConfig.MAX_SAFE_VOLTAGE) {
            filteredVoltage += emaAlpha * (rawVoltage - filteredVoltage);
            filteredVoltage = AngleMath.clamp(
                    filteredVoltage,
                    HardwareMapConfig.MIN_SAFE_VOLTAGE,
                    HardwareMapConfig.MAX_SAFE_VOLTAGE);
        }
        return filteredVoltage;
    }

    public double getFilteredVoltage() {
        return filteredVoltage;
    }

    /**
     * Converts a requested motor voltage into a clamped duty cycle in {@code [-1.0, 1.0]}.
     */
    public double voltageToDutyCycle(double requestedVolts) {
        double volts = AngleMath.sanitize(requestedVolts, 0.0);
        return AngleMath.clamp(volts / filteredVoltage, -1.0, 1.0);
    }

    /**
     * Scales a nominal 12V throttle command to maintain consistent motor effort as rail voltage
     * varies, clamped to {@code [-1.0, 1.0]}.
     */
    public double compensateThrottle(double nominalThrottle) {
        double throttle = AngleMath.sanitize(nominalThrottle, 0.0);
        return AngleMath.clamp(
                throttle * (HardwareMapConfig.NOMINAL_VOLTAGE / filteredVoltage),
                -1.0,
                1.0);
    }

    /**
     * Resets the filtered voltage estimate back to {@link HardwareMapConfig#NOMINAL_VOLTAGE}.
     */
    public void reset() {
        filteredVoltage = HardwareMapConfig.NOMINAL_VOLTAGE;
    }
}
