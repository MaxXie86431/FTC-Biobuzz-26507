package org.firstinspires.ftc.teamcode.auto.ops;

import dev.nextftc.robot.opmode.NextAutonomous;

import org.firstinspires.ftc.teamcode.auto.paths.BioBuzzAutoPaths;
import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;

@NextAutonomous(name = "Hive Up Red Auto", preselectTeleop = "Red TeleOp")
public class HiveUpRedAuto extends BaseAutoOpMode {
    public HiveUpRedAuto(BioBuzzRobot robot) {
        super(robot, BioBuzzAutoPaths.Side.HIVE_UP, Alliance.RED);
    }
}
