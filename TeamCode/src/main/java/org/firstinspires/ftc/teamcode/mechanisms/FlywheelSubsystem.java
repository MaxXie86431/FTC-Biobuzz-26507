package org.firstinspires.ftc.teamcode.mechanisms;

import static dev.nextftc.units.Units.Amperes;
import static dev.nextftc.units.Units.Degrees;
import static dev.nextftc.units.Units.RotationsPerMinute;
import static dev.nextftc.units.Units.Volts;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;
import com.pedropathing.ivy.commands.Commands;

import org.firstinspires.ftc.teamcode.config.HardwareMapConfig;
import org.firstinspires.ftc.teamcode.control.AngleMath;
import org.firstinspires.ftc.teamcode.control.FlywheelController;
import org.firstinspires.ftc.teamcode.control.VoltageCompensator;
import org.firstinspires.ftc.teamcode.utils.HardwareCacheUtil;

import java.util.function.DoubleSupplier;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.robot.Mechanism;

/**
 * Dual-motor flywheel shooter subsystem driven by {@link FlywheelController}.
 *
 * <p>Physical hardware: Expansion Hub motor ports {@link HardwareMapConfig#FLYWHEEL_PRIMARY_PORT}
 * and {@link HardwareMapConfig#FLYWHEEL_SECONDARY_PORT}, both {@link NextMotor.Direction#REVERSE}
 * and {@link NextMotor.ZeroPowerBehavior#FLOAT}.
 */
@Configurable
public class FlywheelSubsystem implements Mechanism {
    public static double manualRpm = 2700.0;
    public static double cornerRpm = 2800.0;
    public static double idleRpm = 0.0;
    public static double rpmPadding = 0.0;
    public static double rpmPaddingStep = 10.0;
    public static double openLoopPower = 0.70;
    public static double powerStep = 0.01;
    public static double ejectPower = 0.55;

    public enum Mode {
        STOPPED,
        CLOSED_LOOP_RPM,
        OPEN_LOOP_VOLTAGE,
        EJECT_REVERSE
    }

    private final NextMotor primaryMotor = new NextMotor(
            RobotController.expansionHub(),
            HardwareMapConfig.FLYWHEEL_PRIMARY_PORT,
            Degrees.of(HardwareMapConfig.FLYWHEEL_DEGREES_PER_TICK),
            0.002
    );

    private final NextMotor secondaryMotor = new NextMotor(
            RobotController.expansionHub(),
            HardwareMapConfig.FLYWHEEL_SECONDARY_PORT,
            Degrees.of(HardwareMapConfig.FLYWHEEL_DEGREES_PER_TICK),
            0.002
    );

    private final FlywheelController controller = new FlywheelController();
    private final VoltageCompensator hubVoltageComp = new VoltageCompensator();

    private Mode mode = Mode.STOPPED;
    private double targetRpm = 0.0;
    private double requestedOpenLoopPower = 0.0;
    private FlywheelController.Output lastOutput = null;

    private static final long VOLTAGE_SAMPLE_PERIOD_NS = 100_000_000L; // 10 Hz non-bulk read throttle
    private static final long CURRENT_SAMPLE_PERIOD_NS = 100_000_000L; // 10 Hz telemetry current read

    private double lastHubVoltage = HardwareMapConfig.NOMINAL_VOLTAGE;
    private double lastDuty1 = 0.0;
    private double lastDuty2 = 0.0;
    private double lastPrimaryCurrentAmps = 0.0;
    private double lastSecondaryCurrentAmps = 0.0;
    private long lastPeriodicNs = 0L;
    private long lastVoltageReadNs = 0L;
    private long lastCurrentReadNs = 0L;

    public FlywheelSubsystem() {
        primaryMotor.setDirection(NextMotor.Direction.REVERSE);
        primaryMotor.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
        secondaryMotor.setDirection(NextMotor.Direction.REVERSE);
        secondaryMotor.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
    }

    @Override
    public void periodic() {
        long now = System.nanoTime();
        double dtSec = (lastPeriodicNs == 0L)
                ? 0.02
                : AngleMath.clamp((now - lastPeriodicNs) * 1e-9, 1e-4, 0.2);
        lastPeriodicNs = now;

        // Rate-limit non-bulk Expansion Hub voltage & current reads to keep control loop >150 Hz.
        if (lastVoltageReadNs == 0L || (now - lastVoltageReadNs) >= VOLTAGE_SAMPLE_PERIOD_NS) {
            lastVoltageReadNs = now;
            double rawHubVolts = readExpansionHubVoltage();
            hubVoltageComp.update(rawHubVolts);
            lastHubVoltage = hubVoltageComp.getFilteredVoltage();
        }

        double rpm1 = readMotorRpm(primaryMotor);
        double rpm2 = readMotorRpm(secondaryMotor);

        if (mode == Mode.STOPPED) {
            lastPrimaryCurrentAmps = 0.0;
            lastSecondaryCurrentAmps = 0.0;
        } else if (lastCurrentReadNs == 0L || (now - lastCurrentReadNs) >= CURRENT_SAMPLE_PERIOD_NS) {
            lastCurrentReadNs = now;
            lastPrimaryCurrentAmps = readMotorCurrentAmps(primaryMotor);
            lastSecondaryCurrentAmps = readMotorCurrentAmps(secondaryMotor);
        }

        switch (mode) {
            case CLOSED_LOOP_RPM: {
                double safeTarget = Double.isFinite(targetRpm) ? Math.max(0.0, targetRpm) : 0.0;
                lastOutput = controller.update(safeTarget, rpm1, rpm2, lastHubVoltage, dtSec);
                double d1 = safeClamp(lastOutput != null ? lastOutput.duty1 : 0.0, 0.0, 1.0);
                double d2 = safeClamp(lastOutput != null ? lastOutput.duty2 : 0.0, 0.0, 1.0);
                applyDuties(d1, d2);
                break;
            }
            case OPEN_LOOP_VOLTAGE: {
                // Keep filtered RPM telemetry live while running open-loop voltage mode.
                lastOutput = controller.update(0.0, rpm1, rpm2, lastHubVoltage, dtSec);
                double safePower = safeClamp(requestedOpenLoopPower, 0.0, 1.0);
                double requestedVolts = safePower * HardwareMapConfig.NOMINAL_VOLTAGE;
                double duty = safeClamp(hubVoltageComp.voltageToDutyCycle(requestedVolts), 0.0, 1.0);
                applyDuties(duty, duty);
                break;
            }
            case EJECT_REVERSE: {
                // Keep filtered RPM telemetry live while reversing to clear a jam.
                lastOutput = controller.update(0.0, rpm1, rpm2, lastHubVoltage, dtSec);
                double safeEject = safeClamp(Math.abs(ejectPower), 0.0, 1.0);
                double requestedVolts = safeEject * HardwareMapConfig.NOMINAL_VOLTAGE;
                double duty = -safeClamp(hubVoltageComp.voltageToDutyCycle(requestedVolts), 0.0, 1.0);
                applyDuties(duty, duty);
                break;
            }
            case STOPPED:
            default: {
                lastOutput = controller.update(0.0, rpm1, rpm2, lastHubVoltage, dtSec);
                applyDuties(0.0, 0.0);
                break;
            }
        }
    }

    /**
     * Resets controllers, shot counter, voltage filter, and NextFTC motor caches, stopping both motors.
     */
    public void resetHardware() {
        mode = Mode.STOPPED;
        targetRpm = 0.0;
        requestedOpenLoopPower = 0.0;
        lastOutput = null;
        lastHubVoltage = HardwareMapConfig.NOMINAL_VOLTAGE;
        lastDuty1 = 0.0;
        lastDuty2 = 0.0;
        lastPrimaryCurrentAmps = 0.0;
        lastSecondaryCurrentAmps = 0.0;
        lastPeriodicNs = 0L;
        lastVoltageReadNs = 0L;
        lastCurrentReadNs = 0L;

        controller.reset();
        controller.resetShotCount();
        hubVoltageComp.reset();
        refreshHubVoltage();

        HardwareCacheUtil.invalidate(primaryMotor);
        HardwareCacheUtil.invalidate(secondaryMotor);
        primaryMotor.setDirection(NextMotor.Direction.REVERSE);
        primaryMotor.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
        secondaryMotor.setDirection(NextMotor.Direction.REVERSE);
        secondaryMotor.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
        primaryMotor.setThrottle(0.0);
        secondaryMotor.setThrottle(0.0);
        flushMotorsSafe();
    }

    public void setTargetRpm(double rpm) {
        if (!Double.isFinite(rpm) || rpm <= 0.0) {
            stopImmediate();
            return;
        }
        mode = Mode.CLOSED_LOOP_RPM;
        targetRpm = rpm;
        requestedOpenLoopPower = 0.0;
    }

    public void setOpenLoopPower(double power) {
        double safePower = safeClamp(power, 0.0, 1.0);
        if (safePower <= 1e-6) {
            stopImmediate();
            return;
        }
        mode = Mode.OPEN_LOOP_VOLTAGE;
        targetRpm = 0.0;
        requestedOpenLoopPower = safePower;
        double duty = safeClamp(
                hubVoltageComp.voltageToDutyCycle(safePower * HardwareMapConfig.NOMINAL_VOLTAGE),
                0.0,
                1.0
        );
        applyDuties(duty, duty);
    }

    public void setEjectReverse() {
        mode = Mode.EJECT_REVERSE;
        targetRpm = 0.0;
        requestedOpenLoopPower = 0.0;
        double safeEject = safeClamp(Math.abs(ejectPower), 0.0, 1.0);
        double duty = -safeClamp(
                hubVoltageComp.voltageToDutyCycle(safeEject * HardwareMapConfig.NOMINAL_VOLTAGE),
                0.0,
                1.0
        );
        applyDuties(duty, duty);
    }

    /**
     * Transitions to {@link #idleRpm} if greater than 50 RPM, otherwise stops both motors immediately.
     */
    public void returnToIdle() {
        if (Double.isFinite(idleRpm) && idleRpm > 50.0) {
            setTargetRpm(idleRpm);
        } else {
            stopImmediate();
        }
    }

    /**
     * Unconditionally stops both flywheel motors regardless of {@link #idleRpm}.
     */
    public void stopImmediate() {
        mode = Mode.STOPPED;
        targetRpm = 0.0;
        requestedOpenLoopPower = 0.0;
        applyDuties(0.0, 0.0);
        flushMotorsSafe();
    }

    public Command holdRpm(DoubleSupplier rpmSupplier) {
        return Command.build()
                .requiring(this)
                .setStart(() -> {
                    if (rpmSupplier != null) {
                        setTargetRpm(rpmSupplier.getAsDouble());
                    }
                })
                .setExecute(() -> {
                    if (rpmSupplier != null) {
                        setTargetRpm(rpmSupplier.getAsDouble());
                    }
                })
                .setEnd(condition -> returnToIdle());
    }

    public Command rollOut() {
        return Command.build()
                .requiring(this)
                .setStart(() -> setOpenLoopPower(openLoopPower))
                .setExecute(() -> setOpenLoopPower(openLoopPower))
                .setEnd(condition -> stopImmediate());
    }

    public Command rollIn() {
        return Command.build()
                .requiring(this)
                .setStart(this::setEjectReverse)
                .setExecute(this::setEjectReverse)
                .setEnd(condition -> stopImmediate());
    }

    public Command stop() {
        return instant(this::stopImmediate);
    }

    /**
     * Increments {@link #rpmPadding} without requiring the flywheel subsystem so drivers can
     * trim RPM live while spinning or shooting.
     */
    public Command increasePadding() {
        return Commands.instant(() -> {
            double step = Double.isFinite(rpmPaddingStep) ? Math.abs(rpmPaddingStep) : 10.0;
            double current = Double.isFinite(rpmPadding) ? rpmPadding : 0.0;
            rpmPadding = AngleMath.clamp(current + step, -1500.0, 1500.0);
        });
    }

    /**
     * Decrements {@link #rpmPadding} without requiring the flywheel subsystem.
     */
    public Command decreasePadding() {
        return Commands.instant(() -> {
            double step = Double.isFinite(rpmPaddingStep) ? Math.abs(rpmPaddingStep) : 10.0;
            double current = Double.isFinite(rpmPadding) ? rpmPadding : 0.0;
            rpmPadding = AngleMath.clamp(current - step, -1500.0, 1500.0);
        });
    }

    /**
     * Increments {@link #openLoopPower} without requiring the flywheel subsystem.
     */
    public Command increasePower() {
        return Commands.instant(() -> {
            double step = Double.isFinite(powerStep) ? Math.abs(powerStep) : 0.01;
            double current = Double.isFinite(openLoopPower) ? openLoopPower : 0.70;
            openLoopPower = AngleMath.clamp(current + step, 0.0, 1.0);
        });
    }

    /**
     * Decrements {@link #openLoopPower} without requiring the flywheel subsystem.
     */
    public Command decreasePower() {
        return Commands.instant(() -> {
            double step = Double.isFinite(powerStep) ? Math.abs(powerStep) : 0.01;
            double current = Double.isFinite(openLoopPower) ? openLoopPower : 0.70;
            openLoopPower = AngleMath.clamp(current - step, 0.0, 1.0);
        });
    }

    public Mode getMode() {
        return mode;
    }

    public double getPrimaryRpm() {
        return lastOutput != null ? lastOutput.filteredRpm1 : 0.0;
    }

    public double getSecondaryRpm() {
        return lastOutput != null ? lastOutput.filteredRpm2 : 0.0;
    }

    public double getAverageRpm() {
        return lastOutput != null ? lastOutput.averageRpm : 0.0;
    }

    public double getTargetRpm() {
        return targetRpm;
    }

    public double getErrorRpm() {
        return lastOutput != null ? lastOutput.errorRpm : 0.0;
    }

    public double getHubVoltage() {
        if (lastPeriodicNs == 0L || (System.nanoTime() - lastPeriodicNs) > 100_000_000L) {
            refreshHubVoltage();
        }
        return lastHubVoltage;
    }

    public double getPower() {
        return 0.5 * (lastDuty1 + lastDuty2);
    }

    public double getEstimatedVoltage() {
        return getPower() * lastHubVoltage;
    }

    public boolean isAtSpeed() {
        return mode == Mode.CLOSED_LOOP_RPM && lastOutput != null && lastOutput.atSpeed;
    }

    public boolean isReadyToFeed() {
        return mode == Mode.CLOSED_LOOP_RPM && lastOutput != null && lastOutput.readyToFeed;
    }

    public boolean hasEncoderFault() {
        return lastOutput != null && lastOutput.encoderFaultDetected;
    }

    public int getShotsDetected() {
        return controller.getShotsDetected();
    }

    public void resetShotCount() {
        controller.resetShotCount();
    }

    public FlywheelController.Output getLastOutput() {
        return lastOutput;
    }

    public double getTotalCurrentAmps() {
        return lastPrimaryCurrentAmps + lastSecondaryCurrentAmps;
    }

    private void applyDuties(double duty1, double duty2) {
        double safe1 = safeClamp(duty1, -1.0, 1.0);
        double safe2 = safeClamp(duty2, -1.0, 1.0);
        lastDuty1 = safe1;
        lastDuty2 = safe2;
        primaryMotor.setThrottle(safe1);
        secondaryMotor.setThrottle(safe2);
    }

    private void refreshHubVoltage() {
        double rawHubVolts = readExpansionHubVoltage();
        hubVoltageComp.update(rawHubVolts);
        lastHubVoltage = hubVoltageComp.getFilteredVoltage();
    }

    private void flushMotorsSafe() {
        try {
            primaryMotor.update();
            secondaryMotor.update();
        } catch (RuntimeException ignored) {
            // Hardware map may be unavailable outside an active OpMode.
        }
    }

    private double readExpansionHubVoltage() {
        try {
            double volts = RobotController.expansionHub().getInputVoltage().into(Volts);
            if (Double.isFinite(volts) && volts > 1.0) {
                return volts;
            }
        } catch (RuntimeException ignored) {
            // Fall through to last valid voltage.
        }
        return lastHubVoltage;
    }

    private static double readMotorRpm(NextMotor motor) {
        try {
            double rpm = motor.getEncoderVelocity().into(RotationsPerMinute);
            return Double.isFinite(rpm) ? rpm : 0.0;
        } catch (RuntimeException ignored) {
            return 0.0;
        }
    }

    private static double readMotorCurrentAmps(NextMotor motor) {
        try {
            double amps = motor.getCurrent().into(Amperes);
            return Double.isFinite(amps) ? Math.abs(amps) : 0.0;
        } catch (RuntimeException ignored) {
            return 0.0;
        }
    }

    private static double safeClamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return AngleMath.clamp(value, min, max);
    }
}
