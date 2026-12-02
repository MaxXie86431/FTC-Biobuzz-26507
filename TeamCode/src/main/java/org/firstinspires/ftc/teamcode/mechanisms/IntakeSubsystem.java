package org.firstinspires.ftc.teamcode.mechanisms;

import static dev.nextftc.units.Units.Amperes;
import static dev.nextftc.units.Units.Degrees;
import static dev.nextftc.units.Units.Volts;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;

import org.firstinspires.ftc.teamcode.config.HardwareMapConfig;
import org.firstinspires.ftc.teamcode.control.AngleMath;
import org.firstinspires.ftc.teamcode.control.VoltageCompensator;
import org.firstinspires.ftc.teamcode.utils.HardwareCacheUtil;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.robot.Mechanism;

/**
 * Intake roller subsystem with live voltage compensation and debounced current-based jam detection.
 *
 * <p>Physical hardware: Control Hub motor port {@link HardwareMapConfig#INTAKE_PORT}.
 */
@Configurable
public class IntakeSubsystem implements Mechanism {
    public static double intakeThrottle = 0.60;
    public static double outtakeThrottle = -0.30;
    public static boolean voltageCompensated = true;
    public static double jamCurrentAmps = 7.5;
    public static double jamDebounceSec = 0.35;

    private enum Mode {
        STOPPED,
        INWARD,
        OUTWARD
    }

    private final NextMotor motor = new NextMotor(
            RobotController.controlHub(),
            HardwareMapConfig.INTAKE_PORT,
            Degrees.of(1.0),
            0.005
    );

    private final VoltageCompensator voltageCompensator = new VoltageCompensator();

    private static final long VOLTAGE_SAMPLE_PERIOD_NS = 100_000_000L; // 10 Hz
    private static final long CURRENT_SAMPLE_PERIOD_NS = 50_000_000L;  // 20 Hz (7 samples per 350ms debounce)

    private Mode mode = Mode.STOPPED;
    private double lastCurrentAmps = 0.0;
    private double jamTimerSec = 0.0;
    private boolean jammed = false;
    private long lastPeriodicNs = 0L;
    private long lastVoltageReadNs = 0L;
    private long lastCurrentReadNs = 0L;

    public IntakeSubsystem() {
        motor.setDirection(NextMotor.Direction.FORWARD);
        motor.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
    }

    @Override
    public void periodic() {
        long now = System.nanoTime();
        double dtSec = (lastPeriodicNs == 0L)
                ? 0.0
                : AngleMath.clamp((now - lastPeriodicNs) * 1e-9, 0.0, 0.2);
        lastPeriodicNs = now;

        if (mode != Mode.STOPPED) {
            if (lastVoltageReadNs == 0L || (now - lastVoltageReadNs) >= VOLTAGE_SAMPLE_PERIOD_NS) {
                lastVoltageReadNs = now;
                updateVoltageEstimate();
            }
            if (lastCurrentReadNs == 0L || (now - lastCurrentReadNs) >= CURRENT_SAMPLE_PERIOD_NS) {
                lastCurrentReadNs = now;
                lastCurrentAmps = readMotorCurrentAmps();
            }
        } else {
            lastCurrentAmps = 0.0;
        }

        double applied = computeAppliedThrottle();
        motor.setThrottle(applied);

        double jamLimit = Double.isFinite(jamCurrentAmps) ? jamCurrentAmps : 7.5;
        double debounce = Double.isFinite(jamDebounceSec) ? Math.max(0.0, jamDebounceSec) : 0.35;
        if (mode != Mode.STOPPED && Math.abs(applied) > 1e-4 && jamLimit > 0.0 && lastCurrentAmps >= jamLimit) {
            jamTimerSec += dtSec;
            if (jamTimerSec >= debounce) {
                jammed = true;
            }
        } else {
            jamTimerSec = 0.0;
            jammed = false;
        }
    }

    /**
     * Resets software state, invalidates NextFTC output cache, and commands zero throttle.
     */
    public void resetHardware() {
        mode = Mode.STOPPED;
        lastCurrentAmps = 0.0;
        jamTimerSec = 0.0;
        jammed = false;
        lastPeriodicNs = System.nanoTime();
        lastVoltageReadNs = 0L;
        lastCurrentReadNs = 0L;
        voltageCompensator.reset();

        HardwareCacheUtil.invalidate(motor);
        motor.setDirection(NextMotor.Direction.FORWARD);
        motor.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
        motor.setThrottle(0.0);
        flushMotorSafe();
    }

    public void setInward() {
        mode = Mode.INWARD;
        motor.setThrottle(computeAppliedThrottle());
    }

    public void setOutward() {
        mode = Mode.OUTWARD;
        motor.setThrottle(computeAppliedThrottle());
    }

    public void stopImmediate() {
        mode = Mode.STOPPED;
        jamTimerSec = 0.0;
        jammed = false;
        motor.setThrottle(0.0);
        flushMotorSafe();
    }

    public Command inward() {
        return Command.build()
                .requiring(this)
                .setStart(this::setInward)
                .setExecute(this::setInward)
                .setEnd(condition -> stopImmediate());
    }

    public Command outward() {
        return Command.build()
                .requiring(this)
                .setStart(this::setOutward)
                .setExecute(this::setOutward)
                .setEnd(condition -> stopImmediate());
    }

    public Command stop() {
        return instant(this::stopImmediate);
    }

    public boolean isJammed() {
        return jammed;
    }

    public double getCurrentAmps() {
        return lastCurrentAmps;
    }

    private double computeAppliedThrottle() {
        double nominal;
        switch (mode) {
            case INWARD:
                nominal = Double.isFinite(intakeThrottle) ? intakeThrottle : 0.60;
                break;
            case OUTWARD:
                nominal = Double.isFinite(outtakeThrottle) ? outtakeThrottle : -0.30;
                break;
            case STOPPED:
            default:
                return 0.0;
        }

        double command = voltageCompensated
                ? voltageCompensator.compensateThrottle(nominal)
                : nominal;
        return safeClampThrottle(command);
    }

    private void flushMotorSafe() {
        try {
            motor.update();
        } catch (RuntimeException ignored) {
            // Hardware map may be unavailable outside an active OpMode.
        }
    }

    private void updateVoltageEstimate() {
        try {
            double rawVolts = RobotController.controlHub().getInputVoltage().into(Volts);
            if (Double.isFinite(rawVolts) && rawVolts > 1.0) {
                voltageCompensator.update(rawVolts);
            }
        } catch (RuntimeException ignored) {
            // Retain last valid filtered voltage if hub read is transiently unavailable.
        }
    }

    private double readMotorCurrentAmps() {
        try {
            double amps = motor.getCurrent().into(Amperes);
            return Double.isFinite(amps) ? Math.abs(amps) : 0.0;
        } catch (RuntimeException ignored) {
            return 0.0;
        }
    }

    private static double safeClampThrottle(double value) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return AngleMath.clamp(value, -1.0, 1.0);
    }
}
