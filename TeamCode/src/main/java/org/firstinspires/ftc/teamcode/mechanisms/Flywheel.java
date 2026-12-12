package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;
import com.pedropathing.ivy.commands.Commands;
import java.util.function.DoubleSupplier;

import dev.nextftc.robot.Mechanism;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.hardware.RobotController;

import static dev.nextftc.units.Units.Degrees;
import static dev.nextftc.units.Units.RotationsPerMinute;
import static dev.nextftc.units.Units.Volts;

@Configurable
public class Flywheel implements Mechanism {
    public static final int MOTOR_PORT = 2; // Placeholder Expansion Hub port until wiring is finalized.
    public static final int ENCODER_TICKS_PER_REVOLUTION = 28;
    private static final double VOLTAGE = 12.0;

    public static double kS = 0.1;
    public static double kV = 0.0002;
    public static double kA = 0;
    public static double kP = 0.001;
    public static double kI = 0.0;
    public static double kD = 0.0;
    public static int manualRPM = 2700;
    public static int cornerRPM = 2800;
    public static int padding = 0;
    public static int paddingStep = 10;
    public static double power = 0.7;
    public static double backgroundPower = 0.4;

    private boolean backgroundEnabled;

    public final NextMotor flywheel =
            new NextMotor(RobotController.expansionHub(), MOTOR_PORT,
                    Degrees.of(360.0 / ENCODER_TICKS_PER_REVOLUTION));

    public Flywheel() {
        flywheel.setDirection(NextMotor.Direction.REVERSE);
        flywheel.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
        applyPIDGains();
    }

    @Override
    public void periodic() {
        applyPIDGains();
    }

    @Override
    public Command getDefaultCommand() {
        return infinite(() -> flywheel.setVoltage(Volts.of(backgroundEnabled ? backgroundPower * VOLTAGE : 0.0)))
                .setEnd(condition -> flywheel.setVoltage(Volts.of(0.0)));
    }

    public Command setBackgroundEnabled(boolean enabled) {
        return Commands.instant(() -> backgroundEnabled = enabled);
    }

    private void applyPIDGains() {
        flywheel.getVelocityConstants()
                .withS(kS)
                .withV(kV)
                .withA(kA)
                .withP(kP)
                .withI(kI)
                .withD(kD);
    }

    public double getPower() {
        return power;
    }

    public double getVoltage() {
        return power*VOLTAGE;
    }

    public static int getManualTargetRPM() {
        return manualRPM + padding;
    }

    public Command rollOut() {
        return infinite(() -> {
                    flywheel.setVoltage(Volts.of(power * VOLTAGE));
                })
                .setEnd(condition -> {
                    flywheel.setVoltage(Volts.of(0.0));
                });
    }

    public Command rollIn() {
        return infinite(() -> {
            flywheel.setVoltage(Volts.of(-power * VOLTAGE));
        })
                .setEnd(condition -> {
                    flywheel.setVoltage(Volts.of(0.0));
                });
    }

    public Command increasePower() {
        return Commands.instant(() -> power = Math.min(1.0, power + 0.01));
    }

    public Command decreasePower() {
        return Commands.instant(() -> power = Math.max(0.0, power - 0.01));
    }

    public Command increasePadding() {
        return Commands.instant(() -> padding += paddingStep);
    }

    public Command decreasePadding() {
        return Commands.instant(() -> padding -= paddingStep);
    }

    public Command setVoltage(double volts) {
        return infinite(() -> {
            flywheel.setVoltage(Volts.of(volts));
        }).setEnd(condition -> {
            flywheel.setVoltage(Volts.of(0.0));
        });
    }

    public Command setRPM(DoubleSupplier rpm) {
        return infinite(() -> {
            double targetRPM = rpm.getAsDouble();
            flywheel.setVelocitySetpoint(RotationsPerMinute.of(targetRPM));
        }).setEnd(condition -> {
            flywheel.setVoltage(Volts.of(0));
        });
    }

    public Command stop() {
        return instant(() -> {
            backgroundEnabled = false;
            flywheel.setVoltage(Volts.of(0));
        });
    }
}

