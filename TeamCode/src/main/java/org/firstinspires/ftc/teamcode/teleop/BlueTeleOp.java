package org.firstinspires.ftc.teamcode.teleop;

import dev.nextftc.robot.opmode.NextTeleop;

import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;

@NextTeleop(name = "Blue TeleOp")
public class BlueTeleOp extends BaseTeleOp {
    public BlueTeleOp(BioBuzzRobot robot) {
        super(robot, Alliance.BLUE);
    }
}
