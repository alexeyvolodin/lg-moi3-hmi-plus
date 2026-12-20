"""Build the shared locale reader and package each module's UTF-8 translations."""
import os
import re
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

from module_tools import add, attributes, inspect, manifest, sha

ROOT = Path(__file__).resolve().parents[1] / 'hmi-i18n'
I18N_MODULE = 'hmi-i18n'
I18N_CLASSES = 'moi3/i18n/'
I18N_JAR = ROOT / 'build' / (I18N_MODULE + '.jar')
TARGET = 'af2412ae4674fef3f69868a3a5b0ace6cfe5008a3583d57c0ec02a951afe85db'


def build_i18n(dump):
    dump = Path(dump)
    main = dump / 'vw/hmi/jar/MIBHMI-STD-H42.325.153-bin.jar'
    if sha(main) != TARGET:
        raise ValueError('Unsupported factory JAR for HMI+ localization')
    dependencies = [main, dump / 'lge/hmi/jar/MIBHMI-DSI.jar', dump / 'vw/hmi/lib/osgi.jar']
    output = I18N_JAR.parent
    output.mkdir(exist_ok=True)
    sources = sorted((ROOT / 'src').rglob('*.java'))
    module = I18N_JAR
    with tempfile.TemporaryDirectory(dir=output) as directory:
        stage = Path(directory)
        classes = stage / 'classes'
        classes.mkdir()
        subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-cp',
                        os.pathsep.join(map(str, dependencies)), '-d', str(classes),
                        *map(str, sources)], check=True)
        candidate = stage / module.name
        with zipfile.ZipFile(candidate, 'w') as archive:
            add(archive, 'META-INF/MANIFEST.MF', manifest({
                'Manifest-Version': '1.0', 'Moi3-Module-Id': I18N_MODULE, 'Moi3-Module-Api': '1',
                'Moi3-Module-Class': 'moi3.i18n.HmiLanguage', 'Moi3-Target-Main-SHA256': TARGET,
            }))
            for path in sorted(classes.rglob('*.class')):
                add(archive, path.relative_to(classes).as_posix(), path.read_bytes())
        os.replace(candidate, module)
    return module


def translations(directory, module):
    prefix = 'moi3/' + module + '/i18n/'
    files = {path.name: path.read_bytes()
             for path in sorted((directory / 'resources' / prefix).glob('*.properties'))}
    required = {f'{tag}.properties' for tag in ('de', 'en', 'es', 'fr', 'hr', 'it', 'nl', 'pl', 'pt', 'ro')}
    if not required.issubset(files):
        raise ValueError(f'Missing {module} translations: {sorted(required - files.keys())}')
    entries = {}
    for name, data in files.items():
        values = {}
        for line in data.decode('utf-8').splitlines():
            if not line.strip() or line.startswith('#'):
                continue
            key, separator, value = line.partition('=')
            if not separator or not value.strip() or key in values or not re.fullmatch(r'[a-zA-Z0-9_.-]+', key):
                raise ValueError(f'Invalid or duplicate key in {prefix}{name}: {key}')
            values[key] = sorted(re.findall(r'\{\d+\}', value))
        entries[name] = values
    english = entries['en.properties']
    for name, keys in entries.items():
        if (name in required and keys.keys() != english.keys()) or any(english.get(key) != value for key, value in keys.items()):
            raise ValueError(f'Translation keys or placeholders differ from English in {prefix}{name}')
    return {prefix + name: data for name, data in files.items()}


def i18n_classes(module):
    with zipfile.ZipFile(module) as archive:
        return {name: archive.read(name) for name in archive.namelist() if name.startswith(I18N_CLASSES)}


def require_i18n(data):
    attrs = attributes(data)
    requires = set(filter(None, attrs.get('Moi3-Module-Requires', '').split(',')))
    requires.add(I18N_MODULE)
    attrs['Moi3-Module-Requires'] = ','.join(sorted(requires))
    return manifest(attrs).encode('utf-8')


def stage_i18n(output, report, module):
    relative = 'modules/' + I18N_MODULE + '.jar'
    shutil.copyfile(module, output / relative)
    metadata = dict(inspect(module, set(), TARGET), jar=relative)
    report['modules'] = [metadata] + [item for item in report['modules'] if item['id'] != I18N_MODULE]
