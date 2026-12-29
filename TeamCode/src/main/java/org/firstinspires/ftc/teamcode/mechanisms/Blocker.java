package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.hardware.actuators.NextServo;
import dev.nextftc.robot.Mechanism;

@Configurable
public class Blocker implements Mechanism {
    public static double openPos = 0.9;
    public static double closePos = 1;
    NextServo servo = new NextServo(RobotController.expansionHub(), 5, 0.01, NextMotor.Direction.REVERSE);
    private boolean opened = false;

    public double getPosition() {
        return servo.getPosition();
    }

    public Command open() {
        return instant(() -> {
            servo.setPosition(openPos);
            opened = true;
        });
    }

    public Command close() {
        return instant(() -> {
            servo.setPosition(closePos);
            opened = false;
        });
    }

    public Command toggle() {
        return instant(() -> {
            opened = !opened;
            servo.setPosition(opened ? openPos : closePos);
        });
    }

}
