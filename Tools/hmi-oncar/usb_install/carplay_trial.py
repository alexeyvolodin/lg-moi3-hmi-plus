"""Touchscreen-controlled CarPlay experiment. No persistent factory executable write."""
from __future__ import print_function
import fcntl
import json
import os
import re
import shutil
import signal
import subprocess
import time

try:e
except NameError:import engine as e

ROOT = '/data/moi3/aid/display_tests'
RECEIPT = ROOT + '/hmiplus-trial.json'
RELEASE = ROOT + '/releases/1059-AID-SD3'
STATE = ROOT + '/cp-activation-HMIPlus-1989'
TARGET = '/lge/app_rw/smartlink/carplay/carplay'
BASE = '/tmp/moi3-aa-cluster'
AA = 'moi3-aa-cluster-boot.service'
CP = 'carplay.service'
SURFACES = 'http://[::1]:49600/displaymanagement/renderingSurfaces'
START, STOP = 'carplay-start', 'carplay-stop'


def inode(path):
    info = os.stat(path)
    return [info.st_dev, info.st_ino]


def boot():
    return e.text('/proc/sys/kernel/random/boot_id').strip()


def birth(pid):
    try:
        return e.text('/proc/%d/stat' % pid).rsplit(')', 1)[1].split()[19]
    except (IOError, OSError, IndexError):
        return None


class Trial(object):
    def __init__(self, device):
        self.device = device
        self.lock = None
        self.guard = None
        self.profile = None
        self.activation = None
        self.receipt = None
        self.state = ''
        self.payload_root = None

    def report(self, state, detail=''):
        self.state = state
        path = self.device.p('/run/hmiplus/carplay.properties')
        detail = re.sub(r'[^ -~]', ' ', str(detail)).replace('\\', '/')[:180]
        e.atomic(path, 'state=%s\ndetail=%s\n' % (state, detail))
        self.device.label(path)

    def command(self, *args):
        return self.device.runner(list(args), timeout=30)

    def active(self, unit):
        return self.command('systemctl', 'show', '-p', 'ActiveState', unit).strip() == 'ActiveState=active'

    def payload(self):
        selected = e.text(e.regular(self.device.p('/run/hmiplus/release'))).strip()
        if selected != self.device.current():
            raise e.Stop('Restart HMI+ before testing CarPlay')
        info = e.load(os.path.join(selected, 'installed.json'))
        compatibility = info['compatibility']
        if compatibility.get('native_variant') != '1989' or not compatibility.get('native_enabled'):
            raise e.Stop('Requires matching v1989 firmware')
        root = os.path.join(selected, 'cluster/carplay')
        # Exact installed manifest, including every staged executable and script.
        expected = dict((name[len('cluster/carplay/'):], value) for name, value in info['files'].items()
                        if name.startswith('cluster/carplay/'))
        if not expected:
            raise e.Stop('Experimental receiver is unavailable in this release')
        e.verify(root, expected)
        if e.files(root) != expected:
            raise e.Stop('Experimental receiver inventory differs')
        self.profile = e.load(os.path.join(root, 'runtime/carplay-receiver-profile.json'))
        if self.profile.get('target') != 'MOI3-LG-SE-1989' or self.profile.get('release') != RELEASE:
            raise e.Stop('Receiver profile differs')
        for name, digest in self.profile['firmware'].items():
            path = self.device.p('/lge/app_rw/' + name)
            if name != 'smartlink/carplay/carplay' and e.digest(e.regular(path)) != digest:
                raise e.Stop('Firmware fingerprint differs: ' + name)
        self.payload_root = root
        return root

    def stage(self, source):
        if os.path.lexists(RECEIPT):
            raise e.Stop('Previous trial needs restoration')
        for sub, destination in (('receiver', RELEASE), ('runtime', BASE)):
            parent=destination
            while parent!='/':
                if os.path.islink(parent):raise e.Stop('Unexpected receiver directory link')
                parent=os.path.dirname(parent)
            e.mkdir(destination)
            for name in sorted(os.listdir(os.path.join(source, sub))):
                original = os.path.join(source, sub, name)
                target = os.path.join(destination, name)
                if os.path.lexists(target):
                    if e.digest(e.regular(target)) != e.digest(original):
                        raise e.Stop('Existing experimental file differs: ' + name)
                else:
                    fd = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
                    with os.fdopen(fd, 'wb') as out, open(original, 'rb') as stream:
                        shutil.copyfileobj(stream, out); out.flush(); os.fsync(out.fileno())
                if e.digest(target) != e.digest(original):
                    raise e.Stop('Experimental file staging failed: ' + name)
                if name in ('cluster-live-carplay', 'cp_native_contracts', 'cp_patch_probe'):
                    os.chmod(target, 0o755)
                    self.device.label(target, 'common::bin')
                else:
                    os.chmod(target, 0o644)
        self.load_activation()

    def load_activation(self):
        # Use the same hash-verifying controller as the native guard. No source
        # from a request, USB path or arbitrary environment is executed.
        import types
        if self.payload_root is None:
            raise e.Stop('Verified receiver payload unavailable')
        path = os.path.join(self.payload_root, 'runtime/carplay-receiver-control.py')
        module = types.ModuleType('hmiplus_receiver_control')
        module.__file__ = path
        eval(compile(e.read(e.regular(path)), path, 'exec'), module.__dict__)
        self.activation = module.load_receiver()
        if self.activation.STATE != STATE:
            raise e.Stop('Unexpected activation state directory')
        if self.activation.TARGET != TARGET:
            raise e.Stop('Unexpected receiver destination')

    def store(self):
        self.activation.atomic(RECEIPT, self.receipt)

    def acquire(self):
        if self.lock is not None:
            return
        lock = open(self.device.p('/run/hmiplus/install.lock'), 'a')
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except IOError:
            lock.close()
            raise e.Stop('Another HMI+ operation is running')
        self.lock = lock

    def release(self):
        if self.lock is not None:
            self.lock.close(); self.lock = None

    def surface(self):
        result = json.loads(self.command('curl', '-g', '-fsS', '-m3', SURFACES))
        candidates = [row for row in result['data'] if row.get('internalIdentifier') == '33']
        if result.get('status') != 'ok' or len(candidates) != 1:
            raise e.Stop('Factory cluster surface unavailable')
        uuid = candidates[0]['id']
        if not re.match(r'^[a-f0-9-]{36}$', uuid):
            raise e.Stop('Unexpected cluster identifier')
        return uuid, self.route(uuid)

    def route(self, uuid):
        result = json.loads(self.command('curl', '-g', '-fsS', '-m3', SURFACES+'/'+uuid))
        row = result['data']
        if (result.get('status') != 'ok' or row.get('id') != uuid or row.get('internalIdentifier') != '33'
                or row.get('display', {}).get('name') != 'navi-kombi-display'
                or (row.get('width'), row.get('height')) != (1280, 480)
                or row.get('name') not in ('surfaceid://7005', 'navi-kombi-renderingsurface')):
            raise e.Stop('Unexpected cluster destination')
        return row['name']

    def restore_route(self, uuid):
        if self.route(uuid) == 'surfaceid://7005':
            response = self.command('curl', '-g', '-fsS', '-m3', '-H', 'Content-Type: application/json',
                                    '-X', 'POST', SURFACES+'/'+uuid, '-d', '{"name":"navi-kombi-renderingsurface"}')
            if json.loads(response).get('status') != 'ok' or self.route(uuid) != 'navi-kombi-renderingsurface':
                raise e.Stop('Factory cluster restoration failed')

    def start(self):
        try:
            self.acquire()
            self.report('checking')
            source = self.payload()
            if e.digest(e.regular(TARGET)) != self.profile['stock_carplay_sha256']:
                raise e.Stop('Factory CarPlay executable differs')
            self.stage(source)
            a = self.activation
            # Native proof, exact firmware checks and secure UID/SMACK are unchanged.
            a.prepare()
            metadata = a.Metadata().snapshot(TARGET)
            original = a.read(TARGET)
            manifest = a.payload()
            patched = a.cp_elf.patch(original, manifest['stock_sha256'])
            if a.digest(patched) != manifest['patched_stock_sha256']:
                raise e.Stop('Receiver transform differs')
            source_path = STATE+'/patched.carplay'
            backup = STATE+'/original.carplay'
            for path, data in ((source_path, patched), (backup, original)):
                if os.path.lexists(path):
                    if a.read(path) != data:
                        raise e.Stop('Existing receiver transaction differs')
                else:
                    a.create(path, data)
            a.Metadata().apply(source_path, metadata)
            uuid, route = self.surface()
            aa_active = self.active(AA)
            if aa_active:
                # Only pause the HMI+ guard shipped with the active release.
                installed_cluster = os.path.dirname(source)
                for path, name in ((BASE+'/cluster-live','cluster-live-guarded'),
                                   (BASE+'/cluster-supervisor.sh','cluster-supervisor.sh')):
                    if e.digest(e.regular(path)) != e.digest(e.regular(os.path.join(installed_cluster,name))):
                        raise e.Stop('Active Android Auto guard differs')
            if route != 'navi-kombi-renderingsurface' and not aa_active:
                raise e.Stop('Existing cluster source has no known owner')
            self.receipt = dict(boot=boot(), uuid=uuid, aa=aa_active, cp=self.active(CP),
                                source_inode=inode(source_path), stock=a.digest(original), phase='prepared')
            self.store()
            if aa_active:
                self.command('systemctl', 'stop', AA)
                self.receipt['aa_stopped'] = True; self.store()
            if os.path.lexists(BASE+'/live.sock') or os.path.lexists('/run/aid-map.sock'):
                raise e.Stop('Another cluster provider is still running')
            self.restore_route(uuid)
            self.receipt['phase'] = 'mounting'; self.store()
            self.command('systemctl', 'stop', CP)
            self.command('mount', '--bind', source_path, TARGET)
            if inode(TARGET) != self.receipt['source_inode'] or a.digest(a.read(TARGET)) != manifest['patched_stock_sha256']:
                raise e.Stop('Temporary receiver mount readback differs')
            a.atomic(STATE+'/journal.json', dict(format=1, build=a.BUILD, target=TARGET,
                original_sha256=manifest['stock_sha256'], patched_sha256=manifest['patched_stock_sha256'],
                metadata=metadata, phase='installed'))
            a.set_capability(True)
            self.command('systemctl', 'start', CP)
            deadline = time.time() + 20
            while time.time() < deadline:
                if a.status().get('receiver_loaded_verified'):
                    break
                time.sleep(0.5)
            else:
                raise e.Stop('Secure CarPlay receiver did not load')
            self.guard = subprocess.Popen(['python', BASE+'/carplay-vehicle-trial.py', boot(), uuid,
                                          '--phone-disconnected'], preexec_fn=os.setsid)
            self.receipt.update(phase='running', pid=self.guard.pid, birth=birth(self.guard.pid))
            self.store()
            self.report('starting')
        except Exception as error:
            if self.receipt:
                try:
                    self.stop('error', str(error))
                except Exception as recovery:
                    self.report('rebootRequired', str(recovery))
            else:
                self.release(); self.report('error', str(error))

    def stop(self, state='idle', detail=''):
        if not self.receipt:
            self.release(); self.report(state, detail); return
        self.report('restoring')
        a = self.activation
        record = self.receipt
        same_boot = record['boot'] == boot()
        if same_boot:
            pid = record.get('pid')
            if pid and record.get('birth') and birth(pid) == record['birth']:
                os.kill(pid, signal.SIGTERM)
                deadline = time.time()+20
                while birth(pid) == record.get('birth') and time.time() < deadline:
                    if self.guard and self.guard.poll() is not None:break
                    time.sleep(0.2)
                if birth(pid) == record.get('birth') and not (self.guard and self.guard.poll() is not None):
                    raise e.Stop('CarPlay guard has not stopped; reboot to restore')
            if os.path.lexists(BASE+'/carplay-receiver-owner.json') or os.path.lexists('/run/aid-map.sock'):
                raise e.Stop('CarPlay route ownership is retained; reboot to restore')
            if record.get('aa_stopped') or record['phase'] != 'prepared':
                if os.path.lexists(BASE+'/live.sock'):
                    raise e.Stop('Another cluster provider is still running; reboot to restore')
                with open(BASE+'/guard.lock', 'a') as guard_lock:
                    try:fcntl.flock(guard_lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
                    except IOError:raise e.Stop('Cluster guard ownership retained; reboot to restore')
                    self.restore_route(record['uuid'])
        mounted = inode(TARGET) == record['source_inode']
        if mounted:
            if not same_boot:
                raise e.Stop('Unexpected receiver mount from another boot')
            self.command('systemctl', 'stop', CP)
            self.command('umount', TARGET)
        if a.digest(a.read(TARGET)) != record['stock']:
            raise e.Stop('Factory receiver readback differs')
        a.set_enabled(False); a.set_capability(False)
        journal = STATE+'/journal.json'
        if os.path.isfile(journal):
            value = a.document(journal); value['phase'] = 'restored'; a.atomic(journal, value)
        if same_boot:
            if record['phase'] != 'prepared' and record['cp']:
                self.command('systemctl', 'start', CP)
            if record['aa'] and not self.active(AA):
                self.command('systemctl', 'start', AA)
        os.unlink(RECEIPT); a.syncdir(ROOT)
        self.receipt = None; self.guard = None
        self.release(); self.report(state, detail)

    def initialize(self):
        try:
            self.payload()
            if os.path.lexists(self.device.p(RECEIPT)):
                self.acquire(); self.load_activation()
                self.receipt = self.activation.document(RECEIPT)
                self.stop()
            if e.digest(e.regular(self.device.p(TARGET))) != self.profile['stock_carplay_sha256']:
                raise e.Stop('Factory CarPlay executable differs')
            self.report('idle')
        except Exception as error:
            self.report('rebootRequired' if self.receipt else 'unavailable', str(error))

    def tick(self):
        if not self.receipt or self.state in ('restoring', 'rebootRequired'):
            return
        try:
            if self.guard and self.guard.poll() is not None:
                self.stop('error', 'CarPlay guard stopped')
                return
            status = e.text(BASE+'/guard.status') if os.path.isfile(BASE+'/guard.status') else ''
            gate = self.activation.gate_valid()
            if self.state != 'live' and gate and 'cluster_routed=1' in status and re.search(r'\bstate=live(?:_idle)?\b', status):
                self.report('live')
            elif self.state == 'starting' and 'state=waiting_stream' in status and gate:
                self.report('ready')
        except Exception as error:
            try:self.stop('error', str(error))
            except Exception as recovery:self.report('rebootRequired', str(recovery))
