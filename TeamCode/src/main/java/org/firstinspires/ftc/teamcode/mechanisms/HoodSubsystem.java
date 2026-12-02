package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;
import com.pedropathing.ivy.commands.Commands;

import org.firstinspires.ftc.teamcode.config.HardwareMapConfig;
import org.firstinspires.ftc.teamcode.control.AngleMath;
import org.firstinspires.ftc.teamcode.utils.HardwareCacheUtil;

import java.util.function.DoubleSupplier;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextServo;
import dev.nextftc.robot.Mechanism;

/**
 * Adjustable launcher hood servo with kinematic arrival estimation and live manual trim.
 *
 * <p>Physical hardware: Control Hub servo port {@link HardwareMapConfig#HOOD_SERVO_PORT}.
 * Lower servo values pitch the hood higher; higher servo values pitch the hood lower.
 */
@Configurable
public class HoodSubsystem implements Mechanism {
    public static double homePosition = 0.44;
    public static double cornerPosition = 0.44;
    public static double minPosition = 0.04;
    public static double maxPosition = 0.65;
    public static double trimStep = 0.02;
    public static double servoFullTravelSec = 0.60;
    public static double arrivalTolerance = 0.015;
    public static boolean continuousBackgroundTracking = true;

    private final NextServo servo = new NextServo(
            RobotController.controlHub(),
            HardwareMapConfig.HOOD_SERVO_PORT,
            0.002
    );

    private double baseTargetPosition = homePosition;
    private double manualTrimOffset = 0.0;
    private double commandedPosition = homePosition;
    private double estimatedPosition = homePosition;
    private long lastPeriodicNs = 0L;

    public HoodSubsystem() {
    }

    @Override
    public void periodic() {
        long now = System.nanoTime();
        double dtSec = (lastPeriodicNs == 0L)
                ? 0.0
                : AngleMath.clamp((now - lastPeriodicNs) * 1e-9, 0.0, 0.2);
        lastPeriodicNs = now;

        if (dtSec > 0.0) {
            double travelSec = Double.isFinite(servoFullTravelSec) ? servoFullTravelSec : 0.60;
            if (travelSec <= 1e-4) {
                estimatedPosition = commandedPosition;
            } else {
                double maxStep = dtSec / travelSec;
                double delta = commandedPosition - estimatedPosition;
                if (Math.abs(delta) <= maxStep) {
                    estimatedPosition = commandedPosition;
                } else {
                    estimatedPosition += Math.copySign(maxStep, delta);
                }
            }
        }
    }

    /**
     * Clears NextFTC servo write cache, enables PWM, zeroes manual trim, and moves to home position.
     */
    public void resetHardware() {
        double home = clampPosition(Double.isFinite(homePosition) ? homePosition : 0.44);
        baseTargetPosition = home;
        manualTrimOffset = 0.0;
        commandedPosition = home;
        estimatedPosition = home;
        lastPeriodicNs = System.nanoTime();

        HardwareCacheUtil.invalidate(servo);
        servo.enable();
        servo.setPosition(commandedPosition);
    }

    /**
     * Sets the un-trimmed base hood target and writes {@code clamp(base + manualTrimOffset)}.
     */
    public void setBaseTarget(double position) {
        if (!Double.isFinite(position)) {
            return;
        }
        baseTargetPosition = clampPosition(position);
        applyCommandedPosition();
    }

    /**
     * Commands a specific final servo position directly while keeping {@code base + trim == position}.
     */
    public void setRawTarget(double position) {
        if (!Double.isFinite(position)) {
            return;
        }
        double clamped = clampPosition(position);
        baseTargetPosition = clamped - manualTrimOffset;
        commandedPosition = clamped;
        servo.setPosition(commandedPosition);
    }

    public Command setPosition(double position) {
        return instant(() -> setBaseTarget(position));
    }

    public Command trackPosition(DoubleSupplier positionSupplier) {
        return Command.build()
                .requiring(this)
                .setStart(() -> {
                    if (positionSupplier != null) {
                        setBaseTarget(positionSupplier.getAsDouble());
                    }
                })
                .setExecute(() -> {
                    if (positionSupplier != null) {
                        setBaseTarget(positionSupplier.getAsDouble());
                    }
                });
    }

    /**
     * Adjusts manual trim upward (decreases servo position) without interrupting active hood commands.
     */
    public Command trimUp() {
        return Commands.instant(() -> adjustTrim(-safeTrimStep()));
    }

    /**
     * Adjusts manual trim downward (increases servo position) without interrupting active hood commands.
     */
    public Command trimDown() {
        return Commands.instant(() -> adjustTrim(safeTrimStep()));
    }

    /**
     * Zeroes manual trim and immediately re-applies the base target without interrupting active commands.
     */
    public Command resetTrim() {
        return Commands.instant(() -> {
            manualTrimOffset = 0.0;
            applyCommandedPosition();
        });
    }

    public double getCommandedPosition() {
        return commandedPosition;
    }

    public double getBaseTargetPosition() {
        return baseTargetPosition;
    }

    public double getManualTrimOffset() {
        return manualTrimOffset;
    }

    public double getEstimatedPosition() {
        return estimatedPosition;
    }

    public boolean isAtTarget() {
        double tol = Double.isFinite(arrivalTolerance) ? Math.max(0.0, arrivalTolerance) : 0.015;
        return Math.abs(commandedPosition - estimatedPosition) <= tol;
    }

    private void adjustTrim(double delta) {
        double lo = effectiveMin();
        double hi = effectiveMax();
        double desired = AngleMath.clamp(baseTargetPosition + manualTrimOffset + delta, lo, hi);
        manualTrimOffset = desired - baseTargetPosition;
        commandedPosition = desired;
        servo.setPosition(commandedPosition);
    }

    private void applyCommandedPosition() {
        commandedPosition = clampPosition(baseTargetPosition + manualTrimOffset);
        servo.setPosition(commandedPosition);
    }

    private double clampPosition(double value) {
        double safe = Double.isFinite(value) ? value : 0.44;
        return AngleMath.clamp(safe, effectiveMin(), effectiveMax());
    }

    private static double effectiveMin() {
        double lo = Double.isFinite(minPosition) ? AngleMath.clamp(minPosition, 0.0, 1.0) : 0.04;
        double hi = Double.isFinite(maxPosition) ? AngleMath.clamp(maxPosition, 0.0, 1.0) : 0.65;
        return Math.min(lo, hi);
    }

    private static double effectiveMax() {
        double lo = Double.isFinite(minPosition) ? AngleMath.clamp(minPosition, 0.0, 1.0) : 0.04;
        double hi = Double.isFinite(maxPosition) ? AngleMath.clamp(maxPosition, 0.0, 1.0) : 0.65;
        return Math.max(lo, hi);
    }

    private static double safeTrimStep() {
        return Double.isFinite(trimStep) ? Math.abs(trimStep) : 0.02;
    }
}
