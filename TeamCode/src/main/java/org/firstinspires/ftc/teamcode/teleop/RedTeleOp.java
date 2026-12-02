package org.firstinspires.ftc.teamcode.teleop;

import dev.nextftc.robot.opmode.NextTeleop;

import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;

@NextTeleop(name = "Red TeleOp")
public class RedTeleOp extends BaseTeleOp {
    public RedTeleOp(BioBuzzRobot robot) {
        super(robot, Alliance.RED);
    }
}
