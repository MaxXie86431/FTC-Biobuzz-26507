package org.firstinspires.ftc.teamcode.control;

import com.bylazar.configurables.annotations.Configurable;

import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.config.FieldGeometry;

/**
 * Shoot-on-the-Move (SOTM) ballistic solver using Fritsch-Carlson Monotone Cubic Hermite
 * Spline (PCHIP) interpolation over BioBuzz's empirically measured lookup tables.
 *
 * <p>Calibration note: across the measured 30.3–54.9 in shooting curve, the raw 47.3 in hood
 * reading ({@code 0.48}) had a single non-monotonic outlier spike relative to neighboring
 * points ({@code 44.7" -> 0.29}, {@code 50.3" -> 0.44}); it has been smoothed to {@code 0.37}
 * to preserve strict monotonicity and eliminate mid-range hood hunting.
 */
@Configurable
public class BallisticsSolver {
    private static final int MAX_SOTM_ITERATIONS = 20;

    // Empirical lookup curve across 30.3–54.9 in (47.3" hood smoothed from 0.48 spike to 0.37)
    public static double[] lutDistancesIn = {30.3, 33.9, 35.9, 39.9, 42.8, 44.7, 47.3, 50.3, 54.9};
    public static double[] lutHoodPositions = {0.06, 0.10, 0.14, 0.20, 0.26, 0.29, 0.37, 0.44, 0.50};
    public static double[] lutTargetRpms = {2700.0, 2700.0, 2700.0, 2700.0, 2700.0, 2700.0, 2700.0, 2700.0, 2700.0};
    public static double[] lutTimeOfFlightSec = {0.36, 0.40, 0.42, 0.46, 0.49, 0.52, 0.55, 0.58, 0.63};

    public static double sotmVelocityScale = 1.0;
    public static int sotmIterations = 3;
    public static double minEffectiveDistanceIn = 18.0;
    public static double maxEffectiveDistanceIn = 78.0;
    public static double minHoodPos = 0.04;
    public static double maxHoodPos = 0.65;
    public static double defaultCornerRpm = 2800.0;
    public static double defaultCornerHood = 0.44;

    /**
     * Immutable ballistic solution for a single solver cycle.
     */
    public static final class ShotSolution {
        public final FieldGeometry.GoalPoint goal;
        public final double rawDistanceIn;
        public final double effectiveDistanceIn;
        public final double hoodPosition;
        public final double targetRpm;
        public final double timeOfFlightSec;
        public final double aimHeadingRad;
        public final double leadAngleRad;
        public final boolean inRange;

        public ShotSolution(
                FieldGeometry.GoalPoint goal,
                double rawDistanceIn,
                double effectiveDistanceIn,
                double hoodPosition,
                double targetRpm,
                double timeOfFlightSec,
                double aimHeadingRad,
                double leadAngleRad,
                boolean inRange) {
            this.goal = goal;
            this.rawDistanceIn = rawDistanceIn;
            this.effectiveDistanceIn = effectiveDistanceIn;
            this.hoodPosition = hoodPosition;
            this.targetRpm = targetRpm;
            this.timeOfFlightSec = timeOfFlightSec;
            this.aimHeadingRad = aimHeadingRad;
            this.leadAngleRad = leadAngleRad;
            this.inRange = inRange;
        }
    }

    private FieldGeometry.GoalPoint lastGoal = null;

    public BallisticsSolver() {}

    /**
     * Evaluates a Fritsch-Carlson Monotone Cubic Hermite Spline (PCHIP) at {@code x} with zero
     * overshoot and zero heap allocations per call. Clamps smoothly at table boundaries.
     */
    public static double pchipInterpolate(double[] xs, double[] ys, double x) {
        if (xs == null || ys == null) {
            return 0.0;
        }
        int n = Math.min(xs.length, ys.length);
        if (n == 0) {
            return 0.0;
        }
        if (n == 1 || !Double.isFinite(x)) {
            return AngleMath.sanitize(ys[0], 0.0);
        }
        if (x <= xs[0]) {
            return AngleMath.sanitize(ys[0], 0.0);
        }
        if (x >= xs[n - 1]) {
            return AngleMath.sanitize(ys[n - 1], 0.0);
        }

        // Linear interpolation when only two knots exist.
        if (n == 2) {
            double h = xs[1] - xs[0];
            if (!Double.isFinite(h) || h <= 0.0) {
                return AngleMath.sanitize(ys[0], 0.0);
            }
            double t = AngleMath.clamp((x - xs[0]) / h, 0.0, 1.0);
            return AngleMath.sanitize(ys[0] + t * (ys[1] - ys[0]), ys[0]);
        }

        // Locate interval [xs[i], xs[i + 1]] containing x.
        int i = 0;
        while (i < n - 2 && x > xs[i + 1]) {
            i++;
        }

        double h = xs[i + 1] - xs[i];
        if (!Double.isFinite(h) || h <= 0.0) {
            return AngleMath.sanitize(ys[i], 0.0);
        }

        double y0 = AngleMath.sanitize(ys[i], 0.0);
        double y1 = AngleMath.sanitize(ys[i + 1], y0);
        double d0 = computePchipSlope(xs, ys, n, i);
        double d1 = computePchipSlope(xs, ys, n, i + 1);

        double t = AngleMath.clamp((x - xs[i]) / h, 0.0, 1.0);
        double t2 = t * t;
        double t3 = t2 * t;

        double h00 = 2.0 * t3 - 3.0 * t2 + 1.0;
        double h10 = t3 - 2.0 * t2 + t;
        double h01 = -2.0 * t3 + 3.0 * t2;
        double h11 = t3 - t2;

        double result = h00 * y0 + h10 * h * d0 + h01 * y1 + h11 * h * d1;
        return AngleMath.sanitize(result, y0);
    }

    /**
     * Computes the shape-preserving PCHIP derivative at knot {@code k} using Brodlie's weighted
     * harmonic mean for interior knots and non-centered clamped slopes at endpoints.
     */
    private static double computePchipSlope(double[] xs, double[] ys, int n, int k) {
        if (k == 0) {
            double h0 = xs[1] - xs[0];
            double h1 = xs[2] - xs[1];
            if (!Double.isFinite(h0) || h0 <= 0.0 || !Double.isFinite(h1) || h1 <= 0.0) {
                return 0.0;
            }
            double delta0 = secantSlope(xs, ys, 0);
            double delta1 = secantSlope(xs, ys, 1);
            double d = ((2.0 * h0 + h1) * delta0 - h0 * delta1) / (h0 + h1);
            return clampEndpointSlope(d, delta0);
        }

        if (k == n - 1) {
            double hLast = xs[n - 1] - xs[n - 2];
            double hPrev = xs[n - 2] - xs[n - 3];
            if (!Double.isFinite(hLast) || hLast <= 0.0 || !Double.isFinite(hPrev) || hPrev <= 0.0) {
                return 0.0;
            }
            double deltaLast = secantSlope(xs, ys, n - 2);
            double deltaPrev = secantSlope(xs, ys, n - 3);
            double d = ((2.0 * hLast + hPrev) * deltaLast - hLast * deltaPrev) / (hLast + hPrev);
            return clampEndpointSlope(d, deltaLast);
        }

        // Interior knot 1 <= k <= n - 2
        double hPrev = xs[k] - xs[k - 1];
        double hNext = xs[k + 1] - xs[k];
        if (!Double.isFinite(hPrev) || hPrev <= 0.0 || !Double.isFinite(hNext) || hNext <= 0.0) {
            return 0.0;
        }
        double deltaPrev = secantSlope(xs, ys, k - 1);
        double deltaNext = secantSlope(xs, ys, k);

        // Zero slope at local extrema or flat segments guarantees monotonicity (no overshoot).
        if (deltaPrev == 0.0 || deltaNext == 0.0 || (deltaPrev > 0.0) != (deltaNext > 0.0)) {
            return 0.0;
        }

        double w1 = 2.0 * hNext + hPrev;
        double w2 = hNext + 2.0 * hPrev;
        double denom = (w1 / deltaPrev) + (w2 / deltaNext);
        if (!Double.isFinite(denom) || denom == 0.0) {
            return 0.0;
        }
        return AngleMath.sanitize((w1 + w2) / denom, 0.0);
    }

    private static double secantSlope(double[] xs, double[] ys, int idx) {
        double h = xs[idx + 1] - xs[idx];
        if (!Double.isFinite(h) || h <= 0.0) {
            return 0.0;
        }
        double dy = ys[idx + 1] - ys[idx];
        if (!Double.isFinite(dy)) {
            return 0.0;
        }
        return AngleMath.sanitize(dy / h, 0.0);
    }

    private static double clampEndpointSlope(double slope, double adjacentSecant) {
        if (!Double.isFinite(slope) || !Double.isFinite(adjacentSecant)) {
            return 0.0;
        }
        if (adjacentSecant == 0.0 || slope * adjacentSecant <= 0.0) {
            return 0.0;
        }
        double maxSlope = 3.0 * Math.abs(adjacentSecant);
        if (Math.abs(slope) > maxSlope) {
            return Math.copySign(maxSlope, adjacentSecant);
        }
        return slope;
    }

    /**
     * Solves a full Shoot-on-the-Move (SOTM) shot for the robot's current pose and field-centric
     * velocity, selecting the alliance goal with hysteresis and applying optional RPM/hood trims.
     */
    public ShotSolution solve(
            double robotX,
            double robotY,
            double robotVxIps,
            double robotVyIps,
            Alliance alliance,
            double rpmTrim,
            double hoodTrim) {
        double rx = AngleMath.sanitize(robotX, FieldGeometry.SYMMETRY_CENTER_IN);
        double ry = AngleMath.sanitize(robotY, FieldGeometry.NEAR_GOAL_Y);
        double vx = AngleMath.sanitize(robotVxIps, 0.0);
        double vy = AngleMath.sanitize(robotVyIps, 0.0);
        double rTrim = AngleMath.sanitize(rpmTrim, 0.0);
        double hTrim = AngleMath.sanitize(hoodTrim, 0.0);
        Alliance resolvedAlliance = alliance != null ? alliance : Alliance.RED;

        FieldGeometry.GoalPoint goal = FieldGeometry.selectGoal(rx, ry, resolvedAlliance, lastGoal);
        lastGoal = goal;

        double rawDist = FieldGeometry.distance(rx, ry, goal.x, goal.y);
        double staticAim = FieldGeometry.shooterAimHeadingToPoint(rx, ry, goal.x, goal.y);

        double velScale = AngleMath.sanitize(sotmVelocityScale, 1.0);
        int iterations = Math.max(0, Math.min(sotmIterations, MAX_SOTM_ITERATIONS));

        double effDist = rawDist;
        double virtX = goal.x;
        double virtY = goal.y;

        for (int iter = 0; iter < iterations; iter++) {
            double iterTof = Math.max(0.0, pchipInterpolate(lutDistancesIn, lutTimeOfFlightSec, effDist));
            virtX = goal.x - velScale * vx * iterTof;
            virtY = goal.y - velScale * vy * iterTof;
            effDist = FieldGeometry.distance(rx, ry, virtX, virtY);
        }

        double tof = Math.max(0.0, pchipInterpolate(lutDistancesIn, lutTimeOfFlightSec, effDist));
        double minH = AngleMath.sanitize(minHoodPos, 0.04);
        double maxH = AngleMath.sanitize(maxHoodPos, 0.65);
        double hood = AngleMath.clamp(
                pchipInterpolate(lutDistancesIn, lutHoodPositions, effDist) + hTrim,
                minH,
                maxH);
        double rpm = Math.max(0.0, pchipInterpolate(lutDistancesIn, lutTargetRpms, effDist) + rTrim);

        double aimHeading = FieldGeometry.shooterAimHeadingToPoint(rx, ry, virtX, virtY);
        double leadAngle = AngleMath.shortestAngleErrorRadians(aimHeading, staticAim);

        double minRange = AngleMath.sanitize(minEffectiveDistanceIn, 18.0);
        double maxRange = AngleMath.sanitize(maxEffectiveDistanceIn, 78.0);
        boolean inRange = effDist >= minRange && effDist <= maxRange;

        return new ShotSolution(
                goal,
                rawDist,
                effDist,
                hood,
                rpm,
                tof,
                aimHeading,
                leadAngle,
                inRange);
    }

    /**
     * Evaluates static ballistic parameters for a known shot distance without velocity lead.
     */
    public ShotSolution solveStatic(double distanceIn, double rpmTrim, double hoodTrim) {
        double dist = Math.max(0.0, AngleMath.sanitize(distanceIn, 0.0));
        double rTrim = AngleMath.sanitize(rpmTrim, 0.0);
        double hTrim = AngleMath.sanitize(hoodTrim, 0.0);

        double tof = Math.max(0.0, pchipInterpolate(lutDistancesIn, lutTimeOfFlightSec, dist));
        double minH = AngleMath.sanitize(minHoodPos, 0.04);
        double maxH = AngleMath.sanitize(maxHoodPos, 0.65);
        double hood = AngleMath.clamp(
                pchipInterpolate(lutDistancesIn, lutHoodPositions, dist) + hTrim,
                minH,
                maxH);
        double rpm = Math.max(0.0, pchipInterpolate(lutDistancesIn, lutTargetRpms, dist) + rTrim);

        double minRange = AngleMath.sanitize(minEffectiveDistanceIn, 18.0);
        double maxRange = AngleMath.sanitize(maxEffectiveDistanceIn, 78.0);
        boolean inRange = dist >= minRange && dist <= maxRange;

        return new ShotSolution(
                null,
                dist,
                dist,
                hood,
                rpm,
                tof,
                0.0,
                0.0,
                inRange);
    }

    /**
     * Clears hysteresis state so the next {@link #solve} call selects purely by current position.
     */
    public void resetGoalSelection() {
        lastGoal = null;
    }
}
