#!/usr/bin/python
"""Gate an exact-firmware secondary receiver; never restart either phone service.

Receiver installation and capability advertisement precede the phone handshake.
The guard calls check, then enable only after its collector is ready, and disable
before removing its helper. A retained receipt is an inspection requirement.
"""
from __future__ import print_function
import hashlib
import json
import os
import stat
import sys
import types

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
RECEIPT = '/tmp/moi3-aa-cluster/carplay-receiver-owner.json'


def load_receiver():
    with open(os.path.join(HERE, 'carplay-receiver-profile.json'), 'r') as stream:
        profile = json.load(stream)
    root = profile['release']
    modules = {}
    verified = {}
    for name, expected in profile['files'].items():
        path = os.path.join(root, name)
        current = path
        while current != os.path.dirname(current):
            if os.path.islink(current):
                raise ValueError('Receiver symlink rejected')
            current = os.path.dirname(current)
        with open(path, 'rb') as stream:
            raw = stream.read(2097153)
        if hashlib.sha256(raw).hexdigest() != expected:
            raise ValueError('Receiver asset fingerprint differs: ' + name)
        verified[name] = raw
    for name in ('cp_elf.py', 'cp_activation.py'):
        path = os.path.join(root, name)
        raw = verified[name]
        module = types.ModuleType(name[:-3])
        module.__file__ = path
        eval(compile(raw, path, 'exec'), module.__dict__)
        modules[name[:-3]] = module
        sys.modules[name[:-3]] = module
    return modules['cp_activation']


def owner_identity(pid):
    with open('/proc/%d/stat' % pid, 'r') as stream:
        start = stream.read(8192).rsplit(')', 1)[1].split()[19]
    with open('/proc/sys/kernel/random/boot_id', 'r') as stream:
        boot = stream.read(80).strip()
    return {'pid': pid, 'start': start, 'boot': boot}


def check(receiver, receipt):
    if os.path.lexists(receipt):
        raise ValueError('Receiver ownership receipt retained; inspect before retry')
    value = receiver.status()
    if not value.get('receiver_loaded_verified') or value.get('state') != 'loaded':
        raise ValueError('Exact secondary receiver must be installed and loaded first')
    if not value.get('capability_enabled'):
        raise ValueError('Secondary capability must be enabled before the phone handshake')
    if value.get('gate_enabled') or os.path.lexists(receiver.GATE):
        raise ValueError('Existing secondary receiver gate belongs to another controller')
    return value


def enable(receiver, receipt, owner):
    with receiver.activation_lock():
        check(receiver, receipt)
        info = os.lstat('/run/aid-map.sock')
        if not stat.S_ISSOCK(info.st_mode) or info.st_uid != 986 or info.st_gid != 44 or stat.S_IMODE(info.st_mode) != 0o600:
            raise ValueError('Secondary collector is not ready')
        value = {'schema': 1, 'owner': owner, 'phase': 'opening'}
        receiver.atomic(receipt, value)
        try:
            receiver.set_enabled(True)
            gate = os.lstat(receiver.GATE)
            value.update(phase='enabled', gate=[gate.st_dev, gate.st_ino])
            receiver.atomic(receipt, value)
        except Exception:
            # This invocation created the token while holding the receiver lock.
            receiver.set_enabled(False)
            os.unlink(receipt)
            raise
    return {'enabled': True, 'surface': 7005, 'secondary_map': True}


def disable(receiver, receipt, owner):
    with receiver.activation_lock():
        if not os.path.lexists(receipt):
            return {'enabled': False, 'owned_gate': False}
        value = receiver.document(receipt)
        if value.get('schema') != 1 or value.get('owner') != owner or value.get('phase') != 'enabled':
            raise ValueError('Unknown or incomplete receiver ownership receipt retained')
        if os.path.lexists(receiver.GATE):
            info = os.lstat(receiver.GATE)
            if value.get('gate') != [info.st_dev, info.st_ino]:
                raise ValueError('Receiver gate identity changed; retained')
            receiver.set_enabled(False)
        os.unlink(receipt)
    return {'enabled': False, 'owned_gate': True}


def main():
    if len(sys.argv) != 3 or sys.argv[1] not in ('check', 'enable', 'disable'):
        raise ValueError('expected check|enable|disable GUARD_PID')
    pid = int(sys.argv[2])
    if os.geteuid() != 0 or pid != os.getppid():
        raise ValueError('Only the root parent guard may control receiver output')
    receiver = load_receiver()
    owner = owner_identity(pid)
    if sys.argv[1] == 'check':
        check(receiver, RECEIPT)
        result = {'ready': True, 'secondary_map': True}
    elif sys.argv[1] == 'enable':
        result = enable(receiver, RECEIPT, owner)
    else:
        result = disable(receiver, RECEIPT, owner)
    print(json.dumps(result, sort_keys=True))


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print('CARPLAY_RECEIVER_CONTROL_FAILED ' + str(error))
        sys.exit(1)
