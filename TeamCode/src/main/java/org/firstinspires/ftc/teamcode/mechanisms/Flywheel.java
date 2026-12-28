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
            new NextMotor(RobotController.expansionHub(), 1, Degrees.of(360.0 / 28.0));
    public final NextMotor flywheel2 =
            new NextMotor(RobotController.expansionHub(), 3, Degrees.of(360.0 / 28.0));

    public Flywheel() {
        flywheel.setDirection(NextMotor.Direction.REVERSE);
        flywheel.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
        flywheel2.setDirection(NextMotor.Direction.REVERSE);
        flywheel2.setZeroPowerBehavior(NextMotor.ZeroPowerBehavior.FLOAT);
        applyPIDGains();
    }

    @Override
    public void periodic() {
        applyPIDGains();
    }

    @Override
    public Command getDefaultCommand() {
        // NextFTC reuses this mechanism when a new OpMode starts.
        backgroundEnabled = false;
        return setVoltage(() -> backgroundEnabled ? backgroundPower * VOLTAGE : 0.0);
    }

    public Command enableBackground() {
        return Commands.instant(() -> backgroundEnabled = true);
    }

    private void applyPIDGains() {
        flywheel.getVelocityConstants()
                .withS(kS)
                .withV(kV)
                .withA(kA)
                .withP(kP)
                .withI(kI)
                .withD(kD);
        flywheel2.getVelocityConstants()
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
                    flywheel2.setVoltage(Volts.of(power * VOLTAGE));
                })
                .setEnd(condition -> {
                    flywheel.setVoltage(Volts.of(0.0));
                    flywheel2.setVoltage(Volts.of(0.0));
                });
    }

    public Command rollIn() {
        return infinite(() -> {
            flywheel.setVoltage(Volts.of(-power * VOLTAGE));
            flywheel2.setVoltage(Volts.of(-power * VOLTAGE));
        })
                .setEnd(condition -> {
                    flywheel.setVoltage(Volts.of(0.0));
                    flywheel2.setVoltage(Volts.of(0.0));
                });
    }

    public Command increasePadding() {
        return Commands.instant(() -> padding += paddingStep);
    }

    public Command decreasePadding() {
        return Commands.instant(() -> padding -= paddingStep);
    }

    public Command setVoltage(double volts) {
        return setVoltage(() -> volts);
    }

    private Command setVoltage(DoubleSupplier volts) {
        return infinite(() -> {
            double targetVoltage = volts.getAsDouble();
            flywheel.setVoltage(Volts.of(targetVoltage));
            flywheel2.setVoltage(Volts.of(targetVoltage));
        }).setEnd(condition -> {
            flywheel.setVoltage(Volts.of(0.0));
            flywheel2.setVoltage(Volts.of(0.0));
        });
    }

    public Command setRPM(DoubleSupplier rpm) {
        return infinite(() -> {
            double targetRPM = rpm.getAsDouble();
            flywheel.setVelocitySetpoint(RotationsPerMinute.of(targetRPM));
            flywheel2.setVelocitySetpoint(RotationsPerMinute.of(targetRPM));
        }).setEnd(condition -> {
            flywheel.setVoltage(Volts.of(0));
            flywheel2.setVoltage(Volts.of(0));
        });
    }

    public Command stop() {
        return instant(() -> {
            backgroundEnabled = false;
            flywheel.setVoltage(Volts.of(0));
            flywheel2.setVoltage(Volts.of(0));
        });
    }
}

