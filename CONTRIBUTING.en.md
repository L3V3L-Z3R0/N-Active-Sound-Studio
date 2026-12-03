# Add support for a vehicle

[한국어](CONTRIBUTING.md)

Develop your vehicle profile in a fork. If you would like it included in the main project, submit a pull request against `main`. The maintainer reviews the code and vehicle test results before merging.

## Identify the car and head unit

Save a vehicle compatibility report from the storage screen. Record the model, model year, powertrain, head-unit part number and firmware. The report identifies the device. Receiving usable RPM and gear readings is a separate step. Some ICE, hybrid and electric variants share a head unit and firmware version. Document how the profile can tell the variants apart before proposing it for the supported list.

## Define the profile

The reference profile is [GrandeurIgpeV039.java](app/src/com/grandeur5w/activesound/GrandeurIgpeV039.java). A vehicle profile describes the car where the app is installed. Cars in the sound picker belong to the playback catalog.

| Component | What to implement |
| --- | --- |
| Vehicle identity | Define a [VehiclePlatforms.Platform](app/src/com/grandeur5w/activesound/VehiclePlatforms.java) with the observed product and firmware IDs, Android API level, factory-file verification values, powertrain, forward gear counts and adapters. |
| Driving inputs | Implement [VehicleInputSource.Factory](app/src/com/grandeur5w/activesound/VehicleInputSource.java) and a session-specific input source. [GrandeurV039Input.java](app/src/com/grandeur5w/activesound/GrandeurV039Input.java) shows the reference connection. |
| Audio output | Use [VehicleAudioOutput](app/src/com/grandeur5w/activesound/VehicleAudioOutput.java) to select the PCM stream and [VehicleAudioRoute](app/src/com/grandeur5w/activesound/VehicleAudioRoute.java) to handle factory audio priority. Test opening, closing and restoring the route on your vehicle. |
| Runtime performance | [VehiclePerformance](app/src/com/grandeur5w/activesound/VehiclePerformance.java) provides a `STANDARD` option. The Grandeur uses a scheduling policy verified for its head unit. |

Keep the input factory constructor free of device I/O. Once vehicle and framework checks pass, `VehicleReader` calls `create()` on the factory and `read()` on the session. Calling `close()` more than once must release resources safely. Register the new profile alongside the Grandeur in [VehiclePlatforms.APPROVED](app/src/com/grandeur5w/activesound/VehiclePlatforms.java) for testing in your fork. If two profiles match one device, the app cannot select a profile.

## Connect the driving inputs

| Powertrain | Expected signals |
| --- | --- |
| ICE | Use measured RPM, accelerator position, speed, selector position, engaged gear and brake pressure where available. D is a selector position. The actual forward gear comes from the transmission. |
| EV | The sound can use RPM calculated from speed and pedal position. For an EV with six simulated forward gears and no actual multigear transmission signal, declare zero actual gears and six modeled gears. |
| HEV | If engine operation uses measured RPM and electric operation uses modeled RPM, declare the source as `mixed`. Preserve a valid zero RPM from a stopped engine and retain separate handling for a disconnected input. Test both transitions between electric operation and engine operation. |

Feed sound RPM and pedal input through [SignalState.observeDrive](app/src/com/grandeur5w/activesound/SignalState.java). Express pedal position as a percentage from 0 to 100 and use `elapsedRealtimeNanos()` for time. Timestamp each modeled value with the oldest input it depends on. For 0.11.0, playback readiness accepts sound RPM from 450 to 8,000. Keep measured zero RPM available for the engine state and calculate the desired sound RPM separately during electric operation. Pass the disconnect timestamp to `reader.inputGap()` before reconnecting.

[LiveModel](app/src/com/grandeur5w/activesound/LiveModel.java) handles speed in km/h, brake pressure in bar, selector position and actual or simulated gear. Declare the gear source as `unavailable` if the signal is missing. Use `modeledGear()` for a simulated shift and `current()` for an observed engaged gear. [VehicleProfileChecks.java](tests/VehicleProfileChecks.java) contains examples for both cases.

## Test and submit

Set up the [build environment](README.en.md#build-from-source) and run these checks.

```sh
python3 tests/check_runtime.py
python3 -m unittest discover -s demo
python3 build.py --language en
```

Add tests that match the intended vehicle and firmware and reject a different identity. Exercise representative signals and check the resulting sound RPM and gear. On the car, compare the app readings with the instrument cluster, turn ASD on and off, and confirm the factory audio returns. For an EV or HEV, include the simulated shift or electric/engine transition when applicable.

Include the car, firmware, changed files, test commands, observations and any untested cases in the [pull request](pull_request_template.md). Leave firmware images, VINs and location histories out of the PR.
