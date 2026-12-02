package org.firstinspires.ftc.teamcode.auto.ops;

import dev.nextftc.robot.opmode.NextAutonomous;

import org.firstinspires.ftc.teamcode.auto.paths.BioBuzzAutoPaths;
import org.firstinspires.ftc.teamcode.config.Alliance;
import org.firstinspires.ftc.teamcode.robot.BioBuzzRobot;

@NextAutonomous(name = "Hive Down Blue Auto", preselectTeleop = "Blue TeleOp")
public class HiveDownBlueAuto extends BaseAutoOpMode {
    public HiveDownBlueAuto(BioBuzzRobot robot) {
        super(robot, BioBuzzAutoPaths.Side.HIVE_DOWN, Alliance.BLUE);
    }
}
