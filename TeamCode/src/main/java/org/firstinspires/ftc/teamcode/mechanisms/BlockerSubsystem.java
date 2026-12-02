package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;

import org.firstinspires.ftc.teamcode.config.HardwareMapConfig;
import org.firstinspires.ftc.teamcode.control.AngleMath;
import org.firstinspires.ftc.teamcode.utils.HardwareCacheUtil;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.hardware.actuators.NextServo;
import dev.nextftc.robot.Mechanism;

/**
 * Servo gate between the feeder and the flywheel.
 *
 * <p>Physical hardware: Expansion Hub servo port {@link HardwareMapConfig#BLOCKER_SERVO_PORT}
 * with {@link NextMotor.Direction#REVERSE}.
 */
@Configurable
public class BlockerSubsystem implements Mechanism {
    public static double openPosition = 0.80;
    public static double closedPosition = 0.55;
    public static double transitTimeMs = 280.0;

    private final NextServo servo = new NextServo(
            RobotController.expansionHub(),
            HardwareMapConfig.BLOCKER_SERVO_PORT,
            0.005,
            NextMotor.Direction.REVERSE
    );

    private boolean opened = false;
    private long lastTransitionNs = System.nanoTime();

    public BlockerSubsystem() {
    }

    /**
     * Clears NextFTC servo write cache, enables PWM, and drives the blocker to its closed position.
     */
    public void resetHardware() {
        HardwareCacheUtil.invalidate(servo);
        servo.enable();
        opened = false;
        lastTransitionNs = System.nanoTime();
        servo.setPosition(clampServo(closedPosition, 0.55));
    }

    /**
     * Immediately commands the blocker open and records transition time on state change.
     */
    public void openImmediate() {
        if (!opened) {
            lastTransitionNs = System.nanoTime();
        }
        opened = true;
        servo.setPosition(clampServo(openPosition, 0.80));
    }

    /**
     * Immediately commands the blocker closed and records transition time on state change.
     */
    public void closeImmediate() {
        if (opened) {
            lastTransitionNs = System.nanoTime();
        }
        opened = false;
        servo.setPosition(clampServo(closedPosition, 0.55));
    }

    public boolean isOpen() {
        return opened;
    }

    public double timeSinceTransitionMs() {
        long elapsedNs = System.nanoTime() - lastTransitionNs;
        return Math.max(0.0, elapsedNs * 1e-6);
    }

    public boolean isFullyOpen() {
        return opened && timeSinceTransitionMs() >= safeTransitMs();
    }

    public boolean isFullyClosed() {
        return !opened && timeSinceTransitionMs() >= safeTransitMs();
    }

    public Command open() {
        return instant(this::openImmediate);
    }

    public Command close() {
        return instant(this::closeImmediate);
    }

    public Command toggle() {
        return instant(() -> {
            if (opened) {
                closeImmediate();
            } else {
                openImmediate();
            }
        });
    }

    private static double clampServo(double position, double fallback) {
        double safe = Double.isFinite(position) ? position : fallback;
        return AngleMath.clamp(safe, 0.0, 1.0);
    }

    private static double safeTransitMs() {
        return Double.isFinite(transitTimeMs) ? Math.max(0.0, transitTimeMs) : 280.0;
    }
}
