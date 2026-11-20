# Flywheel CSV Logger

Deploy the app, select **Flywheel CSV Logger** under **Tuning**, and press Init. This
standalone TeleOp uses the existing flywheel and hood ports without creating a follower
or requiring the Pinpoint. Adjustments work during Init; the motors remain stopped.

Press Play to start a new CSV. Recording continues while motors run, stop, or coast down.

| Gamepad 1 | Action |
| --- | --- |
| A | Toggle flywheel on/off |
| B | Stop flywheel; takes priority while held |
| D-pad up/down | Increase/decrease power setting by 0.01 |
| Y / X | Move hood up/down by 0.01 in servo position |

`motorPower`, `hoodPosition`, and `motorEnabled` are also live adjustable in Panels under
`FlywheelLoggingTeleOp`. Power is limited to 0-1. It requests `motorPower * 12` volts,
matching the existing voltage-control convention, capped by the available hub voltage.
Both motors use open-loop power for this test; the match PID and background speed are
not used. Settings are preserved between logger runs, but motor enable always starts off.

## Download CSVs

1. Stop the TeleOp to finish and flush the file.
2. Connect your computer/phone to the robot's Wi-Fi.
3. Open **http://192.168.43.1:8080/flywheel-logs**.
4. Click a CSV filename to download it. Newest files appear first. The page works after
   the TeleOp stops; press Refresh list to see additional runs. If using a different
   Robot Controller address, use that address with port 8080 and `/flywheel-logs`.

Files are stored on the Robot Controller in `/sdcard/FIRST/data/flywheel/`. Each run has
a unique UTC timestamp in its filename. USB/ADB retrieval is also available:

```sh
adb pull /sdcard/FIRST/data/flywheel/ ./flywheel-logs/
```

## Recorded data

CSV rows are sampled at approximately 20 Hz. Columns include elapsed seconds, measured
hub voltage, motor enable, power setting, requested voltage, commanded duty cycle,
estimated motor voltage, RPM for each motor, and hood servo position. Encoder conversion
uses 28 counts per revolution, matching `Flywheel`.

Motor voltage is **estimated from duty cycle and hub voltage**, not measured at the motor
terminals. Hood position is the **commanded 0-1 servo position**, not a measured physical
angle in degrees; the robot currently has no hood angle feedback or degree calibration.

The file is flushed every second and closed on Stop, including interrupted stops. A file
write error stops the motors and is reported on the Driver Station. Completed files remain
on the controller until removed; downloading a running log gives only the saved portion.
