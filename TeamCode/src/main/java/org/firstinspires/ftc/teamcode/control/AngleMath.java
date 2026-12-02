package org.firstinspires.ftc.teamcode.control;

/**
 * NaN/Infinity-safe angle wrapping, clamping, stick shaping, and slew-rate limiting utilities.
 */
public final class AngleMath {
    private static final double TWO_PI = 2.0 * Math.PI;

    private AngleMath() {}

    /**
     * Wraps an angle in radians to {@code [-PI, PI]}. Returns {@code 0.0} for non-finite inputs.
     */
    public static double wrapRadians(double radians) {
        if (!Double.isFinite(radians)) {
            return 0.0;
        }
        double wrapped = Math.IEEEremainder(radians, TWO_PI);
        if (wrapped > Math.PI) {
            wrapped -= TWO_PI;
        } else if (wrapped < -Math.PI) {
            wrapped += TWO_PI;
        }
        return wrapped == 0.0 ? 0.0 : wrapped;
    }

    /**
     * Wraps an angle in degrees to {@code [-180, 180]}. Returns {@code 0.0} for non-finite inputs.
     */
    public static double wrapDegrees(double degrees) {
        if (!Double.isFinite(degrees)) {
            return 0.0;
        }
        double wrapped = Math.IEEEremainder(degrees, 360.0);
        if (wrapped > 180.0) {
            wrapped -= 360.0;
        } else if (wrapped < -180.0) {
            wrapped += 360.0;
        }
        return wrapped == 0.0 ? 0.0 : wrapped;
    }

    /**
     * Computes the signed shortest angular difference {@code targetRad - currentRad} wrapped to
     * {@code [-PI, PI]}. Positive error indicates counter-clockwise rotation is needed.
     */
    public static double shortestAngleErrorRadians(double targetRad, double currentRad) {
        if (!Double.isFinite(targetRad) || !Double.isFinite(currentRad)) {
            return 0.0;
        }
        return wrapRadians(wrapRadians(targetRad) - wrapRadians(currentRad));
    }

    /**
     * Clamps {@code value} to {@code [min, max]}. If {@code value} is non-finite, returns
     * {@code clamp(0.0, min, max)}.
     */
    public static double clamp(double value, double min, double max) {
        if (Double.isNaN(min) || Double.isNaN(max)) {
            return Double.isFinite(value) ? value : 0.0;
        }
        double lo = min;
        double hi = max;
        if (lo > hi) {
            double tmp = lo;
            lo = hi;
            hi = tmp;
        }
        double v = Double.isFinite(value) ? value : 0.0;
        if (v < lo) {
            return lo;
        }
        if (v > hi) {
            return hi;
        }
        return v;
    }

    /**
     * Returns {@code value} if finite; otherwise returns {@code fallback} (or {@code 0.0} if
     * {@code fallback} is also non-finite).
     */
    public static double sanitize(double value, double fallback) {
        if (Double.isFinite(value)) {
            return value;
        }
        return Double.isFinite(fallback) ? fallback : 0.0;
    }

    /**
     * Applies a symmetric deadband and linearly rescales {@code [deadband, 1.0]} to {@code [0.0, 1.0]}.
     */
    public static double applyDeadband(double value, double deadband) {
        double v = sanitize(value, 0.0);
        double db = Math.max(0.0, sanitize(deadband, 0.0));
        double abs = Math.abs(v);
        if (abs <= db || db >= 1.0) {
            return 0.0;
        }
        double scaled = (abs - db) / (1.0 - db);
        return Math.copySign(Math.min(1.0, scaled), v);
    }

    /**
     * Applies a circular radial deadband to a 2D stick vector, preserving stick direction,
     * rescaling magnitude cleanly from {@code [deadband, 1.0]} to {@code [0.0, 1.0]}, and
     * capping output magnitude at {@code 1.0}.
     */
    public static double[] applyRadialDeadband(double x, double y, double deadband) {
        double sx = sanitize(x, 0.0);
        double sy = sanitize(y, 0.0);
        double db = Math.max(0.0, sanitize(deadband, 0.0));
        double mag = Math.hypot(sx, sy);
        if (mag <= db || mag < 1e-12 || db >= 1.0) {
            return new double[]{0.0, 0.0};
        }
        double cappedMag = Math.min(1.0, mag);
        double scaledMag = (cappedMag - db) / (1.0 - db);
        double scale = scaledMag / mag;
        return new double[]{sx * scale, sy * scale};
    }

    /**
     * Applies a cubic expo response curve {@code (1 - expo) * v + expo * v^3} with {@code expo}
     * clamped to {@code [0, 1]}.
     */
    public static double shapeAxis(double value, double expo) {
        double v = clamp(value, -1.0, 1.0);
        double e = clamp(expo, 0.0, 1.0);
        return (1.0 - e) * v + e * v * v * v;
    }

    /**
     * Limits the rate of change from {@code current} toward {@code target} to at most
     * {@code maxRatePerSec} units per second over {@code dtSec}.
     */
    public static double slewRateLimit(
            double current,
            double target,
            double maxRatePerSec,
            double dtSec) {
        double c = sanitize(current, 0.0);
        double t = sanitize(target, 0.0);
        if (Double.isNaN(maxRatePerSec) || !Double.isFinite(dtSec) || dtSec <= 0.0) {
            return c;
        }
        if (Double.isInfinite(maxRatePerSec)) {
            return maxRatePerSec > 0.0 ? t : c;
        }
        double rate = Math.max(0.0, maxRatePerSec);
        double maxDelta = rate * dtSec;
        if (!Double.isFinite(maxDelta)) {
            return t;
        }
        double delta = t - c;
        if (delta > maxDelta) {
            return c + maxDelta;
        }
        if (delta < -maxDelta) {
            return c - maxDelta;
        }
        return t;
    }

    /**
     * Applies an asymmetric slew-rate limit: uses {@code maxAccelRate} when moving away from
     * {@code 0} or reversing into a higher-or-equal magnitude, and {@code maxDecelRate} when
     * reducing magnitude toward {@code 0}. If a step reduces magnitude past {@code 0} into an
     * opposite-sign target, deceleration applies up to {@code 0} and acceleration applies beyond.
     */
    public static double asymmetricSlewRateLimit(
            double current,
            double target,
            double maxAccelRate,
            double maxDecelRate,
            double dtSec) {
        double c = sanitize(current, 0.0);
        double t = sanitize(target, 0.0);
        if (!Double.isFinite(dtSec) || dtSec <= 0.0) {
            return c;
        }

        boolean reducingMagnitude = Math.abs(t) < Math.abs(c);
        if (!reducingMagnitude) {
            return slewRateLimit(c, t, maxAccelRate, dtSec);
        }

        if (c * t < 0.0) {
            double afterDecel = slewRateLimit(c, 0.0, maxDecelRate, dtSec);
            if (afterDecel != 0.0) {
                return afterDecel;
            }
            double decelTime;
            if (Double.isInfinite(maxDecelRate) && maxDecelRate > 0.0) {
                decelTime = 0.0;
            } else if (Double.isFinite(maxDecelRate) && maxDecelRate > 0.0) {
                decelTime = Math.abs(c) / maxDecelRate;
            } else {
                decelTime = dtSec;
            }
            double remainingDt = dtSec - decelTime;
            if (remainingDt > 0.0) {
                return slewRateLimit(0.0, t, maxAccelRate, remainingDt);
            }
            return 0.0;
        }

        return slewRateLimit(c, t, maxDecelRate, dtSec);
    }
}
