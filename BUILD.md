# Building HMI+

Use the source revision, reference package and supplier JARs for the HMI+ build you are working on. The reference package's `HMI+/system/hmi/manifest.json` records the supplier main JAR hash and the shipped module inventory. The release notes below record checksums, any release-specific rebuild commands and the verification results.

For `v1.3` development, the internal USB67 reference has SHA-256 `302f4d4d7a815ba29b1a6eaca036d2cfebe19b53e607d6d9f7481b56b1be77ce`. The experimental CarPlay controller uses the matching installer engine, native cluster helper and receiver assets from that reference package.

## Set up a local build

- Use Python 3.11 or later and a JDK with a Java 8 compilation target. The shell examples use Linux or WSL Ubuntu.
- Keep a checksum-verified HMI+ reference ZIP and a user-supplied firmware dump outside the checkout. The stock JARs are read-only inputs.
- Native linkage checks need QEMU and a prepared ARM Java runtime from the matching firmware. Builds that regenerate supplier-class overrides need the ASM version selected by that release's packaging tools.

From the checkout root, set paths for the release you are working on. Use the SHA-256 from the release notes or its checksum file.

```sh
export MOI3_DUMP=/path/to/firmware-dump
REFERENCE_ZIP=/path/to/HMIPlus-full.zip
REFERENCE_SHA256=replace-with-the-release-sha256
MAIN_JAR_NAME=replace-with-the-supplier-main-jar-name

printf '%s  %s\n' "$REFERENCE_SHA256" "$REFERENCE_ZIP" | sha256sum --check || exit 1
mkdir -p build
WORK=$(mktemp -d "$PWD/build/development.XXXXXX")
python3 -m zipfile -e "$REFERENCE_ZIP" "$WORK/reference" || exit 1

HMI="$WORK/reference/HMI+/system/hmi"
MAIN="$MOI3_DUMP/vw/hmi/jar/$MAIN_JAR_NAME"
DSI="$MOI3_DUMP/lge/hmi/jar/MIBHMI-DSI.jar"
OSGI="$MOI3_DUMP/vw/hmi/lib/osgi.jar"

PYTHONPATH="$PWD/Tools/hmi-oncar" python3 -B - "$HMI" "$MAIN" <<'PY'
import sys
from module_tools import sha, validate_release

release = validate_release(sys.argv[1])
if sha(sys.argv[2]) != release["main_jar_sha256"]:
    raise SystemExit("The supplier main JAR does not match the reference package")
print("Verified reference module set and supplier main JAR")
PY
```

## Compile the Java sources

Continue in the same shell after the reference check succeeds. The reference JARs provide the interfaces and inherited classes used by the exported source.

```sh
CP="$HMI/loader.jar"
for module in "$HMI/modules/"*.jar; do
  CP="$CP:$module"
done
CP="$CP:$MAIN:$DSI:$OSGI"

find Tools -type f -path '*/src/*' -name '*.java' -print | sort > "$WORK/sources.txt"
mkdir -p "$WORK/classes"
javac --release 8 -encoding UTF-8 -proc:none \
  -cp "$CP" -d "$WORK/classes" @"$WORK/sources.txt"
```

This produces local class files for development. See the [extension guide](docs/EXTENDING.md) to create a tile, bind an RSI value or package an independent Java module.

## Verify and package

1. Run focused tests for the changed code. For a release rebuild, compare the affected JAR entries and module inventory with the reference package. Use the release-specific verifier when one is available.
2. Package an offline candidate with a separately supplied release builder for the matching release. The builder owns module order, dependency declarations, hashes and the package manifest. A full USB distribution also requires the factory carrier, native Android Auto components, supplier artwork and resources, and any inherited inputs identified in the release notes.
3. Check discovery and linkage on the target ARM Java runtime. Set `CANDIDATE_HMI` to the writable local candidate directory containing `loader.jar`, `manifest.json`, `modules.properties` and `modules/`.

   ```sh
   python3 Tools/hmi-oncar/selftest_arm.py \
     --release "$CANDIDATE_HMI" --dump "$MOI3_DUMP" --root /path/to/prepared-arm-runtime
   ```

4. Exercise the candidate in a separately prepared simulator for the matching HMI. Record simulator, ARM linkage and parked-vehicle results separately. The ARM check verifies discovery and linkage without starting the factory HMI or requesting vehicle data.

## Release notes

- [HMI+ 1.21 Beta USB53](docs/releases/usb53.md)
- [HMI+ 1.2 Beta USB47](docs/releases/usb47.md)

The [source-available licence](LICENSE.MD) applies alongside retained component notices, including the [Local HMI MIT notice](Tools/hmi-local/LICENSE). Firmware and factory resources remain the property of their respective owners.
