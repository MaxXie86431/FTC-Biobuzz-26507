package org.firstinspires.ftc.teamcode.robot;

import androidx.annotation.NonNull;
import java.util.Set;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.follower.Follower;
import com.pedropathing.ivy.Command;

import static com.pedropathing.ivy.commands.Commands.waitMs;
import static com.pedropathing.ivy.commands.Commands.onInterrupt;
import static com.pedropathing.ivy.groups.Groups.parallel;
import static com.pedropathing.ivy.groups.Groups.sequential;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.robot.Mechanism;
import dev.nextftc.robot.NextRobot;

import org.firstinspires.ftc.teamcode.mechanisms.Drivetrain;
import org.firstinspires.ftc.teamcode.mechanisms.Flywheel;
import org.firstinspires.ftc.teamcode.mechanisms.Intake;
import org.firstinspires.ftc.teamcode.mechanisms.Blocker;
import org.firstinspires.ftc.teamcode.mechanisms.LimelightCamera;
import org.firstinspires.ftc.teamcode.mechanisms.Turret;
import org.firstinspires.ftc.teamcode.pedro.Constants;
import org.firstinspires.ftc.teamcode.utils.Alliance;

@Configurable
public class Robot implements NextRobot {
    private  Follower follower;

    private final Drivetrain drivetrain = new Drivetrain();
    private final Intake intake = new Intake();
    private final Flywheel flywheel = new Flywheel();
    private final Blocker blocker = new Blocker();
    private final Turret turret = new Turret();
    private final LimelightCamera limelight = new LimelightCamera();
    public static int teleCharge = 1000;
    public static int autoCharge = 2000;
    public static double servoWait = 500;
    public static double reverseTime = 300;
    public Robot() {}
    // ==================== Follower ====================
    public void createFollower() {
        follower = Constants.create(RobotController.hardwareMap());
    }

    public Follower getFollower() {
        return follower;
    }

    // ==================== Getters ====================
    public Drivetrain getDrivetrain() {
        return drivetrain;
    }

    public Intake getIntake() {
        return intake;
    }

    public Blocker getBlocker() {
        return blocker;
    }

    public Turret getTurret() {
        return turret;
    }

    public LimelightCamera getLimelight() {
        return limelight;
    }

    public Flywheel getFlywheel(){ return flywheel; }

    // ==================== Multi-Mechanism Actions ====================
    public Command intake() {
        return intake.inward();
    }

    public Command outTake() {
        return intake.outward();
    }

    public Command legacyManualShot() {
        return shoot(flywheel.rollOut());
    }

    public Command manualShot(int charge) {
        return shoot(flywheel.setRPM(Flywheel::getManualTargetRPM));
    }

    public Command aimedShot(Alliance alliance) {
        return parallel(
                manualShot(teleCharge),
                turret.infinite(() -> turret.setPosition(turret.positionForGoal(follower.pose(), alliance)))
        );
    }

    private Command shoot(Command spinFlywheel) {
        return parallel(
                spinFlywheel,
                sequential(
                        waitMs(teleCharge),
                        blocker.open(),
                        waitMs(servoWait),
                        intake.inward()
                )
        ).with(onInterrupt(() -> blocker.close().start()));
    }

    public Command eject() {
        return sequential(
                blocker.open(),
                waitMs(servoWait),
                flywheel.rollIn()
        ).with(onInterrupt(() -> blocker.close().start()));
    }

    // ==================== Initialization ====================
    public Command init() {
        return blocker.close();
    }

    // ==================== Returning Mechanisms ====================
    @NonNull
    @Override
    public Set<Mechanism> getMechanisms() {
        return Set.of(drivetrain, intake, flywheel, blocker, turret, limelight);
    }
}
