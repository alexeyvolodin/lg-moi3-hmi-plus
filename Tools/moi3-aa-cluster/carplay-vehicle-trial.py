#!/usr/bin/python
"""One foreground trial; signal only the guard so it owns ordered cleanup."""
from __future__ import print_function
import os
import re
import signal
import subprocess
import sys
import time


def run_guard(command, environment):
    stopping = [False]
    previous = {}
    owner = os.getppid()
    if owner <= 1:
        raise ValueError('CarPlay trial owner unavailable')

    def request_stop(number, frame):
        stopping[0] = True

    for number in (signal.SIGINT, signal.SIGTERM, signal.SIGHUP):
        previous[number] = signal.signal(number, request_stop)
    child = None
    try:
        # Isolate the guard/helper from terminal group signals. The wrapper
        # forwards a stop to the guard PID only, never its entire process group.
        child = subprocess.Popen(command, env=environment, preexec_fn=os.setsid)
        sent = False
        while child.poll() is None:
            if not sent and (stopping[0] or os.getppid() != owner):
                try:
                    child.send_signal(signal.SIGTERM)
                except OSError:
                    if child.poll() is None:
                        raise
                sent = True
            time.sleep(0.1)
        return child.returncode
    finally:
        if child is not None and child.poll() is None:
            child.send_signal(signal.SIGTERM)
            # Do not SIGKILL a helper or bypass a retained ownership receipt.
            child.wait()
        for number, handler in previous.items():
            signal.signal(number, handler)


def main():
    if len(sys.argv) != 4 or sys.argv[3] != '--phone-disconnected':
        raise ValueError('expected CURRENT_BOOT CURRENT_SURFACE_UUID --phone-disconnected')
    with open('/proc/sys/kernel/random/boot_id', 'r') as stream:
        boot = stream.read(80).strip()
    if os.geteuid() != 0 or sys.argv[1] != boot:
        raise ValueError('Run as root with the currently verified boot ID')
    uuid = sys.argv[2]
    if not re.match(r'^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$', uuid):
        raise ValueError('Set the freshly discovered surface33 UUID')
    environment = dict(os.environ)
    environment.update(CLUSTER_PROVIDER='carplay', CLUSTER_BASE_DIR='/tmp/moi3-aa-cluster',
                       CLUSTER_EXPECTED_BOOT=boot, CLUSTER_RS_UUID=uuid)
    return run_guard(['/bin/sh', '/tmp/moi3-aa-cluster/carplay-supervisor.sh'], environment)


if __name__ == '__main__':
    try:
        sys.exit(main())
    except Exception as error:
        print('CARPLAY_TRIAL_REFUSED ' + str(error))
        sys.exit(2)
