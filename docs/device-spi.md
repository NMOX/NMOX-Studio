# Writing a Rack Device (the Device SPI)

Since v1.55.0, third-party NetBeans modules can contribute devices to the
Task Rack. The contract is deliberately declarative: you describe the
device and its jacks, assemble the control surface from the rack's own
widget vocabulary, and receive callbacks — the Studio hosts your device
and enforces the house laws for you. Through this API you cannot make an
unlabeled knob, a red GO button, or a process that starts without Workspace
Trust: it has no way to express them. That is a promise about the API, not
about plugins. A plugin is Java code in the same process as the IDE, and
what it does beside the API nobody checks, so install only the ones you
trust, as you would any program.

## The contract (`org.nmox.studio.core.spi.device`)

| Type | Role |
|---|---|
| `DeviceExtension` | The provider you register with `@ServiceProvider` |
| `DeviceDescriptor` | Identity: namespaced id, title, shelf category, how-to card, units, ports |
| `PortSpec` | One jack: id, label, IN/OUT, TRIGGER/DATA/GATE |
| `DeviceFace` | The faceplate builder: knob/button/toggle/led/lcd/vu, laid out by the host |
| `DeviceLogic` | Your behavior: `onTrigger`/`onData`/`onGate`/`onProjectChanged`/`onDispose` |
| `DeviceServices` | What the host does for you: trust-gated `exec`, `emit*`, the Serving Registry |

The package is **frozen API** — evolution is additive-only (`default`
methods). Built as below, your NBM asks for the release you built it
against (`org.nmox.NMOX.Studio.core > 3.24.32`, say), and the module loader
refuses an older install rather than failing at call time.

## The laws (enforced by the host, verified at load)

- **Ids are reverse-DNS** (`com.example.uptime`). Un-dotted ids belong to
  the built-in fleet; a collision or missing dot is skipped with a logged
  note. Ids are your saved-patch format — never rename one. If your
  plugin is uninstalled, patches that use it keep an inert `MISSING`
  placeholder (state and cables preserved verbatim) until you return.
- **The shelf law**: `usage` is at least two lines and >60 characters —
  what it does, then a concrete patch recipe.
- **The port lexicon**: an IN named `serve`/`start` requires an IN named
  `stop`; GATE outs are labeled `RUNNING`, `SERVING`, or `ENABLE`.
- **The color law**: buttons declare a role (GO/STOP/MUTATE/QUERY), LEDs
  a tone (OK/FAIL/BUSY/INFO); the host picks the color and tells
  assistive tech its name.
- **The accessibility law**: every control label becomes its accessible
  name; blank labels throw at mount.
- **Workspace Trust** gates every `exec` — no trust, no spawn, exit −1.
- **Fit**: a face that overflows its declared units (of 66px) fails at
  mount naming the control. Knobs and toggles need 2 units.

## Build your first one

The complete project is [`examples/uptime-device/`](../examples/uptime-device/):
one `pom.xml`, one class. Copy that folder; you need nothing else of this
repository. You need a JDK 21 or newer, Maven 3.9, and NMOX Studio installed.

**1. Give Maven the API.** `NMOX-Studio-core` is in no public repository. It is
a jar inside the app you have installed, and this puts that one into your own
`~/.m2`. Do it again when you want to build against a newer release.

On macOS:

```bash
mvn install:install-file -Dfile="/Applications/NMOX Studio.app/Contents/Resources/nmoxstudio/nmoxstudio/modules/org-nmox-NMOX-Studio-core.jar" -DgroupId=org.nmox -DartifactId=NMOX-Studio-core -Dversion=installed -Dpackaging=jar
```

On Linux, where the package put the app into `/opt/nmox-studio`:

```bash
mvn install:install-file -Dfile=/opt/nmox-studio/nmoxstudio/modules/org-nmox-NMOX-Studio-core.jar -DgroupId=org.nmox -DartifactId=NMOX-Studio-core -Dversion=installed -Dpackaging=jar
```

On Windows, in PowerShell, which cuts a word at its first dot unless the word
is in quotes:

```powershell
mvn install:install-file "-Dfile=C:\Program Files\NMOX Studio\nmoxstudio\modules\org-nmox-NMOX-Studio-core.jar" "-DgroupId=org.nmox" "-DartifactId=NMOX-Studio-core" "-Dversion=installed" "-Dpackaging=jar"
```

**2. Build it**, in the folder you copied:

```bash
mvn package
```

**3. Try it** in an NMOX Studio of its own, whose settings are thrown away. The
launcher is in the app's `bin` folder:

```bash
"/Applications/NMOX Studio.app/Contents/Resources/nmoxstudio/bin/nmoxstudio" --userdir /tmp/nmox-try --reload "$PWD/target/uptime-device-1.0.0.jar"
```

On Linux the launcher is `/opt/nmox-studio/bin/nmoxstudio`, and the rest of the
line is the same. On Windows:

```powershell
& "C:\Program Files\NMOX Studio\bin\nmoxstudio64.exe" --userdir "$env:TEMP\nmox-try" --reload "$PWD\target\uptime-device-1.0.0.jar"
```

UPTIME is on the shelf under **Observe**. Change the class, `mvn package`, run
the same line again: the running window takes the new jar. Put the device on the
rack anew to see it.

To stop in your own code, start that window with
`-J-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5005`
added to the line and attach a debugger to port 5005.

**4. Keep it or give it away.** The file is `target/uptime-device-1.0.0.nbm`.

## A complete device

`pom.xml` (packaging `nbm`; note `-proc:full` — on JDK 23+ the
`@ServiceProvider` registration silently vanishes without it):

```xml
<packaging>nbm</packaging>
<dependencies>
    <dependency>
        <groupId>org.nmox</groupId>
        <artifactId>NMOX-Studio-core</artifactId>
        <version>installed</version>
    </dependency>
    <dependency>
        <groupId>org.netbeans.api</groupId>
        <artifactId>org-openide-util-lookup</artifactId>
        <version>RELEASE310</version>
    </dependency>
</dependencies>
<build><plugins>
    <plugin>
        <groupId>org.apache.netbeans.utilities</groupId>
        <artifactId>nbm-maven-plugin</artifactId>
        <version>14.5</version>
        <extensions>true</extensions>
        <configuration><codeNameBase>com.example.uptime</codeNameBase></configuration>
    </plugin>
    <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-compiler-plugin</artifactId>
        <configuration><proc>full</proc></configuration>
    </plugin>
    <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-jar-plugin</artifactId>
        <configuration><archive>
            <manifestFile>${project.build.outputDirectory}/META-INF/MANIFEST.MF</manifestFile>
        </archive></configuration>
    </plugin>
</plugins></build>
```

The device — CHECK asks the system how long it has been up, the answer lands
on the LCD, OK fires onward so it chains like any built-in:

```java
@ServiceProvider(service = DeviceExtension.class)
public class UptimeDeviceExtension implements DeviceExtension {

    /** A command is a list of words, and Windows has no uptime. */
    private static final List<String> COMMAND = System.getProperty("os.name").startsWith("Windows")
            ? List.of("powershell", "-NoProfile", "-Command", "'up since ' + (Get-CimInstance Win32_OperatingSystem).LastBootUpTime")
            : List.of("uptime");

    @Override
    public DeviceDescriptor descriptor() {
        return new DeviceDescriptor(
                "com.example.uptime", "UPTIME", "Host uptime & load on a button",
                new Color(110, 190, 160), DeviceCategory.OBSERVE,
                "CHECK asks the system how long it has been up and shows the answer on the LCD.\n"
                        + "Patch OK onward to chain, or CHECK from a TEMPO tick for a clock.",
                1,
                List.of(new PortSpec("check", "CHECK", PortSpec.Direction.IN, PortSpec.Signal.TRIGGER),
                        new PortSpec("ok", "OK", PortSpec.Direction.OUT, PortSpec.Signal.TRIGGER)));
    }

    @Override
    public DeviceLogic build(DeviceFace face, DeviceServices services) {
        DeviceFace.LcdHandle screen = face.lcd("STATUS", 420, 1);
        DeviceFace.LedHandle eye = face.led("EYE", DeviceFace.LedTone.INFO);
        DeviceFace.ButtonHandle check = face.button("CHECK", DeviceFace.ButtonRole.QUERY);
        Runnable run = () -> {
            eye.setOn(true);
            services.exec(COMMAND,
                    line -> screen.setText(line.strip()),
                    code -> {
                        eye.setOn(false);
                        services.emitTrigger("ok", code == 0);
                    });
        };
        check.onPress(run);
        return new DeviceLogic() {
            @Override
            public void onTrigger(String portId, boolean ok) {
                run.run();
            }
        };
    }
}
```

Once it is installed, the device is on the shelf and in Quick Search (⌘I), is
saved in patches, and answers the same contract laws as the built-in 53.

## Give it to others

| Way | Works? | What to know |
|---|---|---|
| They add your NBM by hand: **Tools ▸ Plugins ▸ Downloaded ▸ Add Plugins…** | Yes | It turns on without a restart. An NBM nobody signed gets the platform's warning. To sign yours, give nbm-maven-plugin a keystore; [nbm-signing.md](engineering/nbm-signing.md) shows how this project does it. |
| Your own update centre: **Tools ▸ Plugins ▸ Settings ▸ Add** | Yes | Any address that serves an `updates.xml` and the NBMs beside it. `mvn package nbm:autoupdate` in your plugin's folder writes both into `target/netbeans_site`. |
| Updates by themselves | Through your own centre only | A plugin added by hand stays at its version. |
| NMOX Studio's update centre | No | It takes only what the release's own certificate signed. |

## Threading, in one paragraph

Control callbacks (`onPress`, `onChange`, `onEdit`) arrive on the EDT.
Signal callbacks (`onTrigger`/`onData`/`onGate`) arrive on the rack's
router thread. `exec` output lines arrive on a pump thread. All handle
mutators (`setText`, `setOn`, …) are safe from any thread — the host
marshals. Never block a callback; long work goes through `exec`.

## Deliberate v1 scope

Extension devices don't export as CI steps, can't paint custom graphics
(open a dialog from a button for rich views — the BLACKBOX pattern), and
don't participate in session resurrection. Ask if you need these; the
contract grows additively.
