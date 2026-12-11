# Flywheel CSV Logger

Deploy the app, select **Flywheel CSV Logger** under **Tuning**, and press Init. This
standalone TeleOp uses the single flywheel motor on the Expansion Hub port set by
`Flywheel.MOTOR_PORT`. Adjustments work during Init while the motor is stopped.

Press Play to start a new CSV. Recording continues while the motor runs, stops, or coasts down.

| Gamepad 1 | Action |
| --- | --- |
| A | Toggle flywheel on/off |
| B | Stop flywheel; takes priority while held |
| D-pad up/down | Increase/decrease power setting by 0.01 |

`motorPower` and `motorEnabled` are also live adjustable in Panels under
`FlywheelLoggingTeleOp`. Power is limited to 0-1. It requests `motorPower * 12` volts,
matching the existing voltage-control convention, capped by the available hub voltage.
The logger drives the motor with open-loop power. Settings are preserved between runs,
and motor enable starts off each time.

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
estimated motor voltage, and flywheel RPM. Encoder conversion
uses 28 counts per revolution, matching `Flywheel`.

The logger **estimates motor voltage from duty cycle and hub voltage**.

The file is flushed every second and closed on Stop, including interrupted stops. A file
write error stops the motor and is reported on the Driver Station. Completed files remain
on the controller until removed; downloading a running log gives only the saved portion.
