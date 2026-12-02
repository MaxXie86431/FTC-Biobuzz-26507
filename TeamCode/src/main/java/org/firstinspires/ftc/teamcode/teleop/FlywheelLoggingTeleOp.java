package org.firstinspires.ftc.teamcode.teleop;

import com.bylazar.configurables.annotations.Configurable;
import com.qualcomm.hardware.lynx.LynxDcMotorController;
import com.qualcomm.hardware.lynx.LynxModule;
import com.qualcomm.hardware.lynx.LynxServoController;
import com.qualcomm.robotcore.eventloop.opmode.LinearOpMode;
import com.qualcomm.robotcore.hardware.DcMotor;
import com.qualcomm.robotcore.hardware.DcMotorImplEx;
import com.qualcomm.robotcore.hardware.ServoImplEx;
import com.qualcomm.robotcore.hardware.configuration.typecontainers.ServoConfigurationType;
import com.qualcomm.robotcore.hardware.configuration.LynxConstants;
import com.qualcomm.robotcore.util.RobotLog;

import org.firstinspires.ftc.teamcode.mechanisms.HoodSubsystem;
import org.firstinspires.ftc.teamcode.utils.FlywheelCsvLog;
import org.firstinspires.ftc.teamcode.utils.FlywheelLogDownloads;
import org.firstinspires.ftc.robotcore.external.navigation.VoltageUnit;

import java.io.IOException;
import java.util.List;

/** Standalone voltage/power characterization, without a follower or background-speed command. */
@Configurable
@com.qualcomm.robotcore.eventloop.opmode.TeleOp(name = "Flywheel CSV Logger", group = "Tuning")
public class FlywheelLoggingTeleOp extends LinearOpMode {
    public static volatile double motorPower = 0.0;
    public static volatile double hoodPosition = HoodSubsystem.homePosition;
    public static volatile boolean motorEnabled = false;

    private static final double NOMINAL_VOLTAGE = 12.0;
    private static final double ENCODER_TICKS_PER_REVOLUTION = 28.0;
    private static final long SAMPLE_PERIOD_NS = 50_000_000L;

    private DcMotorImplEx motor1;
    private DcMotorImplEx motor2;
    private ServoImplEx hood;
    private LynxModule expansionHub;
    private FlywheelCsvLog log;
    private String logError;

    @Override
    public void runOpMode() throws InterruptedException {
        motorEnabled = false;
        try {
            initializeHardware();
            telemetry.setMsTransmissionInterval(100);
            while (opModeInInit()) {
                readControls(false);
                hood.setPosition(hoodPosition);
                showTelemetry(0.0, 0.0, 0.0, 0.0, 0.0);
                sleep(20);
            }
            waitForStart();
            if (isStopRequested()) {
                return;
            }

            try {
                log = new FlywheelCsvLog(FlywheelLogDownloads.DIRECTORY);
            } catch (IOException e) {
                failLogging(e);
            }
            long start = System.nanoTime();
            long nextSample = start;
            while (opModeIsActive()) {
                readControls(true);
                if (logError != null) {
                    motorEnabled = false;
                }
                boolean enabled = motorEnabled;
                double powerSetting = motorPower;
                double hoodSetting = hoodPosition;
                double hubVoltage = expansionHub.getInputVoltage(VoltageUnit.VOLTS);
                double requestedVoltage = enabled ? powerSetting * NOMINAL_VOLTAGE : 0.0;
                double dutyCycle = hubVoltage > 0.0 ? clamp(requestedVoltage / hubVoltage, 0.0, 1.0) : 0.0;
                motor1.setPower(dutyCycle);
                motor2.setPower(dutyCycle);
                hood.setPosition(hoodSetting);

                double rpm1 = motor1.getVelocity() * 60.0 / ENCODER_TICKS_PER_REVOLUTION;
                double rpm2 = motor2.getVelocity() * 60.0 / ENCODER_TICKS_PER_REVOLUTION;
                long now = System.nanoTime();
                if (log != null && logError == null && now >= nextSample) {
                    try {
                        log.sample((now - start) / 1e9, hubVoltage, enabled, powerSetting,
                                requestedVoltage, dutyCycle, rpm1, rpm2, hoodSetting);
                    } catch (IOException e) {
                        failLogging(e);
                        motor1.setPower(0.0);
                        motor2.setPower(0.0);
                        requestedVoltage = 0.0;
                        dutyCycle = 0.0;
                    }
                    nextSample = now + SAMPLE_PERIOD_NS;
                }
                showTelemetry(hubVoltage, requestedVoltage, dutyCycle, rpm1, rpm2);
                sleep(5);
            }
        } finally {
            motorEnabled = false;
            try {
                if (motor1 != null) {
                    motor1.setPower(0.0);
                }
                if (motor2 != null) {
                    motor2.setPower(0.0);
                }
            } finally {
                if (log != null) {
                    try {
                        log.close();
                    } catch (IOException e) {
                        failLogging(e);
                    }
                }
            }
        }
    }

    private void initializeHardware() {
        List<LynxModule> hubs = hardwareMap.getAll(LynxModule.class);
        LynxModule controlHub = hubs.stream().filter(LynxModule::isParent).findFirst()
                .orElseThrow(() -> new IllegalStateException("Control Hub not found"));
        expansionHub = hubs.stream().filter(hub -> !hub.isParent()
                        && hub.getRevProductNumber() == LynxConstants.EXPANSION_HUB_PRODUCT_NUMBER)
                .findFirst().orElseThrow(() -> new IllegalStateException("Expansion Hub not found"));
        // Use this run's SDK hardware objects, independent of NextFTC's retained output caches.
        LynxDcMotorController motorController = hardwareMap.getAll(LynxDcMotorController.class)
                .stream().filter(controller -> controller.getSerialNumber().equals(expansionHub.getSerialNumber()))
                .findFirst().orElseThrow(() -> new IllegalStateException("Expansion Hub motor controller not found"));
        LynxServoController servoController = hardwareMap.getAll(LynxServoController.class)
                .stream().filter(controller -> controller.getSerialNumber().equals(controlHub.getSerialNumber()))
                .findFirst().orElseThrow(() -> new IllegalStateException("Control Hub servo controller not found"));
        hubs.forEach(hub -> hub.setBulkCachingMode(LynxModule.BulkCachingMode.AUTO));
        motorController.forgetLastKnown();
        servoController.forgetLastKnown();
        // Match the physical ports, encoder specification, and directions in Flywheel and Hood.
        motor1 = new DcMotorImplEx(motorController, 1);
        motor2 = new DcMotorImplEx(motorController, 3);
        for (DcMotorImplEx motor : new DcMotorImplEx[]{motor1, motor2}) {
            motor.setDirection(DcMotor.Direction.REVERSE);
            motor.setMode(DcMotor.RunMode.RUN_WITHOUT_ENCODER);
            motor.setZeroPowerBehavior(DcMotor.ZeroPowerBehavior.FLOAT);
            motor.setPower(0.0);
        }
        hood = new ServoImplEx(servoController, 4, ServoConfigurationType.getStandardServoType());
        hoodPosition = clamp(hoodPosition, 0.0, 1.0);
        hood.setPosition(hoodPosition);
        hood.setPwmEnable();
    }

    private void readControls(boolean running) {
        boolean toggle = gamepad1.aWasPressed();
        if (running && toggle) {
            motorEnabled = !motorEnabled;
        }
        if (!running || gamepad1.b) {
            motorEnabled = false;
        }
        if (gamepad1.dpadUpWasPressed()) {
            motorPower += 0.01;
        }
        if (gamepad1.dpadDownWasPressed()) {
            motorPower -= 0.01;
        }
        if (gamepad1.yWasPressed()) {
            hoodPosition -= 0.01;
        }
        if (gamepad1.xWasPressed()) {
            hoodPosition += 0.01;
        }
        motorPower = clamp(motorPower, 0.0, 1.0);
        hoodPosition = clamp(hoodPosition, 0.0, 1.0);
    }

    private void showTelemetry(double hubVoltage, double requestedVoltage, double dutyCycle,
                               double rpm1, double rpm2) {
        telemetry.addLine("A: toggle flywheel | B: stop | D-pad up/down: power +/-0.01");
        telemetry.addLine("Y: hood up (-0.01) | X: hood down (+0.01)");
        telemetry.addData("Flywheel", motorEnabled ? "RUNNING" : "STOPPED");
        telemetry.addData("Power setting", "%.2f", motorPower);
        telemetry.addData("Hub voltage (V)", "%.2f", hubVoltage);
        telemetry.addData("Requested motor voltage (V)", "%.2f", requestedVoltage);
        telemetry.addData("Estimated motor voltage (V)", "%.2f", hubVoltage * dutyCycle);
        telemetry.addData("Motor 1 / 2 RPM", "%.1f / %.1f", rpm1, rpm2);
        telemetry.addData("Hood position (0-1, commanded)", "%.3f", hoodPosition);
        telemetry.addData("CSV", log == null ? "Starts on Play" : log.getFile().getName());
        telemetry.addData("Samples", log == null ? 0 : log.getSamples());
        telemetry.addData("Download over robot Wi-Fi", FlywheelLogDownloads.CONTROL_HUB_URL);
        if (logError != null) {
            telemetry.addData("LOG ERROR - motors stopped", logError);
        }
        telemetry.update();
    }

    private void failLogging(IOException error) {
        motorEnabled = false;
        logError = error.toString();
        RobotLog.ee("FlywheelCsvLogger", error, "CSV logging failed");
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Double.isFinite(value) ? Math.max(minimum, Math.min(maximum, value)) : minimum;
    }
}
