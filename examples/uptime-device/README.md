# Uptime Device — an NMOX Studio rack plugin

A complete, buildable third-party device for the NMOX Studio task rack:
press **CHECK** and it asks the system how long it has been up, shows the
answer on its LCD, and fires **OK** onward so it chains like any built-in device.

This is the worked example from [`docs/device-spi.md`](../../docs/device-spi.md)
— the same plugin that was installed live to validate the Device SPI in
v1.55.0. It is a standalone Maven project, **not** part of the NMOX Studio
reactor: a plugin compiles against the `core` module of the app it is for and
ships as its own NBM. Every build of NMOX Studio builds this one too, and a
journey starts the app with it.

A plugin is Java in the same process as the IDE. The Device SPI asks for
Workspace Trust before it starts a process for you, and nothing asks for
anything that a plugin does beside it. Install the ones you trust.

## Build, try, install

Three commands, in [`docs/device-spi.md`](../../docs/device-spi.md#build-your-first-one).
You need a JDK 21 or newer, Maven 3.9 and NMOX Studio installed, and nothing
else of this repository: copy this folder wherever you like.

## What to look at

`UptimeDeviceExtension.java` is ~40 lines and shows the whole contract:

- `@ServiceProvider(service = DeviceExtension.class)` — how the rack finds it.
- `descriptor()` — the identity card: a **reverse-DNS id** (`com.example.uptime`),
  shelf category, the how-to text, units, and typed ports.
- `build(face, services)` — assembles the faceplate from the rack's own
  widgets (an LCD, an INFO led, a QUERY button) and wires the button to
  `services.exec(...)`, which is trust-gated and streams output for you.

The host enforces every house law: you can't ship an unlabelled control, a
red GO button, or a process that skips the trust prompt, because the API
has no way to express them. See [`docs/device-spi.md`](../../docs/device-spi.md)
for the laws, the threading contract, and the additive-evolution guarantee.
