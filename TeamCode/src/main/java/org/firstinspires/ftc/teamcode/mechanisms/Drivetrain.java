package org.firstinspires.ftc.teamcode.mechanisms;

import com.qualcomm.robotcore.hardware.Gamepad;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.robot.Mechanism;
import dev.nextftc.robot.drive.DriveCommands;
import com.pedropathing.ivy.Command;

public class Drivetrain implements Mechanism {
    public Drivetrain(){
        backLeft.setDirection(NextMotor.Direction.REVERSE);
        backRight.setDirection(NextMotor.Direction.REVERSE);
        frontRight.setDirection(NextMotor.Direction.REVERSE);
    }

    public NextMotor frontLeft = new NextMotor(RobotController.expansionHub(), 1);
    public NextMotor frontRight = new NextMotor(RobotController.controlHub(), 3);
    public NextMotor backLeft = new NextMotor(RobotController.expansionHub(), 2);
    public NextMotor backRight = new NextMotor(RobotController.controlHub(), 2);


    public Command drive(Gamepad gamepad1) {
        return DriveCommands.mecanumDrive(
            frontLeft,
            frontRight,
            backLeft,
            backRight,
            gamepad1
        );
    }
}
