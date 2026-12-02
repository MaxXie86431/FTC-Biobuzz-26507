package org.firstinspires.ftc.teamcode.mechanisms;

import static dev.nextftc.units.Units.Degrees;
import static dev.nextftc.units.Units.Volts;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;
import com.qualcomm.robotcore.hardware.Gamepad;

import org.firstinspires.ftc.teamcode.config.HardwareMapConfig;
import org.firstinspires.ftc.teamcode.control.AngleMath;
import org.firstinspires.ftc.teamcode.control.AntiDriftHeadingController;
import org.firstinspires.ftc.teamcode.control.VoltageCompensator;
import org.firstinspires.ftc.teamcode.utils.HardwareCacheUtil;

import java.util.function.DoubleSupplier;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.robot.Mechanism;

/**
 * Mecanum drivetrain subsystem with input shaping, asymmetric slew-rate limiting,
 * anti-drift heading hold, auto-aim override, proportional voltage compensation, and
 * autonomous handoff protection for Pedro Pathing.
 *
 * <p>Physical motor wiring:
 * <ul>
 *   <li>Front Left: Control Hub port {@link HardwareMapConfig#FRONT_LEFT_PORT} (FORWARD)</li>
 *   <li>Front Right: Expansion Hub port {@link HardwareMapConfig#FRONT_RIGHT_PORT} (REVERSE)</li>
 *   <li>Back Left: Control Hub port {@link HardwareMapConfig#BACK_LEFT_PORT} (FORWARD)</li>
 *   <li>Back Right: Expansion Hub port {@link HardwareMapConfig#BACK_RIGHT_PORT} (FORWARD)</li>
 * </ul>
 */
@Configurable
public class DriveSubsystem implements Mechanism {
    public static double stickDeadband = 0.06;
    public static double turnDeadband = 0.05;
    public static double driveExpo = 0.35;
    public static double turnExpo = 0.40;
    public static double strafeCompensation = HardwareMapConfig.CALIBRATED_STRAFE_COMPENSATION;
    public static double accelSlewRate = 5.5;
    public static double decelSlewRate = 9.0;
    public static double slowModeScale = 0.42;
    public static double slowModeTurnScale = 0.50;
    public static boolean voltageCompensatedDrive = true;
    public static boolean defaultFieldCentric = false;

    private final NextMotor frontLeft = new NextMotor(
            RobotController.controlHub(),
            HardwareMapConfig.FRONT_LEFT_PORT,
            Degrees.of(1.0),
            0.005
    );
    private final NextMotor frontRight = new NextMotor(
            RobotController.expansionHub(),
            HardwareMapConfig.FRONT_RIGHT_PORT,
            Degrees.of(1.0),
            0.005
    );
    private final NextMotor backLeft = new NextMotor(
            RobotController.controlHub(),
            HardwareMapConfig.BACK_LEFT_PORT,
            Degrees.of(1.0),
            0.005
    );
    private final NextMotor backRight = new NextMotor(
            RobotController.expansionHub(),
            HardwareMapConfig.BACK_RIGHT_PORT,
            Degrees.of(1.0),
            0.005
    );

    private final AntiDriftHeadingController headingController = new AntiDriftHeadingController();
    private final VoltageCompensator voltageCompensator = new VoltageCompensator();

    private boolean autonomousYield = false;
    private boolean fieldCentric = defaultFieldCentric;
    private boolean fieldCentricZeroInitialized = false;
    private double fieldCentricZeroHeadingRad = 0.0;
    private boolean slowMode = false;

    private boolean autoAimActive = false;
    private double autoAimTargetRad = 0.0;

    private static final long VOLTAGE_SAMPLE_PERIOD_NS = 100_000_000L; // 10 Hz non-bulk read throttle

    private double slewedFwd = 0.0;
    private double slewedStr = 0.0;
    private long lastDriveNs = 0L;
    private long lastVoltageReadNs = 0L;

    private AntiDriftHeadingController.Result lastHeadingResult = null;

    public DriveSubsystem() {
        applyMotorDirections();
    }

    /**
     * Yields drive motor ownership to Pedro Pathing for Autonomous.
     *
     * <p>Sets all four {@link NextMotor} instances to {@code 0.0} throttle and invokes
     * {@link NextMotor#update()} once during INIT so their {@code Caching} delegates hold
     * {@code 0.0} instead of {@code Double.NaN}; subsequent {@code MotorHook} ticks will then
     * skip hardware writes while Pedro drives the chassis.
     */
    public void prepareForAutonomous() {
        autonomousYield = true;
        slewedFwd = 0.0;
        slewedStr = 0.0;
        lastDriveNs = 0L;
        lastHeadingResult = null;
        clearAutoAim();

        frontLeft.setThrottle(0.0);
        frontRight.setThrottle(0.0);
        backLeft.setThrottle(0.0);
        backRight.setThrottle(0.0);

        frontLeft.update();
        frontRight.update();
        backLeft.update();
        backRight.update();
    }

    /**
     * Reclaims drive motor ownership for TeleOp, invalidates NextFTC caches, sets BRAKE mode,
     * and resets slew, heading lock, voltage filter, and driving modes.
     */
    public void resetForTeleOp(double currentHeadingRad) {
        double safeHeading = safeFinite(currentHeadingRad, 0.0);
        autonomousYield = false;

        applyMotorDirections();
        frontLeft.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        frontRight.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        backLeft.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);
        backRight.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.BRAKE);

        HardwareCacheUtil.invalidate(frontLeft);
        HardwareCacheUtil.invalidate(frontRight);
        HardwareCacheUtil.invalidate(backLeft);
        HardwareCacheUtil.invalidate(backRight);

        slewedFwd = 0.0;
        slewedStr = 0.0;
        lastDriveNs = 0L;

        headingController.reset(safeHeading);
        lastHeadingResult = null;
        voltageCompensator.reset();
        lastVoltageReadNs = 0L;

        fieldCentric = defaultFieldCentric;
        fieldCentricZeroHeadingRad = safeHeading;
        fieldCentricZeroInitialized = true;
        slowMode = false;
        clearAutoAim();

        stopMotors();
    }

    public void setAutoAim(boolean active, double targetHeadingRad) {
        if (active && Double.isFinite(targetHeadingRad)) {
            autoAimActive = true;
            autoAimTargetRad = targetHeadingRad;
        } else {
            autoAimActive = false;
        }
    }

    public void clearAutoAim() {
        autoAimActive = false;
    }

    public boolean isAimLocked() {
        return autoAimActive && lastHeadingResult != null && lastHeadingResult.onTarget;
    }

    public double getHeadingErrorDeg() {
        if (lastHeadingResult == null || !Double.isFinite(lastHeadingResult.headingErrorRad)) {
            return 0.0;
        }
        return Math.toDegrees(lastHeadingResult.headingErrorRad);
    }

    public AntiDriftHeadingController.Result getLastHeadingResult() {
        return lastHeadingResult;
    }

    public boolean isFieldCentric() {
        return fieldCentric;
    }

    public void toggleFieldCentric() {
        fieldCentric = !fieldCentric;
    }

    public void setFieldCentric(boolean enabled) {
        fieldCentric = enabled;
    }

    public void setFieldCentricZeroHeading(double headingRad) {
        fieldCentricZeroHeadingRad = safeFinite(headingRad, 0.0);
        fieldCentricZeroInitialized = true;
    }

    public boolean isSlowMode() {
        return slowMode;
    }

    public void toggleSlowMode() {
        slowMode = !slowMode;
    }

    public void setSlowMode(boolean enabled) {
        slowMode = enabled;
    }

    public void lockCurrentHeading(double currentHeadingRad) {
        headingController.lockHeading(safeFinite(currentHeadingRad, 0.0));
    }

    /**
     * Continuous TeleOp mecanum drive command with radial deadband, expo shaping, optional
     * field-centric transform, asymmetric translational slew limiting, anti-drift heading hold /
     * auto-aim, and proportional voltage compensation.
     */
    public Command teleOpDrive(
            Gamepad gamepad,
            DoubleSupplier headingRadSupplier,
            DoubleSupplier omegaRadPerSecSupplier
    ) {
        return Command.build()
                .requiring(this)
                .setStart(() -> {
                    lastDriveNs = System.nanoTime();
                    if (!autonomousYield) {
                        slewedFwd = 0.0;
                        slewedStr = 0.0;
                    }
                })
                .setExecute(() -> executeTeleOpDrive(gamepad, headingRadSupplier, omegaRadPerSecSupplier))
                .setEnd(condition -> stopMotors());
    }

    /**
     * Stops all four drive motors and zeroes translational slew state unless yielded to Autonomous.
     */
    public void stopMotors() {
        slewedFwd = 0.0;
        slewedStr = 0.0;
        if (autonomousYield) {
            return;
        }
        frontLeft.setThrottle(0.0);
        frontRight.setThrottle(0.0);
        backLeft.setThrottle(0.0);
        backRight.setThrottle(0.0);
        flushMotorsSafe();
    }

    private void executeTeleOpDrive(
            Gamepad gamepad,
            DoubleSupplier headingRadSupplier,
            DoubleSupplier omegaRadPerSecSupplier
    ) {
        if (autonomousYield) {
            return;
        }
        if (gamepad == null) {
            stopMotors();
            return;
        }

        long now = System.nanoTime();
        double dtSec = (lastDriveNs == 0L)
                ? 0.02
                : AngleMath.clamp((now - lastDriveNs) * 1e-9, 1e-4, 0.2);
        lastDriveNs = now;

        double currentHeadingRad = (headingRadSupplier != null)
                ? safeFinite(headingRadSupplier.getAsDouble(), 0.0)
                : 0.0;
        double currentOmegaRadPerSec = (omegaRadPerSecSupplier != null)
                ? safeFinite(omegaRadPerSecSupplier.getAsDouble(), 0.0)
                : 0.0;

        // Exact stick polarity matching original DriveCommands.mecanumDrive:
        // left_stick_y up -> +fwd, left_stick_x right -> +str, right_stick_x right -> +rot.
        double rawFwd = safeFinite(-gamepad.left_stick_y, 0.0);
        double rawStr = safeFinite(gamepad.left_stick_x, 0.0);
        double rawRot = safeFinite(gamepad.right_stick_x, 0.0);

        double safeStickDb = safeClamp(stickDeadband, 0.0, 0.5, 0.06);
        double safeTurnDb = safeClamp(turnDeadband, 0.0, 0.5, 0.05);
        double safeDriveExpo = safeClamp(driveExpo, 0.0, 1.0, 0.35);
        double safeTurnExpo = safeClamp(turnExpo, 0.0, 1.0, 0.40);

        double[] radial = AngleMath.applyRadialDeadband(rawFwd, rawStr, safeStickDb);
        double dbFwd = (radial != null && radial.length >= 2) ? safeFinite(radial[0], 0.0) : 0.0;
        double dbStr = (radial != null && radial.length >= 2) ? safeFinite(radial[1], 0.0) : 0.0;

        double fwd = safeFinite(AngleMath.shapeAxis(dbFwd, safeDriveExpo), 0.0);
        double str = safeFinite(AngleMath.shapeAxis(dbStr, safeDriveExpo), 0.0);
        double rot = safeFinite(
                AngleMath.shapeAxis(AngleMath.applyDeadband(rawRot, safeTurnDb), safeTurnExpo),
                0.0
        );

        if (slowMode) {
            double transScale = safeClamp(slowModeScale, 0.05, 1.0, 0.42);
            double rotScale = safeClamp(slowModeTurnScale, 0.05, 1.0, 0.50);
            fwd *= transScale;
            str *= transScale;
            rot *= rotScale;
        }

        double robotFwd = fwd;
        double robotStr = str;
        if (fieldCentric) {
            if (!fieldCentricZeroInitialized) {
                fieldCentricZeroHeadingRad = currentHeadingRad;
                fieldCentricZeroInitialized = true;
            }
            double relAngle = AngleMath.wrapRadians(currentHeadingRad - fieldCentricZeroHeadingRad);
            double cosA = Math.cos(relAngle);
            double sinA = Math.sin(relAngle);
            robotFwd = fwd * cosA - str * sinA;
            robotStr = fwd * sinA + str * cosA;
        }

        double safeAccel = Double.isFinite(accelSlewRate) ? Math.max(0.1, accelSlewRate) : 5.5;
        double safeDecel = Double.isFinite(decelSlewRate) ? Math.max(0.1, decelSlewRate) : 9.0;
        slewedFwd = safeFinite(
                AngleMath.asymmetricSlewRateLimit(slewedFwd, robotFwd, safeAccel, safeDecel, dtSec),
                0.0
        );
        slewedStr = safeFinite(
                AngleMath.asymmetricSlewRateLimit(slewedStr, robotStr, safeAccel, safeDecel, dtSec),
                0.0
        );

        boolean isTranslating = Math.hypot(slewedFwd, slewedStr) > 0.02
                || Math.hypot(robotFwd, robotStr) > 0.02;

        lastHeadingResult = headingController.update(
                rot,
                isTranslating,
                currentHeadingRad,
                currentOmegaRadPerSec,
                autoAimActive,
                autoAimTargetRad,
                dtSec
        );
        double finalRot = (lastHeadingResult != null && Double.isFinite(lastHeadingResult.turnCommand))
                ? lastHeadingResult.turnCommand
                : rot;

        double sComp = Double.isFinite(strafeCompensation)
                ? Math.max(0.1, strafeCompensation)
                : HardwareMapConfig.CALIBRATED_STRAFE_COMPENSATION;
        double s = slewedStr * sComp;

        double fl = slewedFwd + s + finalRot;
        double fr = slewedFwd - s - finalRot;
        double bl = slewedFwd - s + finalRot;
        double br = slewedFwd + s - finalRot;

        double max = Math.max(1.0, Math.max(
                Math.max(Math.abs(fl), Math.abs(fr)),
                Math.max(Math.abs(bl), Math.abs(br))
        ));
        fl /= max;
        fr /= max;
        bl /= max;
        br /= max;

        if (voltageCompensatedDrive) {
            double filteredVolts = updateAndGetControlHubVoltage();
            if (Double.isFinite(filteredVolts) && filteredVolts > 6.0) {
                double scale = HardwareMapConfig.NOMINAL_VOLTAGE / filteredVolts;
                fl *= scale;
                fr *= scale;
                bl *= scale;
                br *= scale;

                double vMax = Math.max(1.0, Math.max(
                        Math.max(Math.abs(fl), Math.abs(fr)),
                        Math.max(Math.abs(bl), Math.abs(br))
                ));
                fl /= vMax;
                fr /= vMax;
                bl /= vMax;
                br /= vMax;
            }
        }

        frontLeft.setThrottle(safeClampThrottle(fl));
        frontRight.setThrottle(safeClampThrottle(fr));
        backLeft.setThrottle(safeClampThrottle(bl));
        backRight.setThrottle(safeClampThrottle(br));
    }

    private void flushMotorsSafe() {
        try {
            frontLeft.update();
            frontRight.update();
            backLeft.update();
            backRight.update();
        } catch (RuntimeException ignored) {
            // Hardware map may be unavailable outside an active OpMode.
        }
    }

    private void applyMotorDirections() {
        frontLeft.setDirection(NextMotor.Direction.FORWARD);
        frontRight.setDirection(NextMotor.Direction.REVERSE);
        backLeft.setDirection(NextMotor.Direction.FORWARD);
        backRight.setDirection(NextMotor.Direction.FORWARD);
    }

    private double updateAndGetControlHubVoltage() {
        long now = System.nanoTime();
        if (lastVoltageReadNs == 0L || (now - lastVoltageReadNs) >= VOLTAGE_SAMPLE_PERIOD_NS) {
            lastVoltageReadNs = now;
            try {
                double rawVolts = RobotController.controlHub().getInputVoltage().into(Volts);
                if (Double.isFinite(rawVolts) && rawVolts > 1.0) {
                    voltageCompensator.update(rawVolts);
                }
            } catch (RuntimeException ignored) {
                // Retain last valid filtered voltage if hub read fails transiently.
            }
        }
        return voltageCompensator.getFilteredVoltage();
    }

    private static double safeFinite(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    private static double safeClamp(double value, double min, double max, double fallback) {
        double safe = Double.isFinite(value) ? value : fallback;
        return AngleMath.clamp(safe, min, max);
    }

    private static double safeClampThrottle(double value) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return AngleMath.clamp(value, -1.0, 1.0);
    }
}
